package io.github.nosorae.aiopic.apps.opic.shared

import io.github.nosorae.aiopic.ui.featureonboarding.start.StartDestination
import kotlinx.serialization.descriptors.elementNames
import kotlin.test.Test
import kotlin.test.assertEquals

class AppRouteTest {
    private val subScreens = listOf<AppRoute>(AppRoute.Partner, AppRoute.KeyEntry("gemini"), AppRoute.FreeTierNotice, AppRoute.AppInfo)
    private val startScreens = listOf<AppRoute>(AppRoute.StartKeyEntry, AppRoute.StartConsent)
    private val everyRoute = AppRoute.tabs + subScreens + startScreens

    private fun tabBar(platform: Platform) = everyRoute.filter { it.showsTabBar(platform) }

    @Test
    fun `F27_5 경로는 대화 시대 화면뿐이고 오픽 화면 경로가 없다`() {
        // 봉인 클래스의 직렬화 설명은 하위 경로마다 이름 하나를 둔다. 경로를 더하거나 빼면 이 목록도 같이 고친다.
        val names = AppRoute.serializer().descriptor.getElementDescriptor(1).elementNames.map { it.substringAfterLast('.') }

        assertEquals(
            setOf("TalkTab", "MistakesTab", "Partner", "Settings", "KeyEntry", "FreeTierNotice", "AppInfo", "StartKeyEntry", "StartConsent"),
            names.toSet(),
        )
        assertEquals(names.size, everyRoute.size)
    }

    @Test
    fun `F24_1 하단 탭은 대화 실수 설정 셋이고 첫 탭은 대화다`() {
        assertEquals(listOf(AppRoute.TalkTab, AppRoute.MistakesTab, AppRoute.Settings), AppRoute.tabs)
        assertEquals(listOf("대화", "실수", "설정"), AppRoute.tabs.map { it.title })
        assertEquals(AppRoute.TalkTab, AppRoute.home)
    }

    @Test
    fun `Android 는 최상위 탭 화면에서만 탭을 보인다`() {
        assertEquals(AppRoute.tabs, tabBar(Platform.Android))
    }

    @Test
    fun `iOS 는 내 원어민 같은 하위 화면에도 탭을 남긴다`() {
        assertEquals(AppRoute.tabs + subScreens, tabBar(Platform.Ios))
    }

    @Test
    fun `iOS 뒤로 버튼은 하위 화면에만 있고 첫 실행 화면에는 없다`() {
        assertEquals(subScreens, everyRoute.filter { it.showsBackButtonOnIos })
    }

    @Test
    fun `F1_0 시작 분기 결과마다 첫 화면이 정해진다`() {
        assertEquals(
            listOf(AppRoute.StartKeyEntry, AppRoute.StartConsent, AppRoute.TalkTab),
            listOf(StartDestination.KeyEntry, StartDestination.Consent, StartDestination.Home).map(AppRoute::start),
        )
    }
}
