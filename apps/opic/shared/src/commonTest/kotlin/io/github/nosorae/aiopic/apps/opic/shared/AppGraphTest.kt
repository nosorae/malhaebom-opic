package io.github.nosorae.aiopic.apps.opic.shared

import io.github.nosorae.aiopic.apps.opic.shared.data.FakeWorkQueue
import io.github.nosorae.aiopic.apps.opic.shared.data.inMemoryDatabase
import io.github.nosorae.aiopic.engine.answer.model.AnalysisJob
import io.github.nosorae.aiopic.engine.answer.model.JobKind
import io.github.nosorae.aiopic.engine.answer.model.JobState
import io.github.nosorae.aiopic.libs.duplexaudio.api.DuplexAudio
import io.github.nosorae.aiopic.libs.duplexaudio.api.MicChunk
import io.github.nosorae.aiopic.libs.keyvault.api.KeyVault
import io.github.nosorae.aiopic.libs.llmgemini.GeminiClient
import io.github.nosorae.aiopic.libs.llmgemini.api.LlmResult
import io.github.nosorae.aiopic.ui.featureonboarding.DomainError
import io.github.nosorae.aiopic.ui.featureonboarding.DomainResult
import io.github.nosorae.aiopic.ui.featureonboarding.consent.ConsentIntent
import io.github.nosorae.aiopic.ui.featureonboarding.key.KeyProvider
import io.github.nosorae.aiopic.ui.featureonboarding.start.StartDestination
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/**
 * 기기 대신 메모리에 두는 플랫폼 인자로 그래프를 만든다. 앱 틀 테스트도 이것을 쓴다.
 * 대화 탭 첫 안내는 기본으로 본 것으로 둔다. 안내 모양과 동작은 화면 모듈이 따로 보고, 앱 틀 테스트는 대화 탭을 그대로 본다.
 */
fun testAppGraph(settings: AppSettings = AppSettings.inMemory(), keyVault: KeyVault = FakeKeyVault(), gemini: GeminiClient = GeminiClient(), talkGuideSeen: Boolean = true): AppGraph = createAppGraph(
    settings = settings.also { if (talkGuideSeen) it.talkGuideSeen = true },
    keyVault = keyVault,
    database = inMemoryDatabase(),
    workQueue = FakeWorkQueue(),
    duplexAudio = FakeDuplexAudio,
    gemini = gemini,
)

/**
 * 부른 스레드에서 바로 답하는 가짜 Gemini. 다른 스레드에서 답하면 그동안 테스트 시계가 넘어가 분석 작업의 시간 제한(2분)에 걸린다.
 */
fun mockEngine(handler: MockRequestHandler) = MockEngine(
    MockEngineConfig().apply {
        dispatcher = Dispatchers.Unconfined
        addHandler(handler)
    },
)

class FakeKeyVault : KeyVault {
    private val keys = mutableMapOf<String, String>()

    override suspend fun get(provider: String): String? = keys[provider]

    override suspend fun put(provider: String, key: String) {
        keys[provider] = key
    }

    override suspend fun delete(provider: String) {
        keys.remove(provider)
    }
}

/** 대화 오디오. 마이크는 아무것도 내지 않고 재생은 버린다. */
object FakeDuplexAudio : DuplexAudio {
    override val mic: Flow<MicChunk> = emptyFlow()
    override val micLevel: StateFlow<Float> = MutableStateFlow(0f)
    override val playbackLevel: StateFlow<Float> = MutableStateFlow(0f)

    override fun play(pcm: ByteArray) = Unit

    override fun flush() = Unit
}

class AppGraphTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `그래프 하나로 모든 화면의 ViewModel 과 분석 처리기를 만든다`() {
        val graph = testAppGraph()

        graph.startViewModel
        graph.consentViewModel
        graph.keyEntryViewModelFactory.create(KeyProvider.Gemini)
        graph.settingsViewModel
        graph.talkViewModel
        graph.mistakesViewModel
        graph.partnerViewModel
        graph.analysisJobs
    }

    @Test
    fun `F27_5 이전 버전이 남긴 녹음 분석 작업은 보내지 않고 바로 실패로 끝난다`() = runTest(dispatcher) {
        var requests = 0
        val graph = testAppGraph(
            keyVault = FakeKeyVault().apply { put(KeyProvider.Gemini.id, "test-key") },
            gemini = GeminiClient(
                HttpClient(
                    mockEngine {
                        requests++
                        respond("{}", HttpStatusCode.ServiceUnavailable)
                    },
                ),
            ),
        )
        graph.settings.give()
        graph.opicStore.save(AnalysisJob(JobKind.Answer, "a1", JobState.Queued, updatedAt = Instant.fromEpochSeconds(0)))
        graph.opicStore.save(AnalysisJob(JobKind.Grade, "s1", JobState.Queued, updatedAt = Instant.fromEpochSeconds(0)))

        graph.analysisJobs.drain()

        assertEquals(0, requests)
        assertEquals(listOf(JobState.Failed, JobState.Failed), graph.opicStore.jobs().first().map { it.state })
    }

    @Test
    fun `F1_3 동의는 그래프를 다시 만들어도 남는다`() = runTest(dispatcher) {
        val disk = mutableMapOf<String, String>()
        val keyVault = FakeKeyVault().apply { put(KeyProvider.Gemini.id, "test-key") }
        fun reopen() = testAppGraph(AppSettings(read = { disk[it] }, write = { key, value -> disk[key] = value }), keyVault)

        val before = reopen().startViewModel
        advanceUntilIdle()
        assertEquals(StartDestination.Consent, before.uiState.value.destination)

        reopen().consentViewModel.onIntent(ConsentIntent.GiveConsent)
        advanceUntilIdle()

        val after = reopen().startViewModel
        advanceUntilIdle()
        assertEquals(StartDestination.Home, after.uiState.value.destination)
    }

    @Test
    fun `F1_1 Gemini 가 키를 거절하면 틀린 키이고 연결이나 한도 문제면 잠시 못 씀이다`() {
        assertEquals(DomainResult.Success(Unit), geminiKeyCheck(LlmResult.Success("ok")))
        assertEquals(DomainResult.Failure(DomainError.InvalidKey), geminiKeyCheck(LlmResult.InvalidKey))
        assertEquals(DomainResult.Failure(DomainError.Unavailable), geminiKeyCheck(LlmResult.Retryable(429)))
        assertEquals(DomainResult.Failure(DomainError.Unavailable), geminiKeyCheck(LlmResult.Retryable(null)))
    }
}
