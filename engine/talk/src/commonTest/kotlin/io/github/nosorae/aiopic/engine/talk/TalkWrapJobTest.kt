package io.github.nosorae.aiopic.engine.talk

import io.github.nosorae.aiopic.engine.answer.analysis.AnalysisJobs
import io.github.nosorae.aiopic.engine.answer.model.Feedback
import io.github.nosorae.aiopic.engine.answer.model.JobKind
import io.github.nosorae.aiopic.engine.answer.model.JobState
import io.github.nosorae.aiopic.engine.answer.model.ModelInfo
import io.github.nosorae.aiopic.engine.answer.port.AnalysisResult
import io.github.nosorae.aiopic.engine.answer.port.AudioAnswerAnalyzer
import io.github.nosorae.aiopic.engine.answer.port.Prompt
import io.github.nosorae.aiopic.engine.answer.port.Recording
import io.github.nosorae.aiopic.engine.answer.port.SessionGrader
import io.github.nosorae.aiopic.engine.answer.port.TextAnalysis
import io.github.nosorae.aiopic.engine.answer.port.Transcriber
import io.github.nosorae.aiopic.engine.answer.port.Transcript
import io.github.nosorae.aiopic.engine.answer.port.TranscriptAnalyzer
import io.github.nosorae.aiopic.engine.answer.route.AnswerRouter
import io.github.nosorae.aiopic.engine.answer.store.OpicDatabase
import io.github.nosorae.aiopic.engine.answer.store.OpicStore
import io.github.nosorae.aiopic.engine.question.model.Question
import io.github.nosorae.aiopic.engine.session.model.AnalysisError
import io.github.nosorae.aiopic.engine.session.model.GradeScale
import io.github.nosorae.aiopic.engine.session.model.SessionGrade
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** 대화 정리 작업(F25.1, F25.2). 가짜 작성기를 진짜 분석 작업 표와 메모리 DB 에 넣어 돌린다. */
class TalkWrapJobTest {
    private val start = Instant.parse("2026-12-17T10:00:00Z")
    private var now = start + 10.minutes
    private val clock = object : Clock {
        override fun now() = this@TalkWrapJobTest.now
    }

    private val writer = FakeTalkWriter()
    private lateinit var db: OpicDatabase
    private lateinit var store: TalkStore
    private lateinit var jobs: AnalysisJobs

    private fun test(block: suspend TestScope.() -> Unit) = runTest {
        db = inMemoryDatabase(StandardTestDispatcher(testScheduler))
        store = TalkStore(db)
        jobs = AnalysisJobs(
            store = OpicStore(db),
            router = AnswerRouter(NoAnswers, NoAnswers, NoAnswers),
            grader = NoAnswers,
            consented = { false },
            online = { true },
            answerRequest = { error("답변 분석은 넣지 않는다") },
            gradeRequest = { error("회차 등급은 넣지 않는다") },
            wake = {},
            clock = clock,
            works = mapOf(JobKind.Talk to TalkWrapJob(store, writer, clock)),
        )
        try {
            block()
        } finally {
            db.close()
        }
    }

    private val lines = listOf(
        TalkLine(false, "How was your weekend?", 1),
        TalkLine(true, "I go to the beach with my sister.", 2),
        TalkLine(true, "I went yesterday too.", 3),
    )

    private suspend fun finished(targets: List<Long> = emptyList(), lines: List<TalkLine> = this.lines) = store.saveTalk(TalkState("t1", start, targetMistakeIds = targets, lines = lines, endedAt = start + 5.minutes))

    private suspend fun job() = OpicStore(db).jobs().first().single { it.kind == JobKind.Talk }

    @Test
    fun `F25_1 대화를 정리하면 새 사실과 새 실수를 저장하고 정리 끝으로 둔다`() = test {
        finished()
        writer.results += AnalysisResult.Success(TalkWrap(listOf("Has a sister."), listOf(MistakeDraft("I go to the beach", "I went to the beach", "과거형"))))

        jobs.enqueueTalk("t1")
        jobs.drain()

        val talk = store.talk("t1")!!
        assertEquals(WrapStatus.Done to (1 to 1), talk.wrapStatus to (talk.newMistakes to talk.newFacts))
        assertEquals(listOf("Has a sister."), store.facts().first().map { it.text })
        assertEquals(listOf("I went to the beach"), store.mistakes().first().map { it.better })
        assertEquals(JobState.Succeeded, job().state)
    }

