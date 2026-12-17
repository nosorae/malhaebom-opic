package io.github.nosorae.aiopic.engine.talk

import io.github.nosorae.aiopic.engine.answer.store.OpicDatabase
import io.github.nosorae.aiopic.engine.answer.store.TalkFactRow
import io.github.nosorae.aiopic.engine.answer.store.TalkMistakeRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlin.time.Instant

/** 한 대화 지시에 넣는 실수 수(F23.3). */
private const val TARGETS = 5

/** 원어민이 기억하는 사실과 실수를 앱 DB 에 둔다(F22.4). 기기에만 둔다. */
class TalkStore(db: OpicDatabase) {
    private val dao = db.talkDao()

    /** 오래된 것부터. 지시에도 이 순서로 넣는다. */
    fun facts(): Flow<List<Fact>> = dao.facts().map { rows -> rows.map { it.toFact() } }

    /** 이미 있는 사실과 같으면(대소문자, 앞뒤 공백, 끝 마침표 무시) 더하지 않고 false 를 돌려준다(F22.2). */
    suspend fun addFact(fact: Fact): Boolean {
        val key = fact.text.sameKey()
        if (key.isEmpty() || dao.facts().first().any { it.text.sameKey() == key }) return false
        dao.saveFact(TalkFactRow(0, fact.text.trim(), fact.createdAt.toEpochMilliseconds(), fact.talkId))
        return true
    }

    /** 사실 고치기(F22.3). */
    suspend fun editFact(id: Long, text: String) = dao.editFact(id, text.trim())

    /** 지운 사실은 다음 대화부터 지시에 들어가지 않는다(F22.3). */
    suspend fun deleteFact(id: Long) = dao.deleteFact(id)

    /** 신고한 것을 뺀 실수, 최근 것부터(F23.4, F23.5). */
    fun mistakes(): Flow<List<Mistake>> = dao.mistakes().map { rows -> rows.map { it.toMistake() }.filter { it.status != MistakeStatus.Reported } }

    /** 새 실수(id 0)는 넣고, 있는 실수는 덮어쓴다. 실수 id 를 돌려준다. */
    suspend fun save(mistake: Mistake): Long = dao.saveMistake(mistake.toRow())

    /** "이 교정이 틀렸어요"(F23.5). 목록과 지시에서 빠지고 다시 바뀌지 않는다. */
    suspend fun report(id: Long) = dao.setStatus(id, MistakeStatus.Reported.name)

    /** 다음 대화 지시에 넣을 실수. NEW 와 연습 중 가운데 최근 것 5개(F23.3). */
    suspend fun targets(): List<Mistake> = dao.mistakesIn(listOf(MistakeStatus.New.name, MistakeStatus.Practicing.name), TARGETS).map { it.toMistake() }
}

private fun String.sameKey() = trim().trimEnd('.').trim().lowercase()

private fun TalkFactRow.toFact() = Fact(text, Instant.fromEpochMilliseconds(createdAt), talkId, id)

/** 실수 줄. 대화 정리가 대화 기록과 한 트랜잭션으로 쓸 때도 쓴다(F25.2). */
fun Mistake.toRow() = TalkMistakeRow(
    id = id,
    said = said,
    better = better,
    note = note,
    status = status.name,
    correctTalkIds = Json.encodeToString(correctTalkIds.toList()),
    createdAt = createdAt.toEpochMilliseconds(),
    talkId = talkId,
)

fun TalkMistakeRow.toMistake() = Mistake(
    said = said,
    better = better,
    note = note,
    createdAt = Instant.fromEpochMilliseconds(createdAt),
    talkId = talkId,
    status = MistakeStatus.valueOf(status),
    correctTalkIds = Json.decodeFromString<List<String>>(correctTalkIds).toSet(),
    id = id,
)
