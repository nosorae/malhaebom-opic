package io.github.nosorae.aiopic.engine.talk

import io.github.nosorae.aiopic.engine.answer.store.OpicDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.CoroutineContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** 플랫폼마다 메모리 DB 를 만든다. Android 는 호스트 JVM, iOS 는 시뮬레이터에서 같은 테스트를 돈다. */
expect fun inMemoryDatabase(context: CoroutineContext? = null): OpicDatabase

class TalkStoreTest {
    private val db = inMemoryDatabase()
    private val store = TalkStore(db)
    private val now = Instant.parse("2026-12-17T09:00:00Z")

    @AfterTest
    fun close() = db.close()

    private fun mistake(n: Int, status: MistakeStatus = MistakeStatus.New) = Mistake("said $n", "better $n", "note $n", now + n.minutes, "t$n", status, if (status == MistakeStatus.Fixed) setOf("t1", "t2") else emptySet())

    @Test
    fun `F22_2 사실은 오래된 것부터 내고 이미 있는 사실과 같으면 더하지 않는다`() = runTest {
        assertTrue(store.addFact(Fact("I work in Pangyo.", now, "t1")))
        assertTrue(store.addFact(Fact("I have a cat", now + 1.minutes, "t2")))
        assertFalse(store.addFact(Fact("  i work in pangyo ", now + 2.minutes, "t3")))

        assertEquals(listOf("I work in Pangyo.", "I have a cat"), store.facts().first().map { it.text })
    }

    @Test
    fun `F22_3 사실을 고치고 지운다`() = runTest {
        store.addFact(Fact("I work in Pangyo.", now, "t1"))
        store.addFact(Fact("I have a cat", now, "t1"))
        val (work, cat) = store.facts().first()

        store.editFact(work.id, " I work in Seoul. ")
        store.deleteFact(cat.id)

        assertEquals(listOf(Fact("I work in Seoul.", now, "t1", work.id)), store.facts().first())
    }

    @Test
    fun `F23_1 저장한 실수를 상태와 맞게 쓴 대화까지 그대로 읽는다`() = runTest {
        val id = store.save(mistake(1, MistakeStatus.Fixed))

        assertEquals(listOf(mistake(1, MistakeStatus.Fixed).copy(id = id)), store.mistakes().first())
    }

    @Test
    fun `F23_5 신고한 실수는 목록과 지시에서 빠진다`() = runTest {
        val id = store.save(mistake(1))
        store.save(mistake(2))

        store.report(id)

        assertEquals(listOf("said 2"), store.mistakes().first().map { it.said })
        assertEquals(listOf("said 2"), store.targets().map { it.said })
    }

    @Test
    fun `F21_9 끝나지 않은 대화는 마지막으로 저장한 줄의 시각에 끝낸다`() = runTest {
        val line = TalkLine(fromUser = true, text = "Hi", atMs = (now + 3.minutes).toEpochMilliseconds())
        store.saveTalk(TalkState("t1", now, lines = listOf(line)))
        store.saveTalk(TalkState("t2", now))
        store.saveTalk(TalkState("t0", now, endedAt = now + 1.minutes))

        val closed = store.closeOpenTalks()

        assertEquals(setOf("t1", "t2"), closed.toSet())
        assertEquals(now + 3.minutes, store.talk("t1")?.endedAt)
        assertEquals(now, store.talk("t2")?.endedAt)
        assertEquals(now + 1.minutes, store.talk("t0")?.endedAt)
    }

    @Test
    fun `F23_3 지시에는 NEW 와 연습 중 가운데 최근 것 5개만 넣는다`() = runTest {
        (1..6).forEach { store.save(mistake(it, if (it % 2 == 0) MistakeStatus.Practicing else MistakeStatus.New)) }
        store.save(mistake(7, MistakeStatus.Fixed))

        assertEquals(listOf("said 6", "said 5", "said 4", "said 3", "said 2"), store.targets().map { it.said })
    }
}
