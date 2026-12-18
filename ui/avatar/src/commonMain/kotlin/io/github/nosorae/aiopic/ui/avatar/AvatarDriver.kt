package io.github.nosorae.aiopic.ui.avatar

import io.github.nosorae.aiopic.libs.lipsync.api.AvatarDirector
import io.github.nosorae.aiopic.libs.lipsync.api.AvatarPose
import io.github.nosorae.aiopic.libs.lipsync.api.AvatarState
import io.github.nosorae.aiopic.libs.lipsync.api.LipSync
import io.github.nosorae.aiopic.libs.lipsync.api.Vowel
import io.github.nosorae.aiopic.libs.lipsync.api.VowelProfile
import io.github.nosorae.aiopic.libs.lipsync.api.calibrate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import kotlin.time.Duration

/**
 * 대화의 재생 소리, 자막, 상태를 받아 프레임마다 캐릭터 자세를 낸다(F21.7).
 * 입 모양은 재생 대기열에 넣은 순서대로 쌓은 시간표에서 실제 재생 위치로 찾는다.
 * 재생 위치는 쉬기로 버린 소리를 세지 않으므로, 시간표가 재생 위치보다 앞서 있으면 재생 위치에서 다시 시작한다.
 */
class AvatarDriver(
    random: Random = Random.Default,
    profile: VowelProfile = SyntheticVowels,
) {
    private val director = AvatarDirector(random)
    private val lipSync = LipSync(profile)

    /** 시간표에 넣은 마지막 샘플 다음 위치. 재생 위치와 같은 기준(마이크를 연 뒤 재생한 샘플 수)이다. */
    private var written = 0L

    /** 재생 대기열에 넣은 조각. [played] 는 지금 재생 위치다. */
    fun onPlayback(
        pcm: ByteArray,
        played: Long,
    ) {
        // 화면이 없는 동안 놓친 조각이 있으면 시간표가 재생 위치보다 뒤처진다. 그대로 쌓으면 입이 소리보다 앞서 간다.
        if (written < played) restart(played)
        lipSync.push(pcm)
        written += pcm.size / 2
    }

    fun onCaption(text: String) = director.onSpokenText(text)

    fun onUserLevel(level: Float) = director.onUserLevel(level)

    /** 대화 상태가 바뀔 때. 쉬기로 들어가면 재생 대기열이 비워지므로 시간표도 비운다. */
    fun onState(
        state: AvatarState,
        paused: Boolean,
        played: Long,
    ) {
        if (paused) restart(played)
        director.setState(state)
    }

    fun frame(
        dt: Duration,
        played: Long,
    ): AvatarPose = director.update(dt, lipSync.mouthAt(played + LEAD))

    private fun restart(at: Long) {
        lipSync.flush(at)
        written = at
    }

    private companion object {
        /** 사람은 입이 소리보다 30ms 먼저 움직일 때 덜 어색하게 느낀다(ADR 0050). */
        const val LEAD = 24_000L * 30 / 1000
    }
}

/**
 * 합성 모음으로 만든 기준값.
 * ponytail: 고른 원어민 목소리로 뽑은 기준값이 아직 없다. 그 녹음이 생기면 calibrate 결과를 리소스로 넣고 이것을 지운다.
 */
internal val SyntheticVowels: VowelProfile by lazy {
    calibrate(Vowel.entries.associateWith { v -> listOf(110.0, 140.0).map { synthVowel(v, 400, it) } })
}

/** 성인 남성 평균 포먼트(F1, F2, F3). libs/lipsync 테스트와 같은 값이다. */
private val FORMANTS =
    mapOf(
        Vowel.Aa to Triple(730.0, 1090.0, 2440.0),
        Vowel.Ih to Triple(270.0, 2290.0, 3010.0),
        Vowel.Ou to Triple(300.0, 870.0, 2240.0),
        Vowel.Ee to Triple(530.0, 1840.0, 2480.0),
        Vowel.Oh to Triple(570.0, 840.0, 2410.0),
    )

/** 성대 펄스를 포먼트 공명기 세 개에 통과시킨 24kHz 모음. */
internal fun synthVowel(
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
