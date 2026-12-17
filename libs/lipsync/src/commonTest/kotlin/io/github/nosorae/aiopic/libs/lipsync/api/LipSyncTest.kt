package io.github.nosorae.aiopic.libs.lipsync.api

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.TimeSource

private const val SR = 24_000

/** 모음 포먼트(F1, F2, F3). 성인 남성 평균값이다. */
private val FORMANTS =
    mapOf(
        Vowel.Aa to Triple(730.0, 1090.0, 2440.0),
        Vowel.Ih to Triple(270.0, 2290.0, 3010.0),
        Vowel.Ou to Triple(300.0, 870.0, 2240.0),
        Vowel.Ee to Triple(530.0, 1840.0, 2480.0),
        Vowel.Oh to Triple(570.0, 840.0, 2410.0),
    )

/** 성대 펄스를 포먼트 공명기 세 개에 통과시켜 모음을 만든다. 목소리 높이와 크기를 바꿔 기준값과 다른 소리로 시험한다. */
private fun vowel(
    v: Vowel,
    ms: Int,
    pitch: Double,
    gain: Float,
    seed: Int = 0,
): FloatArray {
    val n = SR * ms / 1000
    val rnd = Random(seed)
    var x = FloatArray(n)
    var phase = 0.0
    for (i in 0 until n) {
        val jitter = 1 + 0.01 * sin(2 * PI * 5 * i / SR)
        phase += pitch * jitter / SR
        if (phase >= 1) {
            phase -= 1
            x[i] = 1f
        }
        x[i] += (rnd.nextFloat() - 0.5f) * 0.02f
    }
    val (f1, f2, f3) = FORMANTS.getValue(v)
    for ((f, bw) in listOf(f1 to 80.0, f2 to 100.0, f3 to 150.0)) x = resonate(x, f, bw)
    val peak = x.maxOf { kotlin.math.abs(it) }
    return FloatArray(n) { x[it] / peak * gain }
}

private fun resonate(
    x: FloatArray,
    f: Double,
    bw: Double,
): FloatArray {
    val r = exp(-PI * bw / SR)
    val c = 2 * r * cos(2 * PI * f / SR)
    val d = -r * r
    val y = FloatArray(x.size)
    var y1 = 0.0
    var y2 = 0.0
    for (i in x.indices) {
        val v = x[i] + c * y1 + d * y2
        y[i] = v.toFloat()
        y2 = y1
        y1 = v
    }
    return y
}

class LipSyncTest {
    private val profile = calibrate(Vowel.entries.associateWith { v -> listOf(110.0, 140.0).map { vowel(v, 400, it, 0.5f) } })

    @Test
    fun `기준값과 다른 높이와 크기로 말해도 모음을 맞힌다`() {
        var right = 0
        var total = 0
        for (pitch in listOf(100.0, 125.0, 160.0)) {
            for (gain in listOf(0.15f, 0.6f)) {
                for (v in Vowel.entries) {
                    val lip = LipSync(profile)
                    val s = vowel(v, 300, pitch, gain, seed = pitch.toInt())
                    lip.push(s)
                    val m = lip.mouthAt(250L * SR / 1000)
                    val top = Vowel.entries.maxBy { m[it] }
                    total++
                    if (top == v) right++ else println("틀림: $v pitch=$pitch gain=$gain -> $top $m")
                }
            }
        }
        println("모음 정확도 $right/$total")
        assertTrue(right >= total * 0.9, "정확도 $right/$total")
    }

    @Test
    fun `음절 사이에서 입을 다문다`() {
        // 150ms 모음과 60ms 자음(모음보다 20dB 작은 소리)을 번갈아 낸다. 자음 자리에서 입이 거의 닫혀야 음절이 보인다.
        val syllable = vowel(Vowel.Aa, 150, 120.0, 0.5f)
        val consonant = vowel(Vowel.Ou, 60, 120.0, 0.05f)
        val lip = LipSync(profile)
        lip.push((0 until 4).map { syllable + consonant }.reduce { a, b -> a + b })
        val openMid = lip.mouthAt((210L + 100) * SR / 1000).open
        val closedGap = lip.mouthAt((210L + 150 + 55) * SR / 1000).open
        println("음절 가운데 $openMid, 음절 사이 $closedGap")
        assertTrue(openMid > 0.6f, "$openMid")
        assertTrue(closedGap < openMid * 0.5f, "$closedGap")
    }

