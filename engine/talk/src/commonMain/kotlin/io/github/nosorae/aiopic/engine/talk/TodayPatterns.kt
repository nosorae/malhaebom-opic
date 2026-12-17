package io.github.nosorae.aiopic.engine.talk

/** 한 대화에 넣는 핵심 패턴 수(F26.2). */
const val PATTERNS_PER_TALK = 5

/** 오늘의 패턴과 진행(F26.2, F26.3). [done] 은 이번 바퀴에서 앞 대화들이 이미 쓴 패턴 수, [total] 은 전체 패턴 수다. */
data class TodayPatterns(val patterns: List<String>, val done: Int, val total: Int)

/**
 * 끝낸 대화 [finishedTalks] 번째 대화의 오늘의 패턴(F26.2). 전체를 [PATTERNS_PER_TALK] 개씩 차례로 돌고, 다 돌면 처음으로 간다.
 * 전체가 5의 배수가 아니면 끝 묶음은 처음 패턴으로 채운다.
 */
fun todayPatterns(all: List<String>, finishedTalks: Int): TodayPatterns {
    if (all.isEmpty()) return TodayPatterns(emptyList(), 0, 0)
    val start = (finishedTalks.toLong() * PATTERNS_PER_TALK % all.size).toInt()
    val picked = List(minOf(PATTERNS_PER_TALK, all.size)) { all[(start + it) % all.size] }
    return TodayPatterns(picked, done = start, total = all.size)
}
