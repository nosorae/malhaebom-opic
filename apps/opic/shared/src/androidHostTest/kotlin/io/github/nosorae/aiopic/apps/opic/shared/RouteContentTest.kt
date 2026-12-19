package io.github.nosorae.aiopic.apps.opic.shared

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.nosorae.aiopic.ui.design.BomTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 모든 경로가 제 화면 모듈의 Route 를 그리는지 본다. 제목만 그리던 임시 화면에는 없는, 화면마다 고유한 문구로 확인한다. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class RouteContentTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** 경로를 더하면 이 when 이 컴파일되지 않아 기대 문구를 함께 적게 된다. */
    private fun screenText(route: AppRoute): String = when (route) {
        AppRoute.TalkTab -> "채팅만 보기"
        AppRoute.MistakesTab -> "아직 새 실수가 없어요"
        AppRoute.Partner -> "원어민에게 바라는 점"
        AppRoute.Settings -> "대화 정리 모델"
        is AppRoute.KeyEntry, AppRoute.StartKeyEntry -> "키 확인하고 저장"
        AppRoute.FreeTierNotice, AppRoute.StartConsent -> "동의하고 계속하기"
        AppRoute.AppInfo -> "SEED Design by 당근마켓"
    }

    private fun assertDraws(route: AppRoute) {
        val graph = testAppGraph()
        rule.setContent { BomTheme { RouteContent(route, graph, onOpen = {}, onBack = {}, onRestart = {}) } }

        rule.waitUntil(5_000) { rule.onAllNodes(hasText(screenText(route), substring = true) or hasContentDescription(screenText(route))).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun talkTab() = assertDraws(AppRoute.TalkTab)

    @Test fun mistakesTab() = assertDraws(AppRoute.MistakesTab)

    @Test fun partner() = assertDraws(AppRoute.Partner)

    @Test fun settings() = assertDraws(AppRoute.Settings)

    @Test fun keyEntry() = assertDraws(AppRoute.KeyEntry("gemini"))

    @Test fun freeTierNotice() = assertDraws(AppRoute.FreeTierNotice)

    @Test fun appInfo() = assertDraws(AppRoute.AppInfo)

    @Test fun startKeyEntry() = assertDraws(AppRoute.StartKeyEntry)

    @Test fun startConsent() = assertDraws(AppRoute.StartConsent)
}
