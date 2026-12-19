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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** 대화 탭은 앱 범위 대화를 지켜보고 버튼을 명령으로 넘긴다(F21.5, ADR 0038). */
class TalkViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val control = FakeTalkControl()
    private val info = FakeStartInfo()
    private val consent = FakeConsent()
    private val guide = FakeGuideStore(seen = true)
    private val running = TalkState("t1", Instant.parse("2026-12-17T09:00:00Z"), lines = listOf(TalkLine(true, "Hi", 1)))
    private val ended = running.copy(endedAt = Instant.parse("2026-12-17T09:10:00Z"), end = TalkEnd.Finished)

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = TalkViewModel(ObserveTalkUseCase(control), LoadTalkStartUseCase(info, consent), StartTalkUseCase(control, consent), ControlTalkUseCase(control), GiveTalkConsentUseCase(consent), ShouldShowTalkGuideUseCase(guide), HideTalkGuideUseCase(guide))

    @Test
    fun `F26_3 시작 전에는 오늘의 패턴과 진행을 읽는다`() = runTest(dispatcher) {
        info.today = TodayPatterns(listOf("a", "b", "c", "d", "e"), done = 10, total = 30)

        val viewModel = viewModel()
        advanceUntilIdle()

        assertEquals(info.today, viewModel.uiState.value.start?.today)
    }

    @Test
    fun `캐릭터를 누르면 마이크 권한을 받고 대화를 연다`() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.TapCharacter)
        val asked = viewModel.uiState.value.needsMic
        viewModel.onIntent(TalkIntent.MicGranted)
        advanceUntilIdle()

        assertTrue(asked)
        assertEquals(1, control.started.size)
    }

    @Test
    fun `ADR_0058 대화 중에 캐릭터를 다시 누르면 멈추고 또 누르면 이어 간다`() = runTest(dispatcher) {
        control.state.value = running
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.TapCharacter)
        advanceUntilIdle()
        control.state.value = running.copy(paused = true)
        advanceUntilIdle()
        viewModel.onIntent(TalkIntent.TapCharacter)
        advanceUntilIdle()

        assertEquals(listOf(TalkCommand.Pause, TalkCommand.Resume), control.sent)
        assertTrue(control.started.isEmpty())
    }

    @Test
    fun `여는 중에 또 누르면 무시한다`() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.TapCharacter)
        viewModel.onIntent(TalkIntent.TapCharacter)

        assertTrue(viewModel.uiState.value.needsMic && control.sent.isEmpty())
    }

    @Test
    fun `F21_10 동의 전이면 처음 한 번 동의를 묻고 동의하면 남긴 뒤 대화를 연다`() = runTest(dispatcher) {
        consent.given = false
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.TapCharacter)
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
    fun `동의를 닫으면 대화를 열지 않고 다시 동의할 안내를 보인다`() = runTest(dispatcher) {
        consent.given = false
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.TapCharacter)
        viewModel.onIntent(TalkIntent.ConsentDeclined)
        val declined = viewModel.uiState.value
        viewModel.onIntent(TalkIntent.TapCharacter)

        assertEquals(Triple(false, false, TalkNotice.ConsentNeeded), Triple(declined.askConsent, declined.needsMic, declined.notice))
        assertTrue(viewModel.uiState.value.askConsent && !consent.given && control.started.isEmpty())
    }

    @Test
    fun `동의한 뒤에는 다시 묻지 않는다`() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.TapCharacter)

        assertEquals(false to true, viewModel.uiState.value.askConsent to viewModel.uiState.value.needsMic)
    }

    @Test
    fun `F21_10 키가 없으면 눌러도 시작하지 않는다`() = runTest(dispatcher) {
        info.hasKey = false
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.TapCharacter)

        assertEquals(false to false, viewModel.uiState.value.needsMic to viewModel.uiState.value.askConsent)
    }

    @Test
    fun `마이크를 거절하면 시작하지 않고 설정 안내를 보인다`() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.TapCharacter)
        viewModel.onIntent(TalkIntent.MicDenied)
        advanceUntilIdle()

        assertEquals(true to emptyList<String>(), viewModel.uiState.value.micDenied to control.started)
    }

    @Test
    fun `ADR_0058 지켜보던 대화가 끝나도 정리 화면으로 가지 않고 말풍선을 남긴다`() = runTest(dispatcher) {
        control.state.value = running
        val viewModel = viewModel()
        advanceUntilIdle()

        control.state.value = ended
        advanceUntilIdle()

        assertEquals(running.lines, viewModel.uiState.value.lines)
        assertNull(viewModel.uiState.value.talk)
    }

    @Test
    fun `ADR_0058 말하다 연결이 끊기면 말풍선을 남긴 채 다시 붙는다`() = runTest(dispatcher) {
        control.state.value = running
        val viewModel = viewModel()
        advanceUntilIdle()

        control.state.value = running.copy(endedAt = running.startedAt, end = TalkEnd.Dropped)
        advanceUntilIdle()
        val next = TalkState("t2", running.startedAt, lines = listOf(TalkLine(false, "Welcome back", 2)))
        control.state.value = next
        advanceUntilIdle()

        assertEquals(1, control.started.size)
        assertEquals(running.lines + next.lines, viewModel.uiState.value.lines)
    }

    @Test
    fun `ADR_0058 비우기는 말풍선을 지우고 대화를 새로 연다`() = runTest(dispatcher) {
        control.state.value = running
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Clear)
        viewModel.onIntent(TalkIntent.ClearConfirmed)
        advanceUntilIdle()
        control.state.value = ended
        advanceUntilIdle()

        assertEquals(listOf(TalkCommand.Finish), control.sent)
        assertEquals(1, control.started.size)
        assertTrue(viewModel.uiState.value.lines.isEmpty())
    }

    @Test
    fun `ADR_0058 대화가 없을 때 비우기는 남은 말풍선만 지운다`() = runTest(dispatcher) {
        control.state.value = running
        val viewModel = viewModel()
        advanceUntilIdle()
        control.state.value = ended
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Clear)
        viewModel.onIntent(TalkIntent.ClearConfirmed)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.lines.isEmpty() && control.sent.isEmpty() && control.started.isEmpty())
    }

    @Test
    fun `비우기를 누르면 묻기만 하고 아직 지우지 않는다`() = runTest(dispatcher) {
        control.state.value = running
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Clear)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.askClear)
        assertEquals(running.lines, viewModel.uiState.value.lines)
        assertTrue(control.sent.isEmpty())
    }

    @Test
    fun `비우기 확인을 취소하면 말풍선과 대화가 그대로다`() = runTest(dispatcher) {
        control.state.value = running
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.Clear)
        viewModel.onIntent(TalkIntent.ClearCanceled)
        advanceUntilIdle()

        assertEquals(false to running.lines, viewModel.uiState.value.askClear to viewModel.uiState.value.lines)
        assertTrue(control.sent.isEmpty() && control.started.isEmpty())
    }

    @Test
    fun `앞서 끝난 대화로 탭을 열면 빈 채팅이다`() = runTest(dispatcher) {
        control.state.value = ended

        val viewModel = viewModel()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.lines.isEmpty())
    }

    @Test
    fun `F21_12 무료 한도로 끝나면 이유를 보이고 다시 붙지 않는다`() = runTest(dispatcher) {
        control.state.value = running
        val viewModel = viewModel()
        advanceUntilIdle()

        control.state.value = running.copy(endedAt = running.startedAt, end = TalkEnd.Quota)
        advanceUntilIdle()

        assertEquals(TalkNotice.Quota, viewModel.uiState.value.notice)
        assertTrue(control.started.isEmpty())
    }

    @Test
    fun `F21_12 연결을 못 하고 끊겨 끝나면 망 문제를 보이고 다시 붙지 않는다`() = runTest(dispatcher) {
        control.state.value = running.copy(lines = emptyList())
        val viewModel = viewModel()
        advanceUntilIdle()

        control.state.value = running.copy(lines = emptyList(), endedAt = running.startedAt, end = TalkEnd.Dropped)
        advanceUntilIdle()

        assertEquals(TalkNotice.Network, viewModel.uiState.value.notice)
        assertTrue(control.started.isEmpty())
    }

    @Test
    fun `F21_12 키가 거부되면 키 거부를 보인다`() = runTest(dispatcher) {
        control.state.value = running.copy(lines = emptyList())
        val viewModel = viewModel()
        advanceUntilIdle()

        control.state.value = running.copy(lines = emptyList(), endedAt = running.startedAt, end = TalkEnd.KeyRejected, failStatus = 403)
        advanceUntilIdle()

        assertEquals(TalkNotice.KeyRejected, viewModel.uiState.value.notice)
        assertTrue(control.started.isEmpty())
    }

    @Test
    fun `F21_12 그 밖의 오류면 실패와 상태 코드를 보인다`() = runTest(dispatcher) {
        control.state.value = running.copy(lines = emptyList())
        val viewModel = viewModel()
        advanceUntilIdle()

        control.state.value = running.copy(lines = emptyList(), endedAt = running.startedAt, end = TalkEnd.Failed, failStatus = 500)
        advanceUntilIdle()

        assertEquals(TalkNotice.Failed, viewModel.uiState.value.notice)
        assertEquals(500, viewModel.uiState.value.failStatus)
    }

    @Test
    fun `F21_8 오른쪽 위 버튼은 채팅만 보기를 켜고 끈다`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onIntent(TalkIntent.ToggleChatOnly)
        val on = viewModel.uiState.value.chatOnly
        viewModel.onIntent(TalkIntent.ToggleChatOnly)

        assertEquals(true to false, on to viewModel.uiState.value.chatOnly)
    }

    @Test
    fun `대화 탭에 처음 들어오면 첫 안내를 보인다`() = runTest(dispatcher) {
        guide.seen = false

        val viewModel = viewModel()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.showGuide)
    }

    @Test
    fun `다시 보지 않기로 닫았으면 첫 안내를 보이지 않는다`() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.showGuide)
    }

    @Test
    fun `다시 보지 않기 없이 닫으면 안내만 닫고 남기지 않는다`() = runTest(dispatcher) {
        guide.seen = false
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.CloseGuide)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.showGuide)
        assertFalse(guide.seen)
    }

    @Test
    fun `다시 보지 않기를 고르고 닫으면 다음부터 보이지 않게 남긴다`() = runTest(dispatcher) {
        guide.seen = false
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.ToggleGuideNeverAgain)
        viewModel.onIntent(TalkIntent.CloseGuide)
        advanceUntilIdle()

        assertTrue(guide.seen)
    }

    @Test
    fun `동의 대화상자가 떠 있으면 첫 안내를 그 위에 띄우지 않는다`() = runTest(dispatcher) {
        guide.seen = false
        consent.given = false
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onIntent(TalkIntent.TapCharacter)

        assertFalse(viewModel.uiState.value.showGuide)
    }
}
