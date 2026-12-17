package io.github.nosorae.aiopic.libs.lipsync.api

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 원어민 목소리 한 조각에서 MFCC 와 소리 크기를 잰다. 플랫폼 API 를 쓰지 않아 commonMain 에 그대로 둔다.
 * 창 1024 표본은 24kHz 에서 약 43ms 라 모음 하나를 담고, 입 모양이 늦게 따라오지 않을 만큼 짧다.
 */
internal class Mfcc(
    private val sampleRate: Int = 24_000,
    val windowSize: Int = 1024,
    private val melBands: Int = 30,
    val coefficients: Int = 12,
) {
    private val window = FloatArray(windowSize) { (0.5 - 0.5 * cos(2 * PI * it / (windowSize - 1))).toFloat() }
    private val re = FloatArray(windowSize)
    private val im = FloatArray(windowSize)
    private val power = FloatArray(windowSize / 2 + 1)
    private val mel = FloatArray(melBands)
    private val filters: Array<FloatArray> = melFilters()

    /** [samples] 의 [from] 부터 [windowSize] 개를 잰다. 반환값의 앞 [coefficients] 개가 MFCC 다. */
    fun analyze(
        samples: FloatArray,
        from: Int,
        out: FloatArray,
    ): Float {
        var sum = 0f
        var prev = if (from > 0) samples[from - 1] else 0f
        for (i in 0 until windowSize) {
            val x = samples[from + i]
            sum += x * x
            re[i] = (x - 0.97f * prev) * window[i]
            im[i] = 0f
            prev = x
        }
        val rmsDb = 10 * log10(max(sum / windowSize, 1e-10f))
        fft(re, im)
        for (k in power.indices) power[k] = re[k] * re[k] + im[k] * im[k]
        for (b in 0 until melBands) {
            var e = 0f
            val f = filters[b]
            for (k in f.indices) e += f[k] * power[k]
            mel[b] = ln(max(e, 1e-10f))
        }
        // c0 은 소리 크기라 빼고 c1 부터 쓴다. 크기는 rmsDb 가 따로 맡는다.
        for (c in 0 until coefficients) {
            var s = 0.0
            for (b in 0 until melBands) s += mel[b] * cos(PI * (c + 1) * (b + 0.5) / melBands)
            out[c] = s.toFloat()
        }
        return rmsDb
    }

    private fun melFilters(): Array<FloatArray> {
        fun toMel(f: Double) = 2595 * log10(1 + f / 700)

        fun fromMel(m: Double) = 700 * (10.0.pow(m / 2595) - 1)
        val low = toMel(80.0)
        val high = toMel(8_000.0)
        val bins =
            IntArray(melBands + 2) {
                (fromMel(low + (high - low) * it / (melBands + 1)) * windowSize / sampleRate).toInt()
            }
        return Array(melBands) { b ->
            FloatArray(windowSize / 2 + 1) { k ->
                val l = bins[b]
                val c = bins[b + 1]
                val r = bins[b + 2]
                when {
                    k in l until c -> (k - l).toFloat() / max(c - l, 1)
                    k in c..r -> (r - k).toFloat() / max(r - c, 1)
                    else -> 0f
                }
            }
        }
    }
}

/** 제자리 radix-2 FFT. 길이는 2의 거듭제곱이어야 한다. */
internal fun fft(
    re: FloatArray,
    im: FloatArray,
) {
    val n = re.size
    var j = 0
    for (i in 1 until n) {
        var bit = n shr 1
        while (j and bit != 0) {
            j = j xor bit
            bit = bit shr 1
        }
        j = j xor bit
        if (i < j) {
            var t = re[i]
            re[i] = re[j]
            re[j] = t
            t = im[i]
            im[i] = im[j]
            im[j] = t
        }
    }
    var len = 2
    while (len <= n) {
        val ang = -2 * PI / len
        val wr = cos(ang).toFloat()
        val wi = sin(ang).toFloat()
        var i = 0
        while (i < n) {
            var cr = 1f
            var ci = 0f
            for (k in 0 until len / 2) {
                val a = i + k
                val b = a + len / 2
                val tr = re[b] * cr - im[b] * ci
                val ti = re[b] * ci + im[b] * cr
                re[b] = re[a] - tr
                im[b] = im[a] - ti
                re[a] += tr
                im[a] += ti
                val ncr = cr * wr - ci * wi
                ci = cr * wi + ci * wr
                cr = ncr
            }
            i += len
        }
        len = len shl 1
    }
}

internal fun distance(
    a: FloatArray,
    b: FloatArray,
): Float {
    var s = 0f
    for (i in a.indices) {
        val d = a[i] - b[i]
        s += d * d
    }
    return sqrt(s)
}
