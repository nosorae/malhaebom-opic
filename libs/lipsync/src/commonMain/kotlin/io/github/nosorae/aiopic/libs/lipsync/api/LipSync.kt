package io.github.nosorae.aiopic.libs.lipsync.api

import kotlin.math.exp
import kotlin.math.max

/** VRM 1.0 표정 이름과 같은 다섯 입 모양. */
public enum class Vowel { Aa, Ih, Ou, Ee, Oh }

/** 한 순간의 입 모양. 다섯 값의 합은 1 을 넘지 않는다. 넘으면 블렌드셰이프가 겹쳐 입이 찢어져 보인다. */
public data class Mouth(
    public val aa: Float = 0f,
    public val ih: Float = 0f,
    public val ou: Float = 0f,
    public val ee: Float = 0f,
    public val oh: Float = 0f,
) {
    public val open: Float get() = aa + ih + ou + ee + oh

    public operator fun get(v: Vowel): Float =
        when (v) {
            Vowel.Aa -> aa
            Vowel.Ih -> ih
            Vowel.Ou -> ou
            Vowel.Ee -> ee
            Vowel.Oh -> oh
        }

    public companion object {
        public val Closed: Mouth = Mouth()

        internal fun of(w: FloatArray): Mouth = Mouth(w[0], w[1], w[2], w[3], w[4])
    }
}

/**
 * 고른 원어민 목소리로 미리 뽑은 모음별 MFCC 평균. 목소리가 하나로 고정이라 기준값 몇 개로 충분하다.
 * 모음마다 여러 개를 두면 같은 모음의 높낮이 차이를 받아 준다.
 */
public class VowelProfile(
    public val templates: Map<Vowel, List<FloatArray>>,
)

/**
 * 재생할 PCM 을 받아 입 모양 시간표를 만든다. 재생보다 먼저 분석해 두고, 그리는 쪽이 재생 위치로 [mouthAt] 을 묻는다.
 * Gemini Live 출력에는 음소 시각 정보가 없어서 소리만 보고 정한다.
 */
