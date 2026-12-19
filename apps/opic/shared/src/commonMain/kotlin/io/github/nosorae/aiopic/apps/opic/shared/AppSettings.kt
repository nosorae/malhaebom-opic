package io.github.nosorae.aiopic.apps.opic.shared

import io.github.nosorae.aiopic.engine.review.ReviewAmount
import io.github.nosorae.aiopic.engine.talk.DEFAULT_WISHES
import io.github.nosorae.aiopic.engine.talk.WishesStore
import io.github.nosorae.aiopic.libs.haptics.api.Haptics
import io.github.nosorae.aiopic.ui.featurelive.LiveConsent
import io.github.nosorae.aiopic.ui.featureonboarding.consent.VoiceConsent
import io.github.nosorae.aiopic.ui.featuresettings.haptics.HapticsStore
import io.github.nosorae.aiopic.ui.featuresettings.model.ModelSelectionStore
import io.github.nosorae.aiopic.ui.featuresettings.speaking.EndWait
import io.github.nosorae.aiopic.ui.featuresettings.speaking.SpeakingPrefs
import io.github.nosorae.aiopic.ui.featuresettings.speaking.SpeakingPrefsStore
import io.github.nosorae.aiopic.ui.featuresettings.theme.ThemeMode
import io.github.nosorae.aiopic.ui.featuresettings.theme.ThemeModeStore
import io.github.nosorae.aiopic.ui.featuretalk.MistakesSeenStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalTime

/**
 * 설정 값(화면 모드, 고른 분석 모델, 음성 전송 동의, 실시간 음성 전송 동의, 진동, 말하기 연습과 복습 설정, 바라는 점)을 플랫폼 설정 저장소에 둔다.
 * 플랫폼은 문자열 읽기와 쓰기 두 함수만 넘긴다(Android SharedPreferences, iOS NSUserDefaults). 키가 아니라서 암호화하지 않는다.
 */
