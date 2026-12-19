package io.github.nosorae.aiopic.ui.featuretalk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import io.github.nosorae.aiopic.engine.talk.TalkEnd
import io.github.nosorae.aiopic.engine.talk.TalkLine
import io.github.nosorae.aiopic.engine.talk.TalkState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 대화 탭(S23, ADR 0058). [talk] 는 지금 도는 대화다. 대화 끝은 없다. 연결이 끊기면 다시 붙고, 그동안의 말풍선은 [earlier] 에 남긴다.
 * [start] 는 읽기 전에 null 이다. 캐릭터를 처음 누르면 대화를 열고, 다시 누르면 멈추고 또 누르면 이어 간다. 비우기는 말풍선을 지우고 대화를 새로 연다. [askConsent] 이면 화면이 Gemini 전송 동의 대화상자를 띄운다(처음 한 번). [needsMic] 이면 화면이 마이크 권한을 받아 결과를 넘긴다.
 * [starting] 은 대화를 여는 중이다.
 */
data class TalkUiState(
    val talk: TalkState? = null,
    val earlier: List<TalkLine> = emptyList(),
    val start: TalkStart? = null,
    val chatOnly: Boolean = false,
    val needsMic: Boolean = false,
    val micDenied: Boolean = false,
    val starting: Boolean = false,
    val askConsent: Boolean = false,
    val notice: TalkNotice? = null,
    /** [TalkNotice.Failed] 일 때 함께 보일 HTTP 상태. */
    val failStatus: Int? = null,
    /** 비우기를 눌러 확인 대화상자를 띄운 상태. */
    val askClear: Boolean = false,
    /** 대화 탭 첫 안내를 띄울 차례다(#402). 다른 대화상자가 떠 있으면 [showGuide] 가 미룬다. */
    val guide: Boolean = false,
    /** 첫 안내의 다시 보지 않기 체크. */
    val guideNeverAgain: Boolean = false,
) {
    /** 동의, 비우기 대화상자가 떠 있으면 그 위에 첫 안내를 겹치지 않는다. */
    val showGuide: Boolean get() = guide && !askConsent && !askClear

    /** 채팅에 보이는 말. 끊겨 다시 붙기 전 말과 지금 대화의 말이다. */
    val lines: List<TalkLine> get() = earlier + talk?.lines.orEmpty()
}

/** 채팅 아래에 남기는 안내. 연결을 열지 못한 이유를 한도, 키 거부, 망 문제, 그 밖으로 나눈다(F21.12). [ConsentNeeded] 는 동의 대화상자를 닫았을 때다. */
enum class TalkNotice { Quota, KeyRejected, Network, Failed, ConsentNeeded }

sealed interface TalkIntent {
    /** 캐릭터를 눌렀다. 대화가 없으면 연다(동의는 처음 한 번, 마이크 권한을 먼저 받는다). 대화 중이면 멈추거나 이어 간다. */
    data object TapCharacter : TalkIntent

    data object ConsentAccepted : TalkIntent

    data object ConsentDeclined : TalkIntent

    data object MicGranted : TalkIntent

    data object MicDenied : TalkIntent

    data class Send(val command: TalkCommand) : TalkIntent

    /** 오른쪽 위 채팅만 보기(F21.8). */
    data object ToggleChatOnly : TalkIntent

    /** 오른쪽 위 비우기. 바로 지우지 않고 확인 대화상자를 띄운다. */
    data object Clear : TalkIntent

    /** 비우기 확인. 말풍선을 지우고 원어민 기억(Gemini 맥락)을 새로 시작한다. 실수 목록은 그대로다. */
    data object ClearConfirmed : TalkIntent

    data object ClearCanceled : TalkIntent

    /** 첫 안내의 다시 보지 않기를 켜거나 끈다(#402). */
    data object ToggleGuideNeverAgain : TalkIntent

    /** 첫 안내를 닫는다. 다시 보지 않기가 켜져 있으면 남겨서 다음부터 띄우지 않는다(#402). */
    data object CloseGuide : TalkIntent
}

