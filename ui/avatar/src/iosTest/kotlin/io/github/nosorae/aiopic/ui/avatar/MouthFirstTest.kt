package io.github.nosorae.aiopic.ui.avatar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MouthFirstTest {
    @Test
    fun emotionStepsBackWhileTheMouthIsOpen() {
        val out = mouthFirst(mapOf("aa" to 0.6f, "happy" to 0.5f, "blink" to 1f))

        assertEquals(0.6f, out["aa"], "입 모양은 그대로 둔다")
        assertEquals(1f, out["blink"], "깜빡임은 입과 겹치지 않는다")
        assertTrue(out.getValue("happy") < 0.2f, "말하는 동안 웃는 입이 립싱크를 덮지 않게 줄인다")
        assertTrue(out.getValue("happy") > 0f, "그래도 감정은 조금 남긴다")
    }

    @Test
    fun emotionStaysWhenTheMouthIsClosed() {
        val out = mouthFirst(mapOf("aa" to 0f, "sad" to 0.4f))

        assertEquals(0.4f, out["sad"])
    }

    @Test
    fun aSlightlyOpenMouthTakesOffOnlyPartOfTheEmotion() {
        val out = mouthFirst(mapOf("ih" to 0.05f, "ou" to 0.05f, "angry" to 1f))

        assertEquals(0.65f, out.getValue("angry"), 0.001f, "입 모양 합 0.1 이면 감정을 3할 5푼만 줄인다")
    }
}
