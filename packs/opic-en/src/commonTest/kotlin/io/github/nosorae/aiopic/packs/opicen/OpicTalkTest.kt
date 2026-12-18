package io.github.nosorae.aiopic.packs.opicen

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OpicTalkTest {
    @Test
    fun `F21_3 기본 지시와 멈추지 않고 말하기 절을 나눠 담는다`() {
        val profile = talkProfile(PromptFile.parse("promptVersion: t-test\n\n# base\nBe a friend.\n\n# keep-talking\nKeep going."))

        assertEquals("Be a friend." to "Keep going.", profile.base to profile.keepTalking)
    }

    @Test
    fun `F26_1 패턴 파일의 대시 줄을 패턴으로 읽는다`() {
        val profile = talkProfile(
            PromptFile.parse("promptVersion: t-test\n\n# base\nBe a friend.\n\n# keep-talking\nKeep going."),
            PromptFile.parse("promptVersion: p-test\n\n- I ended up ~ing\n  - It turns out ~\nnot a pattern"),
        )

        assertEquals(listOf("I ended up ~ing", "It turns out ~"), profile.patterns)
    }

    @Test
    fun `절이 하나라도 없으면 만들지 않는다`() {
        assertFailsWith<NoSuchElementException> { talkProfile(PromptFile.parse("promptVersion: t-test\n\n# base\nBe a friend.")) }
    }
}