    @Test
    fun `F25_1 진행 중인 대화도 주고받을 때마다 정리해 교정을 바로 실수 목록에 넣고 정리 끝으로 두지 않는다`() = test {
        store.saveTalk(TalkState("t1", start, lines = lines))
        writer.results += AnalysisResult.Success(TalkWrap(emptyList(), listOf(MistakeDraft("I go to the beach", "I went to the beach", "과거형"))))

        jobs.enqueueTalk("t1")
        jobs.drain()

        val talk = store.talk("t1")!!
        assertEquals(listOf("I went to the beach"), store.mistakes().first().map { it.better })
        assertEquals(WrapStatus.Pending to 1, talk.wrapStatus to talk.newMistakes)
    }

    @Test
    fun `F25_1 같은 대화를 다시 정리해도 이미 넣은 교정은 다시 쌓지 않고 끝나면 정리 끝으로 둔다`() = test {
        store.saveTalk(TalkState("t1", start, lines = lines))
        val draft = MistakeDraft("I go to the beach", "I went to the beach", "과거형")
        writer.results += AnalysisResult.Success(TalkWrap(emptyList(), listOf(draft)))
        writer.results += AnalysisResult.Success(TalkWrap(emptyList(), listOf(draft)))
        jobs.enqueueTalk("t1")
        jobs.drain()

        finished()
        jobs.enqueueTalk("t1")
        jobs.drain()

        assertEquals(2, writer.calls)
        assertEquals(1, store.mistakes().first().size)
        assertEquals(WrapStatus.Done, store.talk("t1")!!.wrapStatus)
    }

    @Test
    fun `F25_1 정리에는 최근 말만 보낸다`() = test {
        val long = (1..30).map { TalkLine(it % 2 == 0, "line $it", it.toLong()) }
        store.saveTalk(TalkState("t1", start, lines = long))

        jobs.enqueueTalk("t1")
        jobs.drain()

        assertEquals(long.takeLast(WRAP_WINDOW), writer.sent.single())
    }

    @Test
    fun `F25_2 대화 전문에 없는 틀린 문장과 이미 있는 사실은 저장하지 않는다`() = test {
        store.addFact(Fact("Has a sister", start, "t0"))
        finished()
        writer.results += AnalysisResult.Success(TalkWrap(listOf("has a sister.", "Likes the sea."), listOf(MistakeDraft("I goes home", "I go home", ""))))

        jobs.enqueueTalk("t1")
        jobs.drain()

        assertEquals(listOf("Has a sister", "Likes the sea."), store.facts().first().map { it.text }.sorted())
        assertEquals(emptyList(), store.mistakes().first())
    }

    @Test
    fun `F25_2 지시에 넣은 NEW 실수는 연습 중이 되고 맞게 쓴 실수는 그 대화를 기록한다`() = test {
        val targeted = store.save(Mistake("I go yesterday.", "I went yesterday.", "", start, "t0"))
        val fixedSoon = store.save(Mistake("He go.", "He goes.", "", start, "t0", MistakeStatus.Practicing, setOf("t0")))
        finished(targets = listOf(targeted))
        writer.results += AnalysisResult.Success(TalkWrap(emptyList(), emptyList(), correctIds = setOf(fixedSoon)))

        jobs.enqueueTalk("t1")
        jobs.drain()

        val byId = store.mistakes().first().associateBy { it.id }
        assertEquals(MistakeStatus.Practicing to MistakeStatus.Fixed, byId.getValue(targeted).status to byId.getValue(fixedSoon).status)
    }

