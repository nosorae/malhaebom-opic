package io.github.nosorae.aiopic.ui.featuretalk

import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.nosorae.aiopic.ui.design.BomTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 대화 탭, 대화 정리 화면, 실수 탭. 화면마다 라이트, 다크, 글자 200% 를 찍고 상태마다 한 장을 더 찍는다.
 * 캐릭터 자리는 렌더러 대신 단색 상자다. 기다림 표시는 동작 줄이기로 멈춘 장면을 찍는다.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class TalkScreenshotTest {
    @Test fun ready() = shot { talk(TalkSamples.ready) }

    @Test fun ready_dark() = shot(dark = true) { talk(TalkSamples.ready) }

    @Config(fontScale = 2f)
    @Test
    fun ready_fontScale200() = shot { talk(TalkSamples.ready) }

    /** 마이크를 거절하면 설정 열기를 보인다(F21.10). */
    @Test fun readyMicDenied() = shot { talk(TalkSamples.micDenied) }

    /** 동의 대화상자를 닫으면 다시 동의할 버튼을 보인다(F21.10). */

    // 비우기를 누르면 확인 대화상자를 띄운다
    @Test fun runningAskClear() = shot { talk(TalkSamples.askClear) }

    @Test fun runningAskClear_dark() = shot(dark = true) { talk(TalkSamples.askClear) }

    @Test fun readyConsentDeclined() = shot { talk(TalkSamples.consentDeclined) }

    /** 키가 없으면 키 넣기를 보인다(F21.10). */
    @Test fun readyNoKey() = shot { talk(TalkSamples.noKey) }

    /** 큰 글자에서도 키 넣기 버튼이 보인다. */
    @Config(fontScale = 2f)
    @Test
    fun readyNoKey_fontScale200() = shot { talk(TalkSamples.noKey) }

    @Test fun readyQuota() = shot { talk(TalkSamples.quota) }

    @Test fun readyKeyRejected() = shot { talk(TalkSamples.keyRejected) }

    @Test fun readyNetwork() = shot { talk(TalkSamples.network) }

    @Test fun readyFailed() = shot { talk(TalkSamples.failed) }

    /** 망 문제면 다시 연결 버튼을 보인다(D2). */
    @Test fun readyNetwork_dark() = shot(dark = true) { talk(TalkSamples.network) }

    @Config(fontScale = 2f)
    @Test
    fun readyNetwork_fontScale200() = shot { talk(TalkSamples.network) }

    /** 대화를 여는 중에는 점 무리와 무엇을 기다리는지 보인다(D1). */
    @Test fun starting() = shot { talk(TalkSamples.starting) }

    @Test fun starting_dark() = shot(dark = true) { talk(TalkSamples.starting) }

    @Config(fontScale = 2f)
    @Test
    fun starting_fontScale200() = shot { talk(TalkSamples.starting) }

    @Test fun running() = shot { talk(TalkSamples.running) }

    @Test fun running_dark() = shot(dark = true) { talk(TalkSamples.running) }

    @Config(fontScale = 2f)
    @Test
    fun running_fontScale200() = shot { talk(TalkSamples.running) }

    @Test fun runningPaused() = shot { talk(TalkSamples.paused) }

    @Test fun runningChatOnly() = shot { talk(TalkSamples.chatOnly) }

    @Test fun runningChatOnly_dark() = shot(dark = true) { talk(TalkSamples.chatOnly) }

    @Test fun mistakes() = shot { MistakesScreen(MistakesSamples.list, {}) }

    @Test fun mistakes_dark() = shot(dark = true) { MistakesScreen(MistakesSamples.list, {}) }

    @Config(fontScale = 2f)
    @Test
    fun mistakes_fontScale200() = shot { MistakesScreen(MistakesSamples.list, {}) }

    @Test fun mistakesPracticing() = shot { MistakesScreen(MistakesSamples.practicing, {}) }

    @Test fun mistakesEmpty() = shot { MistakesScreen(MistakesSamples.empty, {}) }

    @Test fun mistakesFixedEmpty() = shot { MistakesScreen(MistakesSamples.fixedEmpty, {}) }

    @Test fun partner() = shot { PartnerScreen(PartnerSamples.list, {}) }

    @Test fun partner_dark() = shot(dark = true) { PartnerScreen(PartnerSamples.list, {}) }

    @Config(fontScale = 2f)
    @Test
    fun partner_fontScale200() = shot { PartnerScreen(PartnerSamples.list, {}) }

    @Test fun partnerEditing() = shot { PartnerScreen(PartnerSamples.editing, {}) }

    @Test fun partnerEmpty() = shot { PartnerScreen(PartnerSamples.empty, {}) }

    @Composable
    private fun talk(state: TalkUiState) = TalkScreen(state, {}, PlaceholderAvatar, {}, {})

    private fun shot(dark: Boolean = false, content: @Composable () -> Unit) = captureRoboImage { BomTheme(darkTheme = dark, reduceMotion = true) { content() } }
}
