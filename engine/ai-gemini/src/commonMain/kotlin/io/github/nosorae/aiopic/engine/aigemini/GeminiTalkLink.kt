package io.github.nosorae.aiopic.engine.aigemini

import io.github.nosorae.aiopic.engine.talk.TalkLink
import io.github.nosorae.aiopic.libs.livegemini.DuplexConfig
import io.github.nosorae.aiopic.libs.livegemini.DuplexSession
import io.github.nosorae.aiopic.libs.livegemini.LiveEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/**
 * 원어민 대화 연결을 duplex 모델로 연다(F21.1, ADR 0051). [apiKey] 는 사용자가 넣은 키이고 없으면 열지 않고 흐름을 끝낸다.
 * 대화 하나가 [session] 하나를 끝까지 쓴다.
 */
class GeminiTalkLink(
    private val apiKey: suspend () -> String?,
    private val voice: String,
    private val session: DuplexSession = DuplexSession(),
) : TalkLink {
    override fun connect(instruction: String): Flow<LiveEvent> = flow {
        val key = apiKey() ?: return@flow
        emitAll(session.connect(key, DuplexConfig(GeminiModels.duplexModel.id, instruction, voice)))
    }

    override suspend fun sendAudio(pcm: ByteArray) = session.sendAudio(pcm)

    override suspend fun complete() = session.complete()
}
