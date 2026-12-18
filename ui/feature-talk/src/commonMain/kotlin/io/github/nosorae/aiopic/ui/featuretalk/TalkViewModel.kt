package io.github.nosorae.aiopic.ui.featuretalk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import io.github.nosorae.aiopic.engine.talk.TalkEnd
import io.github.nosorae.aiopic.engine.talk.TalkState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 대화 탭(S23). [talk] 는 지금 도는 대화이고 없으면 빈 채팅이다. [start] 는 읽기 전에 null 이다.
 * 캐릭터를 누르면 대화를 열고 다시 누르면 끝낸다. [askConsent] 이면 화면이 Gemini 전송 동의 대화상자를 띄운다(처음 한 번). [needsMic] 이면 화면이 마이크 권한을 받아 결과를 넘긴다.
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
    /** 캐릭터를 눌렀다. 대화가 없으면 연다(동의는 처음 한 번, 마이크 권한을 먼저 받는다). 대화 중이면 끝낸다. */
    data object TapCharacter : TalkIntent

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

    init {
        reload()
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
                    state.talk != null -> viewModelScope.launch { controlTalkUseCase(TalkCommand.Finish) }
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

            TalkIntent.NavigationHandled -> _uiState.update { it.copy(navigation = null) }
        }
    }

    /**
     * 말 한 줄 없이 끝난 대화는 정리할 것이 없어 정리 화면으로 가지 않는다. 연결을 못 해 끝났으면(한도, 끊김, 실패) 이유를 남긴다(F21.12).
     * 오늘의 패턴과 진행은 다시 읽는다(F26.2).
     */
    private fun ended(talk: TalkState) {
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
        }
    }
}
