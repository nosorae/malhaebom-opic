package io.github.nosorae.aiopic.ui.featuretalk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import io.github.nosorae.aiopic.engine.talk.TalkEnd
import io.github.nosorae.aiopic.engine.talk.TalkState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/**
 * 대화 탭(S23). [talk] 는 지금 도는 대화이고 없으면 빈 채팅이다. [start] 는 읽기 전에 null 이다.
 * [askConsent] 이면 화면이 Gemini 전송 동의 대화상자를 띄운다(처음 한 번). [needsMic] 이면 화면이 마이크 권한을 받아 결과를 넘긴다.
 * [starting] 은 대화를 여는 중이다.
 */
data class TalkUiState(
    val talk: TalkState? = null,
    val start: TalkStart? = null,
    val chatOnly: Boolean = false,
    val needsMic: Boolean = false,
    val micDenied: Boolean = false,
    val starting: Boolean = false,
    val askConsent: Boolean = false,
    val notice: TalkNotice? = null,
    val navigation: TalkDestination? = null,
) {
    val canStart: Boolean get() = start?.hasKey == true && !starting
}

/** 채팅 아래에 남기는 안내. 연결을 열지 못한 이유다(F21.12). [ConsentNeeded] 는 동의 대화상자를 닫았을 때다. */
enum class TalkNotice { Quota, Failed, ConsentNeeded }

sealed interface TalkDestination {
    /** 대화가 끝나 그 대화의 정리 화면으로 간다(F25.3). */
    data class Summary(val talkId: String) : TalkDestination
}

sealed interface TalkIntent {
    /** 탭이 보이기 시작했다. 대화가 없으면 연다(동의, 마이크 권한을 먼저 받는다). */
    data object Enter : TalkIntent

    /** 탭을 나갔거나 앱을 내렸다. 도는 대화를 끝낸다. */
    data object Leave : TalkIntent

    /** 버튼으로 시작하는 화면이 부른다. 지금 대화 탭은 [Enter] 로 시작한다. */
    data object Start : TalkIntent

    data object ConsentAccepted : TalkIntent

    data object ConsentDeclined : TalkIntent

    data object MicGranted : TalkIntent

    data object MicDenied : TalkIntent

    data class Send(val command: TalkCommand) : TalkIntent

    /** 오른쪽 위 채팅만 보기(F21.8). */
    data object ToggleChatOnly : TalkIntent

    data object NavigationHandled : TalkIntent
}

