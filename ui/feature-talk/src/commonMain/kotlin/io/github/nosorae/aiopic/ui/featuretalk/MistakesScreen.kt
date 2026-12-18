package io.github.nosorae.aiopic.ui.featuretalk

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nosorae.aiopic.engine.talk.Mistake
import io.github.nosorae.aiopic.engine.talk.MistakeStatus
import io.github.nosorae.aiopic.ui.design.MontageChip
import io.github.nosorae.aiopic.ui.design.MontageChipVariant
import io.github.nosorae.aiopic.ui.design.MontageScreen
import io.github.nosorae.aiopic.ui.design.MontageSpacing
import io.github.nosorae.aiopic.ui.design.MontageTheme
import io.github.nosorae.aiopic.ui.design.MontageTopBar
import io.github.nosorae.aiopic.ui.design.montageItemMotion
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

@Composable
fun MistakesRoute(viewModel: MistakesViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    MistakesScreen(state, viewModel::onIntent, modifier)
}

/**
 * 실수 탭(S25, F23.4, F23.5). 필터 셋(NEW, 연습 중, 고쳐짐)과 줄마다 내가 한 말과 고친 말 짝이다.
 * 줄을 길게 누르면 "이 교정이 틀렸어요" 메뉴가 뜬다. 화면 읽기 프로그램은 같은 일을 줄의 동작으로 한다.
 */
@Composable
fun MistakesScreen(state: MistakesUiState, onIntent: (MistakesIntent) -> Unit, modifier: Modifier = Modifier) {
    MontageScreen(modifier = modifier, topBar = { MontageTopBar(title = stringResource(Res.string.mistakes_title)) }) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = MontageSpacing.spacing20, vertical = MontageSpacing.spacing8),
                horizontalArrangement = Arrangement.spacedBy(MontageSpacing.spacing8),
            ) {
                MISTAKE_FILTERS.forEach { status ->
                    MontageChip(
                        "${stringResource(status.label)} ${state.count(status)}",
                        onClick = { onIntent(MistakesIntent.Filter(status)) },
                        active = status == state.filter,
                        variant = MontageChipVariant.Outlined,
                    )
                }
            }
            when {
                !state.loaded -> Unit

                state.shown.isEmpty() -> Text(
                    stringResource(state.filter.empty),
                    style = MontageTheme.typography.body1.regular,
                    color = MontageTheme.colors.foregroundNeutralSecondary,
                    modifier = Modifier.padding(horizontal = MontageSpacing.spacing20, vertical = MontageSpacing.spacing24),
                )

                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(state.shown, key = { it.id }) { mistake ->
                        Column(montageItemMotion()) {
                            MistakeRow(mistake) { onIntent(MistakesIntent.Report(mistake.id)) }
                            HorizontalDivider(Modifier.padding(horizontal = MontageSpacing.spacing20), color = MontageTheme.colors.surfaceNeutralSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MistakeRow(mistake: Mistake, onReport: () -> Unit) {
    val colors = MontageTheme.colors
    val typography = MontageTheme.typography
    val report = stringResource(Res.string.mistakes_report)
    val said = stringResource(Res.string.mistakes_said)
    val better = stringResource(Res.string.mistakes_better)
    var menu by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier
                .fillMaxWidth()
                .background(colors.backgroundNeutralPrimary)
                // 탭 동작은 없고 길게 누르기만 있다. clickable 을 쓰면 화면 읽기 프로그램이 누를 수 있는 줄로 읽는다.
                .pointerInput(Unit) { detectTapGestures(onLongPress = { menu = true }) }
                .clearAndSetSemantics {
                    contentDescription = listOf("$said: ${mistake.said}", "$better: ${mistake.better}", mistake.note).filter { it.isNotBlank() }.joinToString(". ")
                    customActions = listOf(CustomAccessibilityAction(report) { onReport().let { true } })
                }
                .padding(horizontal = MontageSpacing.spacing20, vertical = MontageSpacing.spacing12),
            verticalArrangement = Arrangement.spacedBy(MontageSpacing.spacing4),
        ) {
            Text(mistake.said, style = typography.body2.regular, color = colors.foregroundNeutralSecondary)
            Text(mistake.better, style = typography.body1.bold, color = colors.foregroundNeutralPrimary)
            if (mistake.note.isNotBlank()) Text(mistake.note, style = typography.label1.regular, color = colors.foregroundNeutralSecondary)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text(report) }, onClick = {
                menu = false
                onReport()
            })
        }
    }
}

private val MistakeStatus.label
    get() = when (this) {
        MistakeStatus.Practicing -> Res.string.mistakes_practicing
        MistakeStatus.Fixed -> Res.string.mistakes_fixed
        else -> Res.string.mistakes_new
    }

private val MistakeStatus.empty
    get() = when (this) {
        MistakeStatus.Practicing -> Res.string.mistakes_empty_practicing
        MistakeStatus.Fixed -> Res.string.mistakes_empty_fixed
        else -> Res.string.mistakes_empty_new
    }

/** 미리보기와 스크린샷 테스트가 함께 쓰는 고정 상태. */
internal object MistakesSamples {
    private val at = Instant.parse("2026-12-17T09:00:00Z")
    private val all = listOf(
        Mistake("I go to Busan last weekend.", "I went to Busan last weekend.", "지난 일은 과거형으로 말해요.", at, "t1", id = 1),
        Mistake("She don't like seafood.", "She doesn't like seafood.", "she 뒤에는 doesn't 를 써요.", at, "t1", id = 2),
        Mistake("I'm looking forward to see you.", "I'm looking forward to seeing you.", "to 뒤에 ~ing 를 써요.", at, "t0", MistakeStatus.Practicing, id = 3),
    )
    val list = MistakesUiState(loaded = true, all = all)
    val empty = MistakesUiState(loaded = true)
    val practicing = list.copy(filter = MistakeStatus.Practicing)
    val fixedEmpty = list.copy(filter = MistakeStatus.Fixed)
}

@Preview
@Composable
private fun MistakesScreenPreview() {
    MontageTheme { MistakesScreen(MistakesSamples.list, {}) }
}
