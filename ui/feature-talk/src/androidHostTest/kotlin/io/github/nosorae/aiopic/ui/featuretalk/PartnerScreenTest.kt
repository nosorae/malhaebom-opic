package io.github.nosorae.aiopic.ui.featuretalk

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.nosorae.aiopic.ui.design.BomTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 내 원어민 누름(S26, F22.3). 정보 줄을 누르면 고치고, 지우기는 고치는 칸 안에 있다. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class PartnerScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `D9 정보 줄을 누르면 그 정보 고치기가 열린다`() {
        val got = mutableListOf<PartnerIntent>()
        rule.setContent { BomTheme { PartnerScreen(PartnerSamples.list, { got += it }) } }

        rule.onAllNodesWithTag(PARTNER_FACT_TAG)[1].performClick()

        assertEquals(listOf<PartnerIntent>(PartnerIntent.StartEdit(2)), got)
    }

    @Test
    fun `D9 고치는 칸의 지우기는 고치는 정보를 지운다`() {
        val got = mutableListOf<PartnerIntent>()
        rule.setContent { BomTheme { PartnerScreen(PartnerSamples.editing, { got += it }) } }

        rule.onNodeWithTag(PARTNER_DELETE_TAG).performClick()

        assertEquals(listOf<PartnerIntent>(PartnerIntent.Delete(2)), got)
    }

    @Test
    fun `D9 목록에는 지우기 버튼이 없다`() {
        rule.setContent { BomTheme { PartnerScreen(PartnerSamples.list, {}) } }

        rule.onNodeWithTag(PARTNER_DELETE_TAG).assertDoesNotExist()
    }
}
