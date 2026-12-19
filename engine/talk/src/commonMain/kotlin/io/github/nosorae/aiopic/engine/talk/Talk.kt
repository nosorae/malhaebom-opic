package io.github.nosorae.aiopic.engine.talk

import io.github.nosorae.aiopic.libs.livegemini.LiveEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * 원어민과의 duplex 연결 하나(F21.1). 앱이 `libs/live-gemini` 의 DuplexSession 에 사용자 키와 모델을 넣어 감싼다.
 * 흐름이 끝나면 연결이 끝난 것이다. 같은 id 로 다시 붙는 일은 연결이 한다(F21.6).
 */
interface TalkLink {
    fun connect(instruction: String): Flow<LiveEvent>

    /** 16kHz 모노 16비트 PCM. 말이 없어도, 일시정지 중이어도 보낸다(F21.11). */
    suspend fun sendAudio(pcm: ByteArray)

    /** 대화를 끝낸다고 서버에 알린다. */
    suspend fun complete()
}

/**
 * 시험 팩이 넘기는 원어민 지시 재료(F21.3). [base] 는 기본 지시, [keepTalking] 은 멈추지 않고 말하기 규칙(F21.4),
 * [patterns] 는 핵심 패턴 전체(F26.1)다.
 */
class TalkProfile(val base: String, val keepTalking: String, val patterns: List<String> = emptyList())

/** 원어민 상태(F21.7). 캐릭터 렌더러가 받는다. */
enum class TalkPhase { Idle, Listening, Thinking, Speaking }

/** 대화가 끝난 까닭. [Quota] 는 무료 키 한도, [KeyRejected] 는 키가 거부된 것(400, 401, 403)이다(F21.12). */
enum class TalkEnd { Finished, Dropped, Quota, KeyRejected, Failed }

/** 대화 정리 상태(F25.3). 끝나지 않은 대화도 [Pending] 이다. */
enum class WrapStatus { Pending, Running, Done, Failed }

/** 말 한 줄(F21.9). [atMs] 는 줄이 끝난 epoch 밀리초다. */
@Serializable
data class TalkLine(val fromUser: Boolean, val text: String, val atMs: Long)

/**
 * 대화 하나. [userTalk] 는 일시정지 밖에서 말소리 기준에 닿은 마이크 조각 길이의 합이다(F25.4).
 * [endedAt] 이 null 이면 진행 중이다. [targetMistakeIds] 는 지시에 넣은 실수다(F23.2).
 */
data class TalkState(
    val id: String,
    val startedAt: Instant,
    val targetMistakeIds: List<Long> = emptyList(),
    val phase: TalkPhase = TalkPhase.Idle,
    val paused: Boolean = false,
    val lines: List<TalkLine> = emptyList(),
    val userTalk: Duration = Duration.ZERO,
    val endedAt: Instant? = null,
    val end: TalkEnd? = null,
    /** 연결을 못 해 끝났을 때 서버가 준 HTTP 상태. 화면에 함께 보인다(F21.12). */
    val failStatus: Int? = null,
    val wrapStatus: WrapStatus = WrapStatus.Pending,
    val newMistakes: Int = 0,
    val newFacts: Int = 0,
    /** 아직 끝나지 않은 내 말. 확정 조각 뒤에 지금 들리는 글(interim)을 붙인 것이다. 화면에만 보이고 저장하지 않는다(F21.9). */
    val userDraft: String = "",
    /** 아직 끝나지 않은 원어민 말. [userDraft] 와 같다. */
    val partnerDraft: String = "",
) {
    val finished: Boolean get() = endedAt != null
}

/**
 * 원어민 지시(F21.3). 기본 지시, 멈추지 않고 말하기, 바라는 점, 내 정보, 못 고친 실수 순이다.
 * 실수는 고쳐 주지 말고 그 표현을 쓸 상황을 자연스럽게 만들라고 적는다(F23.3).
 */
fun talkInstruction(profile: TalkProfile, wishes: String, facts: List<String>, mistakes: List<Mistake>, patterns: List<String> = emptyList()): String = buildList {
    add(profile.base.trim())
    add(profile.keepTalking.trim())
    add("What the user wants from you:\n${wishes.trim()}")
    if (facts.isNotEmpty()) add("What you remember about the user:\n" + facts.joinToString("\n") { "- $it" })
    if (mistakes.isNotEmpty()) {
        add(
            "Expressions the user got wrong before. Do not correct them. Naturally create moments where the user needs these expressions:\n" +
                mistakes.joinToString("\n") { "- said \"${it.said}\", better \"${it.better}\"" },
        )
    }
    if (patterns.isNotEmpty()) add("Patterns for today. Naturally create moments where the user can use them:\n" + patterns.joinToString("\n") { "- $it" })
}.joinToString("\n\n")
