package io.github.nosorae.aiopic.libs.livegemini

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class DuplexSessionTest {
    private val config = DuplexConfig(model = "test-duplex", systemInstruction = "Be a friend.", voice = "Fola")
    private val sockets = mutableListOf<FakeSocket>()
    private val bodies = mutableListOf<String>()
    private var created: suspend () -> String = { """{"id":"i-1"}""" }
    private val session = DuplexSession(
        create = { key, body ->
            check(key == "test-key")
            bodies += body
            created()
        },
        open = { FakeSocket().also { sockets += it } },
    )

    private suspend fun TestScope.collect(block: suspend () -> Unit): List<LiveEvent> {
        val events = mutableListOf<LiveEvent>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { session.connect("test-key", config).collect { events += it } }
        block()
        job.cancelAndJoin()
        return events
    }

    private fun FakeSocket.json(index: Int): JsonObject = Json.parseToJsonElement(sent[index]).jsonObject

    private fun FakeSocket.connected() = server("""{"event_type":"interaction.connected"}""")

    @Test
    fun `만들기 요청은 store false 와 지시와 음성과 16kHz 입력을 담는다`() = runTest {
        collect { }

        assertEquals(
            Json.parseToJsonElement(
                """
                {"model":"test-duplex","store":false,"system_instruction":"Be a friend.",
                 "generation_config":{"thinking_level":"low","speech_config":[{"voice":"Fola","language":"en-US"}],
                 "audio_config":{"input_stream":"audio/pcm;rate=16000"}}}
                """,
            ),
            Json.parseToJsonElement(bodies.single()),
        )
    }

    @Test
    fun `받은 id 로 interaction connect 를 보내고 connected 를 받으면 연결됨을 낸다 F21_1`() = runTest {
        val events = collect { sockets.single().connected() }

        assertEquals("""{"event_type":"interaction.connect","id":"i-1"}""", sockets.single().sent[0])
        assertEquals(LiveEvent.Connected, events.single())
    }

    @Test
    fun `만들기가 실패하면 상태를 담아 실패로 끝낸다`() = runTest {
        created = { throw LiveConnectException(429, "quota") }

        val events = collect { }

        assertEquals(LiveEvent.Failed(429, "quota"), events.single())
    }

    @Test
    fun `마이크 소리는 100ms 조각으로 모아 base64 로 보낸다`() = runTest {
        collect {
            sockets.single().connected()
            session.sendAudio(ByteArray(2_000) { 1 })
            session.sendAudio(ByteArray(2_000) { 2 })
        }

        val audio = sockets.single().sent.drop(1).map { Json.parseToJsonElement(it).jsonObject }
        assertEquals(1, audio.size)
        assertEquals("input.audio.append", audio[0]["event_type"]!!.jsonPrimitive.content)
        assertContentEquals(ByteArray(2_000) { 1 } + ByteArray(1_200) { 2 }, Base64.decode(audio[0]["data"]!!.jsonPrimitive.content))
    }

    @Test
    fun `연결 전에 보낸 소리는 버린다`() = runTest {
        collect { session.sendAudio(ByteArray(3_200)) }

        assertEquals(1, sockets.single().sent.size)
    }

    @Test
    fun `출력 소리를 오디오 조각으로 낸다`() = runTest {
        val events = collect {
            sockets.single().connected()
            sockets.single().server("""{"event_type":"output.audio.append","mime_type":"audio/pcm;rate=24000","data":"${Base64.encode(byteArrayOf(1, 2, 3, 4))}"}""")
        }

        assertContentEquals(byteArrayOf(1, 2, 3, 4), assertIs<LiveEvent.AudioChunk>(events[1]).pcm)
    }

    @Test
    fun `interim 자막은 진행 중 자막으로 final 자막은 말한 쪽대로 낸다`() = runTest {
        val events = collect {
            val socket = sockets.single()
            socket.connected()
            socket.server("""{"event_type":"output.transcript.start","transcript_id":"t1","source":"user"}""")
            socket.server("""{"event_type":"output.transcript.delta","transcript_id":"t1","source":"user","transcription_type":"interim","text":"I go"}""")
            socket.server("""{"event_type":"output.transcript.delta","transcript_id":"t1","source":"user","transcription_type":"final","text":"I went home"}""")
            socket.server("""{"event_type":"output.transcript.delta","transcript_id":"t2","source":"model","transcription_type":"interim","text":"Ni"}""")
            socket.server("""{"event_type":"output.transcript.delta","transcript_id":"t2","source":"model","transcription_type":"final","text":"Nice!"}""")
        }

        assertEquals(
            listOf(
                LiveEvent.Connected,
                LiveEvent.InterimTranscript(fromUser = true, text = "I go"),
                LiveEvent.InputTranscript("I went home"),
                LiveEvent.InterimTranscript(fromUser = false, text = "Ni"),
                LiveEvent.OutputTranscript("Nice!"),
            ),
            events,
        )
    }

    @Test
    fun `자막 stop 은 source 가 없어도 start 에서 본 쪽으로 줄 끝을 낸다`() = runTest {
        val events = collect {
            val socket = sockets.single()
            socket.connected()
            socket.server("""{"event_type":"output.transcript.start","transcript_id":"t1","source":"user"}""")
            socket.server("""{"event_type":"output.transcript.stop","transcript_id":"t1"}""")
        }

        assertEquals(LiveEvent.TranscriptDone(fromUser = true), events.last())
    }

    @Test
    fun `다시 이어 달라는 요청 뒤 닫히면 같은 id 로 다시 붙고 이어짐을 낸다 F21_6`() = runTest {
        val events = collect {
            sockets[0].connected()
            sockets[0].server("""{"event_type":"interaction.requires_reconnection"}""")
            sockets[0].serverClose(1000, "")
            sockets[1].connected()
        }

        assertEquals("""{"event_type":"interaction.connect","id":"i-1"}""", sockets[1].sent[0])
        assertEquals(listOf(LiveEvent.Connected, LiveEvent.Resumed), events)
    }

    @Test
    fun `망이 끊기면 같은 id 로 세 번까지 다시 붙고 그래도 안 되면 끊김으로 끝낸다 F21_6`() = runTest {
        val events = mutableListOf<LiveEvent>()
        val job = launch { session.connect("test-key", config).collect { events += it } }
        repeat(4) {
            advanceUntilIdle()
            sockets.last().serverClose(1006, "network")
        }
        advanceUntilIdle()

        assertEquals(4, sockets.size)
        assertEquals(1, bodies.size)
        assertEquals(LiveEvent.Disconnected(1006, "network"), events.single())
        job.cancelAndJoin()
    }

    @Test
    fun `다시 붙어 연결되면 끊긴 횟수를 처음부터 센다 F21_6`() = runTest {
        val events = mutableListOf<LiveEvent>()
        val job = launch { session.connect("test-key", config).collect { events += it } }
        repeat(3) {
            advanceUntilIdle()
            sockets.last().serverClose(1006, "network")
        }
        advanceUntilIdle()
        sockets.last().connected()
        repeat(3) {
            advanceUntilIdle()
            sockets.last().serverClose(1006, "network")
        }
        advanceUntilIdle()

        assertEquals(listOf<LiveEvent>(LiveEvent.Connected), events)
        assertEquals(7, sockets.size)
        job.cancelAndJoin()
    }

    @Test
    fun `다시 이어 달라는 요청은 끊김으로 세지 않지만 붙기 전이면 센다 F21_6`() = runTest {
        val events = mutableListOf<LiveEvent>()
        val job = launch { session.connect("test-key", config).collect { events += it } }
        advanceUntilIdle()
        repeat(4) {
            sockets.last().connected()
            sockets.last().server("""{"event_type":"interaction.requires_reconnection"}""")
            sockets.last().serverClose(1000, "")
            advanceUntilIdle()
        }
        repeat(4) {
            sockets.last().server("""{"event_type":"interaction.requires_reconnection"}""")
            sockets.last().serverClose(1000, "")
            advanceUntilIdle()
        }

        assertEquals(LiveEvent.Disconnected(1000, ""), events.last())
        assertEquals(8, sockets.size)
        job.cancelAndJoin()
    }

    @Test
    fun `연결이 끊기면 모으던 소리를 다음 연결에 붙이지 않는다`() = runTest {
        collect {
            sockets[0].connected()
            session.sendAudio(ByteArray(2_000) { 1 })
            sockets[0].server("""{"event_type":"interaction.requires_reconnection"}""")
            sockets[0].serverClose(1000, "")
            sockets[1].connected()
            session.sendAudio(ByteArray(3_200) { 2 })
        }

        val data = Json.parseToJsonElement(sockets[1].sent.last()).jsonObject["data"]!!.jsonPrimitive.content
        assertContentEquals(ByteArray(3_200) { 2 }, Base64.decode(data))
    }

    @Test
    fun `큰 소리 하나는 100ms 조각 여럿으로 나누고 남은 것은 모은다`() = runTest {
        collect {
            sockets.single().connected()
            session.sendAudio(ByteArray(7_000))
        }

        assertEquals(3, sockets.single().sent.size)
    }

    @Test
    fun `소켓을 열 때 키나 한도로 거절되면 다시 붙지 않고 상태를 담아 실패로 끝낸다 F21_12`() = runTest {
        val refused = DuplexSession(create = { _, _ -> """{"id":"i-1"}""" }, open = { throw LiveConnectException(429, "quota") })
        val events = mutableListOf<LiveEvent>()

        refused.connect("test-key", config).collect { events += it }

        assertEquals(listOf<LiveEvent>(LiveEvent.Failed(429, "quota")), events)
    }

    @Test
    fun `끝내기는 interaction complete 를 보내고 completed 를 받으면 흐름이 끝난다`() = runTest {
        val events = collect {
            sockets.single().connected()
            session.complete()
            sockets.single().server("""{"event_type":"interaction.completed"}""")
        }

        assertEquals("""{"event_type":"interaction.complete"}""", sockets.single().sent.last())
        assertEquals(LiveEvent.Disconnected(1000, "completed"), events.last())
        assertEquals(1, sockets.size)
    }

    @Test
    fun `error 를 받으면 메시지를 담아 실패로 끝낸다`() = runTest {
        val events = collect {
            sockets.single().connected()
            sockets.single().server("""{"event_type":"error","error":{"code":"RESOURCE_EXHAUSTED","message":"quota"}}""")
        }

        assertEquals(LiveEvent.Failed(null, "quota"), events.last())
    }

    @Test
    fun `만들기 요청은 키를 헤더로만 보낸다`() = runTest {
        var url = ""
        var key: String? = null
        var body = ""
        val http = HttpClient(
            MockEngine { request ->
                url = request.url.toString()
                key = request.headers["x-goog-api-key"]
                body = (request.body as TextContent).text
                respond("""{"id":"i-9"}""")
            },
        )

        val response = ktorCreateInteraction(http)("test-key", """{"model":"m"}""")

        assertEquals("https://generativelanguage.googleapis.com/v1beta/interactions", url)
        assertEquals("test-key", key)
        assertEquals("""{"model":"m"}""", body)
        assertEquals("""{"id":"i-9"}""", response)
    }

    @Test
    fun `만들기 요청이 실패하면 HTTP 상태를 담아 던진다`() = runTest {
        val http = HttpClient(MockEngine { respond("quota", HttpStatusCode.TooManyRequests) })

        val error = assertFailsWith<LiveConnectException> { ktorCreateInteraction(http)("test-key", "{}") }

        assertEquals(429, error.status)
    }
}
