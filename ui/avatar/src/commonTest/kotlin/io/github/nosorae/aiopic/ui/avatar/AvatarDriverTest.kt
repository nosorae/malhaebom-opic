package io.github.nosorae.aiopic.ui.avatar

import io.github.nosorae.aiopic.libs.lipsync.api.AvatarState
import io.github.nosorae.aiopic.libs.lipsync.api.Vowel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class AvatarDriverTest {
    private val sr = 24_000

    /** 16bit 리틀 엔디언 PCM. 재생 대기열에 들어가는 것과 같은 모양이다. */
    private fun pcm(samples: FloatArray) = ByteArray(samples.size * 2).also { out ->
        for ((i, s) in samples.withIndex()) {
            val v = (s * 32767).toInt()
            out[2 * i] = v.toByte()
            out[2 * i + 1] = (v shr 8).toByte()
        }
    }

    private fun silence(ms: Int) = FloatArray(sr * ms / 1000)

    private fun voice(ms: Int) = synthVowel(Vowel.Aa, ms, 120.0)

    /** 재생 위치 [played] 에서 몇 프레임 지난 뒤 입이 열린 정도. 몸짓의 부드럽게 따라가기를 넘기려고 여러 프레임 돌린다. */
    private fun AvatarDriver.openAt(played: Long): Float {
        var open = 0f
        repeat(6) {
            val e = frame(16.milliseconds, played).expressions
            open = listOf("aa", "ih", "ou", "ee", "oh").sumOf { (e[it] ?: 0f).toDouble() }.toFloat()
        }
        return open
    }

    @Test
    fun mouthFollowsThePlayedPositionOfTheVoice() {
        val driver = AvatarDriver(Random(1))
        driver.onState(AvatarState.Speaking, paused = false, played = 0)
        driver.onPlayback(pcm(silence(500) + voice(500)), played = 0)

        assertTrue(driver.openAt(sr / 4L) < 0.05f, "소리가 없는 곳에서는 입을 닫는다")
        assertTrue(driver.openAt(sr * 3 / 4L) > 0.3f, "모음이 재생되는 곳에서는 입을 연다")
    }

    @Test
    fun speechAfterPauseStartsAtThePlayedPosition() {
        val driver = AvatarDriver(Random(1))
        driver.onState(AvatarState.Speaking, paused = false, played = 0)
        // 1초를 넣었지만 0.25초만 재생하고 쉬기로 나머지를 버렸다. 재생 위치는 0.25초에 멈춘다.
        driver.onPlayback(pcm(voice(1000)), played = 0)
        val stop = sr / 4L
        driver.onState(AvatarState.Idle, paused = true, played = stop)

        driver.onState(AvatarState.Speaking, paused = false, played = stop)
        driver.onPlayback(pcm(silence(300) + voice(300)), played = stop)

        assertTrue(driver.openAt(stop + sr / 10) < 0.05f, "버린 소리 대신 새 말의 첫 침묵을 본다")
        assertTrue(driver.openAt(stop + sr * 45 / 100) > 0.3f, "새 말의 모음은 재생 위치에 맞춰 연다")
    }

    @Test
    fun missedPlaybackDoesNotPushTheMouthAhead() {
        val driver = AvatarDriver(Random(1))
        driver.onState(AvatarState.Speaking, paused = false, played = 0)
        // 화면이 없는 동안 재생된 2초는 받지 못했다. 다음 조각은 지금 재생 위치부터다.
        val now = 2L * sr
        driver.onPlayback(pcm(silence(300) + voice(300)), played = now)

        assertTrue(driver.openAt(now + sr / 10) < 0.05f)
        assertTrue(driver.openAt(now + sr * 45 / 100) > 0.3f)
    }
}

/** 성인 남성 평균 포먼트(F1, F2, F3). libs/lipsync 테스트와 같은 값이다. 테스트 소리로만 쓴다. */
private val FORMANTS =
    mapOf(
        Vowel.Aa to Triple(730.0, 1090.0, 2440.0),
        Vowel.Ih to Triple(270.0, 2290.0, 3010.0),
        Vowel.Ou to Triple(300.0, 870.0, 2240.0),
        Vowel.Ee to Triple(530.0, 1840.0, 2480.0),
        Vowel.Oh to Triple(570.0, 840.0, 2410.0),
    )

/** 성대 펄스를 포먼트 공명기 세 개에 통과시킨 24kHz 모음. */
private fun synthVowel(
    v: Vowel,
    ms: Int,
    pitch: Double,
): FloatArray {
    val sr = 24_000
    val n = sr * ms / 1000
    val rnd = Random(0)
    var x = FloatArray(n)
    var phase = 0.0
    for (i in 0 until n) {
        phase += pitch * (1 + 0.01 * sin(2 * PI * 5 * i / sr)) / sr
        if (phase >= 1) {
            phase -= 1
            x[i] = 1f
        }
        x[i] += (rnd.nextFloat() - 0.5f) * 0.02f
    }
    val (f1, f2, f3) = FORMANTS.getValue(v)
    for ((f, bw) in listOf(f1 to 80.0, f2 to 100.0, f3 to 150.0)) {
        val r = exp(-PI * bw / sr)
        val c = 2 * r * cos(2 * PI * f / sr)
        val y = FloatArray(n)
        var y1 = 0.0
        var y2 = 0.0
        for (i in 0 until n) {
            val o = x[i] + c * y1 - r * r * y2
            y[i] = o.toFloat()
            y2 = y1
            y1 = o
        }
        x = y
    }
    val peak = x.maxOf { abs(it) }
    return FloatArray(n) { x[it] / peak * 0.5f }
}
