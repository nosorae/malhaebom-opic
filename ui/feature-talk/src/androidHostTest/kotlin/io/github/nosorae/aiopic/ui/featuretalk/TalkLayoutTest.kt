package io.github.nosorae.aiopic.ui.featuretalk

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.nosorae.aiopic.engine.talk.TalkLine
import io.github.nosorae.aiopic.ui.design.BomTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 대화 탭 배치(F21.8). 캐릭터는 위 버튼 줄 아래에서 시작하고, 말풍선 영역은 최대 높이만 있고 최소 높이가 없다. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class TalkLayoutTest {
    @get:Rule val rule = createComposeRule()

    private fun show(state: TalkUiState) = rule.setContent { BomTheme { TalkScreen(state, {}, PlaceholderAvatar, {}, {}) } }

    private fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun height(tag: String) = bounds(tag).let { it.bottom - it.top }

    @Test
    fun `F21_8 캐릭터는 위 버튼 줄 아래에서 시작한다`() {
        show(TalkSamples.ready)

        assertTrue(bounds(TALK_CHARACTER_TAG).top >= bounds(TALK_TOP_ROW_TAG).bottom)
    }

    @Test
    fun `F21_8 말풍선이 없으면 말풍선 영역 높이는 0 이다`() {
        show(TalkSamples.ready)

        assertEquals(0.dp, height(TALK_BUBBLES_TAG))
    }

    @Test
    fun `F21_8 말풍선이 많아도 말풍선 영역은 캐릭터 영역의 최대 비율을 넘지 않는다`() {
        val many = (1..30).map { TalkLine(it % 2 == 0, "Line number $it is a long enough sentence to wrap once.", it.toLong()) }
        show(TalkSamples.running.copy(talk = TalkSamples.running.talk!!.copy(lines = many)))

        val bubbles = height(TALK_BUBBLES_TAG)
        val character = height(TALK_CHARACTER_TAG)
        assertTrue(bubbles > 0.dp)
        assertTrue("$bubbles > $character * $BUBBLES_MAX_HEIGHT", bubbles <= character * BUBBLES_MAX_HEIGHT + 1.dp)
    }

    @Test
    fun `F21_8 말풍선이 적으면 내용 높이만큼만 차지한다`() {
        show(TalkSamples.running)

        val bubbles = height(TALK_BUBBLES_TAG)
        assertTrue(bubbles > 0.dp)
        assertTrue(bubbles < height(TALK_CHARACTER_TAG) * BUBBLES_MAX_HEIGHT)
    }

    @Test
    fun `F21_8 말풍선이 있어도 캐릭터를 누르면 대화 누름이 간다`() {
        val got = mutableListOf<TalkIntent>()
        rule.setContent { BomTheme { TalkScreen(TalkSamples.running, { got += it }, PlaceholderAvatar, {}, {}) } }

        rule.onNodeWithTag(TALK_CHARACTER_TAG, useUnmergedTree = true).performTouchInput { click(center.copy(y = height * 0.25f)) }

        assertEquals(listOf<TalkIntent>(TalkIntent.TapCharacter), got)
    }

    @Test
    fun `F21_8 채팅만 보기에서는 말풍선이 영역 절반을 넘어 자랄 수 있다`() {
        val many = (1..30).map { TalkLine(it % 2 == 0, "Line $it", it.toLong()) }
        show(TalkSamples.chatOnly.copy(talk = TalkSamples.chatOnly.talk!!.copy(lines = many)))

        assertTrue(height(TALK_BUBBLES_TAG) > 400.dp)
    }

    @Test
    fun `F21_8 말풍선이 없으면 아래 그라데이션도 그리지 않는다`() {
        show(TalkSamples.ready)

        rule.onNodeWithTag(TALK_BUBBLES_FADE_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `F21_8 말풍선이 있으면 말풍선 위에 그라데이션을 깐다`() {
        show(TalkSamples.running)

        rule.onNodeWithTag(TALK_BUBBLES_FADE_TAG, useUnmergedTree = true).assertExists()
    }

    @Test
    fun `F21_8 안내 문구는 캐릭터 위에 겹쳐 캐릭터가 아래 끝까지 이어진다`() {
        show(TalkSamples.ready)

        assertTrue(bounds(TALK_CHARACTER_TAG).bottom >= bounds(TALK_HINT_TAG).bottom)
    }

    @Test
    fun `F21_8 키 없음 안내도 캐릭터 위에 겹친다`() {
        show(TalkSamples.noKey)

        assertTrue(bounds(TALK_CHARACTER_TAG).bottom >= bounds(TALK_HINT_TAG).bottom)
    }

    @Test
    fun `F21_8 채팅만 보기에서 말풍선이 많아도 아래 안내 줄이 보인다`() {
        val many = (1..30).map { TalkLine(it % 2 == 0, "Line $it", it.toLong()) }
        show(TalkSamples.chatOnly.copy(talk = TalkSamples.chatOnly.talk!!.copy(lines = many)))

        assertTrue(height(TALK_HINT_TAG) >= 48.dp)
    }

    @Test
    fun `F21_8 누름 안내는 48dp 이상 눌린다`() {
        show(TalkSamples.ready)

        assertTrue(height(TALK_HINT_PILL_TAG) >= 48.dp)
    }

    @Test
    fun `F21_8 글자 200 퍼센트 키 없음 안내도 캐릭터 영역 절반을 넘지 않는다`() {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                BomTheme { TalkScreen(TalkSamples.noKey, {}, PlaceholderAvatar, {}, {}) }
            }
        }

        assertTrue(height(TALK_HINT_TAG) <= height(TALK_CHARACTER_TAG) * BUBBLES_MAX_HEIGHT + 1.dp)
    }

    @Test
    fun `F21_8 위 줄 상태 글은 가운데에 있다`() {
        show(TalkSamples.running)

        val status = bounds(TALK_STATUS_TAG)
        val row = bounds(TALK_TOP_ROW_TAG)
        assertTrue((((status.left + status.right) - (row.left + row.right)) / 2).value.let { kotlin.math.abs(it) } <= 1f)
    }

    @Test
    fun `F21_8 진행 중에는 살아 있는 점을 보이고 덮개는 없다`() {
        show(TalkSamples.running)

        rule.onNodeWithTag(TALK_LIVE_DOT_TAG, useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(TALK_PAUSE_MARK_TAG, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(TALK_PAUSED_SCRIM_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `F21_8 일시정지에는 일시정지 표시와 캐릭터 덮개를 보인다`() {
        show(TalkSamples.paused)

        rule.onNodeWithTag(TALK_PAUSE_MARK_TAG, useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(TALK_PAUSED_SCRIM_TAG, useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(TALK_LIVE_DOT_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `F21_8 일시정지 덮개 위에서 캐릭터를 눌러도 대화 누름이 간다`() {
        val got = mutableListOf<TalkIntent>()
        rule.setContent { BomTheme { TalkScreen(TalkSamples.paused, { got += it }, PlaceholderAvatar, {}, {}) } }

        rule.onNodeWithTag(TALK_CHARACTER_TAG, useUnmergedTree = true).performTouchInput { click(center.copy(y = height * 0.25f)) }

        assertEquals(listOf<TalkIntent>(TalkIntent.TapCharacter), got)
    }

    @Test
    @Config(fontScale = 2f)
    fun `F21_8 글씨 200퍼센트에서도 상태 글은 오른쪽 버튼 두 개와 겹치지 않는다`() {
        show(TalkSamples.paused)

        val status = bounds(TALK_STATUS_TAG)
        val row = bounds(TALK_TOP_ROW_TAG)
        // 버튼 두 개(48dp씩)와 끝 여백 8dp
        assertTrue(status.right <= row.right - 104.dp)
    }

    @Test
    fun `D1 대화를 여는 중에는 기다림 표시가 보인다`() {
        // 점 무리는 계속 도는 표시라 동작 줄이기로 멈춰 둔다. 돌면 테스트 규칙이 화면이 쉬기를 끝없이 기다린다.
        rule.setContent { BomTheme(reduceMotion = true) { TalkScreen(TalkSamples.starting, {}, PlaceholderAvatar, {}, {}) } }

        rule.onNodeWithTag(TALK_STARTING_TAG).assertIsDisplayed()
    }

    @Test
    fun `D2 망 문제면 다시 연결을 눌러 캐릭터 누름과 같은 일을 한다`() {
        val got = mutableListOf<TalkIntent>()
        rule.setContent { BomTheme { TalkScreen(TalkSamples.network, { got += it }, PlaceholderAvatar, {}, {}) } }

        rule.onNodeWithTag(TALK_RECONNECT_TAG).performClick()

        assertEquals(listOf<TalkIntent>(TalkIntent.TapCharacter), got)
    }

    @Test
    fun `D2 그 밖의 실패에도 다시 연결이 있다`() {
        show(TalkSamples.failed)

        rule.onNodeWithTag(TALK_RECONNECT_TAG).assertIsDisplayed()
    }

    @Test
    fun `D2 한도면 다시 연결이 없다`() {
        show(TalkSamples.quota)

        rule.onNodeWithTag(TALK_RECONNECT_TAG).assertDoesNotExist()
    }
}