@Inject
class TalkViewModel(
    observeTalkUseCase: ObserveTalkUseCase,
    private val loadTalkStartUseCase: LoadTalkStartUseCase,
    private val startTalkUseCase: StartTalkUseCase,
    private val controlTalkUseCase: ControlTalkUseCase,
    private val giveTalkConsentUseCase: GiveTalkConsentUseCase,
    private val shouldShowTalkGuideUseCase: ShouldShowTalkGuideUseCase,
    private val hideTalkGuideUseCase: HideTalkGuideUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(TalkUiState())

    /** 비우기로 끝낸 대화다. 끝나면 말풍선 없이 새로 연다. */
    private var clearing = false
    val uiState: StateFlow<TalkUiState> = _uiState.asStateFlow()

    init {
        reload()
        // 안 보기로 닫지 않았으면 이 화면을 새로 열 때마다(앱을 새로 켤 때) 띄운다. 탭을 오가는 동안은 같은 화면이라 한 번이다.
        viewModelScope.launch {
            val show = shouldShowTalkGuideUseCase()
            _uiState.update { it.copy(guide = show) }
        }
        viewModelScope.launch {
            observeTalkUseCase().collect { talk ->
                val wasRunning = _uiState.value.talk != null
                val running = talk?.takeIf { !it.finished }
                _uiState.update { it.copy(talk = running, starting = if (running != null) false else it.starting) }
                // 이 화면에서 지켜보던 대화가 끝날 때만 움직인다. 앞서 끝난 대화로 탭을 열면 시작 화면 그대로다.
                if (wasRunning && talk != null && talk.finished) ended(talk)
            }
        }
    }

    fun onIntent(intent: TalkIntent) {
        when (intent) {
            TalkIntent.TapCharacter -> {
                val state = _uiState.value
                val start = state.start
                when {
                    state.talk != null -> viewModelScope.launch { controlTalkUseCase(if (state.talk.paused) TalkCommand.Resume else TalkCommand.Pause) }
                    state.starting || state.askConsent || start == null || !start.hasKey -> Unit
                    start.consented -> _uiState.update { it.copy(starting = true, needsMic = true, micDenied = false, notice = null) }
                    else -> _uiState.update { it.copy(askConsent = true, micDenied = false, notice = null) }
                }
            }

            TalkIntent.ConsentAccepted -> viewModelScope.launch {
                giveTalkConsentUseCase()
                _uiState.update { it.copy(askConsent = false, start = it.start?.copy(consented = true), starting = true, needsMic = true, notice = null) }
            }

            TalkIntent.ConsentDeclined -> _uiState.update { it.copy(askConsent = false, notice = TalkNotice.ConsentNeeded) }

            TalkIntent.MicGranted -> {
                _uiState.update { it.copy(needsMic = false) }
                viewModelScope.launch { startTalkUseCase() }
            }

            TalkIntent.MicDenied -> _uiState.update { it.copy(needsMic = false, micDenied = true, starting = false) }

            is TalkIntent.Send -> viewModelScope.launch { controlTalkUseCase(intent.command) }

            TalkIntent.ToggleChatOnly -> _uiState.update { it.copy(chatOnly = !it.chatOnly) }

            TalkIntent.Clear -> _uiState.update { it.copy(askClear = true) }

            TalkIntent.ClearCanceled -> _uiState.update { it.copy(askClear = false) }

            TalkIntent.ToggleGuideNeverAgain -> _uiState.update { it.copy(guideNeverAgain = !it.guideNeverAgain) }

            TalkIntent.CloseGuide -> {
                if (_uiState.value.guideNeverAgain) viewModelScope.launch { hideTalkGuideUseCase() }
                _uiState.update { it.copy(guide = false) }
            }

            TalkIntent.ClearConfirmed -> {
                _uiState.update { it.copy(earlier = emptyList(), askClear = false) }
                if (_uiState.value.talk != null) {
                    clearing = true
                    viewModelScope.launch { controlTalkUseCase(TalkCommand.Finish) }
                }
            }
        }
    }

    /**
     * 대화가 끝나면 말풍선을 [TalkUiState.earlier] 에 남긴다. 비우기로 끝냈으면 말풍선 없이 새로 연다.
     * 말하던 중에 끊겼으면 다시 붙는다(ADR 0058). 연결을 못 해 끝났으면(한도, 실패) 이유만 남기고 다시 붙지 않는다(F21.12).
     */
    private fun ended(talk: TalkState) {
        val empty = talk.lines.isEmpty()
        val notice = when {
            talk.end == TalkEnd.Quota -> TalkNotice.Quota
            talk.end == TalkEnd.KeyRejected -> TalkNotice.KeyRejected
            empty && talk.end == TalkEnd.Dropped -> TalkNotice.Network
            empty && talk.end == TalkEnd.Failed -> TalkNotice.Failed
            else -> null
        }
        val restart = clearing || (talk.end == TalkEnd.Dropped && !empty)
        val earlier = if (clearing) emptyList() else _uiState.value.earlier + talk.lines
        clearing = false
        _uiState.update { it.copy(earlier = earlier, starting = restart, notice = notice, failStatus = talk.failStatus) }
        if (restart) viewModelScope.launch { startTalkUseCase() }
        reload()
    }

    private fun reload() {
        viewModelScope.launch {
            val start = loadTalkStartUseCase()
            _uiState.update { it.copy(start = start) }
        }
    }
}
