package io.github.nosorae.aiopic.apps.opic.shared

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.nosorae.aiopic.ui.featuresettings.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Android 앱 틀을 그래프째 띄워 탭 표시와 뒤로가기를 Activity 의 뒤로가기 디스패처로 확인한다. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class AppShellTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val settings = AppSettings.inMemory()

    private val graph by lazy { testAppGraph(settings) }

    private fun start(vararg stack: AppRoute) = rule.setContent { AppShell(graph, startStack = stack.toList()) }

    private fun pressBack() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun `애니메이션 배율을 끄면 동작 줄이기로 본다`() {
        val resolver = rule.activity.contentResolver
        assertFalse(rule.activity.animationsOff())

        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

        assertTrue(rule.activity.animationsOff())
    }

    private fun waitForText(text: String) = rule.waitUntil(5_000) { rule.onAllNodes(hasText(text, substring = true) or hasContentDescription(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun `F24_1 앱을 켜면 대화 탭이 먼저 보이고 하단 탭은 대화 실수 설정 셋이다`() {
        rule.setContent { AppShell(graph) }

        waitForText("채팅만 보기")
        listOf("대화", "실수", "설정").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
    }

    @Test
    fun `Android 하위 화면에서는 하단 탭을 숨긴다`() {
        start(AppRoute.TalkTab, AppRoute.Partner)

        rule.onNodeWithText("실수").assertDoesNotExist()
    }

    @Test
    fun `하위 화면에서 뒤로가기를 누르면 대화 탭으로 돌아가고 탭이 다시 보인다`() {
        start(AppRoute.TalkTab, AppRoute.Partner)

        pressBack()

        rule.onNodeWithText("실수").assertIsDisplayed()
    }

    @Test
    fun `탭을 누르면 그 탭 화면으로 가고 뒤로가기로 대화 탭에 돌아온다`() {
        start(AppRoute.TalkTab)
        waitForText("채팅만 보기")
        rule.onNodeWithText("설정").performClick()
        rule.onNodeWithContentDescription("채팅만 보기").assertDoesNotExist()

        pressBack()

        waitForText("채팅만 보기")
    }

    @Test
    fun `세 탭을 차례로 누르면 탭마다 제 화면이 보인다`() {
        start(AppRoute.TalkTab)

        rule.onNodeWithText("실수").performClick()
        waitForText("아직 새 실수가 없어요")
        rule.onNodeWithText("설정").performClick()
        rule.onNodeWithText("대화 정리 모델").assertIsDisplayed()
        rule.onNodeWithText("대화").performClick()
        waitForText("채팅만 보기")
    }

    @Test
    fun `F24_2 설정 맨 위 내 원어민 줄을 누르면 내 원어민 화면이 열리고 뒤로가기로 설정에 돌아온다`() {
        start(AppRoute.TalkTab, AppRoute.Settings)

        rule.onNodeWithTag("settings-partner").performClick()
        waitForText("원어민에게 바라는 점")
        pressBack()

        rule.onNodeWithText("대화 정리 모델").assertIsDisplayed()
    }

    @Test
    fun `대화 탭 첫 안내의 내 원어민 설정하기를 누르면 내 원어민 화면이 열린다`() {
        rule.setContent { AppShell(testAppGraph(settings, talkGuideSeen = false), startStack = listOf(AppRoute.TalkTab)) }

        waitForText("내 원어민 설정하기")
        rule.onNodeWithText("내 원어민 설정하기").performClick()

        waitForText("원어민이 기억하는 내 정보")
        rule.onNodeWithText("실수").assertDoesNotExist()
    }

    @Test
    fun `F24_2 설정에 말하기 연습 묶음과 복습 묶음이 없다`() {
        start(AppRoute.TalkTab, AppRoute.Settings)

        rule.onNodeWithText("대화 정리 모델").assertIsDisplayed()
        // 두 묶음의 제목 글이다. 줄 이름이 아니라 묶음째 빠졌는지 본다.
        listOf("말하기 연습", "복습").forEach { rule.onNodeWithText(it).assertDoesNotExist() }
    }

    @Test
    fun `F27_5 대화 시대 화면만 경로로 열린다`() {
        start(AppRoute.TalkTab, AppRoute.Settings)

        // 옛 설정 줄(서베이, 틀림 표시 내보내기)은 앱이 넘기는 콜백까지 빠졌다.
        listOf("서베이", "틀림 표시 내보내기").forEach { rule.onNodeWithText(it).assertDoesNotExist() }
    }

    @Test
    fun `F9_1 설정에서 다크를 고르면 앱 틀이 보는 화면 모드가 바로 다크가 된다`() {
        start(AppRoute.TalkTab, AppRoute.Settings)

        rule.onNodeWithText("다크").performScrollTo().performClick()
        rule.waitForIdle()

        assertEquals(ThemeMode.Dark, settings.themeMode.value)
    }

    @Test
    fun `F1_2 설정의 제공사 키 줄을 누르면 키 입력 화면이 열리고 뒤로가기로 설정에 돌아온다`() {
        start(AppRoute.TalkTab, AppRoute.Settings)

        rule.onNodeWithText("Gemini").performScrollTo().performClick()
        rule.onNodeWithText("API 키 넣기").assertIsDisplayed()
        pressBack()

        rule.onNodeWithText("대화 정리 모델").assertIsDisplayed()
    }

    @Test
    fun `F1_3 설정의 무료 등급 안내 보기는 음성 전송 동의 화면으로 연결한다`() {
        start(AppRoute.TalkTab, AppRoute.Settings)

        rule.onNodeWithText("무료 등급 안내 보기").performScrollTo().performClick()

        rule.onNodeWithText("음성 전송 동의").assertIsDisplayed()
    }

    @Test
    fun `설정의 개인정보처리방침 줄을 누르면 저장소의 방침 문서를 연다`() {
        val opened = mutableListOf<String>()
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        rule.setContent {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                AppShell(testAppGraph(settings), startStack = listOf(AppRoute.TalkTab, AppRoute.Settings))
            }
        }

        rule.onNodeWithText("개인정보처리방침").performScrollTo().performClick()

        assertEquals(listOf("https://github.com/nosorae/malhaebom-opic/blob/main/docs/privacy-policy.md"), opened)
    }
}
