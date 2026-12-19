package io.github.nosorae.aiopic.ui.featuretalk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import io.github.nosorae.aiopic.engine.talk.Mistake
import io.github.nosorae.aiopic.engine.talk.MistakeStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 실수 탭(S25, F23.4). [all] 은 신고하지 않은 실수 전부이고 [filter] 로 걸러 보인다. 처음 필터는 NEW 다. */
data class MistakesUiState(val loaded: Boolean = false, val all: List<Mistake> = emptyList(), val filter: MistakeStatus = MistakeStatus.New) {
    val shown: List<Mistake> get() = all.filter { it.status == filter }

    fun count(status: MistakeStatus) = all.count { it.status == status }
}

/** 화면에 보이는 필터 셋(F23.2). 신고는 보이지 않는다. */
val MISTAKE_FILTERS = listOf(MistakeStatus.New, MistakeStatus.Practicing, MistakeStatus.Fixed)

sealed interface MistakesIntent {
    data class Filter(val status: MistakeStatus) : MistakesIntent

    /** 길게 눌러 "이 교정이 틀렸어요"(F23.5). */
    data class Report(val id: Long) : MistakesIntent
}

@Inject
class MistakesViewModel(
    observeMistakesUseCase: ObserveMistakesUseCase,
    private val reportMistakeUseCase: ReportMistakeUseCase,
    private val markMistakesSeenUseCase: MarkMistakesSeenUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(MistakesUiState())
    val uiState: StateFlow<MistakesUiState> = _uiState.asStateFlow()

    init {
        // 탭이 열려 있는 동안 들어온 실수도 바로 본 것이다. 하단 탭 점이 이 탭에 있을 때 켜지지 않는다(D11).
        viewModelScope.launch {
            observeMistakesUseCase().collect { all ->
                _uiState.update { it.copy(loaded = true, all = all) }
                markMistakesSeenUseCase(all)
            }
        }
    }

    fun onIntent(intent: MistakesIntent) {
        when (intent) {
            is MistakesIntent.Filter -> _uiState.update { it.copy(filter = intent.status) }
            is MistakesIntent.Report -> viewModelScope.launch { reportMistakeUseCase(intent.id) }
        }
    }
}
