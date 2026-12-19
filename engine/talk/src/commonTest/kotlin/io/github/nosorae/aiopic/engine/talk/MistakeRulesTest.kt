package io.github.nosorae.aiopic.engine.talk

import io.github.nosorae.aiopic.engine.talk.MistakeStatus.Fixed
import io.github.nosorae.aiopic.engine.talk.MistakeStatus.New
import io.github.nosorae.aiopic.engine.talk.MistakeStatus.Practicing
import io.github.nosorae.aiopic.engine.talk.MistakeStatus.Reported
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class MistakeRulesTest {
    private fun mistake(status: MistakeStatus = New, correct: Set<String> = emptySet()) = Mistake("I go yesterday.", "I went yesterday.", "과거 시제", Instant.parse("2026-12-17T00:00:00Z"), "t0", status, correct)

    @Test
    fun `F23_2 NEW 를 지시에 넣은 대화가 끝나면 연습 중이다`() {
        assertEquals(Practicing, mistake().afterTalk("t1", targeted = true, correct = false, wrong = false).status)
    }

    @Test
    fun `F23_2 지시에 넣지 않고 맞게 쓰지도 않으면 NEW 그대로다`() {
        assertEquals(mistake(), mistake().afterTalk("t1", targeted = false, correct = false, wrong = false))
    }

    @Test
    fun `F23_2 서로 다른 대화 두 번에서 맞게 쓰면 고쳐짐이다`() {
        val after = mistake(Practicing, setOf("t1")).afterTalk("t2", targeted = true, correct = true, wrong = false)

        assertEquals(mistake(Fixed, setOf("t1", "t2")), after)
    }

    @Test
    fun `F23_2 같은 대화에서 다시 맞게 쓴 것은 한 번으로 센다`() {
        val after = mistake(Practicing, setOf("t1")).afterTalk("t1", targeted = true, correct = true, wrong = false)

        assertEquals(mistake(Practicing, setOf("t1")), after)
    }

    @Test
    fun `F23_2 지시에 넣지 않은 대화에서 맞게 쓴 것도 세어 NEW 에서 바로 고쳐짐이 된다`() {
        val once = mistake().afterTalk("t1", targeted = false, correct = true, wrong = false)
        val twice = once.afterTalk("t2", targeted = false, correct = true, wrong = false)

        assertEquals(mistake(New, setOf("t1")), once)
        assertEquals(mistake(Fixed, setOf("t1", "t2")), twice)
    }

    @Test
    fun `F23_2 연습 중이나 고쳐짐을 다시 틀리면 연습 중으로 두고 맞게 쓴 대화를 비운다`() {
        assertEquals(mistake(Practicing), mistake(Practicing, setOf("t1")).afterTalk("t2", targeted = true, correct = false, wrong = true))
        assertEquals(mistake(Practicing), mistake(Fixed, setOf("t1", "t2")).afterTalk("t3", targeted = false, correct = false, wrong = true))
    }

    @Test
    fun `F23_2 NEW 를 다시 틀리면 지시에 넣었어도 NEW 다`() {
        assertEquals(New, mistake().afterTalk("t1", targeted = true, correct = false, wrong = true).status)
    }

    @Test
    fun `F23_2 한 대화에서 맞게 쓰기와 다시 틀리기가 함께 나오면 다시 틀린 것으로 본다`() {
        assertEquals(mistake(Practicing), mistake(Practicing, setOf("t1")).afterTalk("t2", targeted = true, correct = true, wrong = true))
    }

    @Test
    fun `F23_5 신고한 실수는 바뀌지 않는다`() {
        val reported = mistake(Reported, setOf("t1"))

        assertEquals(reported, reported.afterTalk("t2", targeted = true, correct = true, wrong = false))
        assertEquals(reported, reported.afterTalk("t3", targeted = true, correct = false, wrong = true))
    }

    @Test
    fun `F25_2 한국어로 말한 줄을 그대로 옮긴 틀린 문장은 저장한다`() {
        val lines = listOf(TalkLine(false, "What did you do today?", 1), TalkLine(true, "음,  면접 준비했어.", 2))
        val draft = MistakeDraft("음, 면접 준비했어.", "I prepared for an interview.", "한국어로 말했다")

        assertEquals(listOf(draft), checkMistakes(listOf(draft), lines, emptyList()))
    }
}
