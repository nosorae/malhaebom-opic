package io.github.nosorae.aiopic.ui.featuresettings

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.nosorae.aiopic.ui.design.BomTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** F27.3: 설정 탭에는 원어민 대화에 쓰는 설정만 남고 오픽 시절 설정은 없다. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class SettingsRowsTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `오픽 시절 설정 줄은 없다`() {
        rule.setContent { BomTheme { screen() } }

        listOf("서베이 답 보고 바꾸기", "문항별 답변 타이머", "문항 파일 불러오기", "코치 목표 등급", "질문 음성", "자연스러운 음성", "기기 음성", "틀림 표시 내보내기", "분석 모델")
            .forEach { rule.onAllNodesWithText(it, substring = true).assertCountEquals(0) }
    }

    @Test
    fun `대화에 쓰는 설정 줄은 남는다`() {
        rule.setContent { BomTheme { screen() } }

        listOf("대화 정리 모델", "API 키", "음성 전송 동의", "진동", "화면 모드", "개인정보처리방침", "앱 정보와 라이선스")
            .forEach { rule.onNodeWithText(it).performScrollTo().assertExists() }
    }

    @Test
    fun `음성 전송 동의는 대화 음성을 Gemini 로 보낸다고 알린다`() {
        rule.setContent { BomTheme { screen() } }

        rule.onNodeWithText("대화하는 동안", substring = true).performScrollTo().assertExists()
        rule.onAllNodesWithText("녹음한 음성", substring = true).assertCountEquals(0)
    }

    @androidx.compose.runtime.Composable
    private fun screen() = SettingsScreen(
        SettingsSamples.default,
        onIntent = {},
        onOpenKeyEntry = {},
        onOpenFreeTierNotice = {},
        onOpenAppInfo = {},
    )
}
