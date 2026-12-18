package io.github.nosorae.aiopic.apps.opic.shared

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.nosorae.aiopic.ui.design.MontageTheme
import org.junit.Assert.assertEquals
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
        is AppRoute.TalkSummary -> "지운 대화예요"
        AppRoute.ExamTab -> "아직 마친 회차가 없습니다"
        AppRoute.PracticeTab -> "질문이 끝나면 바로 녹음돼요"
        AppRoute.History -> "아직 기록이 없습니다"
        AppRoute.ExpressionsTab -> "말하기 연습을 하면 여기에 표현이 쌓여요"
        is AppRoute.Expression -> "지워진 표현이에요"
        AppRoute.Review -> "오늘 복습할 표현이 없어요"
        AppRoute.Settings -> "분석 모델"
        is AppRoute.ReportDetail -> "이 회차를 찾을 수 없습니다."
        is AppRoute.AnswerReport -> "이 답변을 찾을 수 없습니다."
        is AppRoute.Exam -> "지금 하는 일은 어느 쪽에"
        AppRoute.Survey -> "지금 하는 일은 어느 쪽에"
        is AppRoute.Practice -> "피드백"
        is AppRoute.Coach -> "실시간 음성 전송 동의"
        is AppRoute.CoachScript -> "다시 시도"
        is AppRoute.KeyEntry, AppRoute.StartKeyEntry -> "키 확인하고 저장"
        AppRoute.FreeTierNotice, AppRoute.StartConsent -> "동의하고 계속하기"
        AppRoute.FlagExport -> "아직 \"틀림\"을 누른 교정이 없습니다"
        AppRoute.AppInfo -> "Montage by Wantedlab"
        AppRoute.Speaking -> "말하기 연습"
        is AppRoute.SpeakingSummary -> "다 봤어요"
    }

    private fun assertDraws(route: AppRoute) {
        val graph = testAppGraph()
        rule.setContent { MontageTheme { RouteContent(route, graph, onOpen = {}, onExit = {}, onBack = {}, onRestart = {}) } }

        rule.waitUntil(5_000) { rule.onAllNodes(hasText(screenText(route), substring = true) or hasContentDescription(screenText(route))).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun talkTab() = assertDraws(AppRoute.TalkTab)

    @Test fun mistakesTab() = assertDraws(AppRoute.MistakesTab)

    @Test fun partner() = assertDraws(AppRoute.Partner)

    @Test fun talkSummary() = assertDraws(AppRoute.TalkSummary("t"))

    @Test fun examTab() = assertDraws(AppRoute.ExamTab)

    @Test fun practiceTab() = assertDraws(AppRoute.PracticeTab)

    @Test fun history() = assertDraws(AppRoute.History)

    @Test fun expressionsTab() = assertDraws(AppRoute.ExpressionsTab)

    @Test fun expression() = assertDraws(AppRoute.Expression(1))

    @Test fun review() = assertDraws(AppRoute.Review)

    @Test fun settings() = assertDraws(AppRoute.Settings)

    @Test fun reportDetail() = assertDraws(AppRoute.ReportDetail("s"))

    @Test fun answerReport() = assertDraws(AppRoute.AnswerReport("a"))

    @Test fun exam() = assertDraws(AppRoute.Exam("s"))

    @Test fun practice() = assertDraws(AppRoute.Practice("a"))

    @Test fun coach() = assertDraws(AppRoute.Coach("c", "q", "Tell me about a trip.", "IH"))

    @Test fun coachScript() = assertDraws(AppRoute.CoachScript("c", "q", "Tell me about a trip."))

    @Test fun keyEntry() = assertDraws(AppRoute.KeyEntry("gemini"))

    @Test fun freeTierNotice() = assertDraws(AppRoute.FreeTierNotice)

    @Test fun survey() = assertDraws(AppRoute.Survey)

    @Test fun flagExport() = assertDraws(AppRoute.FlagExport)

    @Test fun speaking() = assertDraws(AppRoute.Speaking)

    @Test fun speakingSummary() = assertDraws(AppRoute.SpeakingSummary("p"))

    @Test fun appInfo() = assertDraws(AppRoute.AppInfo)

    @Test fun startKeyEntry() = assertDraws(AppRoute.StartKeyEntry)

    @Test fun startConsent() = assertDraws(AppRoute.StartConsent)

    @Test
    fun `F25_3 대화 정리의 다 봤어요는 한 칸 돌아가 대화 탭을 보인다`() {
        val opened = mutableListOf<AppRoute>()
        var backs = 0
        val graph = testAppGraph()
        rule.setContent { MontageTheme { RouteContent(AppRoute.TalkSummary("t"), graph, onOpen = { opened += it }, onExit = {}, onBack = { backs++ }, onRestart = {}) } }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("다 봤어요")).fetchSemanticsNodes().isNotEmpty() }

        rule.onNodeWithText("다 봤어요").performClick()

        assertEquals(emptyList<AppRoute>() to 1, opened to backs)
    }

    @Test
    fun `F17_7 정리 화면의 다 봤어요는 들어온 곳과 상관없이 연습 탭을 연다`() {
        val opened = mutableListOf<AppRoute>()
        var backs = 0
        val graph = testAppGraph()
        rule.setContent { MontageTheme { RouteContent(AppRoute.SpeakingSummary("p"), graph, onOpen = { opened += it }, onExit = {}, onBack = { backs++ }, onRestart = {}) } }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("다 봤어요")).fetchSemanticsNodes().isNotEmpty() }

        rule.onNodeWithText("다 봤어요").performClick()

        assertEquals(listOf<AppRoute>(AppRoute.PracticeTab), opened)
        assertEquals(0, backs)
    }

    @Test
    fun `F16_4 연습 중 화면을 닫으면 들어온 곳과 상관없이 연습 탭을 연다`() {
        val opened = mutableListOf<AppRoute>()
        var backs = 0
        val graph = testAppGraph()
        rule.setContent { MontageTheme { RouteContent(AppRoute.Speaking, graph, onOpen = { opened += it }, onExit = {}, onBack = { backs++ }, onRestart = {}) } }

        // 도는 연습이 없으면 화면이 스스로 닫는다. 닫기 버튼과 같은 길이다.
        rule.waitUntil(5_000) { opened.isNotEmpty() }

        assertEquals(listOf<AppRoute>(AppRoute.PracticeTab), opened)
        assertEquals(0, backs)
    }
}
