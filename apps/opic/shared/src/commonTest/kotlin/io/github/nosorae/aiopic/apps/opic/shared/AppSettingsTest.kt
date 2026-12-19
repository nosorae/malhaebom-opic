package io.github.nosorae.aiopic.apps.opic.shared

import io.github.nosorae.aiopic.engine.review.ReviewAmount
import io.github.nosorae.aiopic.engine.talk.DEFAULT_WISHES
import io.github.nosorae.aiopic.libs.haptics.api.HapticEffect
import io.github.nosorae.aiopic.libs.haptics.api.Haptics
import io.github.nosorae.aiopic.ui.featuresettings.speaking.EndWait
import io.github.nosorae.aiopic.ui.featuresettings.speaking.SpeakingPrefs
import io.github.nosorae.aiopic.ui.featuresettings.theme.ThemeMode
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppSettingsTest {
    private val disk = mutableMapOf<String, String>()

    private fun reopen() = AppSettings(read = { disk[it] }, write = { key, value -> disk[key] = value })

    @Test
    fun `F27_4 설정에서 동의를 철회하면 대화의 실시간 음성 동의도 함께 꺼진다`() = runTest {
        reopen().give()
        reopen().giveLive()

        reopen().revoke()

        assertFalse(reopen().isGiven())
        assertFalse(reopen().isLiveGiven())
    }

    @Test
    fun `F22_1 바라는 점은 처음 값이 있고 고친 글은 다시 켜도 남으며 비우면 처음 값으로 돌아간다`() = runTest {
        assertEquals(DEFAULT_WISHES, reopen().wishes())

        reopen().saveWishes(" 천천히 말해 줘 ")
        assertEquals("천천히 말해 줘", reopen().wishes())

        reopen().saveWishes("  ")
        assertEquals(DEFAULT_WISHES, reopen().wishes())
    }

    @Test
    fun `F9_1 처음 켜면 시스템 따라가기이고 모델은 고르지 않은 상태다`() = runTest {
        val settings = reopen()

        assertEquals(ThemeMode.System, settings.themeMode.value)
        assertNull(settings.selectedModelId())
    }

    @Test
    fun `F9_1 F5_8 고른 화면 모드와 모델은 앱을 다시 켜도 남는다`() = runTest {
        reopen().run {
            setThemeMode(ThemeMode.Dark)
            selectModel("gemini-3.5-flash-lite")
        }

        val reopened = reopen()

        assertEquals(ThemeMode.Dark, reopened.themeMode.value)
        assertEquals("gemini-3.5-flash-lite", reopened.selectedModelId())
    }

    @Test
    fun `F9_1 화면 모드를 고르면 구독하는 쪽이 바로 새 값을 본다`() = runTest {
        val settings = reopen()

        settings.setThemeMode(ThemeMode.Light)

        assertEquals(ThemeMode.Light, settings.themeMode.value)
    }

    @Test
    fun `저장된 화면 모드를 읽을 수 없으면 시스템 따라가기로 시작한다`() {
        disk["theme_mode"] = "Sepia"

        assertEquals(ThemeMode.System, reopen().themeMode.value)
    }

    @Test
    fun `F1_3 동의를 철회하면 앱을 다시 켜도 동의 전이다`() = runTest {
        reopen().run {
            give()
            revoke()
        }

        assertFalse(reopen().isGiven())
    }

    @Test
    fun `F15_1 실시간 음성 전송 동의는 녹음 전송 동의와 따로 남는다`() = runTest {
        reopen().give()

        assertFalse(reopen().isLiveGiven())
        reopen().giveLive()
        assertTrue(reopen().isLiveGiven())
    }

    @Test
    fun `진동은 기본으로 켜져 있고 끄면 재생하지 않는다`() = runTest {
        val played = mutableListOf<HapticEffect>()
        val settings = reopen()
        val haptics = settings.haptics(Haptics { played += it })

        assertTrue(settings.hapticsOn())
        haptics.play(HapticEffect.Selection)

        settings.setHapticsOn(false)
        haptics.play(HapticEffect.Success)

        assertFalse(reopen().hapticsOn())
        assertEquals(listOf(HapticEffect.Selection), played)
    }

    @Test
    fun `F19_1 말하기 연습과 복습 설정은 앱을 다시 켜도 남는다`() = runTest {
        val prefs = SpeakingPrefs(minutes = 30, endWait = EndWait.Short, bargeIn = false, grammarNudge = true, oralReview = false, amount = ReviewAmount.Less, reminderOn = true, reminderAt = LocalTime(7, 30))
        reopen().saveSpeakingPrefs(prefs)

        assertEquals(prefs, reopen().speakingPrefs())
    }

    @Test
    fun `F19_2 알림을 켜면 구독하는 쪽이 바로 새 값을 본다`() = runTest {
        val settings = reopen()

        settings.saveSpeakingPrefs(SpeakingPrefs(reminderOn = true))

        assertTrue(settings.speaking.value.reminderOn)
    }
}
