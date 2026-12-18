package io.github.nosorae.aiopic.packs.opicen

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** 실제 리소스 파일을 읽는다. 리소스는 iOS 시뮬레이터 테스트에서만 읽힌다. */
class OpicTalkFileTest {
    @Test
    fun `F21_4 멈추지 않고 말하기 절은 문법을 고치지 말라고 적는다`() = runTest {
        val profile = talkProfile()

        assertTrue("Never stop the conversation to correct grammar" in profile.keepTalking)
        assertTrue("one follow-up question" in profile.base)
    }

    @Test
    fun `F26_1 팩의 핵심 패턴은 서로 다른 30개다`() = runTest {
        val patterns = talkProfile().patterns

        assertTrue(patterns.size == 30 && patterns.toSet().size == 30, patterns.toString())
    }
}
