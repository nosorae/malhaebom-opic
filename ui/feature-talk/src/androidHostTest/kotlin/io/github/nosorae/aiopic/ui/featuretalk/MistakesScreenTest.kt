package io.github.nosorae.aiopic.ui.featuretalk

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.nosorae.aiopic.ui.design.BomTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 실수 탭 누름(S25). 신고 메뉴는 줄 끝 더보기로도 열리고, 빈 화면은 대화 탭으로 보낸다. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class MistakesScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `D6 더보기를 눌러 연 메뉴로 교정을 신고한다`() {
        val got = mutableListOf<MistakesIntent>()
        rule.setContent { BomTheme { MistakesScreen(MistakesSamples.list, { got += it }, {}) } }

        rule.onAllNodesWithTag(MISTAKES_MORE_TAG)[0].performClick()
        rule.onNodeWithText("이 교정이 틀렸어요").performClick()

        assertEquals(listOf<MistakesIntent>(MistakesIntent.Report(1)), got)
    }

    @Test
    fun `D8 빈 화면의 버튼을 누르면 대화 탭을 연다`() {
        var opened = 0
        rule.setContent { BomTheme { MistakesScreen(MistakesSamples.empty, {}, { opened++ }) } }

        rule.onNodeWithTag(MISTAKES_OPEN_TALK_TAG).performClick()

        assertEquals(1, opened)
    }
}
