package io.github.nosorae.aiopic.libs.livegemini

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.io.encoding.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** duplex 대화 하나의 설정. 지시는 연결 중에 바꿀 수 없어서 만들 때 다 넣는다. */
public data class DuplexConfig(val model: String, val systemInstruction: String, val voice: String, val language: String = "en-US")

/**
 * duplex 모델(`gemini-live-duplex-1`)과의 대화 하나(Live Interactions). 만들기 요청으로 id 를 받고 WebSocket 으로 그 id 에 붙는다.
 * 받은 것은 [LiveEvent] 로 바꿔 낸다. 서버가 다시 이어 달라고 하면 같은 id 로 다시 붙고, 망이 끊기면 [MAX_DROPS] 번까지 다시 붙는다.
 * duplex 는 말을 끊었다는 신호가 없어서 [LiveEvent.Interrupted] 를 내지 않는다. 한 번에 한 곳에서만 모으고, [sendAudio] 도 한 코루틴에서만 부른다.
 */
public class DuplexSession(
    /** 만들기 요청 본문을 보내고 응답 본문을 돌려준다. 실패하면 [LiveConnectException] 을 던진다. */
    private val create: suspend (apiKey: String, body: String) -> String = ktorCreateInteraction(),
    private val open: suspend (apiKey: String) -> LiveSocket = { apiKey -> openKtorSocket(liveHttp, LIVE_URL, mapOf(KEY_HEADER to apiKey)) },
    private val retryDelay: Duration = 1.seconds,
) {
    private val ready = MutableStateFlow<LiveSocket?>(null)

    /** 아직 [CHUNK_BYTES] 를 채우지 못한 마이크 소리. */
    private var pending = ByteArray(0)

    /**
     * 모으기를 멈추면 연결을 닫는다. 끝나는 이벤트는 [LiveEvent.Disconnected] 와 [LiveEvent.Failed] 다.
     * [complete] 로 끝내면 서버가 `interaction.completed` 를 보낸 뒤 [LiveEvent.Disconnected] 로 끝난다.
     */
    public fun connect(apiKey: String, config: DuplexConfig): Flow<LiveEvent> = channelFlow {
        val id = try {
            Json.parseToJsonElement(create(apiKey, body(config).toString())).jsonObject["id"]!!.jsonPrimitive.content
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            send(LiveEvent.Failed((e as? LiveConnectException)?.status, e.message.orEmpty()))
            return@channelFlow
        }
        var connected = false
        var drops = 0
        while (true) {
            val end = try {
                val socket = open(apiKey)
                try {
                    socket.send(event("interaction.connect") { put("id", id) })
                    read(socket) {
                        send(if (connected) LiveEvent.Resumed else LiveEvent.Connected)
                        connected = true
                        drops = 0
                    }
                } finally {
                    ready.value = null
                    // 끊기기 전에 모으던 소리를 다음 연결의 첫 조각에 붙이지 않는다.
                    pending = ByteArray(0)
                    // 모으기를 멈춰 취소된 뒤에도 닫기 프레임은 보내야 서버가 그 id 의 연결을 바로 놓는다. 한 id 에는 연결이 하나뿐이다.
                    withContext(NonCancellable) { socket.close() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                // 키가 틀리거나 무료 한도를 넘긴 것은 다시 붙어도 같다. 상태를 담아 바로 끝내 화면이 까닭을 보이게 한다.
                val status = (e as? LiveConnectException)?.status
                if (status != null && status in 400..499) return@channelFlow send(LiveEvent.Failed(status, e.message.orEmpty()))
                End.Dropped(LiveEvent.Disconnected(null, e.message.orEmpty()))
            }
            when (end) {
                End.Finished -> return@channelFlow

                End.Reconnect -> Unit

                is End.Dropped -> {
                    if (++drops > MAX_DROPS) return@channelFlow send(end.reason)
                    delay(retryDelay * (1 shl (drops - 1)))
                }
            }
        }
    }

    /** [pcm] 은 16kHz 모노 16비트 리틀엔디언이다. 100ms 조각으로 모아 보낸다. 연결 전과 다시 붙는 동안 보낸 것은 버린다. */
    public suspend fun sendAudio(pcm: ByteArray) {
        val socket = ready.value ?: return run { pending = ByteArray(0) }
        pending += pcm
        while (pending.size >= CHUNK_BYTES) {
            val chunk = pending.copyOf(CHUNK_BYTES)
            pending = pending.copyOfRange(CHUNK_BYTES, pending.size)
            sendOrDrop(socket, event("input.audio.append") { put("data", Base64.encode(chunk)) })
        }
    }

    /** 대화를 끝낸다. 서버가 `interaction.completed` 를 보내면 [connect] 의 흐름이 끝난다. */
    public suspend fun complete() {
        ready.value?.let { sendOrDrop(it, event("interaction.complete") {}) }
    }

    // 끊긴 소켓에 보내다 난 예외는 버린다. 끊김은 받는 쪽이 알린다.
    private suspend fun sendOrDrop(socket: LiveSocket, text: String) {
        try {
            socket.send(text)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
        }
    }

    private sealed interface End {
        data object Finished : End
        data object Reconnect : End
        class Dropped(val reason: LiveEvent.Disconnected) : End
    }

    /** 연결 하나가 끝날 때까지 읽는다. 연결이 끝난 까닭을 돌려준다. */
    private suspend fun ProducerScope<LiveEvent>.read(socket: LiveSocket, onConnected: suspend () -> Unit): End {
        var reconnect = false
        var connected = false
        // stop 에는 source 가 없을 수 있어서 start 와 delta 에서 본 source 를 자막 id 로 기억한다.
        val sources = mutableMapOf<String, String>()
        while (true) {
            val text = socket.receive() ?: break
            // 모양이 다른 메시지 하나는 버리고 다음 메시지를 읽는다.
            val message = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: continue
            val source = message.string("source")?.also { source -> message.string("transcript_id")?.let { sources[it] = source } }
                ?: message.string("transcript_id")?.let(sources::get)
            when (message.string("event_type")) {
                "interaction.connected" -> {
                    connected = true
                    ready.value = socket
                    onConnected()
                }

                "output.audio.append" -> message.string("data")?.let { runCatching { Base64.decode(it) }.getOrNull() }?.let { send(LiveEvent.AudioChunk(it)) }

                "output.transcript.delta" -> {
                    val delta = message.string("text")
                    when {
                        message.string("transcription_type") == "interim" -> send(LiveEvent.InterimTranscript(fromUser = source == USER, text = delta.orEmpty()))
                        !delta.isNullOrEmpty() -> send(if (source == USER) LiveEvent.InputTranscript(delta) else LiveEvent.OutputTranscript(delta))
                    }
                }

                "output.transcript.stop" -> send(LiveEvent.TranscriptDone(fromUser = source == USER))

                "interaction.requires_reconnection" -> reconnect = true

                "interaction.completed", "interaction.cancelled" -> {
                    send(LiveEvent.Disconnected(NORMAL_CLOSE, "completed"))
                    return End.Finished
                }

                "error" -> {
                    val error = message["error"] as? JsonObject
                    send(LiveEvent.Failed(null, error?.string("message") ?: error?.string("code").orEmpty()))
                    return End.Finished
                }

                // ponytail: interaction.status_update 의 누적 사용량은 필드 이름이 문서에 없어 버린다(설계 13.2). duplex-trial 에서 실제 메시지를 보고 Usage 로 낸다.
                // 모르는 step.* 와 나머지도 버린다.
                else -> Unit
            }
        }
        // 붙기 전에 다시 이어 달라고 하고 닫으면 끊김으로 센다. 그래야 끝없이 다시 붙지 않는다.
        return if (reconnect && connected) End.Reconnect else End.Dropped(socket.closeReason ?: LiveEvent.Disconnected(null, ""))
    }

    internal fun body(config: DuplexConfig) = buildJsonObject {
        put("model", config.model)
        // duplex 는 서버에 대화를 남기지 않는 것만 받는다.
        put("store", false)
        put("system_instruction", config.systemInstruction)
        putJsonObject("generation_config") {
            // 생각을 줄여 첫 말이 빨리 나오게 한다. minimal 은 duplex 가 받지 않는다.
            put("thinking_level", "low")
            putJsonArray("speech_config") {
                addJsonObject {
                    put("voice", config.voice)
                    put("language", config.language)
                }
            }
            putJsonObject("audio_config") { put("input_stream", "audio/pcm;rate=16000") }
        }
    }

    private fun event(type: String, body: JsonObjectBuilder.() -> Unit) = buildJsonObject {
        put("event_type", type)
        body()
    }.toString()

    internal companion object {
        const val LIVE_URL = "wss://generativelanguage.googleapis.com/v1beta/interactions/live"
        const val CREATE_URL = "https://generativelanguage.googleapis.com/v1beta/interactions"
        const val KEY_HEADER = "x-goog-api-key"

        /** 100ms. 16kHz 16비트 모노다. */
        const val CHUNK_BYTES = 3_200

        /** 망이 끊겼을 때 다시 붙는 횟수. 서버가 이어 달라고 한 다시 붙기는 세지 않는다. */
        const val MAX_DROPS = 3
        const val NORMAL_CLOSE = 1000
        const val USER = "user"
    }
}

/** Ktor 로 만들기 요청을 보낸다. 키는 헤더로만 보내고 주소나 예외 글에 싣지 않는다. */
public fun ktorCreateInteraction(http: HttpClient = liveHttp): suspend (String, String) -> String = { apiKey, body ->
    val response = http.post(DuplexSession.CREATE_URL) {
        header(DuplexSession.KEY_HEADER, apiKey)
        setBody(TextContent(body, ContentType.Application.Json))
    }
    val text = response.bodyAsText()
    if (!response.status.isSuccess()) throw LiveConnectException(response.status.value, text.take(200))
    text
}

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
