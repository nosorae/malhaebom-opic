package io.github.nosorae.aiopic.libs.lipsync.api

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * `say` 영어 음성으로 만든 모음 녹음(scripts/lipsync/make_vowel_clips.py)으로 [EnglishVowels] 를 검사한다.
 * `UPDATE_VOWELS=1` 로 돌리면 기준값 목소리의 녹음으로 calibrate 를 돌려 EnglishVowels.kt 를 다시 쓴다.
 * 다시 쓴 첫 실행은 옛 값과 견줘 실패하고, 한 번 더 돌리면 통과한다. 경로는 Gradle 이 모듈 폴더에서 돌린다고 본다.
 */
class RecordedVowelsTest {
    private val dir = File("src/androidHostTest/fixtures/vowels")
    private val names = mapOf("aa" to Vowel.Aa, "ih" to Vowel.Ih, "ou" to Vowel.Ou, "ee" to Vowel.Ee, "oh" to Vowel.Oh)

    /** 목소리 이름, 모음, 표본. */
    private fun clips(voices: List<String>) = voices.flatMap { voice -> names.map { (n, v) -> Triple(voice, v, read(File(dir, "${voice}_$n.wav"))) } }

    private fun read(f: File): FloatArray {
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        var at = 12
        while (String(b.array(), at, 4) != "data") at += 8 + b.getInt(at + 4)
        val n = b.getInt(at + 4) / 2
        return FloatArray(n) { b.getShort(at + 8 + 2 * it) / 32768f }
    }

    /**
     * 한 목소리의 다섯 모음을 쉼(100ms)을 두고 이어 말한 것처럼 두 번 넣고, 두 번째 차례의 모음 가운데에서 가장 크게 열린 모음을 본다.
     * 첫 차례는 LipSync 가 처음 듣는 목소리의 평균을 따라가는 시간이다. 원어민은 대화 내내 한 목소리라 실제로도 이렇다.
     */
    private fun heard(clips: List<Pair<Vowel, FloatArray>>): List<Pair<Vowel, Vowel>> {
        val gap = FloatArray(2400)
        val lip = LipSync(EnglishVowels)
        var at = 0L
        val middles = mutableListOf<Pair<Vowel, Long>>()
        repeat(2) { round ->
            for ((v, s) in clips) {
                lip.push(s + gap)
                if (round == 1) middles += v to at + s.size / 2 + 1200
                at += s.size + gap.size
            }
        }
        // 입 크기는 모음마다 턱 벌림(JAW)을 곱한 값이라 그것을 나눠야 어느 모음으로 들었는지 나온다
        return middles.map { (v, t) -> v to lip.mouthAt(t).let { m -> Vowel.entries.maxBy { m[it] / LipSync.JAW[it.ordinal] } } }
    }

    private fun accuracy(voices: List<String>): Double {
        val results =
            clips(voices).groupBy { it.first }.flatMap { (voice, list) ->
                heard(list.map { it.second to it.third }).onEach { (v, got) -> if (got != v) println("틀림: $voice $v -> $got") }
            }
        return results.count { (v, got) -> v == got }.toDouble() / results.size
    }

    @Test
    fun `기준값을 만든 목소리의 모음을 맞힌다`() {
        val a = accuracy(TRAINING)
        println("기준값 목소리 정확도 $a")
        assertTrue(a >= 0.9, "$a")
    }

    @Test
    fun `기준값에 쓰지 않은 목소리의 모음도 맞힌다`() {
        val a = accuracy(HELD_OUT)
        println("새 목소리 정확도 $a")
        assertTrue(a >= 0.9, "$a")
    }

    /** 아를 2초 끌어 목소리 평균이 아 쪽으로 끌린 뒤에도, 다음 모음을 아로 듣지 않는다. 이웃 모음(에와 이)끼리 헷갈리는 것은 앞 테스트가 본다. */
    @Test
    fun `한 모음을 길게 끈 뒤에도 다음 모음이 그 모음으로 무너지지 않는다`() {
        for (voice in HELD_OUT) {
            val clips = clips(listOf(voice)).associate { it.second to it.third }
            val aa = clips.getValue(Vowel.Aa)
            for (next in listOf(Vowel.Ih, Vowel.Ou, Vowel.Ee)) {
                val lip = LipSync(EnglishVowels)
                repeat(10) { lip.push(aa) }
                val s = clips.getValue(next)
                lip.push(s)
                val m = lip.mouthAt(10L * aa.size + s.size / 2 + 1200)
                val got = Vowel.entries.maxBy { m[it] / LipSync.JAW[it.ordinal] }
                assertTrue(got != Vowel.Aa, "$voice: 아를 끈 뒤 $next 를 아로 들었다")
            }
        }
    }

    @Test
    fun `앱의 기준값은 녹음으로 calibrate 한 값과 같다`() {
        val profile = calibrate(clips(TRAINING).groupBy({ it.second }, { it.third }))
        if (System.getenv("UPDATE_VOWELS") != null) write(profile)
        fun same(a: FloatArray, b: FloatArray) = a.size == b.size && a.zip(b).all { (x, y) -> abs(x - y) < 1e-3f }
        for (v in Vowel.entries) {
            val want = profile.templates.getValue(v)
            val have = EnglishVowels.templates.getValue(v)
            assertTrue(want.size == have.size && want.zip(have).all { (a, b) -> same(a, b) }, "$v 기준값이 녹음과 다르다. UPDATE_VOWELS=1 로 다시 만든다")
        }
        assertTrue(same(profile.mean, EnglishVowels.mean), "평균이 녹음과 다르다. UPDATE_VOWELS=1 로 다시 만든다")
    }

    private fun write(profile: VowelProfile) {
        val body =
            Vowel.entries.joinToString(",\n") { v ->
                val list = profile.templates.getValue(v).joinToString(",\n") { t -> "            floatArrayOf(${t.joinToString { "${it}f" }})" }
                "        Vowel.$v to\n            listOf(\n$list,\n            )"
            }
        File("src/commonMain/kotlin/io/github/nosorae/aiopic/libs/lipsync/api/EnglishVowels.kt").writeText(
            """
            |package io.github.nosorae.aiopic.libs.lipsync.api
            |
            |// 이 파일은 RecordedVowelsTest 가 만든다. 손으로 고치지 않는다.
            |// 다시 만들기: python3 scripts/lipsync/make_vowel_clips.py 뒤에 UPDATE_VOWELS=1 ./gradlew :libs:lipsync:testAndroidHostTest
            |
            |/**
            | * macOS `say` 영어 목소리 ${TRAINING.size}개(${TRAINING.joinToString()})의 모음 녹음으로 calibrate 한 기준값.
            | * 목소리마다 자기 평균을 뺀 값이 하나씩이다. 마지막 배열은 그 목소리들의 평균이다.
            | */
            |public val EnglishVowels: VowelProfile =
            |    VowelProfile(
            |        mapOf(
            |$body,
            |        ),
            |        floatArrayOf(${profile.mean.joinToString { "${it}f" }}),
            |    )
            |
            """.trimMargin(),
        )
    }

    private companion object {
        /** 남녀, 미국, 영국, 호주, 인도 억양을 섞었다. */
        val TRAINING = listOf("samantha", "kathy", "daniel", "fred", "ralph", "karen", "rishi")
        val HELD_OUT = listOf("junior", "moira", "tessa", "aman")
    }
}
