package io.github.nosorae.aiopic.ui.featuretalk

import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.nosorae.aiopic.ui.design.BomTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 대화 탭 첫 안내와 다시 보지 않기(#402). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class TalkGuideTest {
    @get:Rule val rule = createComposeRule()

    private val control = FakeTalkControl()
    private val consent = FakeConsent()
    private val guide = FakeGuideStore(seen = false)
    private var partnerOpened = 0

    private fun viewModel() = TalkViewModel(
        ObserveTalkUseCase(control),
        LoadTalkStartUseCase(FakeStartInfo(), consent),
        StartTalkUseCase(control, consent),
        ControlTalkUseCase(control),
        GiveTalkConsentUseCase(consent),
        ShouldShowTalkGuideUseCase(guide),
        HideTalkGuideUseCase(guide),
    )

    private fun show(viewModel: TalkViewModel) = rule.setContent {
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        BomTheme { TalkScreen(state, viewModel::onIntent, PlaceholderAvatar, {}, {}, onOpenPartner = { partnerOpened++ }) }
    }

    private val message = "원어민에게 바라는 점을 정하면 교정을 더 잘 받아요"

    @Test
    fun `대화 탭에 처음 들어오면 첫 안내를 보인다`() {
        show(viewModel())

        rule.onNodeWithText(message).assertExists()
    }

    @Test
    fun `그냥 시작하기를 누르면 안내를 닫는다`() {
        show(viewModel())

        rule.onNodeWithText("그냥 시작하기").performClick()

        rule.onNodeWithText(message).assertDoesNotExist()
        assertEquals(false, guide.seen)
    }

    @Test
    fun `다시 보지 않기를 고르고 닫으면 다음 진입에 안내가 없다`() {
        show(viewModel())

        rule.onNodeWithText("다시 보지 않기").performClick()
        rule.onNodeWithText("그냥 시작하기").performClick()
        rule.waitForIdle()

        assertTrue(guide.seen)
        assertEquals(false, viewModel().also { rule.waitForIdle() }.uiState.value.showGuide)
    }

    @Test
    fun `내 원어민 설정하기를 누르면 안내를 닫고 내 원어민 화면을 연다`() {
        show(viewModel())

        rule.onNodeWithText("내 원어민 설정하기").performClick()

        assertEquals(1, partnerOpened)
        rule.onNodeWithText(message).assertDoesNotExist()
    }

    @Test
    fun `다시 보지 않기 줄은 체크박스 하나로 읽히고 48dp 이상 눌린다`() {
        show(viewModel())

        rule.onNodeWithText("다시 보지 않기")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `안내 버튼은 48dp 이상 눌린다`() {
        show(viewModel())

        rule.onNodeWithText("내 원어민 설정하기").assertHeightIsAtLeast(48.dp)
        rule.onNodeWithText("그냥 시작하기").assertHeightIsAtLeast(48.dp)
    }
}
