package io.github.nosorae.aiopic.apps.opic.shared

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.createGraphFactory
import io.github.nosorae.aiopic.engine.aigemini.GeminiAnalyzer
import io.github.nosorae.aiopic.engine.aigemini.GeminiModels
import io.github.nosorae.aiopic.engine.aigemini.GeminiTalkLink
import io.github.nosorae.aiopic.engine.aigemini.GeminiTalkWriter
import io.github.nosorae.aiopic.engine.answer.analysis.AnalysisJobs
import io.github.nosorae.aiopic.engine.answer.check.choose
import io.github.nosorae.aiopic.engine.answer.model.JobKind
import io.github.nosorae.aiopic.engine.answer.model.ModelInfo
import io.github.nosorae.aiopic.engine.answer.port.AnalysisResult
import io.github.nosorae.aiopic.engine.answer.port.ModelCatalog
import io.github.nosorae.aiopic.engine.answer.port.Prompt
import io.github.nosorae.aiopic.engine.answer.port.Recording
import io.github.nosorae.aiopic.engine.answer.port.TextAnalysis
import io.github.nosorae.aiopic.engine.answer.port.Transcriber
import io.github.nosorae.aiopic.engine.answer.port.Transcript
import io.github.nosorae.aiopic.engine.answer.port.TranscriptAnalyzer
import io.github.nosorae.aiopic.engine.answer.route.AnswerRouter
import io.github.nosorae.aiopic.engine.answer.store.OpicDatabase
import io.github.nosorae.aiopic.engine.answer.store.OpicStore
import io.github.nosorae.aiopic.engine.question.model.Question
import io.github.nosorae.aiopic.engine.session.model.AnalysisError
import io.github.nosorae.aiopic.engine.talk.TalkSession
import io.github.nosorae.aiopic.engine.talk.TalkStore
import io.github.nosorae.aiopic.engine.talk.TalkWrapJob
import io.github.nosorae.aiopic.engine.talk.WishesStore
import io.github.nosorae.aiopic.engine.talk.todayPatterns
import io.github.nosorae.aiopic.libs.debug.DebugLevel
import io.github.nosorae.aiopic.libs.debug.DebugTools
import io.github.nosorae.aiopic.libs.duplexaudio.api.DuplexAudio
import io.github.nosorae.aiopic.libs.keyvault.api.KeyVault
import io.github.nosorae.aiopic.libs.llmgemini.GeminiClient
import io.github.nosorae.aiopic.libs.llmgemini.api.LlmRequest
import io.github.nosorae.aiopic.libs.llmgemini.api.LlmResult
import io.github.nosorae.aiopic.libs.workqueue.api.WorkQueue
import io.github.nosorae.aiopic.packs.opicen.talkProfile
import io.github.nosorae.aiopic.ui.featurelive.LiveConsent
import io.github.nosorae.aiopic.ui.featureonboarding.DomainError
import io.github.nosorae.aiopic.ui.featureonboarding.DomainResult
import io.github.nosorae.aiopic.ui.featureonboarding.consent.ConsentViewModel
import io.github.nosorae.aiopic.ui.featureonboarding.consent.VoiceConsent
import io.github.nosorae.aiopic.ui.featureonboarding.key.KeyChecker
import io.github.nosorae.aiopic.ui.featureonboarding.key.KeyEntryViewModel
import io.github.nosorae.aiopic.ui.featureonboarding.start.DecideStartUseCase
import io.github.nosorae.aiopic.ui.featureonboarding.start.StartViewModel
import io.github.nosorae.aiopic.ui.featuresettings.SettingsViewModel
import io.github.nosorae.aiopic.ui.featuresettings.consent.PendingAnalysis
import io.github.nosorae.aiopic.ui.featuresettings.haptics.HapticsStore
import io.github.nosorae.aiopic.ui.featuresettings.model.ModelSelectionStore
import io.github.nosorae.aiopic.ui.featuresettings.speaking.SpeakingPrefsStore
import io.github.nosorae.aiopic.ui.featuresettings.theme.ThemeModeStore
import io.github.nosorae.aiopic.ui.featuretalk.MistakesSeenStore
import io.github.nosorae.aiopic.ui.featuretalk.MistakesViewModel
import io.github.nosorae.aiopic.ui.featuretalk.ObserveUnseenMistakesUseCase
import io.github.nosorae.aiopic.ui.featuretalk.PartnerViewModel
import io.github.nosorae.aiopic.ui.featuretalk.TalkCommand
import io.github.nosorae.aiopic.ui.featuretalk.TalkControl
import io.github.nosorae.aiopic.ui.featuretalk.TalkStartInfo
import io.github.nosorae.aiopic.ui.featuretalk.TalkViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.time.Clock