class AppSettings(private val read: (String) -> String?, private val write: (String, String) -> Unit) :
    ThemeModeStore,
    ModelSelectionStore,
    VoiceConsent,
    HapticsStore,
    LiveConsent,
    SpeakingPrefsStore,
    WishesStore,
    MistakesSeenStore {
    private val mode = MutableStateFlow(ThemeMode.entries.firstOrNull { it.name == read(THEME_MODE) } ?: ThemeMode.System)
    override val themeMode: StateFlow<ThemeMode> = mode.asStateFlow()

    override suspend fun setThemeMode(mode: ThemeMode) {
        write(THEME_MODE, mode.name)
        this.mode.value = mode
    }

    override suspend fun selectedModelId(): String? = read(MODEL_ID)

    override suspend fun selectModel(id: String) = write(MODEL_ID, id)

    override suspend fun takeFellBackFrom(): String? = read(FELL_BACK_FROM)?.ifEmpty { null }?.also { write(FELL_BACK_FROM, "") }

    override suspend fun isGiven(): Boolean = read(VOICE_CONSENT) == "true"

    override suspend fun give() = write(VOICE_CONSENT, "true")

    /** 철회는 대화의 실시간 음성 동의도 함께 끈다. 대화는 다시 물어 본다(F27.4). */
    override suspend fun revoke() {
        write(VOICE_CONSENT, "false")
        write(LIVE_VOICE_CONSENT, "false")
    }

    /** 실시간 음성 전송 동의(F15.1). 녹음 파일 전송 동의와 따로 둔다. */
    override suspend fun isLiveGiven(): Boolean = read(LIVE_VOICE_CONSENT) == "true"

    override suspend fun giveLive() = write(LIVE_VOICE_CONSENT, "true")

    override suspend fun hapticsOn(): Boolean = read(HAPTICS) != "false"

    override suspend fun setHapticsOn(on: Boolean) = write(HAPTICS, on.toString())

    /** 플랫폼 진동에 설정의 켜기/끄기를 씌운다. 낼 때마다 읽어서 설정을 바꾸는 즉시 따른다. 기본은 켬이다. */
    fun haptics(platform: Haptics): Haptics = Haptics { if (read(HAPTICS) != "false") platform.play(it) }

    // 값마다 키 하나를 둔다. 읽지 못하는 값은 처음 값으로 본다.
    private val speakingState = MutableStateFlow(
        SpeakingPrefs().let { default ->
            SpeakingPrefs(
                minutes = read(PRACTICE_MINUTES)?.toIntOrNull() ?: default.minutes,
                endWait = EndWait.entries.firstOrNull { it.name == read(END_WAIT) } ?: default.endWait,
                bargeIn = read(BARGE_IN)?.toBooleanStrictOrNull() ?: default.bargeIn,
                grammarNudge = read(GRAMMAR_NUDGE)?.toBooleanStrictOrNull() ?: default.grammarNudge,
                oralReview = read(ORAL_REVIEW)?.toBooleanStrictOrNull() ?: default.oralReview,
                amount = ReviewAmount.entries.firstOrNull { it.name == read(REVIEW_AMOUNT) } ?: default.amount,
                reminderOn = read(REMINDER_ON)?.toBooleanStrictOrNull() ?: default.reminderOn,
                reminderAt = read(REMINDER_AT)?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: default.reminderAt,
            )
        },
    )

    /** 말하기 연습과 복습 설정(F19.1). 화면에서는 뺐고(F24.2) 값만 남는다. */
    val speaking: StateFlow<SpeakingPrefs> = speakingState.asStateFlow()

    override suspend fun speakingPrefs(): SpeakingPrefs = speaking.value

    override suspend fun saveSpeakingPrefs(prefs: SpeakingPrefs) {
        write(PRACTICE_MINUTES, prefs.minutes.toString())
        write(END_WAIT, prefs.endWait.name)
        write(BARGE_IN, prefs.bargeIn.toString())
        write(GRAMMAR_NUDGE, prefs.grammarNudge.toString())
        write(ORAL_REVIEW, prefs.oralReview.toString())
        write(REVIEW_AMOUNT, prefs.amount.name)
        write(REMINDER_ON, prefs.reminderOn.toString())
        write(REMINDER_AT, prefs.reminderAt.toString())
        speakingState.value = prefs
    }

    // 비운 글은 처음 값으로 돌린다. 지시에 바라는 점이 빠지지 않게 한다(F22.1).
    override suspend fun wishes(): String = read(WISHES)?.takeIf { it.isNotBlank() } ?: DEFAULT_WISHES

    override suspend fun saveWishes(text: String) = write(WISHES, text.trim())

    private val seenMistake = MutableStateFlow(read(SEEN_MISTAKE)?.toLongOrNull() ?: 0L)
    override val seenMistakeId: StateFlow<Long> = seenMistake.asStateFlow()

    // 신고로 큰 id 가 빠져도 본 표시는 줄지 않는다. 이미 본 실수가 다시 점을 켜지 않게 한다(D11).
    override suspend fun markMistakesSeen(id: Long) {
        if (id <= seenMistake.value) return
        write(SEEN_MISTAKE, id.toString())
        seenMistake.value = id
    }

    /** 첫 대화나 첫 정리를 시작할 때 알림 권한을 한 번 물었는가(#229). 거절해도 다시 묻지 않는다. */
    var notificationsAsked: Boolean
        get() = read(NOTIFICATIONS_ASKED) == "true"
        set(value) = write(NOTIFICATIONS_ASKED, value.toString())

    /** 디버깅 화면의 설정 패널. */
    fun debugRows(): List<Pair<String, String>> = listOf(THEME_MODE, MODEL_ID, FELL_BACK_FROM, VOICE_CONSENT, LIVE_VOICE_CONSENT, HAPTICS).map { it to (read(it) ?: "(none)") }

    companion object {
        private const val THEME_MODE = "theme_mode"
        private const val MODEL_ID = "model_id"
        private const val FELL_BACK_FROM = "model_fell_back_from"
        private const val VOICE_CONSENT = "voice_consent"
        private const val LIVE_VOICE_CONSENT = "live_voice_consent"
        private const val HAPTICS = "haptics"
        private const val NOTIFICATIONS_ASKED = "notifications_asked"
        private const val REVIEW_AMOUNT = "review_amount"
        private const val PRACTICE_MINUTES = "practice_minutes"
        private const val END_WAIT = "speaking_end_wait"
        private const val BARGE_IN = "speaking_barge_in"
        private const val GRAMMAR_NUDGE = "speaking_grammar_nudge"
        private const val ORAL_REVIEW = "speaking_oral_review"
        private const val REMINDER_ON = "review_reminder_on"
        private const val REMINDER_AT = "review_reminder_at"
        private const val WISHES = "talk_wishes"
        private const val SEEN_MISTAKE = "mistakes_seen_id"

        /** 앱 틀 테스트처럼 기기에 남길 필요가 없을 때 쓴다. */
        fun inMemory(): AppSettings {
            val values = mutableMapOf<String, String>()
            return AppSettings(read = { values[it] }, write = { key, value -> values[key] = value })
        }
    }
}
