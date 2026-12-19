package io.github.nosorae.aiopic.engine.aigemini

import io.github.nosorae.aiopic.engine.answer.model.ModelInfo
import io.github.nosorae.aiopic.engine.answer.port.AnalysisResult
import io.github.nosorae.aiopic.engine.answer.port.SavedResponses
import io.github.nosorae.aiopic.engine.session.model.AnalysisError
import io.github.nosorae.aiopic.engine.talk.Mistake
import io.github.nosorae.aiopic.engine.talk.MistakeDraft
import io.github.nosorae.aiopic.engine.talk.TalkLine
import io.github.nosorae.aiopic.engine.talk.TalkWrap
import io.github.nosorae.aiopic.engine.talk.TalkWriter
import io.github.nosorae.aiopic.libs.llmgemini.GeminiClient
import io.github.nosorae.aiopic.libs.llmgemini.api.LlmRequest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * 대화 정리(F25.1). 대화 전문, 지금 기억하는 사실, 실수 목록을 Gemini `generateContent` 한 번에 보내 새 사실, 새 실수,
 * 맞게 쓴 실수 id, 다시 틀린 실수 id 를 받는다. 모델은 [model] 이다. 응답을 읽을 수 없으면 한 번 다시 요청한다.
 * 분석 작업이 [SavedResponses] 를 문맥에 넣어 주면 받은 원문을 남기고, 남은 원문이 있으면 보내지 않고 다시 해석한다.
 * 목록에 없는 실수 id 는 버린다. 틀린 문장이 전문에 있는지는 엔진이 본다.
 */
class GeminiTalkWriter(
    private val client: GeminiClient,
    private val apiKey: suspend () -> String?,
    private val model: suspend () -> ModelInfo,
) : TalkWriter {
    override suspend fun write(lines: List<TalkLine>, facts: List<String>, mistakes: List<Mistake>): AnalysisResult<TalkWrap> {
        val saved = currentCoroutineContext()[SavedResponses]
        val request = LlmRequest(apiKey = apiKey() ?: return AnalysisResult.Failed(AnalysisError.InvalidKey), model = model().id, prompt = prompt(lines, facts, mistakes), responseSchema = SCHEMA)
        val ids = mistakes.map { it.id }.toSet()
        repeat(2) {
            val text = saved?.take(STAGE) ?: when (val result = client.generate(request).toAnalysis()) {
                is AnalysisResult.Success -> result.value.also { saved?.save(STAGE, it) }
                is AnalysisResult.Failed -> return result
                is AnalysisResult.Unscorable -> return result
            }
            val wire = text.decodeOrNull(WrapWire.serializer()) ?: return@repeat
            return AnalysisResult.Success(
                TalkWrap(
                    facts = wire.newFacts,
                    mistakes = wire.newMistakes.map { MistakeDraft(it.said, it.better, it.note) },
                    correctIds = wire.correctIds.filter { it in ids }.toSet(),
                    wrongIds = wire.wrongIds.filter { it in ids }.toSet(),
                ),
            )
        }
        return AnalysisResult.Failed(AnalysisError.Rejected)
    }

    private fun prompt(lines: List<TalkLine>, facts: List<String>, mistakes: List<Mistake>) = INSTRUCTION +
        "Known facts:\n" + facts.joinToString("\n") { "- $it" }.ifEmpty { "(none)" } +
        "\n\nKnown mistakes:\n" + mistakes.joinToString("\n") { "id ${it.id}: said \"${it.said}\", better \"${it.better}\"" }.ifEmpty { "(none)" } +
        "\n\nTranscript:\n" + lines.joinToString("\n") { "${if (it.fromUser) "user" else "partner"}: ${it.text.trim()}" }

    private companion object {
        /** [SavedResponses] 의 단계 이름. */
        const val STAGE = "talk"

        /** 정리 지시. 사실은 사용자 자신에 대한 것만, 실수는 틀린 곳만 최소로 고치게 한다(F22.2, F23.1). 한국어로 말한 줄과 어색한 영어도 실수로 남긴다(#401). */
        val INSTRUCTION = """
            You review one English voice conversation between a Korean learner ("user:") and a native English-speaking friend ("partner:").

            Return:
            - newFacts: short English facts about the user that the partner should remember next time, such as their job, family, hobbies or plans. One fact per item, at most 12 words. Only facts the user said about themselves. Skip facts already in Known facts.
            - newMistakes: things the user should learn to say in English. said is always copied character for character from one user line, Korean included.
              - English lines with an error or an awkward or unnatural expression: better fixes only that part and keeps every other word.
              - Lines spoken fully or partly in Korean: said is the line or its Korean part, and better is natural spoken English for what the user meant. For example said "음, 면접 준비했어." gives better "I prepared for an interview."
              - note is one short Korean sentence explaining the fix.
              - Skip filler-only lines such as "음" or "Oh,", sentences that are already natural, and mistakes already in Known mistakes.
            - correctIds: ids of Known mistakes the user said correctly in this conversation.
            - wrongIds: ids of Known mistakes the user got wrong again in this conversation.

            If there is nothing for a field, return an empty list.

        """.trimIndent() + "\n"

        /** [WrapWire] 의 구조화 출력 스키마. */
        val SCHEMA = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("newFacts") {
                    put("type", "array")
                    putJsonObject("items") { put("type", "string") }
                }
                putJsonObject("newMistakes") {
                    put("type", "array")
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") { listOf("said", "better", "note").forEach { putJsonObject(it) { put("type", "string") } } }
                        putJsonArray("required") { listOf("said", "better", "note").forEach(::add) }
                    }
                }
                listOf("correctIds", "wrongIds").forEach {
                    putJsonObject(it) {
                        put("type", "array")
                        putJsonObject("items") { put("type", "integer") }
                    }
                }
            }
            putJsonArray("required") { listOf("newFacts", "newMistakes", "correctIds", "wrongIds").forEach(::add) }
        }.toString()
    }
}

/** 정리 응답의 JSON 모양. */
@Serializable
private class WrapWire(val newFacts: List<String> = emptyList(), val newMistakes: List<MistakeWire> = emptyList(), val correctIds: List<Long> = emptyList(), val wrongIds: List<Long> = emptyList())

@Serializable
private class MistakeWire(val said: String, val better: String, val note: String = "")
