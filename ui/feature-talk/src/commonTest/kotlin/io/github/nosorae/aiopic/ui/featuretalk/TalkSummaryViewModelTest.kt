package io.github.nosorae.aiopic.ui.featuretalk

import io.github.nosorae.aiopic.engine.talk.TalkState
import io.github.nosorae.aiopic.engine.talk.TalkStore
import io.github.nosorae.aiopic.engine.talk.WrapStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** 대화 정리 화면(S24, F25.3). 실제 대화 기록(메모리 Room)을 지켜본다. */
class TalkSummaryViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val retried = mutableListOf<String>()
    private val talk = TalkState("t1", Instant.parse("2026-12-17T09:00:00Z"), userTalk = 5.minutes, endedAt = Instant.parse("2026-12-17T09:10:00Z"))

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `F25_3 정리가 끝나면 말한 시간과 새 실수 수와 새 정보 수를 보인다`() = runTest(dispatcher) {
        val db = inMemoryDatabase(dispatcher)
        val store = TalkStore(db)
        store.saveTalk(talk)
        val viewModel = TalkSummaryViewModel("t1", ObserveTalkSummaryUseCase(store), RetryTalkWrapUseCase { retried += it })
        advanceUntilIdle()

        store.saveTalk(talk.copy(wrapStatus = WrapStatus.Done, newMistakes = 2, newFacts = 1))
        advanceUntilIdle()

        val shown = viewModel.uiState.value.talk
        assertEquals(Triple(5.minutes, 2, 1), Triple(shown?.userTalk, shown?.newMistakes, shown?.newFacts))
        db.close()
    }

    @Test
    fun `F25_3 실패한 정리는 다시 시도를 넘긴다`() = runTest(dispatcher) {
        val db = inMemoryDatabase(dispatcher)
        val viewModel = TalkSummaryViewModel("t1", ObserveTalkSummaryUseCase(TalkStore(db)), RetryTalkWrapUseCase { retried += it })

        viewModel.onIntent(TalkSummaryIntent.Retry)
        advanceUntilIdle()

        assertEquals(listOf("t1"), retried)
        db.close()
    }
}
