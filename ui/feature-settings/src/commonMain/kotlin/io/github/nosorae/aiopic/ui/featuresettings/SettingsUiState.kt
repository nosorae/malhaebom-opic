package io.github.nosorae.aiopic.ui.featuresettings

import io.github.nosorae.aiopic.engine.answer.model.ModelInfo
import io.github.nosorae.aiopic.engine.answer.model.Stability
import io.github.nosorae.aiopic.engine.review.ReviewAmount
import io.github.nosorae.aiopic.ui.featureonboarding.key.KeyProvider
import io.github.nosorae.aiopic.ui.featuresettings.key.KeyStatus
import io.github.nosorae.aiopic.ui.featuresettings.speaking.EndWait
import io.github.nosorae.aiopic.ui.featuresettings.speaking.SpeakingPrefs
import io.github.nosorae.aiopic.ui.featuresettings.theme.ThemeMode
import kotlinx.datetime.LocalTime

data class SettingsUiState(
    val models: List<ModelInfo> = emptyList(),
    val selectedModelId: String? = null,
    /** 고른 모델이 목록에서 빠져 기본 모델로 돌렸을 때 빠진 모델 id. 모델을 다시 고르면 지운다. */
    val fellBackFrom: String? = null,
    val keys: List<KeyStatus> = emptyList(),
    val themeMode: ThemeMode = ThemeMode.System,
    /** 지우기 확인을 묻는 중인 제공사. */
    val deletingKey: KeyProvider? = null,
    /** 음성 전송 동의(F1.3). 철회하면 false 이고, 동의 화면에서 다시 동의하고 돌아오면 다시 읽는다. */
    val consentGiven: Boolean = true,
    /** 철회 확인을 묻는 중이다. */
    val revokingConsent: Boolean = false,
    /** 진동. 기본은 켬이다. */
    val hapticsOn: Boolean = true,
    /** 말하기 연습 묶음과 복습 묶음(F19.1). 화면에는 없다(F24.2). 시작 시트가 아직 읽어 남긴다. */
    val speaking: SpeakingPrefs = SpeakingPrefs(),
) {
    val selectedModel: ModelInfo? get() = models.firstOrNull { it.id == selectedModelId }

    /** 미리보기 모델은 2주 공지로 내려갈 수 있어서 골라 둔 동안 안내한다(F5.8). */
    val showsPreviewNotice: Boolean get() = selectedModel?.stability == Stability.Preview
}

sealed interface SettingsIntent {
    /** 키 입력 화면에서 돌아왔을 때 키 저장 여부를 다시 읽는다. */
    data object Reload : SettingsIntent

    data class SelectModel(val id: String) : SettingsIntent

    data class SelectThemeMode(val mode: ThemeMode) : SettingsIntent

    data class RequestKeyDeletion(val provider: KeyProvider) : SettingsIntent

    data object DeleteKey : SettingsIntent

    data object CancelKeyDeletion : SettingsIntent

    data object RequestConsentRevoke : SettingsIntent

    data object RevokeConsent : SettingsIntent

    data object CancelConsentRevoke : SettingsIntent

    data class SetHaptics(val on: Boolean) : SettingsIntent

    data class SetPracticeMinutes(val minutes: Int) : SettingsIntent

    data class SetEndWait(val wait: EndWait) : SettingsIntent

    data class SetBargeIn(val on: Boolean) : SettingsIntent

    data class SetGrammarNudge(val on: Boolean) : SettingsIntent

    data class SetOralReview(val on: Boolean) : SettingsIntent

    data class SetReviewAmount(val amount: ReviewAmount) : SettingsIntent

    /** 복습 알림을 켜고 끈다. 알림 권한은 앱 틀이 켜진 값을 보고 처음 한 번 묻는다(F19.2). */
    data class SetReviewReminder(val on: Boolean) : SettingsIntent

    data class SetReminderTime(val time: LocalTime) : SettingsIntent
}