/**
 * 앱 하나의 DI 그래프. 화면은 여기서 ViewModel 이나 assisted 팩토리를 꺼낸다(ADR 0004, 0007).
 * 기기에 묶인 것(키 보관소, DB, 대기열, 말하면서 듣는 오디오)은 플랫폼 진입점이 만들어 [Factory] 인자로 넘긴다.
 * 그래서 공통 테스트가 메모리 가짜로 같은 그래프를 만든다.
 */
@DependencyGraph(AppScope::class)
interface AppGraph {
    val startViewModel: StartViewModel

    /** 첫 실행 화면(S1, S2)을 마친 뒤 다음 화면을 다시 정한다(F1.0). */
    val decideStartUseCase: DecideStartUseCase

    val keyEntryViewModelFactory: KeyEntryViewModel.Factory

    val consentViewModel: ConsentViewModel

    val settingsViewModel: SettingsViewModel

    /** 대화 탭(S23). */
    val talkViewModel: TalkViewModel

    /** 실수 탭(S25). */
    val mistakesViewModel: MistakesViewModel

    /** 내 원어민(S26). */
    val partnerViewModel: PartnerViewModel

    /** 앱 틀이 하단 실수 탭 점(D11)을 그릴 때 구독한다. */
    val observeUnseenMistakes: ObserveUnseenMistakesUseCase

    /** 앱 틀이 구독해서 화면 모드를 고르는 즉시 테마를 바꾼다(F9.1). */
    val themeModeStore: ThemeModeStore

    /** 앱 틀이 플랫폼 진동에 설정의 진동 켜기/끄기를 씌울 때 쓴다. */
    val settings: AppSettings

    /**
     * 분석 작업 표(#205). 대화 정리(F25.1)가 이 표로 돈다. 플랫폼 대기열이 깨어날 때마다 [AnalysisJobs.drain] 을 부르고, 앱 틀이 켤 때 [AnalysisJobs.recover] 를 부른다.
     * 대기열은 그래프보다 먼저 만들어져서 이 값을 나중에 이어 준다.
     */
    val analysisJobs: AnalysisJobs

    /** 디버깅 화면의 DB 패널과 정리 진행 알림이 읽는다. */
    val opicStore: OpicStore

    /** 원어민이 기억하는 사실, 실수, 대화 기록(F22, F23). */
    val talkStore: TalkStore

    @SingleIn(AppScope::class)
    @Provides
    fun talkStore(database: OpicDatabase): TalkStore = TalkStore(database)

    /** 지금 도는 원어민 대화(F21.5, ADR 0038). 대화마다 duplex 연결 하나를 새로 만든다. */
    val runningTalk: RunningTalk

    @SingleIn(AppScope::class)
    @Provides
    fun runningTalk(audio: DuplexAudio, keyVault: KeyVault, talkStore: TalkStore, clock: Clock, settings: AppSettings, jobs: AnalysisJobs): RunningTalk = RunningTalk(
        newSession = { scope ->
            val link = GeminiTalkLink(apiKey = { keyVault.get(GeminiModels.PROVIDER) }, voice = TALK_VOICE_NAME)
            TalkSession(talkProfile(), link, audio, talkStore, settings, clock, scope, onFinished = jobs::enqueueTalk, onTurn = jobs::enqueueTalk)
        },
        // 앱이 죽어 남은 대화도 닫고 정리를 넣는다(F21.9, F25.1).
        closeOpen = { talkStore.closeOpenTalks().forEach { jobs.enqueueTalk(it) } },
        audio = audio,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
    )

