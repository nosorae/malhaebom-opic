package io.github.nosorae.aiopic.ui.featuretalk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nosorae.aiopic.engine.talk.TalkState
import io.github.nosorae.aiopic.engine.talk.WrapStatus
import io.github.nosorae.aiopic.ui.design.MontageButton
import io.github.nosorae.aiopic.ui.design.MontageButtonType
import io.github.nosorae.aiopic.ui.design.MontageButtonVariant
import io.github.nosorae.aiopic.ui.design.MontageGatheringDots
import io.github.nosorae.aiopic.ui.design.MontageScreen
import io.github.nosorae.aiopic.ui.design.MontageSpacing
import io.github.nosorae.aiopic.ui.design.MontageTheme
import io.github.nosorae.aiopic.ui.design.MontageTopBar
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@Composable
fun TalkSummaryRoute(viewModel: TalkSummaryViewModel, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TalkSummaryScreen(state, viewModel::onIntent, onDone, modifier)
}

/**
 * 대화 정리 화면(S24, F25.3). 내가 말한 시간, 새 실수 수, 새로 안 내 정보 수다. 정리 중이면 기다림 표시와 나올 것을,
 * 실패하면 다시 시도 버튼을 보인다. 말한 시간은 대화가 끝나자마자 나온다.
 */
@Composable
fun TalkSummaryScreen(state: TalkSummaryUiState, onIntent: (TalkSummaryIntent) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    MontageScreen(
        modifier = modifier,
        topBar = { MontageTopBar(title = stringResource(Res.string.summary_title)) },
        bottomBar = {
            MontageButton(
                text = stringResource(Res.string.summary_done),
                onClick = onDone,
                modifier = Modifier.fillMaxWidth().padding(horizontal = MontageSpacing.spacing20, vertical = MontageSpacing.spacing12),
            )
        },
    ) {
        val talk = state.talk
        when {
            talk != null -> Summary(talk, onIntent)

            state.loaded -> Text(
                stringResource(Res.string.summary_gone),
                style = MontageTheme.typography.body1.regular,
                color = MontageTheme.colors.foregroundNeutralSecondary,
                modifier = Modifier.padding(MontageSpacing.spacing20),
            )
        }
    }
}

@Composable
private fun Summary(talk: TalkState, onIntent: (TalkSummaryIntent) -> Unit) {
    val colors = MontageTheme.colors
    val typography = MontageTheme.typography
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = MontageSpacing.spacing20, vertical = MontageSpacing.spacing16),
        verticalArrangement = Arrangement.spacedBy(MontageSpacing.spacing16),
    ) {
        val seconds = talk.userTalk.inWholeSeconds
        Stat(stringResource(Res.string.summary_talk_time), stringResource(Res.string.summary_minutes, seconds / 60, seconds % 60))
        HorizontalDivider(color = colors.surfaceNeutralSecondary)
        when (talk.wrapStatus) {
            WrapStatus.Done -> {
                Stat(stringResource(Res.string.summary_new_mistakes), stringResource(Res.string.summary_count, talk.newMistakes))
                Stat(stringResource(Res.string.summary_new_facts), stringResource(Res.string.summary_count, talk.newFacts))
            }

            WrapStatus.Failed -> Column(verticalArrangement = Arrangement.spacedBy(MontageSpacing.spacing12)) {
                Text(stringResource(Res.string.summary_failed), style = typography.body1.regular, color = colors.foregroundNeutralPrimary)
                MontageButton(
                    text = stringResource(Res.string.summary_retry),
                    onClick = { onIntent(TalkSummaryIntent.Retry) },
                    variant = MontageButtonVariant.Outlined,
                    type = MontageButtonType.Assistive,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            WrapStatus.Pending, WrapStatus.Running -> Column(
                Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(MontageSpacing.spacing12),
            ) {
                val writing = stringResource(Res.string.summary_writing)
                MontageGatheringDots(writing)
                Text(writing, style = typography.body1.regular, color = colors.foregroundNeutralPrimary)
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MontageTheme.typography.body1.medium, color = MontageTheme.colors.foregroundNeutralSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MontageTheme.typography.heading2.bold, color = MontageTheme.colors.foregroundNeutralPrimary)
    }
}

/** 미리보기와 스크린샷 테스트가 함께 쓰는 고정 상태. */
internal object TalkSummarySamples {
    private val talk = TalkState("t1", Instant.parse("2026-12-17T09:00:00Z"), userTalk = 6.minutes + 42.seconds, endedAt = Instant.parse("2026-12-17T09:15:00Z"))
    val done = TalkSummaryUiState(loaded = true, talk = talk.copy(wrapStatus = WrapStatus.Done, newMistakes = 3, newFacts = 2))
    val writing = TalkSummaryUiState(loaded = true, talk = talk.copy(wrapStatus = WrapStatus.Running))
    val failed = TalkSummaryUiState(loaded = true, talk = talk.copy(wrapStatus = WrapStatus.Failed))
    val gone = TalkSummaryUiState(loaded = true)
}

@Preview
@Composable
private fun TalkSummaryScreenPreview() {
    MontageTheme { TalkSummaryScreen(TalkSummarySamples.done, {}, {}) }
}
