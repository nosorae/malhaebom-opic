package io.github.nosorae.aiopic.engine.talk

import kotlin.time.Instant

/** 실수의 상태(F23.2). [Reported] 는 화면에 안 보이고 지시에도 들어가지 않는다. */
enum class MistakeStatus { New, Practicing, Fixed, Reported }

/** 내가 한 틀린 문장 하나와 고친 문장, 짧은 설명(F23.1). [correctTalkIds] 는 맞게 쓴 대화 id 다. */
data class Mistake(
    val said: String,
    val better: String,
    val note: String,
    val createdAt: Instant,
    val talkId: String,
    val status: MistakeStatus = MistakeStatus.New,
    val correctTalkIds: Set<String> = emptySet(),
    val id: Long = 0,
)

/** 서로 다른 대화 몇 번에서 맞게 쓰면 고쳐짐인가(F23.2). */
private const val FIXED_AFTER = 2

/**
 * 대화 [talkId] 가 끝난 뒤의 상태(F23.2, ADR 0053). [targeted] 는 이 실수를 그 대화 지시에 넣었는가,
 * [correct] 와 [wrong] 은 그 대화에서 맞게 썼는가와 다시 틀렸는가다. 둘 다면 다시 틀린 것으로 본다.
 */
fun Mistake.afterTalk(talkId: String, targeted: Boolean, correct: Boolean, wrong: Boolean): Mistake = when {
    status == MistakeStatus.Reported -> this

    wrong -> copy(status = if (status == MistakeStatus.New) MistakeStatus.New else MistakeStatus.Practicing, correctTalkIds = emptySet())

    else -> {
        val ids = if (correct) correctTalkIds + talkId else correctTalkIds
        val next = when {
            ids.size >= FIXED_AFTER -> MistakeStatus.Fixed
            status == MistakeStatus.New && targeted -> MistakeStatus.Practicing
            else -> status
        }
        copy(status = next, correctTalkIds = ids)
    }
}
