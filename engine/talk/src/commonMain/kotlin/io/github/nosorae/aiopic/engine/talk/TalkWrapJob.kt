package io.github.nosorae.aiopic.engine.talk

import io.github.nosorae.aiopic.engine.answer.analysis.JobWork
import io.github.nosorae.aiopic.engine.answer.port.AnalysisResult
import io.github.nosorae.aiopic.engine.session.model.AnalysisError
import kotlinx.coroutines.flow.first
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** 모델이 낸 새 실수 하나(F23.1). 저장 전이다. */
data class MistakeDraft(val said: String, val better: String, val note: String)

/**
 * 대화 정리 결과(F25.1). [correctIds] 와 [wrongIds] 는 이미 있는 실수 가운데 이 대화에서 맞게 쓴 것과 다시 틀린 것이다.
 */
data class TalkWrap(val facts: List<String>, val mistakes: List<MistakeDraft>, val correctIds: Set<Long> = emptySet(), val wrongIds: Set<Long> = emptySet())

/** 대화 하나의 전문으로 정리를 낸다(F25.1). 구현은 `engine/ai-gemini` 의 Gemini 어댑터다. */
interface TalkWriter {
    /** [facts] 는 지금 기억하는 사실, [mistakes] 는 신고하지 않은 실수다. */
    suspend fun write(lines: List<TalkLine>, facts: List<String>, mistakes: List<Mistake>): AnalysisResult<TalkWrap>
}

/** 정리 한 번에 보내는 최근 말 줄 수. 대화가 길어져도 보내는 글이 늘지 않는다. */
const val WRAP_WINDOW = 12

/**
 * 대화 정리(F25.1, F25.2, ADR 0058). 분석 작업 표가 [run] 을 부르고 다시 보내기와 작업 줄을 맡는다. 원어민과 주고받을 때마다,
 * 그리고 대화가 끝날 때 최근 말 [WRAP_WINDOW] 줄을 보낸다. 새 사실과 새 실수를 더하고 이미 있는 실수의 상태를 규칙(F23.2)대로 고쳐
 * 대화와 한 트랜잭션으로 쓴다. 같은 말을 다시 보내도 이미 있는 사실과 실수는 걸러져 쌓이지 않는다.
 * 진행 중인 대화는 정리 끝으로 두지 않는다. 끝날 때 한 번 더 정리한다.
 */
class TalkWrapJob(private val store: TalkStore, private val writer: TalkWriter, private val clock: Clock) : JobWork {
    override val backoff = listOf(30.seconds, 2.minutes, 10.minutes)

    override suspend fun run(targetId: String): AnalysisError? {
        val found = store.talk(targetId)?.takeIf { !it.finished || it.wrapStatus != WrapStatus.Done } ?: return null
        // 진행 중인 대화는 줄을 저장하는 세션과 같은 줄을 쓰므로 상태를 건드리지 않는다
        val talk = if (found.finished) found.copy(wrapStatus = WrapStatus.Running).also { store.saveTalk(it) } else found
        val recent = talk.lines.takeLast(WRAP_WINDOW)
        val facts = store.facts().first()
        val known = store.mistakes().first()
        // 내가 한 말이 없는 대화는 보낼 것이 없다. 지시에 넣은 NEW 실수만 연습 중으로 옮긴다.
        val wrap = if (recent.none { it.fromUser }) {
            TalkWrap(emptyList(), emptyList())
        } else {
            when (val result = writer.write(recent, facts.map { it.text }, known)) {
                is AnalysisResult.Success -> result.value
                is AnalysisResult.Failed -> return result.error.also { if (talk.finished) store.saveTalk(talk.copy(wrapStatus = WrapStatus.Pending)) }
                is AnalysisResult.Unscorable -> return AnalysisError.Rejected.also { if (talk.finished) store.saveTalk(talk.copy(wrapStatus = WrapStatus.Pending)) }
            }
        }
        val now = clock.now()
        val newFacts = newFacts(wrap.facts, facts.map { it.text }).map { Fact(it, now, targetId) }
        // 신고한 교정은 다시 만들지 않는다(F23.5). 모델에는 보내지 않지만 같은 짝을 거르는 데는 넣는다.
        val newMistakes = checkMistakes(wrap.mistakes, recent, store.allMistakes()).map { Mistake(it.said, it.better, it.note, now, targetId) }
        val changed = known.mapNotNull { mistake ->
            mistake.afterTalk(targetId, targeted = mistake.id in talk.targetMistakeIds, correct = mistake.id in wrap.correctIds, wrong = mistake.id in wrap.wrongIds).takeIf { it != mistake }
        }
        // 진행 중이면 그사이 세션이 더한 줄을 지우지 않게 지금 대화를 다시 읽어 쓴다
        val latest = if (talk.finished) talk.copy(wrapStatus = WrapStatus.Done) else store.talk(targetId) ?: talk
        store.wrapped(latest.copy(newMistakes = latest.newMistakes + newMistakes.size, newFacts = latest.newFacts + newFacts.size), newFacts, newMistakes + changed)
        return null
    }

    override suspend fun failed(targetId: String, error: AnalysisError) {
        store.talk(targetId)?.let { store.saveTalk(it.copy(wrapStatus = WrapStatus.Failed)) }
    }

    override suspend fun unfinished(): List<String> = store.talks().first().filter { it.finished && it.wrapStatus != WrapStatus.Done }.map { it.id }
}

/** 이미 있는 사실이나 앞 사실과 같은 것(대소문자, 공백, 끝 마침표 무시)과 빈 글을 뺀다(F22.2). */
fun newFacts(drafts: List<String>, existing: List<String>): List<String> {
    val seen = existing.mapTo(mutableSetOf()) { it.factKey() }
    return drafts.map { it.trim() }.filter { it.isNotEmpty() && seen.add(it.factKey()) }
}

/**
 * 저장해도 되는 새 실수만 남긴다(F25.2). 틀린 문장이 대화 전문의 내 말에 그대로 있어야 하고, 이미 있는 실수나 앞 실수와
 * 틀린 문장과 고친 문장이 같으면 버린다. 모델이 지어낸 문장이 실수 탭에 쌓이지 않게 한다.
 */
fun checkMistakes(drafts: List<MistakeDraft>, lines: List<TalkLine>, existing: List<Mistake>): List<MistakeDraft> {
    val said = lines.filter { it.fromUser }.joinToString(" ") { it.text }.squash()
    val seen = existing.mapTo(mutableSetOf()) { it.said.squash().lowercase() to it.better.squash().lowercase() }
    return drafts
        .map { MistakeDraft(it.said.trim(), it.better.trim(), it.note.trim()) }
        .filter { it.said.isNotEmpty() && it.better.isNotEmpty() && it.said.squash() in said }
        .filter { seen.add(it.said.squash().lowercase() to it.better.squash().lowercase()) }
}

private val SPACES = Regex("\\s+")

private fun String.squash() = trim().replace(SPACES, " ")