    /** 대화 화면도 앱 범위 대화를 지켜보고 명령만 넘긴다(ADR 0038). */
    @Provides
    fun talkControl(talk: RunningTalk): TalkControl = object : TalkControl {
        override val state = talk.state

        override suspend fun start(id: String) = talk.start(id)

        override suspend fun command(command: TalkCommand) = talk.command(
            when (command) {
                TalkCommand.Pause -> LiveCommand.Pause
                TalkCommand.Resume -> LiveCommand.Resume
                TalkCommand.Finish -> LiveCommand.Finish
            },
        )
    }

    /** 오늘의 패턴은 팩의 패턴 목록과 끝낸 대화 수로 고른다(F26.2, F26.3). */
    @Provides
    fun talkStartInfo(keyVault: KeyVault, talkStore: TalkStore): TalkStartInfo = object : TalkStartInfo {
        override suspend fun hasKey() = keyVault.get(GeminiModels.PROVIDER) != null

        override suspend fun todayPatterns() = todayPatterns(talkProfile().patterns, talkStore.finishedTalks())
    }

    @Provides fun wishesStore(settings: AppSettings): WishesStore = settings

    @Provides fun mistakesSeenStore(settings: AppSettings): MistakesSeenStore = settings

    /** 분석 작업 표와 앱 밖 진행 알림이 같은 시계로 시각을 잰다(#229). */
    val clock: Clock

    @Provides fun clock(): Clock = Clock.System

    @Provides fun voiceConsent(settings: AppSettings): VoiceConsent = settings

    @Provides fun provideThemeModeStore(settings: AppSettings): ThemeModeStore = settings

    @Provides fun provideModelSelectionStore(settings: AppSettings): ModelSelectionStore = settings

    @Provides fun hapticsStore(settings: AppSettings): HapticsStore = settings

    @Provides fun liveConsent(settings: AppSettings): LiveConsent = settings

    @Provides fun speakingPrefsStore(settings: AppSettings): SpeakingPrefsStore = settings

    @Provides fun pendingAnalysis(jobs: AnalysisJobs): PendingAnalysis = PendingAnalysis(jobs::cancelAll)

    // ponytail: 첫 버전은 제공사가 Gemini 하나라 목록도 하나다.
    @Provides fun modelCatalog(): ModelCatalog = GeminiModels

    @Provides
    fun keyChecker(client: GeminiClient): KeyChecker = KeyChecker { _, key ->
        // ponytail: 키 확인 전용 API 가 없어 기본 모델에 짧은 요청을 보낸다. 무료 키의 하루 한도에서 한 번을 쓴다.
        val result = client.generate(LlmRequest(apiKey = key, model = GeminiModels.defaultModel.id, prompt = "Reply with OK."))
        DebugTools.log(if (result is LlmResult.Success) DebugLevel.Info else DebugLevel.Warn, "KeyCheck", result.toString())
        geminiKeyCheck(result)
    }

    @SingleIn(AppScope::class)
    @Provides
    fun opicStore(database: OpicDatabase): OpicStore = OpicStore(database)

