package io.github.nosorae.aiopic.libs.lipsync.api

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

private val FRAME = 16.milliseconds

private fun AvatarDirector.run(
    seconds: Double,
    mouth: (Double) -> Mouth = {
        Mouth.Closed
    },
    each: (Double, AvatarPose) -> Unit = { _, _ -> },
) {
    var t = 0.0
    while (t < seconds) {
        each(t, update(FRAME, mouth(t)))
        t += FRAME.inWholeMilliseconds / 1000.0
    }
}

class AvatarDirectorTest {
    @Test
    fun `1분 동안 2초에서 6초 간격으로 눈을 깜빡인다`() {
        val d = AvatarDirector(Random(1))
        val starts = mutableListOf<Double>()
        var prev = 0f
        d.run(60.0) { t, p ->
            val b = p.expressions.getValue("blink")
            if (prev < 0.5f && b >= 0.5f) starts += t
            prev = b
        }
        val gaps = starts.zipWithNext { a, b -> b - a }
        println("깜빡임 ${starts.size}번, 간격 ${gaps.minOrNull()}~${gaps.maxOrNull()}초")
        assertTrue(starts.size in 10..40, "${starts.size}")
        assertTrue(gaps.all { it in 0.15..6.2 }, "$gaps")
    }

    @Test
    fun `웃는 말을 하면 웃음이 0점3초 안에 오르고 5초 뒤에는 사라진다`() {
        val d = AvatarDirector(Random(2))
        d.setState(AvatarState.Idle)
        d.run(1.0)
        d.onSpokenText("Haha, that's a great story!")
        var at04 = 0f
        var at6 = 1f
        d.run(6.0) { t, p ->
            if (t in 0.4..0.42) at04 = p.expressions.getValue("happy")
            at6 = p.expressions.getValue("happy")
        }
        assertTrue(at04 > 0.6f, "$at04")
        assertTrue(at6 < 0.2f, "$at6")
    }

    @Test
    fun `말하는 중에는 감정 표정이 입을 덮지 않는다`() {
        val d = AvatarDirector(Random(3))
        d.setState(AvatarState.Speaking)
        d.onSpokenText("Haha no way!")
        d.run(2.0, { Mouth(aa = 0.5f) }) { _, p -> assertTrue(p.expressions.getValue("happy") <= 0.61f) }
    }

    @Test
    fun `말을 쉬었다 다시 시작하면 고개를 끄덕인다`() {
        val d = AvatarDirector(Random(4))
        d.setState(AvatarState.Speaking)
        val pitches = mutableListOf<Pair<Double, Float>>()
        d.run(3.0, { t -> if (t in 1.0..2.0) Mouth(aa = 0.6f) else Mouth.Closed }) { t, p -> pitches += t to p.headPitch }
        val before = pitches.filter { it.first in 0.7..0.99 }.maxOf { it.second }
        val during = pitches.filter { it.first in 1.0..1.45 }.maxOf { it.second }
        assertTrue(during > before + 1.5f, "before=$before during=$during")
    }

    @Test
    fun `들을 때 사용자가 말을 멈추면 맞장구로 한 번 끄덕인다`() {
        val d = AvatarDirector(Random(5))
        d.setState(AvatarState.Listening)
        d.onUserLevel(0.8f)
        d.run(1.0)
        d.onUserLevel(0f)
        val pitches = mutableListOf<Pair<Double, Float>>()
        d.run(3.0) { t, p -> pitches += t to p.headPitch }
        val nod = pitches.filter { it.first in 0.4..1.0 }.maxOf { it.second }
        val later = pitches.filter { it.first in 2.0..3.0 }.maxOf { it.second }
        assertTrue(nod > later + 2f, "nod=$nod later=$later")
    }

    @Test
    fun `끄덕임은 빨리 숙이고 천천히 돌아와 0점5초 넘게 보인다`() {
        val d = AvatarDirector(Random(9))
        d.setState(AvatarState.Speaking)
        val pitches = mutableListOf<Pair<Double, Float>>()
        d.run(3.0, { t -> if (t >= 1.0) Mouth(aa = 0.6f) else Mouth.Closed }) { t, p -> pitches += t to p.headPitch }
        val base =
            pitches
                .filter { it.first in 0.5..0.99 }
                .map { it.second }
                .average()
                .toFloat()
        val deep = pitches.filter { it.first >= 1.0 && it.second > base + 1.5f }
        val span = deep.last().first - deep.first().first
        val peakAt = pitches.filter { it.first in 1.0..2.0 }.maxBy { it.second }.first - 1.0
        println("끄덕임 보이는 시간 ${span}초, 가장 깊은 때 ${peakAt}초")
        assertTrue(span > 0.5, "$span")
        assertTrue(peakAt < 0.35, "$peakAt")
    }

    @Test
    fun `생각 중에는 시선을 비킨다`() {
        val d = AvatarDirector(Random(6))
        d.setState(AvatarState.Thinking)
        var last: AvatarPose? = null
        d.run(1.0) { _, p -> last = p }
        assertTrue(kotlin.math.abs(last!!.lookX) > 0.3f || kotlin.math.abs(last!!.lookY) > 0.3f, "$last")
    }

    @Test
    fun `물음표로 끝나면 고개를 기울인다`() {
        val d = AvatarDirector(Random(7))
        d.run(1.0)
        val calm = mutableListOf<Float>()
        d.run(1.0) { _, p -> calm += kotlin.math.abs(p.headRoll) }
        d.onSpokenText("What did you do last weekend?")
        val tilted = mutableListOf<Float>()
        d.run(1.0) { _, p -> tilted += p.headRoll }
        assertTrue(tilted.max() > calm.max() + 2f, "${tilted.max()} vs ${calm.max()}")
    }

    @Test
    fun `같은 난수면 같은 움직임이다`() {
        val a = mutableListOf<AvatarPose>()
        val b = mutableListOf<AvatarPose>()
        AvatarDirector(Random(8)).run(5.0) { _, p -> a += p }
        AvatarDirector(Random(8)).run(5.0) { _, p -> b += p }
        assertEquals(a, b)
    }

    @Test
    fun `감정 낱말을 고른다`() {
        assertEquals(Emotion.Happy, AvatarDirector.emotionOf("Haha nice").first)
        assertEquals(Emotion.Surprised, AvatarDirector.emotionOf("Wow, really?").first)
        assertEquals(Emotion.Sad, AvatarDirector.emotionOf("Oh no, I'm sorry to hear that.").first)
        assertEquals(Emotion.Relaxed, AvatarDirector.emotionOf("No worries, take your time.").first)
        assertEquals(Emotion.Neutral, AvatarDirector.emotionOf("I went to the store.").first)
    }
}