public class LipSync(
    private val profile: VowelProfile,
    private val sampleRate: Int = 24_000,
    /** 이 크기보다 작으면 입을 닫는다. 내려갈 때는 [gateDb] - 6dB 까지 기다려 입이 떨지 않게 한다. */
    private val gateDb: Float = -42f,
    /** 이 크기에서 입이 가장 크게 열린다. 애니 입은 매 음절 끝까지 벌리면 어색해서 0.85 에서 멈춘다. */
    private val loudDb: Float = -12f,
    private val maxOpen: Float = 0.85f,
    /** 모음 비율을 얼마나 뾰족하게 가를지. 작을수록 가장 가까운 모음 하나로 쏠린다. */
    private val temperature: Float = 0.5f,
) {
    private val mfcc = Mfcc(sampleRate)
    private val hop = sampleRate / 100
    private val attack = 0.04f
    private val release = 0.11f

    private var buf = FloatArray(0)
    private var bufStart = 0L
    private var nextFrame = 0L
    private val frames = ArrayDeque<Pair<Long, Mouth>>()
    private var state = FloatArray(5)
    private var gateOpen = false
    private var quietFrames = 0
    private val coeff = FloatArray(mfcc.coefficients)

    /** 재생 대기열에 넣는 것과 같은 16bit 리틀 엔디언 모노 PCM 을 넣는다. */
    public fun push(pcm: ByteArray) {
        val add =
            FloatArray(pcm.size / 2) {
                ((pcm[2 * it].toInt() and 0xFF) or (pcm[2 * it + 1].toInt() shl 8)).toShort() / 32768f
            }
        push(add)
    }

    public fun push(samples: FloatArray) {
        buf += samples
        val w = mfcc.windowSize
        while (nextFrame + w <= bufStart + buf.size) {
            val at = (nextFrame - bufStart).toInt()
            val db = mfcc.analyze(buf, at, coeff)
            frames.addLast(nextFrame + w / 2 to shape(db, coeff))
            nextFrame += hop
        }
        val drop = (nextFrame - bufStart).toInt().coerceAtMost(buf.size)
        if (drop > 0) {
            buf = buf.copyOfRange(drop, buf.size)
            bufStart += drop
        }
        while (frames.size > 3000) frames.removeFirst()
    }

    /** 끼어들기로 재생을 버릴 때 같이 비운다. 입은 바로 닫힌다. */
    public fun flush(atSample: Long) {
        buf = FloatArray(0)
        bufStart = atSample
        nextFrame = atSample
        frames.clear()
        state = FloatArray(5)
        gateOpen = false
    }

    /**
     * 재생 위치 [sample] 의 입 모양. 사람은 입이 소리보다 조금 먼저 움직이는 걸 덜 어색하게 느껴서
     * 그리는 쪽은 실제 재생 위치에 30ms 를 더해 묻는다.
     */
    public fun mouthAt(sample: Long): Mouth {
        var best: Mouth = Mouth.Closed
        for ((t, m) in frames) {
            if (t > sample) break
            best = m
        }
        return best
    }

    internal fun classify(c: FloatArray): FloatArray {
        val d = FloatArray(5) { v -> profile.templates.getValue(Vowel.entries[v]).minOf { distance(c, it) } }
        val min = d.min()
        val e = FloatArray(5) { exp(-(d[it] - min) / (temperature * max(min, 1f))) }
        val s = e.sum()
        return FloatArray(5) { e[it] / s }
    }

    private fun shape(
        db: Float,
        c: FloatArray,
    ): Mouth {
        if (gateOpen) {
            if (db < gateDb - 6) quietFrames++ else quietFrames = 0
            // 70ms 넘게 조용하면 말이 끊긴 것이다. 짧은 끊김(ㅂ, ㅁ, ㅍ)은 아래 dip 처리로 한두 프레임만 닫는다.
            if (quietFrames >= 7) gateOpen = false
        } else if (db >= gateDb) {
            gateOpen = true
            quietFrames = 0
        }

        val target = FloatArray(5)
        if (gateOpen && db >= gateDb - 6) {
            val open = ((db - gateDb) / (loudDb - gateDb)).coerceIn(0.15f, 1f) * maxOpen
            val w = classify(c)
            for (i in 0..4) target[i] = w[i] * open * JAW[i]
        }
        val dt = hop.toFloat() / sampleRate
        for (i in 0..4) {
            // 말이 끊기면(게이트 닫힘) 빨리 다문다. 말하는 중에는 천천히 닫아 입이 떨지 않게 한다.
            val tau =
                if (target[i] > state[i]) {
                    attack
                } else if (gateOpen) {
                    release
                } else {
                    attack
                }
            state[i] += (target[i] - state[i]) * (1 - exp(-dt / tau))
        }
        val sum = state.sum()
        if (sum > 1f) for (i in 0..4) state[i] /= sum
        return Mouth.of(state.copyOf())
    }

    private companion object {
        /** 아, 오는 크게 열고 이, 우는 덜 연다. 순서는 [Vowel] 과 같다. */
        val JAW = floatArrayOf(1f, 0.55f, 0.5f, 0.75f, 0.85f)
    }
}

/** 모음별 녹음(또는 합성)으로 기준값을 만든다. 앱에는 결과만 JSON 으로 넣는다. */
public fun calibrate(
    clips: Map<Vowel, List<FloatArray>>,
    sampleRate: Int = 24_000,
): VowelProfile {
    val m = Mfcc(sampleRate)
    val out = FloatArray(m.coefficients)
    val t =
        clips.mapValues { (_, list) ->
            list.map { s ->
                val acc = FloatArray(m.coefficients)
                var n = 0
                var i = 0
                while (i + m.windowSize <= s.size) {
                    m.analyze(s, i, out)
                    for (k in acc.indices) acc[k] += out[k]
                    n++
                    i += sampleRate / 100
                }
                FloatArray(m.coefficients) { acc[it] / max(n, 1) }
            }
        }
    return VowelProfile(t)
}
