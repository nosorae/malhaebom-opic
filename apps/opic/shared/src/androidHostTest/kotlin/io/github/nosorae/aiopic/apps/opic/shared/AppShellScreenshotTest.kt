package io.github.nosorae.aiopic.apps.opic.shared

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.nosorae.aiopic.engine.talk.Mistake
import io.github.nosorae.aiopic.ui.featuresettings.theme.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.time.Instant

/** Android 앱 틀의 대우(탭 화면, 하위 화면, 전체 화면, 첫 실행)를 찍는다. 화면 안쪽 모양은 화면 모듈이 따로 찍는다. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class AppShellScreenshotTest {
    @Test fun home() = shot(AppRoute.TalkTab)

    @Config(qualifiers = "+night")
    @Test
    fun home_dark() = shot(AppRoute.TalkTab)

    @Test fun mistakesTab() = shot(AppRoute.TalkTab, AppRoute.MistakesTab)

    /** 아직 실수 탭에서 보지 못한 NEW 실수가 있으면 실수 탭 아이콘에 점이 있다(D11). */
    @Test
    fun home_unseenMistake() {
        val graph = testAppGraph(AppSettings.inMemory())
        runBlocking { graph.talkStore.save(Mistake("I go home.", "I went home.", "", Instant.parse("2026-12-17T09:00:00Z"), "t1")) }
        captureRoboImage { AppShell(graph, startStack = listOf(AppRoute.TalkTab)) }
    }

    @Test fun partner() = shot(AppRoute.TalkTab, AppRoute.Settings, AppRoute.Partner)

    @Test fun examTab() = shot(AppRoute.ExamTab)

    @Test fun practiceTab() = shot(AppRoute.ExamTab, AppRoute.PracticeTab)

    @Config(fontScale = 2f)
    @Test
    fun home_fontScale200() = shot(AppRoute.TalkTab)

    @Test fun reportDetail() = shot(AppRoute.ExamTab, AppRoute.ReportDetail("s"))

    @Test fun exam() = shot(AppRoute.ExamTab, AppRoute.Exam("s"))

    @Test fun history() = shot(AppRoute.ExamTab, AppRoute.History)

    @Test fun expressionsTab() = shot(AppRoute.ExamTab, AppRoute.ExpressionsTab)

    @Test fun flagExport() = shot(AppRoute.TalkTab, AppRoute.Settings, AppRoute.FlagExport)

    /** 첫 실행(S1, S2)은 탭 없이 혼자 뜬다. */
    @Test fun startKeyEntry() = shot(AppRoute.StartKeyEntry)

    @Test fun startConsent() = shot(AppRoute.StartConsent)

    /** 시스템은 라이트인데 설정에서 다크를 골랐다. 하단 탭까지 앱 전체가 다크로 그려져야 한다(F9.1). */
    @Test
    fun settings_appDarkOnLightSystem() = shot(AppRoute.TalkTab, AppRoute.Settings, settings = darkSettings())

    private fun darkSettings() = AppSettings.inMemory().also { runBlocking { it.setThemeMode(ThemeMode.Dark) } }

    private fun shot(vararg stack: AppRoute, settings: AppSettings = AppSettings.inMemory()) = captureRoboImage {
        AppShell(testAppGraph(settings), startStack = stack.toList())
    }
}
