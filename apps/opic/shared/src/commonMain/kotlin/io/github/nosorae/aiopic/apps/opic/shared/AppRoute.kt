package io.github.nosorae.aiopic.apps.opic.shared

import io.github.nosorae.aiopic.ui.featureonboarding.start.StartDestination
import kotlinx.serialization.Serializable

enum class Platform { Android, Ios }

/** 앱 틀이 화면을 어떻게 대우하는지. 화면 모듈은 이 값을 모른다. [Start] 는 탭도 뒤로 버튼도 없는 첫 실행 화면이다. */
private enum class Chrome { TopLevel, Sub, Start }

/**
 * 앱 틀의 화면 경로 표. 하단 탭 표시, 뒤로가기 가로채기, iOS 뒤로 버튼이 이 표 한 곳에서만 갈린다(ADR 0018).
 * 화면 모듈은 플랫폼도 탭도 모르고, 두 플랫폼 앱 틀(Android `AppShell`, iOS `ContentView.swift`)이 이 표를 읽는다.
 *
 * Swift 의 NavigationStack 경로로도 쓰므로 interface 가 아니라 class 다. Kotlin 클래스는 Swift 에서 Hashable 이다.
 *
 * 키와 등록을 화면 모듈이 아니라 이 표 한 곳에 두는 이유는 ADR 0034 에 있다.
 */
@Serializable
sealed class AppRoute {
    /** 대화 탭(S23, F21). 원어민과 말하는 화면이고 앱을 켜면 처음 보이는 탭이다(F24.1). */
    @Serializable data object TalkTab : AppRoute()

    /** 실수 탭(S25, F23.4). */
    @Serializable data object MistakesTab : AppRoute()

    /** 내 원어민(S26, F22). 설정 탭 맨 위 줄이 연다(F24.2). */
    @Serializable data object Partner : AppRoute()

    @Serializable data object Settings : AppRoute()

    /** 설정의 제공사별 키 관리에서 여는 키 입력. [provider] 는 제공사 이름(`gemini`)이다. */
    @Serializable data class KeyEntry(val provider: String) : AppRoute()

    /** 설정의 무료 등급 안내. 음성 전송 동의 화면을 그대로 연다(F1.3). */
    @Serializable data object FreeTierNotice : AppRoute()

    /** 설정의 앱 정보와 라이선스 고지(ADR 0018). */
    @Serializable data object AppInfo : AppRoute()

    /** 첫 실행의 키 입력(S1). 설정에서 여는 [KeyEntry] 와 달리 탭 위에 쌓지 않고 혼자 뜨며, 끝나면 시작 분기를 다시 한다. */
    @Serializable data object StartKeyEntry : AppRoute()

    /** 첫 실행의 음성 전송 동의(S2). 동의해야 대화 탭으로 간다(F1.3). */
    @Serializable data object StartConsent : AppRoute()

    private val chrome: Chrome
        get() = when (this) {
            TalkTab, MistakesTab, Settings -> Chrome.TopLevel
            Partner, is KeyEntry, FreeTierNotice, AppInfo -> Chrome.Sub
            StartKeyEntry, StartConsent -> Chrome.Start
        }

    val title: String
        get() = when (this) {
            TalkTab -> "대화"
            MistakesTab -> "실수"
            Partner -> "내 원어민"
            Settings -> "설정"
            is KeyEntry, StartKeyEntry -> "API 키 넣기"
            FreeTierNotice, StartConsent -> "음성 전송 동의"
            AppInfo -> "앱 정보와 라이선스"
        }

    /** Android 는 탭 화면에서만, iOS 는 하위 화면에도 탭을 보인다. 첫 실행 화면은 두 플랫폼 모두 탭이 없다. */
    fun showsTabBar(platform: Platform): Boolean = when (chrome) {
        Chrome.TopLevel -> true
        Chrome.Sub -> platform == Platform.Ios
        Chrome.Start -> false
    }

    /** iOS 내비게이션 바(뒤로 버튼과 가장자리 스와이프)를 보일지. Android 는 시스템 뒤로가기라 그리는 버튼이 없다. */
    val showsBackButtonOnIos: Boolean get() = chrome == Chrome.Sub

    companion object {
        /** 하단 탭 순서. 값으로 두면 하위 object 초기화와 순환해 null 이 들어가므로 읽을 때 만든다. */
        val tabs: List<AppRoute> get() = listOf(TalkTab, MistakesTab, Settings)

        /** 첫 탭. 다른 탭은 이 위에 쌓여 뒤로가기로 여기에 돌아온다. */
        val home: AppRoute get() = TalkTab

        /** 시작 분기(S0, F1.0) 결과의 첫 화면. 키 입력과 동의는 탭 위가 아니라 백스택 맨 아래에 혼자 둔다. */
        fun start(destination: StartDestination): AppRoute = when (destination) {
            StartDestination.KeyEntry -> StartKeyEntry
            StartDestination.Consent -> StartConsent
            StartDestination.Home -> home
        }
    }
}
