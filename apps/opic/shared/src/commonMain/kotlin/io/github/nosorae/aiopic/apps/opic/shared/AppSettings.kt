package io.github.nosorae.aiopic.apps.opic.shared

import io.github.nosorae.aiopic.engine.question.model.Question
import io.github.nosorae.aiopic.engine.question.model.SurveyAnswers
import io.github.nosorae.aiopic.engine.review.Rating
import io.github.nosorae.aiopic.engine.review.ReviewAmount
import io.github.nosorae.aiopic.engine.talk.DEFAULT_WISHES
import io.github.nosorae.aiopic.engine.talk.WishesStore
import io.github.nosorae.aiopic.libs.haptics.api.Haptics
import io.github.nosorae.aiopic.packs.opicen.OpicEn
import io.github.nosorae.aiopic.ui.featureexam.SurveyStore
import io.github.nosorae.aiopic.ui.featureexpressions.ReviewBatch
import io.github.nosorae.aiopic.ui.featureexpressions.ReviewSettings
import io.github.nosorae.aiopic.ui.featurelive.LiveConsent
import io.github.nosorae.aiopic.ui.featurelive.TargetGradeStore
import io.github.nosorae.aiopic.ui.featureonboarding.consent.VoiceConsent
import io.github.nosorae.aiopic.ui.featuresettings.haptics.HapticsStore
import io.github.nosorae.aiopic.ui.featuresettings.model.ModelSelectionStore
import io.github.nosorae.aiopic.ui.featuresettings.practice.AnswerTimerStore
import io.github.nosorae.aiopic.ui.featuresettings.practice.QuestionFileStore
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 설정 값(화면 모드, 고른 분석 모델, 음성 전송 동의, 실시간 음성 전송 동의, 답변 타이머, 불러온 문항 파일, 진동, 서베이 답, 질문 음성, 코치 목표 등급, 복습의 소리 없이와 이번 묶음, 말하기 연습과 복습 설정)을 플랫폼 설정 저장소에 둔다.
 * 플랫폼은 문자열 읽기와 쓰기 두 함수만 넘긴다(Android SharedPreferences, iOS NSUserDefaults). 키가 아니라서 암호화하지 않는다.
 */
