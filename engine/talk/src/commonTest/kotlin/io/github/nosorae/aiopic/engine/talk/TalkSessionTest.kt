package io.github.nosorae.aiopic.engine.talk

import io.github.nosorae.aiopic.engine.answer.store.OpicDatabase
import io.github.nosorae.aiopic.libs.livegemini.LiveEvent
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class TalkSessionTest {
    private val link = FakeTalkLink()
    private val audio = FakeAudio()
    private val base = Instant.parse("2026-12-17T09:00:00Z")
    private val finished = mutableListOf<String>()
    private val turns = mutableListOf<String>()
    private val profile = TalkProfile(base = "You are a friend.", keepTalking = "Never stop the user.", patterns = (1..30).map { "pattern $it" })

    private fun test(block: suspend TestScope.(OpicDatabase) -> Unit) = runTest {
        val db = inMemoryDatabase(StandardTestDispatcher(testScheduler))
        try {
            block(db)
        } finally {
            db.close()
        }
    }

    private suspend fun TestScope.started(db: OpicDatabase, wishes: String = "Be kind.") = TalkSession(
        profile = profile,
        link = link,
        audio = audio,
        store = TalkStore(db),
        wishes = FakeWishes(wishes),
        clock = TestClock(base) { testScheduler.currentTime.milliseconds },
        scope = backgroundScope,
        onFinished = { finished += it },
        onTurn = { turns += it },
    ).also {
        it.start("t1")
        runCurrent()
        link.server(LiveEvent.Connected)
        runCurrent()
    }

    @Test
    fun `F21_3 지시는 기본 지시 멈추지 않기 바라는 점 내 정보 못 고친 실수 순이다`() {
        val mistake = Mistake("I go yesterday.", "I went yesterday.", "", base, "t0")

        val text = talkInstruction(profile, "Be kind.", listOf("I live in Seoul."), listOf(mistake))

        val order = listOf("You are a friend.", "Never stop the user.", "Be kind.", "- I live in Seoul.", "said \"I go yesterday.\"").map(text::indexOf)
        assertTrue(order.all { it >= 0 } && order == order.sorted(), text)
    }

    @Test
    fun `F21_3 시작하면 지시에 넣은 실수를 대화에 남기고 그 지시로 연결한다`() = test { db ->
        val store = TalkStore(db)
        val id = store.save(Mistake("I go yesterday.", "I went yesterday.", "", base, "t0"))
        store.addFact(Fact("I live in Seoul.", base, "t0"))

        started(db)

        assertEquals(listOf(id), store.talk("t1")?.targetMistakeIds)
        assertTrue("I live in Seoul." in link.instructions.single() && "I go yesterday." in link.instructions.single())
    }

    @Test
    fun `F26_2 시작하면 끝낸 대화 수로 고른 오늘의 패턴을 지시에 넣는다`() = test { db ->
        TalkStore(db).saveTalk(TalkState("t0", base, endedAt = base))

        started(db)

        val instruction = link.instructions.single()
        assertTrue("- pattern 6\n" in instruction && instruction.endsWith("- pattern 10") && "- pattern 1\n" !in instruction, instruction)
    }

    @Test
    fun `F21_7 연결되면 듣는 중이고 소리가 오면 말하는 중이다가 재생 길이가 지나면 듣는 중이다`() = test { db ->
        val session = started(db)
        assertEquals(TalkPhase.Listening, session.state.value?.phase)

        link.server(LiveEvent.AudioChunk(MODEL_SECOND))
        runCurrent()
        assertEquals(TalkPhase.Speaking, session.state.value?.phase)
        assertContentEquals(MODEL_SECOND, audio.queued.single())

        advanceTimeBy(1.seconds + 1.milliseconds)
        assertEquals(TalkPhase.Listening, session.state.value?.phase)
    }

    @Test
    fun `F21_7 무음 조각은 재생만 하고 듣는 중을 바꾸지 않는다`() = test { db ->
        val session = started(db)

        link.server(LiveEvent.AudioChunk(MODEL_SILENT_SECOND))
        runCurrent()

        assertEquals(TalkPhase.Listening, session.state.value?.phase)
        assertContentEquals(MODEL_SILENT_SECOND, audio.queued.single())
    }

    @Test
    fun `F21_9 말하는 동안 확정 조각과 지금 들리는 글을 진행 중 글로 보이고 줄이 끝나면 비운다`() = test { db ->
        val session = started(db)

        link.server(LiveEvent.InterimTranscript(fromUser = true, text = "I go"))
        runCurrent()
        assertEquals("I go", session.state.value?.userDraft)

        link.server(LiveEvent.InputTranscript("I went home"), LiveEvent.InterimTranscript(fromUser = true, text = " and sle"))
        runCurrent()
        assertEquals("I went home and sle", session.state.value?.userDraft)

        link.server(LiveEvent.OutputTranscript("Nice"), LiveEvent.InterimTranscript(fromUser = false, text = "!"))
        runCurrent()
        assertEquals("Nice!", session.state.value?.partnerDraft)

        link.server(LiveEvent.InputTranscript(" and slept."), LiveEvent.TranscriptDone(fromUser = true))
        runCurrent()
        val state = session.state.value!!
        assertEquals("", state.userDraft)
        assertEquals("Nice!", state.partnerDraft)
        assertEquals(listOf("I went home and slept."), state.lines.map { it.text })
    }

    @Test
    fun `F21_9 진행 중 글은 저장하지 않고 확정 자막만 줄로 남긴다`() = test { db ->
        val session = started(db)

        link.server(LiveEvent.InterimTranscript(fromUser = true, text = "I goed"), LiveEvent.TranscriptDone(fromUser = true))
        runCurrent()

        assertEquals(emptyList(), session.state.value?.lines)
        assertEquals(emptyList(), TalkStore(db).talk("t1")?.lines)
        assertEquals("", session.state.value?.userDraft)
    }

    @Test
    fun `F21_11 멈추면 진행 중 글을 비운다`() = test { db ->
        val session = started(db)
        link.server(LiveEvent.InterimTranscript(fromUser = true, text = "I go"), LiveEvent.OutputTranscript("Hi"))
        runCurrent()

        session.pause()

        assertEquals("", session.state.value?.userDraft)
        assertEquals("", session.state.value?.partnerDraft)
    }

    @Test
    fun `F21_7 내 말이 끝난 뒤 무음 조각이 와도 생각 중이 이어진다`() = test { db ->
        val session = started(db)
        link.server(LiveEvent.InputTranscript("I went to Busan"), LiveEvent.TranscriptDone(fromUser = true))
        runCurrent()
        assertEquals(TalkPhase.Thinking, session.state.value?.phase)

        link.server(LiveEvent.AudioChunk(MODEL_SILENT_SECOND))
        runCurrent()

        assertEquals(TalkPhase.Thinking, session.state.value?.phase)
    }

    @Test
    fun `F21_9 말 한 줄이 끝날 때마다 저장하고 내 말이 끝나면 생각 중이다`() = test { db ->
        val session = started(db)

        link.server(LiveEvent.InputTranscript("I went "), LiveEvent.InputTranscript("home."), LiveEvent.TranscriptDone(fromUser = true))
        runCurrent()

        assertEquals(TalkPhase.Thinking, session.state.value?.phase)
        assertEquals(listOf(TalkLine(true, "I went home.", base.toEpochMilliseconds())), TalkStore(db).talk("t1")?.lines)
    }

    @Test
    fun `F25_1 내 말에 원어민이 답하면 그때마다 정리를 부른다`() = test { db ->
        started(db)

        link.server(LiveEvent.OutputTranscript("Hi!"), LiveEvent.TranscriptDone(fromUser = false))
        runCurrent()
        val beforeMe = turns.toList()
        link.server(LiveEvent.InputTranscript("I go home."), LiveEvent.TranscriptDone(fromUser = true))
        link.server(LiveEvent.OutputTranscript("Oh, you went home?"), LiveEvent.TranscriptDone(fromUser = false))
        runCurrent()

        assertEquals(emptyList(), beforeMe)
        assertEquals(listOf("t1"), turns)
    }

    @Test
    fun `F25_4 마이크 조각은 모두 보내고 말소리 조각만 내가 말한 시간으로 센다`() = test { db ->
        val session = started(db)

        audio.say(LOUD, SILENT, LOUD)
        runCurrent()
        session.finish()

        assertEquals(3, link.sent.size)
        assertEquals(80.milliseconds, TalkStore(db).talk("t1")?.userTalk)
    }

    @Test
    fun `F21_11 일시정지 중에는 0 PCM 을 보내고 받은 소리와 자막은 버리며 말한 시간을 세지 않는다`() = test { db ->
        val session = started(db)

        session.pause()
        audio.say(LOUD)
        link.server(LiveEvent.AudioChunk(MODEL_SECOND), LiveEvent.OutputTranscript("Hey"), LiveEvent.TranscriptDone(fromUser = false))
        runCurrent()

        assertContentEquals(ByteArray(LOUD.size), link.sent.single())
        assertTrue(audio.queued.isEmpty())
        assertEquals(TalkPhase.Idle, session.state.value?.phase)
        assertEquals(emptyList(), session.state.value?.lines)
        session.finish()
        assertEquals(0.milliseconds, TalkStore(db).talk("t1")?.userTalk)
    }

    @Test
    fun `F21_11 다시 시작하면 듣는 중이다`() = test { db ->
        val session = started(db)

        session.pause()
        session.resume()

        assertEquals(TalkPhase.Listening, session.state.value?.phase)
        assertEquals(false, session.state.value?.paused)
    }

    @Test
    fun `F21_11 일시정지가 10분 넘게 이어지면 끝낸다`() = test { db ->
        val session = started(db)

        session.pause()
        advanceTimeBy(PAUSE_LIMIT + 1.milliseconds)
        runCurrent()

        assertEquals(base + PAUSE_LIMIT, session.state.value?.endedAt)
        assertTrue(link.completed)
        assertEquals(listOf("t1"), finished)
    }

    @Test
    fun `끝내면 서버에 알리고 끝난 시각을 저장하고 정리를 부른다`() = test { db ->
        val session = started(db)
        advanceTimeBy(2.minutes)

        session.finish()

        assertTrue(link.completed)
        assertEquals(base + 2.minutes, TalkStore(db).talk("t1")?.endedAt)
        assertEquals(TalkEnd.Finished, session.state.value?.end)
        assertEquals(listOf("t1"), finished)
    }

    @Test
    fun `F21_12 무료 한도로 실패하면 한도 끝으로 끝낸다`() = test { db ->
        val session = started(db)

        link.server(LiveEvent.Failed(429, "quota"))
        link.close()
        runCurrent()

        assertEquals(TalkEnd.Quota, session.state.value?.end)
        assertEquals(listOf("t1"), finished)
    }

    @Test
    fun `F21_12 키가 거부되면 키 거부로 끝내고 상태 코드를 남긴다`() = test { db ->
        val session = started(db)

        link.server(LiveEvent.Failed(403, "permission denied"))
        link.close()
        runCurrent()

        assertEquals(TalkEnd.KeyRejected, session.state.value?.end)
        assertEquals(403, session.state.value?.failStatus)
    }

    @Test
    fun `F21_12 그 밖의 오류로 실패하면 실패로 끝내고 상태 코드를 남긴다`() = test { db ->
        val session = started(db)

        link.server(LiveEvent.Failed(500, "internal"))
        link.close()
        runCurrent()

        assertEquals(TalkEnd.Failed, session.state.value?.end)
        assertEquals(500, session.state.value?.failStatus)
    }

    @Test
    fun `F21_6 다시 붙어도 안 돼 연결이 끊기면 그때까지의 전문을 저장하고 끝낸다`() = test { db ->
        val session = started(db)
        link.server(LiveEvent.OutputTranscript("Hi there"), LiveEvent.TranscriptDone(fromUser = false))
        runCurrent()

        link.server(LiveEvent.Disconnected(1006, "network"))
        link.close()
        runCurrent()

        assertEquals(TalkEnd.Dropped, session.state.value?.end)
        assertEquals(listOf("Hi there"), TalkStore(db).talk("t1")?.lines?.map { it.text })
    }
}