    @Test
    fun `F23_5 신고한 교정은 다시 뽑혀도 새 실수로 저장하지 않는다`() = test {
        store.report(store.save(Mistake("I go to the beach", "I went to the beach", "", start, "t0")))
        finished()
        writer.results += AnalysisResult.Success(TalkWrap(emptyList(), listOf(MistakeDraft("I go to the beach", "I went to the beach", ""))))

        jobs.enqueueTalk("t1")
        jobs.drain()

        assertEquals(emptyList(), store.mistakes().first())
    }

    @Test
    fun `F23_5 정리하는 사이 신고한 실수는 정리가 덮어쓰지 않는다`() = test {
        val id = store.save(Mistake("He go.", "He goes.", "", start, "t0", MistakeStatus.Practicing))
        finished()
        writer.onWrite = { store.report(id) }
        writer.results += AnalysisResult.Success(TalkWrap(emptyList(), emptyList(), correctIds = setOf(id)))

        jobs.enqueueTalk("t1")
        jobs.drain()

        assertEquals(MistakeStatus.Reported, store.allMistakes().single().status)
    }

    @Test
    fun `내가 말하지 않은 대화는 보내지 않고 정리 끝으로 둔다`() = test {
        finished(lines = listOf(TalkLine(false, "Hi there!", 1)))

        jobs.enqueueTalk("t1")
        jobs.drain()

        assertEquals(0 to WrapStatus.Done, writer.calls to store.talk("t1")?.wrapStatus)
    }

    @Test
    fun `F25_1 실패하면 30초 뒤 다시 보내고 세 번 다 실패하면 정리 실패로 둔다`() = test {
        finished()
        repeat(4) { writer.results += AnalysisResult.Failed(AnalysisError.Retryable) }

        jobs.enqueueTalk("t1")
        jobs.drain()
        val first = job().nextAttemptAt
        listOf(30.seconds, 2.minutes, 10.minutes).forEach {
            now += it
            jobs.drain()
        }

        assertEquals(start + 10.minutes + 30.seconds, first)
        assertEquals(JobState.Failed to WrapStatus.Failed, job().state to store.talk("t1")?.wrapStatus)
    }

    @Test
    fun `대화 정리는 녹음 전송 동의를 보지 않고 동의 철회로 멈추지 않는다`() = test {
        finished()
        jobs.enqueueTalk("t1")

        jobs.cancelAll()
        jobs.drain()

        assertEquals(JobState.Succeeded, job().state)
    }

    @Test
    fun `F21_9 앱을 켜면 정리 전인 끝난 대화를 다시 넣는다`() = test {
        finished()

        jobs.recover()
        jobs.drain()

        assertEquals(WrapStatus.Done, store.talk("t1")?.wrapStatus)
    }
}

private class FakeTalkWriter : TalkWriter {
    val results = ArrayDeque<AnalysisResult<TalkWrap>>()
    var calls = 0
    val sent = mutableListOf<List<TalkLine>>()
    var onWrite: suspend () -> Unit = {}

    override suspend fun write(lines: List<TalkLine>, facts: List<String>, mistakes: List<Mistake>): AnalysisResult<TalkWrap> {
        calls++
        sent += lines
        onWrite()
        return results.removeFirstOrNull() ?: AnalysisResult.Success(TalkWrap(emptyList(), emptyList()))
    }
}

/** 대화 정리 테스트는 답변 분석과 회차 등급을 넣지 않는다. */
private object NoAnswers : AudioAnswerAnalyzer, Transcriber, TranscriptAnalyzer, SessionGrader {
    override suspend fun analyze(model: ModelInfo, prompt: Prompt, question: Question, recording: Recording): AnalysisResult<Feedback> = error("부르지 않는다")

    override suspend fun transcribe(recording: Recording): AnalysisResult<Transcript> = error("부르지 않는다")

    override suspend fun analyze(model: ModelInfo, prompt: Prompt, question: Question, transcript: Transcript): AnalysisResult<TextAnalysis> = error("부르지 않는다")

    override suspend fun grade(model: ModelInfo, prompt: Prompt, scale: GradeScale, recordings: List<Recording>): AnalysisResult<SessionGrade> = error("부르지 않는다")
}
