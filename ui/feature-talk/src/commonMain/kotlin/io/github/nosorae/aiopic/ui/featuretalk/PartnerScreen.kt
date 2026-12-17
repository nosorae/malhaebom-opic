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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nosorae.aiopic.engine.talk.DEFAULT_WISHES
import io.github.nosorae.aiopic.engine.talk.Fact
import io.github.nosorae.aiopic.ui.design.MontageButton
import io.github.nosorae.aiopic.ui.design.MontageButtonSize
import io.github.nosorae.aiopic.ui.design.MontageButtonType
import io.github.nosorae.aiopic.ui.design.MontageButtonVariant
import io.github.nosorae.aiopic.ui.design.MontageScreen
import io.github.nosorae.aiopic.ui.design.MontageSpacing
import io.github.nosorae.aiopic.ui.design.MontageTextField
import io.github.nosorae.aiopic.ui.design.MontageTheme
import io.github.nosorae.aiopic.ui.design.MontageTopBar
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

@Composable
fun PartnerRoute(viewModel: PartnerViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PartnerScreen(state, viewModel::onIntent, modifier)
}

/** 내 원어민 화면(S26). 바라는 점 고치기(F22.1)와 원어민이 기억하는 내 정보 보기, 고치기, 지우기(F22.3)다. */
@Composable
fun PartnerScreen(state: PartnerUiState, onIntent: (PartnerIntent) -> Unit, modifier: Modifier = Modifier) {
    val colors = MontageTheme.colors
    val typography = MontageTheme.typography
    val wishesLabel = stringResource(Res.string.partner_wishes)
    MontageScreen(modifier = modifier, topBar = { MontageTopBar(title = stringResource(Res.string.partner_title)) }) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = MontageSpacing.spacing20, vertical = MontageSpacing.spacing16),
            verticalArrangement = Arrangement.spacedBy(MontageSpacing.spacing12),
        ) {
            Text(stringResource(Res.string.partner_wishes), style = typography.heading2.bold, color = colors.foregroundNeutralPrimary, modifier = Modifier.semantics { heading() })
            MontageTextField(
                value = state.wishesDraft,
                onValueChange = { onIntent(PartnerIntent.TypeWishes(it)) },
                description = stringResource(Res.string.partner_wishes_hint),
                singleLine = false,
                contentDescription = wishesLabel,
                modifier = Modifier.fillMaxWidth(),
            )
            MontageButton(
                text = stringResource(Res.string.partner_save),
                onClick = { onIntent(PartnerIntent.SaveWishes) },
                enabled = state.canSaveWishes,
                variant = MontageButtonVariant.Outlined,
                type = MontageButtonType.Assistive,
                modifier = Modifier.fillMaxWidth(),
            )
            HorizontalDivider(Modifier.padding(vertical = MontageSpacing.spacing12), color = colors.surfaceNeutralSecondary)
            Text(stringResource(Res.string.partner_facts), style = typography.heading2.bold, color = colors.foregroundNeutralPrimary, modifier = Modifier.semantics { heading() })
            Text(stringResource(Res.string.partner_facts_hint), style = typography.body2.regular, color = colors.foregroundNeutralSecondary)
            if (state.loaded && state.facts.isEmpty()) {
                Text(stringResource(Res.string.partner_facts_empty), style = typography.body1.regular, color = colors.foregroundNeutralSecondary)
            }
            state.facts.forEach { fact ->
                if (fact.id == state.editing) EditingFact(state, onIntent) else FactRow(fact, onIntent)
            }
        }
    }
}

@Composable
private fun FactRow(fact: Fact, onIntent: (PartnerIntent) -> Unit) {
    // 화면 읽기 프로그램은 버튼마다 어느 정보를 고치고 지우는지 듣는다.
    val edit = stringResource(Res.string.partner_edit_fact, fact.text)
    val delete = stringResource(Res.string.partner_delete_fact, fact.text)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MontageSpacing.spacing8)) {
        Text(fact.text, style = MontageTheme.typography.body1.regular, color = MontageTheme.colors.foregroundNeutralPrimary, modifier = Modifier.weight(1f))
        MontageButton(
            text = stringResource(Res.string.partner_edit),
            onClick = { onIntent(PartnerIntent.StartEdit(fact.id)) },
            variant = MontageButtonVariant.Outlined,
            type = MontageButtonType.Assistive,
            size = MontageButtonSize.Small,
            modifier = Modifier.clearAndSetSemantics {
                contentDescription = edit
                role = Role.Button
                onClick { onIntent(PartnerIntent.StartEdit(fact.id)).let { true } }
            },
        )
        MontageButton(
            text = stringResource(Res.string.partner_delete),
            onClick = { onIntent(PartnerIntent.Delete(fact.id)) },
            variant = MontageButtonVariant.Outlined,
            type = MontageButtonType.Assistive,
            size = MontageButtonSize.Small,
            modifier = Modifier.clearAndSetSemantics {
                contentDescription = delete
                role = Role.Button
                onClick { onIntent(PartnerIntent.Delete(fact.id)).let { true } }
            },
        )
    }
}

@Composable
private fun EditingFact(state: PartnerUiState, onIntent: (PartnerIntent) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(MontageSpacing.spacing8)) {
        val label = stringResource(Res.string.partner_editing)
        MontageTextField(
            value = state.factDraft,
            onValueChange = { onIntent(PartnerIntent.TypeFact(it)) },
            singleLine = false,
            contentDescription = label,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(MontageSpacing.spacing8)) {
            MontageButton(
                text = stringResource(Res.string.partner_cancel),
                onClick = { onIntent(PartnerIntent.CancelEdit) },
                variant = MontageButtonVariant.Outlined,
                type = MontageButtonType.Assistive,
                size = MontageButtonSize.Small,
            )
            MontageButton(text = stringResource(Res.string.partner_save), onClick = { onIntent(PartnerIntent.SaveFact) }, enabled = state.canSaveFact, size = MontageButtonSize.Small)
        }
    }
}

/** 미리보기와 스크린샷 테스트가 함께 쓰는 고정 상태. */
internal object PartnerSamples {
    private val at = Instant.parse("2026-12-17T09:00:00Z")
    private val facts = listOf(
        Fact("Works as an Android developer in Pangyo.", at, "t1", id = 1),
        Fact("Has a younger sister who lives in Busan.", at, "t1", id = 2),
        Fact("Wants to travel to Canada next summer.", at, "t2", id = 3),
    )
    val list = PartnerUiState(loaded = true, wishes = DEFAULT_WISHES, wishesDraft = DEFAULT_WISHES, facts = facts)
    val editing = list.copy(editing = 2, factDraft = "Has a younger sister in Busan.")
    val empty = PartnerUiState(loaded = true, wishes = DEFAULT_WISHES, wishesDraft = DEFAULT_WISHES)
}

@Preview
@Composable
private fun PartnerScreenPreview() {
    MontageTheme { PartnerScreen(PartnerSamples.list, {}) }
}
