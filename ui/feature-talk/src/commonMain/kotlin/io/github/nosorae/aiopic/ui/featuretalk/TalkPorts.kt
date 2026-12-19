package io.github.nosorae.aiopic.ui.featuretalk

import io.github.nosorae.aiopic.engine.talk.TalkState
import io.github.nosorae.aiopic.engine.talk.TodayPatterns
import kotlinx.coroutines.flow.Flow

/**
 * 앱 범위에서 도는 원어민 대화(ADR 0038). 화면은 세션을 만들거나 닫지 않고 상태를 지켜보며 버튼을 명령으로 넘긴다.
 * 앱 층의 `RunningTalk` 가 구현해서 화면 버튼, 알림 버튼, 이어폰 버튼이 같은 대화로 들어간다(F21.5).
 */
interface TalkControl {
    /** 시작 전에는 null 이고, 끝나면 끝난 마지막 상태가 다음 대화를 시작할 때까지 남는다. */
    val state: Flow<TalkState?>

    /** 화면이 보일 때만 부른다(F21.5). */
    suspend fun start(id: String)

    suspend fun command(command: TalkCommand)
}

/** 실수 탭에서 마지막으로 본 실수 id(D11). 하단 실수 탭 점이 이보다 새 NEW 실수가 있는지 본다. 앱 층의 설정 저장소가 구현한다. */
interface MistakesSeenStore {
    val seenMistakeId: Flow<Long>

    suspend fun markMistakesSeen(id: Long)
}

/** 대화 화면 버튼(F21.5). */
enum class TalkCommand { Pause, Resume, Finish }

/** 시작 전 대화 탭이 읽는 값(F21.10, F26.3). 오늘의 패턴은 팩의 패턴 목록과 끝낸 대화 수로 앱 층이 고른다. */
interface TalkStartInfo {
    suspend fun hasKey(): Boolean

    suspend fun todayPatterns(): TodayPatterns
}
