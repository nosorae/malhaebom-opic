package io.github.nosorae.aiopic.ui.featuretalk

import io.github.nosorae.aiopic.engine.talk.Mistake
import io.github.nosorae.aiopic.engine.talk.MistakeStatus
import io.github.nosorae.aiopic.engine.talk.TalkStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/** 실수 탭(S25, F23.4, F23.5). 실제 실수 저장소(메모리 Room)를 지켜본다. */
class MistakesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val at = Instant.parse("2026-12-17T09:00:00Z")

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private val seen = FakeSeenStore()

    private fun test(block: suspend kotlinx.coroutines.test.TestScope.(TalkStore, MistakesViewModel) -> Unit) = runTest(dispatcher) {
        val db = inMemoryDatabase(dispatcher)
        val store = TalkStore(db)
        store.save(Mistake("I go home.", "I went home.", "", at, "t1"))
        store.save(Mistake("He go.", "He goes.", "", at, "t1", MistakeStatus.Practicing))
        store.save(Mistake("She don't.", "She doesn't.", "", at, "t1", MistakeStatus.Fixed))
        val viewModel = MistakesViewModel(ObserveMistakesUseCase(store), ReportMistakeUseCase(store), MarkMistakesSeenUseCase(seen))
        advanceUntilIdle()
        try {
            block(store, viewModel)
        } finally {
            db.close()
        }
    }

    @Test
    fun `F23_4 처음 필터는 NEW 이고 필터마다 그 상태만 보인다`() = test { _, viewModel ->
        val first = viewModel.uiState.value.shown.map { it.better }

        viewModel.onIntent(MistakesIntent.Filter(MistakeStatus.Fixed))

        assertEquals(listOf("I went home.") to listOf("She doesn't."), first to viewModel.uiState.value.shown.map { it.better })
    }

    @Test
    fun `F23_4 필터마다 개수를 센다`() = test { _, viewModel ->
        assertEquals(listOf(1, 1, 1), MISTAKE_FILTERS.map(viewModel.uiState.value::count))
    }

    @Test
    fun `F23_5 신고한 실수는 목록에서 빠진다`() = test { _, viewModel ->
        val id = viewModel.uiState.value.shown.single().id

        viewModel.onIntent(MistakesIntent.Report(id))
        advanceUntilIdle()

        assertEquals(emptyList(), viewModel.uiState.value.shown)
    }

    @Test
    fun `D11 실수 탭을 열면 보지 않은 실수가 없다`() = test { store, _ ->
        assertEquals(0, ObserveUnseenMistakesUseCase(store, seen)().first())
    }

    @Test
    fun `D11 본 뒤에 들어온 NEW 실수만 센다`() = runTest(dispatcher) {
        val db = inMemoryDatabase(dispatcher)
        val store = TalkStore(db)
        store.save(Mistake("I go home.", "I went home.", "", at, "t1"))
        store.save(Mistake("He go.", "He goes.", "", at, "t1", MistakeStatus.Practicing))
        MarkMistakesSeenUseCase(seen)(store.mistakes().first())
        store.save(Mistake("She don't.", "She doesn't.", "", at, "t2"))
        store.save(Mistake("They was.", "They were.", "", at, "t2", MistakeStatus.Practicing))

        val unseen = ObserveUnseenMistakesUseCase(store, seen)().first()

        db.close()
        assertEquals(1, unseen)
    }
}
