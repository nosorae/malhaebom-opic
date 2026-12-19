package io.github.nosorae.aiopic.engine.aigemini

import io.github.nosorae.aiopic.libs.livegemini.DuplexSession
import io.github.nosorae.aiopic.libs.livegemini.LiveEvent
import io.github.nosorae.aiopic.libs.livegemini.LiveSocket
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 원어민 대화 연결을 duplex 모델로 연다(F21.1). 가짜 만들기 요청과 WebSocket 으로 서버 없이 돈다. */
class GeminiTalkLinkTest {
    private val sockets = mutableListOf<FakeSocket>()
    private val bodies = mutableListOf<String>()
    private var key: String? = "test-key"
    private val link = GeminiTalkLink(
        apiKey = { key },
        voice = "Fola",
        session = DuplexSession(create = { _, body -> """{"id":"i-1"}""".also { bodies += body } }, open = { FakeSocket().also { sockets += it } }),
    )

    @Test
    fun `F21_1 duplex 모델과 지시와 음성으로 대화를 만든다`() = runTest {
        val events = mutableListOf<LiveEvent>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { link.connect("Be a friend.").collect { events += it } }
        sockets.last().server("""{"event_type":"interaction.connected"}""")
        job.cancelAndJoin()

        val body = Json.parseToJsonElement(bodies.single()).jsonObject
        assertEquals("gemini-live-duplex-1", body["model"]!!.jsonPrimitive.content)
        assertEquals("Be a friend.", body["system_instruction"]!!.jsonPrimitive.content)
        assertEquals(listOf<LiveEvent>(LiveEvent.Connected), events)
    }

    @Test
    fun `키가 없으면 연결하지 않고 흐름을 끝낸다`() = runTest {
        key = null

        assertTrue(link.connect("Be a friend.").toList().isEmpty() && bodies.isEmpty())
    }
}

/** 서버 대신 글 프레임을 넣어 주는 WebSocket. */
private class FakeSocket : LiveSocket {
    private val frames = Channel<String>(Channel.UNLIMITED)
    override var closeReason: LiveEvent.Disconnected? = null

    fun server(text: String) {
        frames.trySend(text)
    }

    override suspend fun send(text: String) = Unit

    override suspend fun receive(): String? = frames.receiveCatching().getOrNull()

    override suspend fun close() {
        frames.close()
    }
}
