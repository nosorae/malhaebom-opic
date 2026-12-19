package io.github.nosorae.aiopic.ui.featuretalk

import io.github.nosorae.aiopic.engine.talk.DEFAULT_WISHES
import io.github.nosorae.aiopic.engine.talk.Fact
import io.github.nosorae.aiopic.engine.talk.TalkStore
import io.github.nosorae.aiopic.engine.talk.WishesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

private class FakeWishes(var text: String = DEFAULT_WISHES) : WishesStore {
    override suspend fun wishes() = text

    override suspend fun saveWishes(text: String) {
        this.text = text
    }
}

/** 내 원어민 화면(S26, F22.1, F22.3). 실제 사실 저장소(메모리 Room)를 쓴다. */
class PartnerViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val at = Instant.parse("2026-12-17T09:00:00Z")
    private val wishes = FakeWishes()

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun test(block: suspend TestScope.(TalkStore, PartnerViewModel) -> Unit) = runTest(dispatcher) {
        val db = inMemoryDatabase(dispatcher)
        val store = TalkStore(db)
        store.addFact(Fact("Lives in Seoul.", at, "t1"))
        store.addFact(Fact("Has a sister.", at, "t1"))
        val viewModel = PartnerViewModel(
            LoadWishesUseCase(wishes),
            ObserveFactsUseCase(store),
            SaveWishesUseCase(wishes),
            EditFactUseCase(store),
            DeleteFactUseCase(store),
        )
        advanceUntilIdle()
        try {
            block(store, viewModel)
        } finally {
            db.close()
        }
    }

    @Test
    fun `F22_1 바라는 점을 고쳐 저장하면 다음 대화에 쓸 글이 바뀐다`() = test { _, viewModel ->
        viewModel.onIntent(PartnerIntent.TypeWishes("  천천히 말해 줘.  "))
        viewModel.onIntent(PartnerIntent.SaveWishes)
        advanceUntilIdle()

        assertEquals("천천히 말해 줘." to false, wishes.text to viewModel.uiState.value.canSaveWishes)
    }

    @Test
    fun `F22_1 바라는 점이 비었거나 그대로면 저장할 수 없다`() = test { _, viewModel ->
        val same = viewModel.uiState.value.canSaveWishes
        viewModel.onIntent(PartnerIntent.TypeWishes("   "))

        assertEquals(false to false, same to viewModel.uiState.value.canSaveWishes)
    }

    @Test
    fun `F22_3 기억하는 정보를 고치면 저장소의 글이 바뀐다`() = test { store, viewModel ->
        val id = viewModel.uiState.value.facts.last().id
        viewModel.onIntent(PartnerIntent.StartEdit(id))
        val draft = viewModel.uiState.value.factDraft
        viewModel.onIntent(PartnerIntent.TypeFact("Has a younger sister."))
        viewModel.onIntent(PartnerIntent.SaveFact)
        advanceUntilIdle()

        assertEquals(
            Triple("Has a sister.", listOf("Lives in Seoul.", "Has a younger sister."), null),
            Triple(draft, store.facts().first().map { it.text }, viewModel.uiState.value.editing),
        )
    }

    @Test
    fun `F22_3 지운 정보는 목록에서 빠진다`() = test { _, viewModel ->
        viewModel.onIntent(PartnerIntent.Delete(viewModel.uiState.value.facts.first().id))
        advanceUntilIdle()

        assertEquals(listOf("Has a sister."), viewModel.uiState.value.facts.map { it.text })
    }

    @Test
    fun `고치기를 취소하면 저장소는 그대로다`() = test { store, viewModel ->
        viewModel.onIntent(PartnerIntent.StartEdit(viewModel.uiState.value.facts.first().id))
        viewModel.onIntent(PartnerIntent.TypeFact("Lives in Busan."))
        viewModel.onIntent(PartnerIntent.CancelEdit)
        advanceUntilIdle()

        assertEquals(listOf("Lives in Seoul.", "Has a sister.") to null, store.facts().first().map { it.text } to viewModel.uiState.value.editing)
    }

    @Test
    fun `D10 바라는 점을 저장하면 완료 표시가 보인다`() = test { _, viewModel ->
        viewModel.onIntent(PartnerIntent.TypeWishes("Speak slowly."))

        viewModel.onIntent(PartnerIntent.SaveWishes)
        runCurrent()

        assertTrue(viewModel.uiState.value.wishesSaved)
    }

    @Test
    fun `D10 완료 표시는 잠깐 뒤 사라진다`() = test { _, viewModel ->
        viewModel.onIntent(PartnerIntent.TypeWishes("Speak slowly."))
        viewModel.onIntent(PartnerIntent.SaveWishes)

        advanceTimeBy(SAVED_SHOWN_MILLIS + 1)

        assertFalse(viewModel.uiState.value.wishesSaved)
    }

    @Test
    fun `D10 다시 고치기 시작하면 완료 표시가 사라진다`() = test { _, viewModel ->
        viewModel.onIntent(PartnerIntent.TypeWishes("Speak slowly."))
        viewModel.onIntent(PartnerIntent.SaveWishes)
        runCurrent()

        viewModel.onIntent(PartnerIntent.TypeWishes("Speak slowly, please."))

        assertFalse(viewModel.uiState.value.wishesSaved)
    }

    @Test
    fun `D10 이어서 다시 저장하면 앞 저장의 시간으로 표시가 꺼지지 않는다`() = test { _, viewModel ->
        viewModel.onIntent(PartnerIntent.TypeWishes("Speak slowly."))
        viewModel.onIntent(PartnerIntent.SaveWishes)
        advanceTimeBy(SAVED_SHOWN_MILLIS - 500)
        viewModel.onIntent(PartnerIntent.TypeWishes("Speak slowly, please."))
        viewModel.onIntent(PartnerIntent.SaveWishes)

        advanceTimeBy(1_000)

        assertTrue(viewModel.uiState.value.wishesSaved)
    }
}
