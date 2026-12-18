package io.github.nosorae.aiopic.ui.featuretalk

import io.github.nosorae.aiopic.engine.talk.TalkEnd
import io.github.nosorae.aiopic.engine.talk.TalkLine
import io.github.nosorae.aiopic.engine.talk.TalkState
import io.github.nosorae.aiopic.engine.talk.TodayPatterns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** 대화 탭은 앱 범위 대화를 지켜보고 버튼을 명령으로 넘긴다(F21.5, ADR 0038). */
class TalkViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val control = FakeTalkControl()
    private val info = FakeStartInfo()
    private val consent = FakeConsent()
    private val running = TalkState("t1", Instant.parse("2026-12-17T09:00:00Z"), lines = listOf(TalkLine(true, "Hi", 1)))
    private val ended = running.copy(endedAt = Instant.parse("2026-12-17T09:10:00Z"), end = TalkEnd.Finished)

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = TalkViewModel(ObserveTalkUseCase(control), LoadTalkStartUseCase(info, consent), StartTalkUseCase(control, consent), ControlTalkUseCase(control), GiveTalkConsentUseCase(consent))

    @Test
    fun `F26_3 시작 전에는 오늘의 패턴과 진행을 읽는다`() = runTest(dispatcher) {
        info.today = TodayPatterns(listOf("a", "b", "c", "d", "e"), done = 10, total = 30)

        val viewModel = viewModel()
        advanceUntilIdle()

        assertEquals(info.today, viewModel.uiState.value.start?.today)
    }

    @Test
    fun `탭에 들어오면 마이크 권한을 받고 대화를 연다`() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Enter)
        val asked = viewModel.uiState.value.needsMic
        viewModel.onIntent(TalkIntent.MicGranted)
        advanceUntilIdle()

        assertTrue(asked)
        assertEquals(1, control.started.size)
    }

    @Test
    fun `F21_10 동의 전이면 처음 한 번 동의를 묻고 동의하면 남긴 뒤 대화를 연다`() = runTest(dispatcher) {
        consent.given = false
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Enter)
        val asked = viewModel.uiState.value.askConsent to viewModel.uiState.value.needsMic
        viewModel.onIntent(TalkIntent.ConsentAccepted)
        advanceUntilIdle()
        viewModel.onIntent(TalkIntent.MicGranted)
        advanceUntilIdle()

        assertEquals(true to false, asked)
        assertTrue(consent.given && !viewModel.uiState.value.askConsent)
        assertEquals(1, control.started.size)
    }

    @Test
    fun `동의를 거절하면 대화를 열지 않고 다시 들어오면 또 묻는다`() = runTest(dispatcher) {
        consent.given = false
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Enter)
        viewModel.onIntent(TalkIntent.ConsentDeclined)
        advanceUntilIdle()
        val declined = viewModel.uiState.value
        viewModel.onIntent(TalkIntent.Leave)
        viewModel.onIntent(TalkIntent.Enter)

        assertEquals(Triple(false, false, TalkNotice.ConsentNeeded), Triple(declined.askConsent, declined.needsMic, declined.notice))
        assertTrue(viewModel.uiState.value.askConsent && !consent.given && control.started.isEmpty())
    }

    @Test
    fun `동의한 뒤에는 다시 묻지 않는다`() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Enter)

        assertEquals(false to true, viewModel.uiState.value.askConsent to viewModel.uiState.value.needsMic)
    }

    @Test
    fun `F21_10 키가 없으면 들어와도 시작하지 않는다`() = runTest(dispatcher) {
        info.hasKey = false
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Enter)

        assertEquals(false to false, viewModel.uiState.value.needsMic to viewModel.uiState.value.askConsent)
    }

    @Test
    fun `읽기 전에 들어오면 읽은 뒤에 시작한다`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onIntent(TalkIntent.Enter)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.needsMic)
    }

    @Test
    fun `대화 중에 다시 들어와도 새로 열지 않는다`() = runTest(dispatcher) {
        control.state.value = running
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Enter)

        assertEquals(false, viewModel.uiState.value.needsMic)
    }

    @Test
    fun `탭을 나가면 대화를 끝내고 정리 화면으로 끌고 가지 않는다`() = runTest(dispatcher) {
        control.state.value = running
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Leave)
        advanceUntilIdle()
        control.state.value = ended
        advanceUntilIdle()

        assertEquals(listOf(TalkCommand.Finish), control.sent)
        assertNull(viewModel.uiState.value.navigation)
    }

    @Test
    fun `권한을 묻는 사이 나가 결과가 오지 않아도 다시 들어오면 또 묻는다`() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Enter)
        viewModel.onIntent(TalkIntent.Leave)
        val left = viewModel.uiState.value
        viewModel.onIntent(TalkIntent.Enter)

        assertEquals(false to false, left.starting to left.needsMic)
        assertTrue(viewModel.uiState.value.needsMic)
    }

    @Test
    fun `권한 결과가 나간 뒤에 오면 대화를 열지 않는다`() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Enter)
        viewModel.onIntent(TalkIntent.Leave)
        viewModel.onIntent(TalkIntent.MicGranted)
        advanceUntilIdle()

        assertTrue(control.started.isEmpty() && !viewModel.uiState.value.starting)
    }

    @Test
    fun `나갔다 곧바로 들어오면(화면 재생성) 대화를 끝내지 않는다`() = runTest(dispatcher) {
        control.state.value = running
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Leave)
        viewModel.onIntent(TalkIntent.Enter)
        advanceUntilIdle()

        assertTrue(control.sent.isEmpty() && control.started.isEmpty())
    }

    @Test
    fun `끝나는 사이 다시 들어오면 끝난 뒤 새 대화를 연다`() = runTest(dispatcher) {
        control.state.value = running
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Leave)
        advanceUntilIdle()
        viewModel.onIntent(TalkIntent.Enter)
        val whileRunning = viewModel.uiState.value.needsMic
        control.state.value = ended
        advanceUntilIdle()

        assertEquals(false to true, whileRunning to viewModel.uiState.value.needsMic)
        assertNull(viewModel.uiState.value.navigation)
    }

    @Test
    fun `대화가 없을 때 나가면 아무 명령도 보내지 않는다`() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Leave)
        advanceUntilIdle()

        assertTrue(control.sent.isEmpty())
    }

    @Test
    fun `마이크를 거절하면 시작하지 않고 설정 안내를 보인다`() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Enter)
        viewModel.onIntent(TalkIntent.MicDenied)
        advanceUntilIdle()

        assertEquals(true to emptyList<String>(), viewModel.uiState.value.micDenied to control.started)
    }

    @Test
    fun `F21_5 버튼은 앱 범위 대화에 명령으로 넘긴다`() = runTest(dispatcher) {
        control.state.value = running
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Send(TalkCommand.Pause))
        viewModel.onIntent(TalkIntent.Send(TalkCommand.Finish))
        advanceUntilIdle()

        assertEquals(listOf(TalkCommand.Pause, TalkCommand.Finish), control.sent)
    }

    @Test
    fun `F25_3 지켜보던 대화가 끝나면 그 대화의 정리 화면으로 가고 패턴을 다시 읽는다`() = runTest(dispatcher) {
        control.state.value = running
        val viewModel = viewModel()
        advanceUntilIdle()
        info.today = TodayPatterns(listOf("f"), done = 5, total = 30)

        control.state.value = ended
        advanceUntilIdle()

        assertEquals(TalkDestination.Summary("t1"), viewModel.uiState.value.navigation)
        assertEquals(5 to null, viewModel.uiState.value.start?.today?.done to viewModel.uiState.value.talk)
    }

    @Test
    fun `앞서 끝난 대화로 탭을 열면 정리 화면으로 가지 않는다`() = runTest(dispatcher) {
        control.state.value = ended

        val viewModel = viewModel()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.navigation)
    }

    @Test
    fun `F21_12 무료 한도로 끝나면 정리 화면 대신 이유를 보인다`() = runTest(dispatcher) {
        control.state.value = running.copy(lines = emptyList())
        val viewModel = viewModel()
        advanceUntilIdle()

        control.state.value = running.copy(lines = emptyList(), endedAt = running.startedAt, end = TalkEnd.Quota)
        advanceUntilIdle()

        assertEquals(TalkNotice.Quota to null, viewModel.uiState.value.notice to viewModel.uiState.value.navigation)
    }

    @Test
    fun `연결을 못 하고 끊겨 끝나면 정리 화면 대신 연결 실패를 보인다`() = runTest(dispatcher) {
        control.state.value = running.copy(lines = emptyList())
        val viewModel = viewModel()
        advanceUntilIdle()

        control.state.value = running.copy(lines = emptyList(), endedAt = running.startedAt, end = TalkEnd.Dropped)
        advanceUntilIdle()

        assertEquals(TalkNotice.Failed to null, viewModel.uiState.value.notice to viewModel.uiState.value.navigation)
    }

    @Test
    fun `말 한 줄 없이 바로 끝내면 정리 화면으로 가지 않고 시작 화면에 머문다`() = runTest(dispatcher) {
        control.state.value = running.copy(lines = emptyList())
        val viewModel = viewModel()
        advanceUntilIdle()

        control.state.value = running.copy(lines = emptyList(), endedAt = running.startedAt, end = TalkEnd.Finished)
        advanceUntilIdle()

        assertEquals(null to null, viewModel.uiState.value.notice to viewModel.uiState.value.navigation)
    }

    @Test
    fun `F21_8 오른쪽 위 버튼은 채팅만 보기를 켜고 끈다`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onIntent(TalkIntent.ToggleChatOnly)
        val on = viewModel.uiState.value.chatOnly
        viewModel.onIntent(TalkIntent.ToggleChatOnly)

        assertEquals(true to false, on to viewModel.uiState.value.chatOnly)
    }
}
