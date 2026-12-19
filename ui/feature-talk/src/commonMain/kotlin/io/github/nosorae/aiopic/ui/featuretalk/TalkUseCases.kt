package io.github.nosorae.aiopic.ui.featuretalk

import dev.zacsweers.metro.Inject
import io.github.nosorae.aiopic.engine.talk.Fact
import io.github.nosorae.aiopic.engine.talk.Mistake
import io.github.nosorae.aiopic.engine.talk.MistakeStatus
import io.github.nosorae.aiopic.engine.talk.TalkState
import io.github.nosorae.aiopic.engine.talk.TalkStore
import io.github.nosorae.aiopic.engine.talk.TodayPatterns
import io.github.nosorae.aiopic.engine.talk.WishesStore
import io.github.nosorae.aiopic.ui.featurelive.LiveConsent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@Inject
class ObserveTalkUseCase(private val control: TalkControl) {
    operator fun invoke(): Flow<TalkState?> = control.state
}

/** 시작 전 대화 탭의 값. 키가 없거나 동의 전이면 시작 버튼이 무엇을 먼저 할지 알린다(F21.10). */
data class TalkStart(val hasKey: Boolean, val consented: Boolean, val today: TodayPatterns)

@Inject
class LoadTalkStartUseCase(private val info: TalkStartInfo, private val consent: LiveConsent) {
    suspend operator fun invoke() = TalkStart(info.hasKey(), consent.isLiveGiven(), info.todayPatterns())
}

/** 대화를 시작한다. 동의 전이면 "동의하고 시작" 이 실시간 음성 전송 동의(F15.1)를 남긴다. 마이크 권한은 화면이 먼저 받는다(F21.10). */
@Inject
class StartTalkUseCase(private val control: TalkControl, private val consent: LiveConsent) {
    @OptIn(ExperimentalUuidApi::class)
    suspend operator fun invoke() {
        if (!consent.isLiveGiven()) consent.giveLive()
        control.start(Uuid.random().toString())
    }
}

/** 대화 탭에 처음 들어올 때 대화상자로 받는 실시간 음성 전송 동의(F15.1, F21.10). 한 번 남기면 다시 묻지 않는다. */
@Inject
class GiveTalkConsentUseCase(private val consent: LiveConsent) {
    suspend operator fun invoke() = consent.giveLive()
}

@Inject
class ControlTalkUseCase(private val control: TalkControl) {
    suspend operator fun invoke(command: TalkCommand) = control.command(command)
}

/** 신고하지 않은 실수, 최근 것부터(F23.4). */
@Inject
class ObserveMistakesUseCase(private val store: TalkStore) {
    operator fun invoke(): Flow<List<Mistake>> = store.mistakes()
}

/**
 * 하단 실수 탭 점(D11). 실수 탭에서 아직 보지 못한 NEW 실수 수다. 0 이면 점이 없다.
 * NEW 수만 세면 실수 탭을 열어도 점이 남는다. NEW 는 다음 대화에서 맞게 써야 바뀌기 때문이다. 그래서 본 실수 id 를 저장해 그보다 새 것만 센다.
 */
@Inject
class ObserveUnseenMistakesUseCase(private val store: TalkStore, private val seen: MistakesSeenStore) {
    operator fun invoke(): Flow<Int> = combine(store.mistakes(), seen.seenMistakeId) { all, id -> all.count { it.status == MistakeStatus.New && it.id > id } }
}

/** 실수 탭에 보인 실수를 본 것으로 남긴다(D11). */
@Inject
class MarkMistakesSeenUseCase(private val seen: MistakesSeenStore) {
    suspend operator fun invoke(mistakes: List<Mistake>) {
        mistakes.maxOfOrNull { it.id }?.let { seen.markMistakesSeen(it) }
    }
}

/** "이 교정이 틀렸어요"(F23.5). 목록과 다음 대화 지시에서 빠진다. */
@Inject
class ReportMistakeUseCase(private val store: TalkStore) {
    suspend operator fun invoke(id: Long) = store.report(id)
}

@Inject
class LoadWishesUseCase(private val wishes: WishesStore) {
    suspend operator fun invoke(): String = wishes.wishes()
}

/** 바라는 점 고치기(F22.1). 다음 대화 지시부터 들어간다. */
@Inject
class SaveWishesUseCase(private val wishes: WishesStore) {
    suspend operator fun invoke(text: String) = wishes.saveWishes(text.trim())
}

/** 원어민이 기억하는 내 정보, 오래된 것부터(F22.3). */
@Inject
class ObserveFactsUseCase(private val store: TalkStore) {
    operator fun invoke(): Flow<List<Fact>> = store.facts()
}

@Inject
class EditFactUseCase(private val store: TalkStore) {
    suspend operator fun invoke(id: Long, text: String) = store.editFact(id, text)
}

/** 지운 정보는 다음 대화부터 지시에 들어가지 않는다(F22.3). */
@Inject
class DeleteFactUseCase(private val store: TalkStore) {
    suspend operator fun invoke(id: Long) = store.deleteFact(id)
}
