package io.github.nosorae.aiopic.ui.featuretalk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import io.github.nosorae.aiopic.engine.talk.Fact
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 내 원어민 화면(S26, F22.1, F22.3). [wishes] 는 저장된 바라는 점, [wishesDraft] 는 입력칸 글이다.
 * [editing] 은 고치는 중인 사실 id 이고 [factDraft] 는 그 입력칸 글이다. [wishesSaved] 는 바라는 점 저장이 끝나 잠깐 보이는 완료 표시다(D10).
 */
data class PartnerUiState(
    val loaded: Boolean = false,
    val wishes: String = "",
    val wishesDraft: String = "",
    val facts: List<Fact> = emptyList(),
    val editing: Long? = null,
    val factDraft: String = "",
    val wishesSaved: Boolean = false,
) {
    val canSaveWishes: Boolean get() = wishesDraft.isNotBlank() && wishesDraft.trim() != wishes

    val canSaveFact: Boolean get() = factDraft.isNotBlank()
}

sealed interface PartnerIntent {
    data class TypeWishes(val text: String) : PartnerIntent

    data object SaveWishes : PartnerIntent

    data class StartEdit(val id: Long) : PartnerIntent

    data class TypeFact(val text: String) : PartnerIntent

    data object SaveFact : PartnerIntent

    data object CancelEdit : PartnerIntent

    data class Delete(val id: Long) : PartnerIntent
}

@Inject
class PartnerViewModel(
    loadWishesUseCase: LoadWishesUseCase,
    observeFactsUseCase: ObserveFactsUseCase,
    private val saveWishesUseCase: SaveWishesUseCase,
    private val editFactUseCase: EditFactUseCase,
    private val deleteFactUseCase: DeleteFactUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(PartnerUiState())
    val uiState: StateFlow<PartnerUiState> = _uiState.asStateFlow()

    /** 저장하고 완료 표시를 보였다 끄는 일. 다시 저장하거나 고치기 시작하면 앞의 것을 멈춰 표시가 늦게 켜지거나 일찍 꺼지지 않게 한다. */
    private var savedShown: Job? = null

    init {
        viewModelScope.launch {
            val wishes = loadWishesUseCase()
            _uiState.update { it.copy(wishes = wishes, wishesDraft = wishes) }
            observeFactsUseCase().collect { facts -> _uiState.update { it.copy(loaded = true, facts = facts) } }
        }
    }

    fun onIntent(intent: PartnerIntent) {
        when (intent) {
            is PartnerIntent.TypeWishes -> {
                savedShown?.cancel()
                _uiState.update { it.copy(wishesDraft = intent.text, wishesSaved = false) }
            }

            PartnerIntent.SaveWishes -> {
                val state = _uiState.value
                if (!state.canSaveWishes) return
                val text = state.wishesDraft.trim()
                _uiState.update { it.copy(wishes = text, wishesDraft = text) }
                savedShown?.cancel()
                savedShown = viewModelScope.launch {
                    saveWishesUseCase(text)
                    _uiState.update { it.copy(wishesSaved = true) }
                    delay(SAVED_SHOWN_MILLIS)
                    _uiState.update { it.copy(wishesSaved = false) }
                }
            }

            is PartnerIntent.StartEdit -> _uiState.update { state -> state.copy(editing = intent.id, factDraft = state.facts.firstOrNull { it.id == intent.id }?.text.orEmpty()) }

            is PartnerIntent.TypeFact -> _uiState.update { it.copy(factDraft = intent.text) }

            PartnerIntent.SaveFact -> {
                val state = _uiState.value
                val id = state.editing ?: return
                if (!state.canSaveFact) return
                _uiState.update { it.copy(editing = null, factDraft = "") }
                viewModelScope.launch { editFactUseCase(id, state.factDraft) }
            }

            PartnerIntent.CancelEdit -> _uiState.update { it.copy(editing = null, factDraft = "") }

            is PartnerIntent.Delete -> {
                _uiState.update { if (it.editing == intent.id) it.copy(editing = null, factDraft = "") else it }
                viewModelScope.launch { deleteFactUseCase(intent.id) }
            }
        }
    }
}

/** 저장 완료 표시를 보이는 시간. 체크가 다 그려지고 문구를 읽을 만큼이다. */
internal const val SAVED_SHOWN_MILLIS = 2_000L
