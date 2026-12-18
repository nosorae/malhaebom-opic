package io.github.nosorae.aiopic.libs.lipsync.api

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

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

    public operator fun get(v: Vowel): Float = when (v) {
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
 * 모음별 MFCC 기준값. 목소리마다 자기 평균을 뺀 값이라 목소리 차이(성별, 억양)보다 모음 차이가 남는다.
 * 모음마다 여러 개를 두면 목소리마다의 차이를 받아 준다.
 */
public class VowelProfile(
    public val templates: Map<Vowel, List<FloatArray>>,
    /** 기준값 목소리들의 MFCC 평균. 처음 듣는 목소리는 여기서 시작해 [LipSync] 가 그 목소리의 평균으로 옮겨 간다. */
    public val mean: FloatArray,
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
    /** 이 크기에서 입이 가장 크게 열린다. */
    private val loudDb: Float = -12f,
    private val maxOpen: Float = 1f,
    /**
     * 모음 비율을 얼마나 뾰족하게 가를지. 작을수록 가장 가까운 모음 하나로 쏠린다.
     * 0.5 에서는 비율이 다섯 모음에 퍼져 입이 어느 모음도 아닌 반쯤 열린 모양에 머물렀다.
     */
    private val temperature: Float = 0.35f,
    /** 최근 가장 큰 소리보다 이만큼 작아지면 자음이나 음절 사이로 보고 입을 다문다. 이게 없으면 문장 안에서 입이 열린 채 머문다. */
    private val dipDb: Float = 9f,
) {
    private val mfcc = Mfcc(sampleRate)
    private val hop = sampleRate / 100
    private val attack = 0.04f
    private val release = 0.07f

    /** 음절마다의 큰 소리. 초당 30dB 씩 내려와 다음 음절의 기준이 된다. */
    private var peakDb = -100f

    private var buf = FloatArray(0)
    private var bufStart = 0L
    private var nextFrame = 0L
    private val frames = ArrayDeque<Pair<Long, Mouth>>()
    private var state = FloatArray(5)
    private var gateOpen = false
    private var quietFrames = 0
    private val coeff = FloatArray(mfcc.coefficients)

    /** 지금 말하는 목소리의 MFCC 평균. 말소리 프레임마다 조금씩 따라간다. 끼어들기로 비워도 같은 목소리라 두고 간다. */
    private val mean = profile.mean.copyOf()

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
        peakDb = -100f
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
        val x = FloatArray(c.size) { c[it] - mean[it] }
        val d = FloatArray(5) { v -> profile.templates.getValue(Vowel.entries[v]).minOf { distance(x, it) } }
        val min = d.min()
        val e = FloatArray(5) { exp(-(d[it] - min) / (temperature * max(min, 1f))) }
        val s = e.sum()
        return FloatArray(5) { e[it] / s }
    }

    /**
     * 지금 목소리의 평균을 따라간다. 한 모음을 길게 끌면 평균이 그 모음 쪽으로 끌리지만, 끈 모음으로 무너지지는 않는다(RecordedVowelsTest).
     * 기준값 평균에서 멀어지지 않게 묶어 보면 처음 듣는 목소리 정확도가 90% 에서 80% 로 떨어져 묶지 않았다.
     */
    private fun adapt(
        c: FloatArray,
        dt: Float,
    ) {
        val a = 1 - exp(-dt / ADAPT)
        for (k in c.indices) mean[k] += (c[k] - mean[k]) * a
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

        val dt = hop.toFloat() / sampleRate
        peakDb = max(db, peakDb - 30f * dt)
        val dip = db < peakDb - dipDb

        val target = FloatArray(5)
        if (gateOpen && !dip && db >= gateDb - 6) {
            // 제곱근으로 펴서 중간 크기 소리에서도 입이 충분히 열리게 한다. 말소리는 대부분 중간 크기다.
            val open = sqrt(((db - gateDb) / (loudDb - gateDb)).coerceIn(0.05f, 1f)) * maxOpen
            // 숨소리, 말끝 잔향은 평균에 넣지 않는다
            if (db >= gateDb) adapt(c, dt)
            val w = classify(c)
            for (i in 0..4) target[i] = w[i] * open * JAW[i]
        }
        for (i in 0..4) {
            // 말이 끊기면(게이트 닫힘) 빨리 다문다. 말하는 중에는 천천히 닫아 입이 떨지 않게 한다.
            val tau =
                if (target[i] > state[i]) {
                    attack
                } else if (dip) {
                    CONSONANT_CLOSE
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

    internal companion object {
        /** 아, 오는 크게 열고 이, 우는 덜 연다. 순서는 [Vowel] 과 같다. */
        val JAW = floatArrayOf(1f, 0.55f, 0.5f, 0.75f, 0.85f)

        /** 자음에서 입을 다무는 빠르기. 자음은 60ms 안팎이라 그 안에 절반 넘게 닫혀야 음절이 보인다. */
        const val CONSONANT_CLOSE = 0.025f

        /** 목소리 평균을 따라가는 빠르기(초). 말소리 1초쯤이면 새 목소리에 대부분 맞춰진다. */
        const val ADAPT = 1f
    }
}

/**
 * 모음별 녹음으로 기준값을 만든다. 모음마다 목록의 i 번째는 같은 목소리(i 번째 화자)다.
 * 화자마다 다섯 모음의 평균을 빼서 목소리 차이를 지운다. 앱에는 결과만 코드로 넣는다([EnglishVowels]).
 */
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
    require(t.isNotEmpty()) { "녹음이 없다" }
    val speakers = t.values.first().size
    require(t.values.all { it.size == speakers }) { "모음마다 같은 화자 수의 녹음이 있어야 한다" }
    val means = List(speakers) { i -> FloatArray(m.coefficients) { k -> t.values.map { it[i][k] }.average().toFloat() } }
    return VowelProfile(
        t.mapValues { (_, list) -> list.mapIndexed { i, f -> FloatArray(f.size) { k -> f[k] - means[i][k] } } },
        FloatArray(m.coefficients) { k -> means.map { it[k] }.average().toFloat() },
    )
}
