package io.github.nosorae.aiopic.ui.avatar

import io.github.nosorae.aiopic.libs.lipsync.api.AvatarState
import io.github.nosorae.aiopic.libs.lipsync.api.Vowel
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
