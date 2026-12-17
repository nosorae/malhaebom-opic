package io.github.nosorae.aiopic.ui.featuretalk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import io.github.nosorae.aiopic.engine.talk.TalkState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 대화 정리 화면(S24, F25.3). [talk] 가 null 이고 [loaded] 면 지운 대화다. */
data class TalkSummaryUiState(val loaded: Boolean = false, val talk: TalkState? = null)

sealed interface TalkSummaryIntent {
    data object Retry : TalkSummaryIntent
}

/** "다 봤어요" 는 단순 이동이라 화면이 람다로 처리한다. */
@AssistedInject
class TalkSummaryViewModel(
    @Assisted private val talkId: String,
    observeTalkSummaryUseCase: ObserveTalkSummaryUseCase,
    private val retryTalkWrapUseCase: RetryTalkWrapUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(TalkSummaryUiState())
    val uiState: StateFlow<TalkSummaryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch { observeTalkSummaryUseCase(talkId).collect { talk -> _uiState.update { it.copy(loaded = true, talk = talk) } } }
    }

    fun onIntent(intent: TalkSummaryIntent) {
        when (intent) {
            TalkSummaryIntent.Retry -> viewModelScope.launch { retryTalkWrapUseCase(talkId) }
        }
    }

    @AssistedFactory
    fun interface Factory {
        fun create(talkId: String): TalkSummaryViewModel
    }
}
