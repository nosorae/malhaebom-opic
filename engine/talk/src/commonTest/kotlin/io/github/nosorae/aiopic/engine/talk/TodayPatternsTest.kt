package io.github.nosorae.aiopic.engine.talk

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 오늘의 패턴 고르기와 진행(F26.2, F26.3). */
class TodayPatternsTest {
    private val all = (1..30).map { "p$it" }

    @Test
    fun `F26_2 첫 대화는 처음 5개이고 진행은 0이다`() {
        assertEquals(TodayPatterns(listOf("p1", "p2", "p3", "p4", "p5"), done = 0, total = 30), todayPatterns(all, finishedTalks = 0))
    }

    @Test
    fun `F26_2 끝낸 대화 수만큼 5개씩 넘어가고 진행도 그만큼 찬다`() {
        assertEquals(TodayPatterns(listOf("p16", "p17", "p18", "p19", "p20"), done = 15, total = 30), todayPatterns(all, finishedTalks = 3))
    }

    @Test
    fun `F26_2 30개를 다 돌면 처음으로 돌아간다`() {
        assertEquals(todayPatterns(all, 0), todayPatterns(all, finishedTalks = 6))
    }

    @Test
    fun `5의 배수가 아닌 세트는 끝 묶음을 처음 패턴으로 채운다`() {
        assertEquals(listOf("p6", "p7", "p1", "p2", "p3"), todayPatterns(all.take(7), finishedTalks = 1).patterns)
    }

    @Test
    fun `패턴이 없으면 비운다`() {
        assertEquals(TodayPatterns(emptyList(), 0, 0), todayPatterns(emptyList(), 4))
    }

    @Test
    fun `F21_3 오늘의 패턴은 지시 맨 끝에 들어간다`() {
        val text = talkInstruction(TalkProfile("Be a friend.", "Keep going."), "Be kind.", listOf("I live in Seoul."), emptyList(), listOf("I ended up ~ing"))

        assertTrue(text.endsWith("- I ended up ~ing") && "Patterns for today" in text, text)
    }
}
