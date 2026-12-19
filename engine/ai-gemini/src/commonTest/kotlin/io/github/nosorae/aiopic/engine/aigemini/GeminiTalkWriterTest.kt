package io.github.nosorae.aiopic.engine.aigemini

import io.github.nosorae.aiopic.engine.answer.port.AnalysisResult
import io.github.nosorae.aiopic.engine.answer.port.SavedResponses
import io.github.nosorae.aiopic.engine.session.model.AnalysisError
import io.github.nosorae.aiopic.engine.talk.Mistake
import io.github.nosorae.aiopic.engine.talk.MistakeDraft
import io.github.nosorae.aiopic.engine.talk.TalkLine
import io.github.nosorae.aiopic.engine.talk.TalkWrap
import io.github.nosorae.aiopic.libs.llmgemini.GeminiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/** 대화 정리(F25.1). 응답 본문은 정리 스키마 모양으로 손으로 쓴 것이고 가짜 클라이언트로만 돈다. */
class GeminiTalkWriterTest {
    private val lines = listOf(TalkLine(false, "How was your weekend?", 1), TalkLine(true, "I go to the beach with my sister.", 2))
    private val known = listOf(Mistake("He go.", "He goes.", "", Instant.fromEpochSeconds(0), "t0", id = 7))
    private val bodies = ArrayDeque<String>()
    private val prompts = mutableListOf<String>()

    private val writer = GeminiTalkWriter(
        client = GeminiClient(
            HttpClient(
                MockEngine { request ->
                    prompts += request.body.toByteArray().decodeToString()
                    respond(bodies.removeFirstOrNull() ?: error("넣어 둔 응답이 없다"), HttpStatusCode.OK)
                },
            ),
        ),
        apiKey = { "test-key" },
        model = { GeminiModels.defaultModel },
    )

    private val raw = """{"newFacts":["Has a sister."],"newMistakes":[{"said":"I go to the beach","better":"I went to the beach","note":"과거형"}],"correctIds":[7,99],"wrongIds":[]}"""

    private fun envelope(text: String) = buildJsonObject {
        putJsonArray("candidates") { addJsonObject { putJsonObject("content") { putJsonArray("parts") { addJsonObject { put("text", text) } } } } }
    }.toString()

    @Test
    fun `F25_1 응답을 새 사실 새 실수 맞게 쓴 실수로 읽고 목록에 없는 id 는 버린다`() = runTest {
        bodies += envelope(raw)

        val result = writer.write(lines, listOf("Lives in Seoul."), known)

        assertEquals(
            AnalysisResult.Success(TalkWrap(listOf("Has a sister."), listOf(MistakeDraft("I go to the beach", "I went to the beach", "과거형")), correctIds = setOf(7))),
            result,
        )
    }

    @Test
    fun `F25_1 요청에 대화 전문과 아는 사실과 실수 id 와 출력 스키마를 싣는다`() = runTest {
        bodies += envelope(raw)

        writer.write(lines, listOf("Lives in Seoul."), known)

        val body = prompts.single()
        assertTrue("user: I go to the beach with my sister." in body && "partner: How was your weekend?" in body)
        assertTrue("Lives in Seoul." in body && "id 7" in body)
        assertTrue("\"schema\"" in body && "\"correctIds\"" in body)
    }

    @Test
    fun `F23_1 정리 지시는 한국어로 말한 줄과 어색한 영어도 실수로 남기게 한다`() = runTest {
        bodies += envelope(raw)

        writer.write(lines, emptyList(), known)

        val body = prompts.single()
        assertTrue("Mixing in Korean is not an error" !in body)
        assertTrue("fully or partly in Korean" in body && "awkward or unnatural" in body)
    }

    @Test
    fun `F25_1 읽을 수 없는 응답은 한 번 다시 요청하고 또 못 읽으면 거절한다`() = runTest {
        bodies += envelope("not json")
        bodies += envelope("{\"newFacts\": [")

        val result = writer.write(lines, emptyList(), known)

        assertEquals(2 to AnalysisResult.Failed(AnalysisError.Rejected), prompts.size to result)
    }

    @Test
    fun `F25_1 저장해 둔 원문이 있으면 보내지 않고 다시 해석한다`() = runTest {
        val saved = SavedResponses({ stage -> raw.takeIf { stage == "talk" } }, { _, _ -> })

        val result = withContext(saved) { writer.write(lines, emptyList(), known) }

        assertEquals(0, prompts.size)
        assertEquals(listOf("Has a sister."), (result as AnalysisResult.Success).value.facts)
    }

    @Test
    fun `F25_1 키가 없으면 보내지 않고 키 오류로 끝낸다`() = runTest {
        val noKey = GeminiTalkWriter(GeminiClient(HttpClient(MockEngine { error("보내면 안 된다") })), { null }, { GeminiModels.defaultModel })

        assertEquals(AnalysisResult.Failed(AnalysisError.InvalidKey), noKey.write(lines, emptyList(), known))
    }
}