    @SingleIn(AppScope::class)
    @Provides
    fun analysisJobs(store: OpicStore, queue: WorkQueue, client: GeminiClient, keyVault: KeyVault, settings: AppSettings, clock: Clock, talkStore: TalkStore): AnalysisJobs {
        val gemini = GeminiAnalyzer(client) { keyVault.get(GeminiModels.PROVIDER) }
        return AnalysisJobs(
            store = store,
            router = AnswerRouter(gemini, NoTwoStepPath, NoTwoStepPath),
            grader = gemini,
            // ponytail: 녹음 분석(답변, 회차 등급)은 앱에서 뺐다(F27.5). 이전 버전이 남긴 녹음 작업은 보내지 않고 동의 없음으로 바로 끝낸다.
            // 그래서 요청을 만드는 두 함수는 불리지 않는다. 작업 표를 대화 정리 전용으로 줄이는 것은 engine/answer 를 지우는 노드가 한다.
            consented = { false },
            online = { queue.online },
            answerRequest = { error("녹음 분석은 앱에서 뺐다") },
            gradeRequest = { error("녹음 분석은 앱에서 뺐다") },
            wake = queue::wake,
            clock = clock,
            works = mapOf(JobKind.Talk to talkWrapJob(talkStore, client, keyVault, settings, clock)),
        )
    }

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(
            @Provides settings: AppSettings,
            @Provides keyVault: KeyVault,
            @Provides database: OpicDatabase,
            @Provides workQueue: WorkQueue,
            @Provides duplexAudio: DuplexAudio,
            @Provides gemini: GeminiClient,
        ): AppGraph
    }
}

/** 원어민 목소리(F21.1). ponytail: duplex 모델이 받는 목소리 목록이 문서에 없어 남성 목소리 하나를 골랐다. duplex-trial 에서 확인한다. */
internal const val TALK_VOICE_NAME = "Puck"

/**
 * 플랫폼 진입점이 Metro 컴파일러 플러그인 없이 그래프를 만들 수 있게 여기서 만든다. 인자는 [AppGraph.Factory] 와 같다.
 * [gemini] 는 앱이 기본값을 쓰고, 테스트가 저장해 둔 Gemini 응답으로 바꾼다.
 */
fun createAppGraph(
    settings: AppSettings,
    keyVault: KeyVault,
    database: OpicDatabase,
    workQueue: WorkQueue,
    duplexAudio: DuplexAudio,
    gemini: GeminiClient = GeminiClient(),
): AppGraph = createGraphFactory<AppGraph.Factory>().create(settings, keyVault, database, workQueue, duplexAudio, gemini)

/** 키 확인 요청 결과를 키 입력 화면의 결과로 옮긴다(F1.1). 모델이 없다는 답도 키는 통과했다는 뜻이다. */
internal fun geminiKeyCheck(result: LlmResult): DomainResult<Unit> = when (result) {
    is LlmResult.Success, LlmResult.ModelNotFound -> DomainResult.Success(Unit)
    LlmResult.InvalidKey -> DomainResult.Failure(DomainError.InvalidKey)
    is LlmResult.Retryable, is LlmResult.Rejected -> DomainResult.Failure(DomainError.Unavailable)
}

/** 대화 정리(F25.1). 대화 전문을 설정에서 고른 분석 모델로 보낸다. */
internal fun talkWrapJob(talks: TalkStore, client: GeminiClient, keyVault: KeyVault, settings: AppSettings, clock: Clock) = TalkWrapJob(
    store = talks,
    writer = GeminiTalkWriter(client, { keyVault.get(GeminiModels.PROVIDER) }, { GeminiModels.choose(settings.selectedModelId()).model }),
    clock = clock,
)

// ponytail: 녹음 분석을 앱에서 빼서 두 단계 경로(받아쓰기, 글 분석)는 불리지 않는다. 작업 표가 경로를 받아서 빈 구현을 넘긴다.
private object NoTwoStepPath : Transcriber, TranscriptAnalyzer {
    override suspend fun transcribe(recording: Recording): AnalysisResult<Transcript> = AnalysisResult.Failed(AnalysisError.Rejected)

    override suspend fun analyze(model: ModelInfo, prompt: Prompt, question: Question, transcript: Transcript): AnalysisResult<TextAnalysis> = AnalysisResult.Failed(AnalysisError.Rejected)
}
