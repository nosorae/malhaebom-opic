package io.github.nosorae.aiopic.ui.featuresettings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import io.github.nosorae.aiopic.ui.featuresettings.consent.RevokeVoiceConsentUseCase
import io.github.nosorae.aiopic.ui.featuresettings.haptics.SetHapticsUseCase
import io.github.nosorae.aiopic.ui.featuresettings.key.DeleteKeyUseCase
import io.github.nosorae.aiopic.ui.featuresettings.model.SelectModelUseCase
import io.github.nosorae.aiopic.ui.featuresettings.speaking.SpeakingPrefs
import io.github.nosorae.aiopic.ui.featuresettings.speaking.UpdateSpeakingPrefsUseCase
import io.github.nosorae.aiopic.ui.featuresettings.theme.SetThemeModeUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 설정 탭(S14)의 대화 정리 모델, 제공사별 키, 음성 전송 동의, 진동, 말하기 연습과 복습(F19.1), 화면 모드. 오픽 시절 설정은 뺐다(F27.3).
 * ponytail: 말하기 연습과 복습 묶음은 화면에서 뺐고(F24.2, ADR 0052) 값과 Intent 는 남겼다. 오픽 모듈을 지우는 노드에서 함께 지운다.
 */
@Inject
class SettingsViewModel(
    private val loadSettingsUseCase: LoadSettingsUseCase,
    private val selectModelUseCase: SelectModelUseCase,
    private val deleteKeyUseCase: DeleteKeyUseCase,
    private val setThemeModeUseCase: SetThemeModeUseCase,
    private val revokeVoiceConsentUseCase: RevokeVoiceConsentUseCase,
    private val setHapticsUseCase: SetHapticsUseCase,
    private val updateSpeakingPrefsUseCase: UpdateSpeakingPrefsUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun onIntent(intent: SettingsIntent) {
        when (intent) {
            SettingsIntent.Reload -> load()

            is SettingsIntent.SelectModel -> viewModelScope.launch {
                selectModelUseCase(intent.id)
                _uiState.update { it.copy(selectedModelId = intent.id, fellBackFrom = null) }
            }

            is SettingsIntent.SelectThemeMode -> viewModelScope.launch {
                setThemeModeUseCase(intent.mode)
                _uiState.update { it.copy(themeMode = intent.mode) }
            }

            is SettingsIntent.RequestKeyDeletion -> _uiState.update { it.copy(deletingKey = intent.provider) }

            SettingsIntent.CancelKeyDeletion -> _uiState.update { it.copy(deletingKey = null) }

            SettingsIntent.DeleteKey -> deleteKey()

            SettingsIntent.RequestConsentRevoke -> _uiState.update { it.copy(revokingConsent = true) }

            SettingsIntent.CancelConsentRevoke -> _uiState.update { it.copy(revokingConsent = false) }

            SettingsIntent.RevokeConsent -> {
                _uiState.update { it.copy(revokingConsent = false) }
                viewModelScope.launch {
                    revokeVoiceConsentUseCase()
                    _uiState.update { it.copy(consentGiven = false) }
                }
            }

            is SettingsIntent.SetHaptics -> viewModelScope.launch {
                setHapticsUseCase(intent.on)
                _uiState.update { it.copy(hapticsOn = intent.on) }
            }

            is SettingsIntent.SetPracticeMinutes -> updateSpeaking { it.copy(minutes = intent.minutes) }

            is SettingsIntent.SetEndWait -> updateSpeaking { it.copy(endWait = intent.wait) }

            is SettingsIntent.SetBargeIn -> updateSpeaking { it.copy(bargeIn = intent.on) }

            is SettingsIntent.SetGrammarNudge -> updateSpeaking { it.copy(grammarNudge = intent.on) }

            is SettingsIntent.SetOralReview -> updateSpeaking { it.copy(oralReview = intent.on) }

            is SettingsIntent.SetReviewAmount -> updateSpeaking { it.copy(amount = intent.amount) }

            is SettingsIntent.SetReviewReminder -> updateSpeaking { it.copy(reminderOn = intent.on) }

            is SettingsIntent.SetReminderTime -> updateSpeaking { it.copy(reminderAt = intent.time) }
        }
    }

    private fun load() {
        viewModelScope.launch {
            val loaded = loadSettingsUseCase()
            _uiState.update {
                it.copy(
                    models = loaded.models,
                    selectedModelId = loaded.selectedModelId,
                    // 다시 읽을 때는 이미 기본 모델이 저장돼 있어 null 이 온다. 사용자가 다른 모델을 고르기 전까지 알림을 남긴다.
                    fellBackFrom = loaded.fellBackFrom ?: it.fellBackFrom,
                    keys = loaded.keys,
                    themeMode = loaded.themeMode,
                    consentGiven = loaded.consentGiven,
                    hapticsOn = loaded.hapticsOn,
                    speaking = loaded.speaking,
                )
            }
        }
    }

    /** 누른 순서대로 저장한다. 저장한 값을 그대로 보여서 화면과 저장소가 어긋나지 않는다. */
    private fun updateSpeaking(change: (SpeakingPrefs) -> SpeakingPrefs) {
        viewModelScope.launch {
            val saved = updateSpeakingPrefsUseCase(change)
            _uiState.update { it.copy(speaking = saved) }
        }
    }

    private fun deleteKey() {
        val provider = _uiState.value.deletingKey ?: return
        _uiState.update { it.copy(deletingKey = null) }
        viewModelScope.launch {
            deleteKeyUseCase(provider)
            _uiState.update { state ->
                state.copy(keys = state.keys.map { if (it.provider == provider) it.copy(maskedKey = null) else it })
            }
        }
    }
}
