package io.github.nosorae.aiopic.engine.talk

import io.github.nosorae.aiopic.libs.duplexaudio.api.DuplexAudio
import io.github.nosorae.aiopic.libs.duplexaudio.api.MicChunk
import io.github.nosorae.aiopic.libs.livegemini.LiveEvent
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** 서버 대역. [server] 로 받은 일을 넣고 [close] 로 연결을 끝낸다. */
class FakeTalkLink : TalkLink {
    private val events = Channel<LiveEvent>(Channel.UNLIMITED)
    val instructions = mutableListOf<String>()
    val sent = mutableListOf<ByteArray>()
    var completed = false

    override fun connect(instruction: String): Flow<LiveEvent> {
        instructions += instruction
        return events.consumeAsFlow()
    }

    fun server(vararg event: LiveEvent) = event.forEach { events.trySend(it) }

    fun close() = events.close()

    override suspend fun sendAudio(pcm: ByteArray) {
        sent += pcm
    }

    override suspend fun complete() {
        completed = true
    }
}

class FakeAudio : DuplexAudio {
    private val spoken = Channel<ByteArray>(Channel.UNLIMITED)
    val queued = mutableListOf<ByteArray>()

    override val mic: Flow<MicChunk> = flow { emitAll(spoken.receiveAsFlow().map(::MicChunk)) }
    override val micLevel = MutableStateFlow(0f)
    override val playbackLevel = MutableStateFlow(0f)

    fun say(vararg pcm: ByteArray) = pcm.forEach { spoken.trySend(it) }

    override fun play(pcm: ByteArray) {
        queued += pcm
    }

    override fun flush() = queued.clear()
}

class FakeWishes(var text: String = DEFAULT_WISHES) : WishesStore {
    override suspend fun wishes() = text

    override suspend fun saveWishes(text: String) {
        this.text = text
    }
}

/** 테스트 스케줄러의 가상 시간을 따라가는 시계. */
class TestClock(private val start: Instant, private val elapsed: () -> Duration) : Clock {
    override fun now(): Instant = start + elapsed()
}

/** 40ms 조각. 모든 표본이 최대값인 말소리와 무음. */
val LOUD = ByteArray(DuplexAudio.MIC_CHUNK_BYTES) { if (it % 2 == 0) 0xFF.toByte() else 0x7F }
val SILENT = ByteArray(DuplexAudio.MIC_CHUNK_BYTES)

/** 원어민 소리 1초. 들리는 크기(진폭 4096)의 사각파다. */
val MODEL_SECOND = ByteArray(DuplexAudio.PLAYBACK_SAMPLE_RATE * 2) { i -> if (i % 2 == 1) (if (i / 200 % 2 == 0) 0x10 else -0x10).toByte() else 0 }

/** 원어민이 말하지 않을 때도 오는 무음 1초. duplex 는 말이 없어도 조각을 보낸다. */
val MODEL_SILENT_SECOND = ByteArray(DuplexAudio.PLAYBACK_SAMPLE_RATE * 2)