class AppSettings(private val read: (String) -> String?, private val write: (String, String) -> Unit) :
    ThemeModeStore,
    ModelSelectionStore,
    VoiceConsent,
    AnswerTimerStore,
    QuestionFileStore,
    HapticsStore,
    SurveyStore,
    TargetGradeStore,
    LiveConsent,
    ReviewSettings,
    SpeakingPrefsStore,
    WishesStore,
    MistakesSeenStore {
    private val mode = MutableStateFlow(ThemeMode.entries.firstOrNull { it.name == read(THEME_MODE) } ?: ThemeMode.System)
    override val themeMode: StateFlow<ThemeMode> = mode.asStateFlow()

    override suspend fun setThemeMode(mode: ThemeMode) {
        write(THEME_MODE, mode.name)
        this.mode.value = mode
    }

    override val targetGrades: List<String> = OpicEn.targetGrades

    // 목록에 없는 값(팩이 등급을 바꾼 뒤 남은 값)은 고른 적이 없는 것으로 본다.
    private val grade = MutableStateFlow(read(TARGET_GRADE)?.takeIf { it in targetGrades } ?: OpicEn.defaultTargetGrade)
    override val targetGrade: StateFlow<String> = grade.asStateFlow()

    override suspend fun setTargetGrade(grade: String) {
        write(TARGET_GRADE, grade)
        this.grade.value = grade
    }

    override suspend fun selectedModelId(): String? = read(MODEL_ID)

    override suspend fun selectModel(id: String) = write(MODEL_ID, id)

    /** 고른 모델이 내려가 분석이 실패했을 때 부른다(F5.8). 기본 모델로 바꾸고, 설정 화면이 알릴 수 있게 원래 모델 id 를 남긴다. */
    suspend fun fallBack(from: String, to: String) {
        write(FELL_BACK_FROM, from)
        selectModel(to)
    }

    override suspend fun takeFellBackFrom(): String? = read(FELL_BACK_FROM)?.ifEmpty { null }?.also { write(FELL_BACK_FROM, "") }

    override suspend fun isGiven(): Boolean = read(VOICE_CONSENT) == "true"

    override suspend fun give() = write(VOICE_CONSENT, "true")

    override suspend fun revoke() = write(VOICE_CONSENT, "false")

    /** 실시간 음성 전송 동의(F15.1). 녹음 파일 전송 동의와 따로 둔다. */
    override suspend fun isLiveGiven(): Boolean = read(LIVE_VOICE_CONSENT) == "true"

    override suspend fun giveLive() = write(LIVE_VOICE_CONSENT, "true")

    /** 시험 화면을 조립할 때 바로 읽는다(F2.7). 기본은 꺼짐이다. */
    val answerTimer: Boolean get() = read(ANSWER_TIMER) == "true"

    override suspend fun answerTimerOn(): Boolean = answerTimer

    override suspend fun setAnswerTimerOn(on: Boolean) = write(ANSWER_TIMER, on.toString())

    override suspend fun hapticsOn(): Boolean = read(HAPTICS) != "false"

    override suspend fun setHapticsOn(on: Boolean) = write(HAPTICS, on.toString())

    /** 플랫폼 진동에 설정의 켜기/끄기를 씌운다. 낼 때마다 읽어서 설정을 바꾸는 즉시 따른다. 기본은 켬이다. */
    fun haptics(platform: Haptics): Haptics = Haptics { if (read(HAPTICS) != "false") platform.play(it) }

    /** 질문을 자연스러운 음성으로 읽는다(#161). 읽을 때마다 읽어서 설정을 바꾸는 즉시 따른다. 기본은 켬이다. */
    val naturalVoiceOn: Boolean get() = read(NATURAL_VOICE) != "false"

    fun setNaturalVoiceOn(on: Boolean) = write(NATURAL_VOICE, on.toString())

    // ponytail: 문항 파일을 설정 저장소에 문자열 하나로 둔다. 몇십 KB 까지는 괜찮고, 파일이 MB 단위로 커지면 앱 폴더 파일로 옮긴다.
    override suspend fun questionFile(): String? = read(QUESTION_FILE)

    override suspend fun saveQuestionFile(json: String) = write(QUESTION_FILE, json)

    /** 회차 하나에 낸 질문(F6.1, F6.2). 모델 출제는 부를 때마다 결과가 달라서, 이어 볼 때 같은 질문이 나오게 처음 고른 목록을 남긴다(F3.3). */
    // ponytail: 회차마다 몇 KB 를 설정 저장소에 쌓고 지우지 않는다. 회차가 수백 개가 되면 회차 행(engine/session)으로 옮긴다.
    fun examQuestions(sessionId: String): List<Question>? = read(EXAM_QUESTIONS + sessionId)?.let { Json.decodeFromString<List<Question>>(it) }

    fun saveExamQuestions(sessionId: String, questions: List<Question>) = write(EXAM_QUESTIONS + sessionId, Json.encodeToString(questions))

    override suspend fun surveyAnswers(): SurveyAnswers? = read(SURVEY_ANSWERS)?.let { Json.decodeFromString<SurveyAnswers>(it) }

    override suspend fun saveSurveyAnswers(answers: SurveyAnswers) = write(SURVEY_ANSWERS, Json.encodeToString(answers))

    override suspend fun silent(): Boolean = read(REVIEW_SILENT) == "true"

    override suspend fun setSilent(on: Boolean) = write(REVIEW_SILENT, on.toString())

    override suspend fun reviewAmount(): ReviewAmount = speaking.value.amount

    /** 이번 묶음은 JSON 한 줄로 둔다(F18.8). 읽지 못하는 값은 묶음이 없는 것으로 보고 새 묶음을 연다. */
    override suspend fun reviewBatch(): ReviewBatch? = read(REVIEW_BATCH)?.let { saved ->
        runCatching { Json.decodeFromString<SavedReviewBatch>(saved) }.getOrNull()?.let { ReviewBatch(it.day, it.cardIds, it.results) }
    }

    override suspend fun saveReviewBatch(batch: ReviewBatch) = write(REVIEW_BATCH, Json.encodeToString(SavedReviewBatch(batch.day, batch.cardIds, batch.results)))

    /** 말하기 연습의 기본 연습 시간(분). 처음 20분이다(F16.2). */
    val practiceMinutes: Int get() = speaking.value.minutes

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

    /** 말하기 연습과 복습 설정(F19.1). 복습 알림은 바뀔 때마다 다시 건다. */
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

    /** 첫 분석을 시작할 때 알림 권한을 한 번 물었는가(#229). 거절해도 다시 묻지 않는다. */
    var notificationsAsked: Boolean
        get() = read(NOTIFICATIONS_ASKED) == "true"
        set(value) = write(NOTIFICATIONS_ASKED, value.toString())

    /** 디버깅 화면의 설정 패널. 문항 파일은 수십 KB 라 길이만 보인다. 회차별 출제 목록은 DB 패널의 회차로 찾는다. */
    fun debugRows(): List<Pair<String, String>> = listOf(THEME_MODE, MODEL_ID, FELL_BACK_FROM, VOICE_CONSENT, LIVE_VOICE_CONSENT, ANSWER_TIMER, HAPTICS, TARGET_GRADE).map { it to (read(it) ?: "(none)") } +
        (QUESTION_FILE to (read(QUESTION_FILE)?.let { "${it.length} chars" } ?: "(none)"))

    companion object {
        private const val THEME_MODE = "theme_mode"
        private const val MODEL_ID = "model_id"
        private const val FELL_BACK_FROM = "model_fell_back_from"
        private const val VOICE_CONSENT = "voice_consent"
        private const val LIVE_VOICE_CONSENT = "live_voice_consent"
        private const val ANSWER_TIMER = "answer_timer"
        private const val QUESTION_FILE = "question_file"
        private const val HAPTICS = "haptics"
        private const val NATURAL_VOICE = "natural_voice"
        private const val EXAM_QUESTIONS = "exam_questions_"
        private const val SURVEY_ANSWERS = "survey_answers"
        private const val NOTIFICATIONS_ASKED = "notifications_asked"
        private const val TARGET_GRADE = "target_grade"
        private const val REVIEW_SILENT = "review_silent"
        private const val REVIEW_AMOUNT = "review_amount"
        private const val REVIEW_BATCH = "review_batch"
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

/** 설정에 적는 복습 묶음. 화면 모듈에는 직렬화 플러그인이 없어서 앱 층이 같은 모양으로 옮겨 적는다. */
@Serializable
private class SavedReviewBatch(val day: Long, val cardIds: List<Long>, val results: List<Pair<Long, Rating?>>)
