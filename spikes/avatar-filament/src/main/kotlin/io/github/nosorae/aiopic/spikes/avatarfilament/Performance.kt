package io.github.nosorae.aiopic.spikes.avatarfilament

import android.content.res.AssetManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import io.github.nosorae.aiopic.libs.lipsync.api.AvatarState
import io.github.nosorae.aiopic.libs.lipsync.api.LipSync
import io.github.nosorae.aiopic.libs.lipsync.api.Vowel
import io.github.nosorae.aiopic.libs.lipsync.api.calibrate
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

private const val SR = 24_000

/** 지금 재생 중인 문장. [start] 는 AudioTrack 에 이 문장 앞까지 쓴 프레임 수다. */
class Clip(
    val lipSync: LipSync,
    val start: Long,
    val text: String,
)

/**
 * 원어민 대화를 흉내 낸다. 문장을 말하고, 사용자 말을 듣고, 생각하고, 다시 말한다.
 * 립싱크 분석은 이 스레드에서 문장마다 끝내고 그리는 쪽에 넘긴다. 그리는 쪽이 할 일은 [events] 로 보낸다.
 */
class Performance(
    private val assets: AssetManager,
) : Thread("performance") {
    val events = ConcurrentLinkedQueue<(Director) -> Unit>()

    @Volatile var clip: Clip? = null

    val track: AudioTrack =
        AudioTrack
            .Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(
                AudioFormat
                    .Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SR)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            ).setTransferMode(AudioTrack.MODE_STREAM)
            .build()

    /** 그리는 쪽에서 쓰는 상태 묶음. 한 스레드(메인)에서만 만진다. */
    fun interface Director {
        fun apply(
            state: AvatarState,
            text: String?,
        )
    }

    @Volatile private var running = true

    override fun run() {
        // 실제 원어민 목소리 기준값은 나중 일이다. 지금은 테스트처럼 합성 모음으로 맞춘다.
        val profile = calibrate(Vowel.entries.associateWith { v -> listOf(110.0, 140.0).map { vowel(v, 400, it) } })
        val lines = (1..5).map { i -> read("line$i.pcm") to String(read("line$i.txt")).trim() }
        var written = 0L
        track.play()
        val script =
            listOf(
                Speak(0),
                Wait(AvatarState.Listening, 3.5),
                Wait(AvatarState.Thinking, 1.5),
                Speak(1),
                Wait(AvatarState.Listening, 3.0),
                Speak(2),
                Wait(AvatarState.Thinking, 1.2),
                Speak(3),
                Wait(AvatarState.Listening, 2.5),
                Speak(4),
                Wait(AvatarState.Listening, 2.0),
            )
        while (running) {
            for (step in script) {
                if (!running) break
                when (step) {
                    is Speak -> {
                        val (pcm, text) = lines[step.line]
                        val lip = LipSync(profile).apply { push(pcm) }
                        clip = Clip(lip, written, text)
                        events += { it.apply(AvatarState.Speaking, text) }
                        track.write(pcm, 0, pcm.size)
                        written += pcm.size / 2
                        while (running && track.playbackHeadPosition.toLong() and 0xFFFFFFFFL < written) sleep(10)
                    }

                    is Wait -> {
                        clip = null
                        events += { it.apply(step.state, null) }
                        sleep((step.seconds * 1000).toLong())
                    }
                }
            }
        }
    }

    fun close() {
        running = false
        interrupt()
        track.stop()
        track.release()
    }

    private fun read(name: String) = assets.open(name).use { it.readBytes() }

    private sealed interface Step

    private class Speak(
        val line: Int,
    ) : Step

    private class Wait(
        val state: AvatarState,
        val seconds: Double,
    ) : Step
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

/** 성대 펄스를 포먼트 공명기 세 개에 통과시킨 모음. */
private fun vowel(
    v: Vowel,
    ms: Int,
    pitch: Double,
): FloatArray {
    val n = SR * ms / 1000
    val rnd = Random(0)
    var x = FloatArray(n)
    var phase = 0.0
    for (i in 0 until n) {
        phase += pitch * (1 + 0.01 * sin(2 * PI * 5 * i / SR)) / SR
        if (phase >= 1) {
            phase -= 1
            x[i] = 1f
        }
        x[i] += (rnd.nextFloat() - 0.5f) * 0.02f
    }
    val (f1, f2, f3) = FORMANTS.getValue(v)
    for ((f, bw) in listOf(f1 to 80.0, f2 to 100.0, f3 to 150.0)) {
        val r = exp(-PI * bw / SR)
        val c = 2 * r * cos(2 * PI * f / SR)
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