    @Test
    fun `중간 크기 소리에서도 입이 절반 넘게 열린다`() {
        val lip = LipSync(profile)
        lip.push(vowel(Vowel.Aa, 300, 120.0, 0.08f))
        val m = lip.mouthAt(200L * SR / 1000)
        assertTrue(m.open > 0.5f, "$m")
    }

    @Test
    fun `침묵이면 입을 닫는다`() {
        val lip = LipSync(profile)
        lip.push(vowel(Vowel.Aa, 200, 120.0, 0.5f) + FloatArray(SR * 300 / 1000))
        assertTrue(lip.mouthAt(150L * SR / 1000).open > 0.4f)
        assertTrue(lip.mouthAt(480L * SR / 1000).open < 0.05f, "${lip.mouthAt(480L * SR / 1000)}")
    }

    @Test
    fun `소리가 나고 60ms 안에 입이 열린다`() {
        val lip = LipSync(profile)
        lip.push(FloatArray(SR / 10) + vowel(Vowel.Oh, 300, 120.0, 0.5f))
        val t = (0..400).first { lip.mouthAt((100L + it) * SR / 1000).open > 0.3f }
        println("열리기까지 ${t}ms")
        assertTrue(t <= 60, "$t ms")
    }

    @Test
    fun `다섯 값의 합은 1 을 넘지 않는다`() {
        val lip = LipSync(profile)
        val loud = Vowel.entries.map { vowel(it, 150, 130.0, 1f) }.reduce { a, b -> a + b }
        lip.push(loud)
        for (ms in 0 until 750 step 5) assertTrue(lip.mouthAt(ms.toLong() * SR / 1000).open <= 1.0001f)
    }

    @Test
    fun `조각으로 나눠 넣어도 결과가 같다`() {
        val s = Vowel.entries.map { vowel(it, 120, 120.0, 0.4f) }.reduce { a, b -> a + b }
        val whole = LipSync(profile).apply { push(s) }
        val parts = LipSync(profile)
        s.toList().chunked(960).forEach { parts.push(it.toFloatArray()) }
        for (ms in 0 until 600 step 10) assertEquals(whole.mouthAt(ms.toLong() * SR / 1000), parts.mouthAt(ms.toLong() * SR / 1000))
    }

    @Test
    fun `16bit PCM 바이트를 받는다`() {
        val s = vowel(Vowel.Aa, 200, 120.0, 0.5f)
        val b = ByteArray(s.size * 2)
        for (i in s.indices) {
            val v = (s[i] * 32767).toInt()
            b[2 * i] = v.toByte()
            b[2 * i + 1] = (v shr 8).toByte()
        }
        val lip = LipSync(profile).apply { push(b) }
        assertTrue(lip.mouthAt(150L * SR / 1000).aa > 0.3f)
    }

    /**
     * 재생보다 늦지 않게 분석하는지 본다. 기준은 1초 소리에 250ms(코어 하나의 4분의 1)다.
     * iOS 시뮬레이터 디버그 빌드는 다른 컴파일과 같이 돌 때 75ms 까지 늘어서, 그보다 넉넉하게 잡았다.
     */
    @Test
    fun `1초 소리를 재생보다 빨리 분석한다`() {
        val s = Vowel.entries.map { vowel(it, 200, 120.0, 0.4f) }.reduce { a, b -> a + b }
        repeat(5) { LipSync(profile).push(s) }
        val mark = TimeSource.Monotonic.markNow()
        repeat(20) { LipSync(profile).push(s) }
        val ms = mark.elapsedNow().inWholeMicroseconds / 1000.0 / 20
        println("1초 분석 ${ms}ms")
        assertTrue(ms < 250, "$ms ms")
    }
}