@Inject
class TalkViewModel(
    observeTalkUseCase: ObserveTalkUseCase,
    private val loadTalkStartUseCase: LoadTalkStartUseCase,
    private val startTalkUseCase: StartTalkUseCase,
    private val controlTalkUseCase: ControlTalkUseCase,
    private val giveTalkConsentUseCase: GiveTalkConsentUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(TalkUiState())
    val uiState: StateFlow<TalkUiState> = _uiState.asStateFlow()

    /** 시작해 달라는 요청이 아직 처리되지 않았다. 시작 값을 읽기 전에 들어오면 읽은 뒤에 처리한다. */
    private var pendingStart = false

    /** 탭이 보이는 중이다. 나간 뒤에 마이크 권한 결과나 늦게 열린 대화가 와도 대화를 이어 가지 않는다. */
    private var entered = false

    /** 이 화면이 대화를 열라고 넘겼고 아직 열리지 않았다. */
    private var opening = false

    /** 탭을 나가서 끝낸 대화의 id. 이 대화는 끝나도 정리 화면으로 끌고 가지 않는다. */
    private var finishing: String? = null

    /** 나간 뒤 [LEAVE_GRACE] 가 지나면 대화를 끝낸다. 화면 재생성(다크 모드, 회전)처럼 곧바로 다시 들어오면 취소된다. */
    private var leaveJob: Job? = null

    init {
        reload()
        viewModelScope.launch {
            observeTalkUseCase().collect { talk ->
                val wasRunning = _uiState.value.talk != null
                val running = talk?.takeIf { !it.finished }
                _uiState.update { it.copy(talk = running, starting = if (running != null) false else it.starting) }
                if (running != null && opening) {
                    opening = false
                    // 여는 사이에 탭을 나갔으면 열리자마자 끝낸다
                    if (!entered) finishOnLeave(running.id)
                }
                // 이 화면에서 지켜보던 대화가 끝날 때만 움직인다. 앞서 끝난 대화로 탭을 열면 시작 화면 그대로다.
                if (wasRunning && talk != null && talk.finished) ended(talk)
            }
        }
    }

    fun onIntent(intent: TalkIntent) {
        when (intent) {
            TalkIntent.Enter, TalkIntent.Start -> {
                entered = true
                leaveJob?.cancel()
                pendingStart = true
                _uiState.update { it.copy(micDenied = false) }
                tryStart()
            }

            TalkIntent.Leave -> {
                entered = false
                pendingStart = false
                // 권한 창이 닫히며 결과가 오지 않을 수 있다. 여는 중이 아니면 시작 중 표시를 거둔다.
                _uiState.update { it.copy(askConsent = false, needsMic = false, starting = if (opening) it.starting else false) }
                leaveJob?.cancel()
                leaveJob = viewModelScope.launch {
                    delay(LEAVE_GRACE)
                    _uiState.value.talk?.let { finishOnLeave(it.id) }
                }
            }

            TalkIntent.ConsentAccepted -> viewModelScope.launch {
                giveTalkConsentUseCase()
                _uiState.update { it.copy(askConsent = false, start = it.start?.copy(consented = true), starting = true, needsMic = true, notice = null) }
            }

            TalkIntent.ConsentDeclined -> _uiState.update { it.copy(askConsent = false, notice = TalkNotice.ConsentNeeded) }

            TalkIntent.MicGranted -> {
                _uiState.update { it.copy(needsMic = false) }
                if (!entered) {
                    _uiState.update { it.copy(starting = false) }
                    return
                }
                opening = true
                viewModelScope.launch { startTalkUseCase() }
            }

            TalkIntent.MicDenied -> _uiState.update { it.copy(needsMic = false, micDenied = true, starting = false) }

            is TalkIntent.Send -> viewModelScope.launch { controlTalkUseCase(intent.command) }

            TalkIntent.ToggleChatOnly -> _uiState.update { it.copy(chatOnly = !it.chatOnly) }

            TalkIntent.NavigationHandled -> _uiState.update { it.copy(navigation = null) }
        }
    }

    /**
     * 말 한 줄 없이 끝난 대화는 정리할 것이 없어 정리 화면으로 가지 않는다. 연결을 못 해 끝났으면(한도, 끊김, 실패) 이유를 남긴다(F21.12).
     * 오늘의 패턴과 진행은 다시 읽는다(F26.2).
     */
    private fun ended(talk: TalkState) {
        if (talk.id == finishing) {
            finishing = null
            _uiState.update { it.copy(starting = false) }
            // 끝나는 사이에 다시 들어왔으면 끝난 뒤 새로 연다
            if (entered) pendingStart = true
            reload()
            return
        }
        val empty = talk.lines.isEmpty()
        val notice = when {
            talk.end == TalkEnd.Quota -> TalkNotice.Quota
            empty && talk.end != TalkEnd.Finished -> TalkNotice.Failed
            else -> null
        }
        val navigation = if (empty || notice != null) null else TalkDestination.Summary(talk.id)
        _uiState.update { it.copy(starting = false, notice = notice, navigation = navigation ?: it.navigation) }
        reload()
    }

    private fun reload() {
        viewModelScope.launch {
            val start = loadTalkStartUseCase()
            _uiState.update { it.copy(start = start) }
            tryStart()
        }
    }

    private fun finishOnLeave(id: String) {
        finishing = id
        viewModelScope.launch { controlTalkUseCase(TalkCommand.Finish) }
    }

    /** 키가 있고 대화가 없으면 동의(처음 한 번)나 마이크 권한부터 받는다(F21.10). */
    private fun tryStart() {
        val state = _uiState.value
        val start = state.start ?: return
        // 대화가 아직 돌거나 여는 중이면 요청을 남겨 두고, 끝난 뒤 다시 본다
        if (!pendingStart || state.talk != null || state.starting) return
        pendingStart = false
        if (!start.hasKey) return
        _uiState.update { if (start.consented) it.copy(starting = true, needsMic = true, notice = null) else it.copy(askConsent = true, notice = null) }
    }

    private companion object {
        val LEAVE_GRACE = 1.seconds
    }
}
