package io.github.nosorae.aiopic.ui.featuretalk

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nosorae.aiopic.engine.talk.DEFAULT_WISHES
import io.github.nosorae.aiopic.engine.talk.Fact
import io.github.nosorae.aiopic.ui.design.BomButton
import io.github.nosorae.aiopic.ui.design.BomButtonSize
import io.github.nosorae.aiopic.ui.design.BomButtonType
import io.github.nosorae.aiopic.ui.design.BomButtonVariant
import io.github.nosorae.aiopic.ui.design.BomCheckMark
import io.github.nosorae.aiopic.ui.design.BomScreen
import io.github.nosorae.aiopic.ui.design.BomSpacing
import io.github.nosorae.aiopic.ui.design.BomTextField
import io.github.nosorae.aiopic.ui.design.BomTheme
import io.github.nosorae.aiopic.ui.design.BomTopBar
import io.github.nosorae.aiopic.ui.design.icon_normal_pencil
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant
import io.github.nosorae.aiopic.ui.design.Res as DesignRes

@Composable
fun PartnerRoute(viewModel: PartnerViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PartnerScreen(state, viewModel::onIntent, modifier)
}

/**
 * 내 원어민 화면(S26). 바라는 점 고치기(F22.1)와 원어민이 기억하는 내 정보 보기, 고치기, 지우기(F22.3)다.
 * 정보 줄은 줄 전체를 눌러 고치고, 지우기는 고치는 칸 안에만 둔다. 줄마다 버튼 둘이 붙으면 글이 좁아지고 지우기를 잘못 누르기 쉽다(D9).
 */
@Composable
fun PartnerScreen(state: PartnerUiState, onIntent: (PartnerIntent) -> Unit, modifier: Modifier = Modifier) {
    val colors = BomTheme.colors
    val typography = BomTheme.typography
    val wishesLabel = stringResource(Res.string.partner_wishes)
    BomScreen(modifier = modifier, topBar = { BomTopBar(title = stringResource(Res.string.partner_title)) }) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = BomSpacing.spacing20, vertical = BomSpacing.spacing16),
            verticalArrangement = Arrangement.spacedBy(BomSpacing.spacing12),
        ) {
            Text(stringResource(Res.string.partner_wishes), style = typography.t7.bold, color = colors.fgNeutral, modifier = Modifier.semantics { heading() })
            BomTextField(
                value = state.wishesDraft,
                onValueChange = { onIntent(PartnerIntent.TypeWishes(it)) },
                description = stringResource(Res.string.partner_wishes_hint),
                singleLine = false,
                contentDescription = wishesLabel,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BomSpacing.spacing8)) {
                BomButton(
                    text = stringResource(Res.string.partner_save),
                    onClick = { onIntent(PartnerIntent.SaveWishes) },
                    enabled = state.canSaveWishes,
                    variant = BomButtonVariant.Outlined,
                    type = BomButtonType.Assistive,
                    modifier = Modifier.weight(1f),
                )
                // 저장이 끝나면 체크와 문구가 잠깐 보인다. 버튼이 비활성으로 바뀌는 것만으로는 저장됐는지 알 수 없다(D10).
                if (state.wishesSaved) {
                    val saved = stringResource(Res.string.partner_saved)
                    Row(Modifier.testTag(PARTNER_SAVED_TAG).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
                        BomCheckMark(Modifier.size(BomSpacing.spacing32))
                        Text(saved, style = typography.t4.regular, color = colors.fgNeutralMuted)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = BomSpacing.spacing12), color = colors.bgNeutralWeak)
            Text(stringResource(Res.string.partner_facts), style = typography.t7.bold, color = colors.fgNeutral, modifier = Modifier.semantics { heading() })
            Text(stringResource(Res.string.partner_facts_hint), style = typography.t5.regular, color = colors.fgNeutralMuted)
            if (state.loaded && state.facts.isEmpty()) {
                Text(stringResource(Res.string.partner_facts_empty), style = typography.t5.regular, color = colors.fgNeutralMuted)
            }
            state.facts.forEach { fact ->
                if (fact.id == state.editing) EditingFact(state, onIntent) else FactRow(fact, onIntent)
            }
        }
    }
}

@Composable
private fun FactRow(fact: Fact, onIntent: (PartnerIntent) -> Unit) {
    // 화면 읽기 프로그램은 줄 하나를 "○○ 고치기" 버튼으로 듣는다.
    val edit = stringResource(Res.string.partner_edit_fact, fact.text)
    Row(
        Modifier
            .fillMaxWidth()
            .testTag(PARTNER_FACT_TAG)
            .heightIn(min = BomSpacing.spacing48)
            .clickable(role = Role.Button) { onIntent(PartnerIntent.StartEdit(fact.id)) }
            .clearAndSetSemantics {
                contentDescription = edit
                role = Role.Button
            }
            .padding(vertical = BomSpacing.spacing8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BomSpacing.spacing8),
    ) {
        Text(fact.text, style = BomTheme.typography.t5.regular, color = BomTheme.colors.fgNeutral, modifier = Modifier.weight(1f))
        // 글만 있는 줄은 눌리는 줄로 보이지 않는다. 연필로 눌러 고친다는 것을 알린다.
        Icon(painterResource(DesignRes.drawable.icon_normal_pencil), contentDescription = null, tint = BomTheme.colors.fgNeutralMuted)
    }
}

@Composable
private fun EditingFact(state: PartnerUiState, onIntent: (PartnerIntent) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(BomSpacing.spacing8)) {
        val label = stringResource(Res.string.partner_editing)
        BomTextField(
            value = state.factDraft,
            onValueChange = { onIntent(PartnerIntent.TypeFact(it)) },
            singleLine = false,
            contentDescription = label,
            modifier = Modifier.fillMaxWidth(),
        )
        val delete = stringResource(Res.string.partner_delete_fact, state.facts.firstOrNull { it.id == state.editing }?.text.orEmpty())
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BomSpacing.spacing8)) {
            BomButton(
                text = stringResource(Res.string.partner_cancel),
                onClick = { onIntent(PartnerIntent.CancelEdit) },
                variant = BomButtonVariant.Outlined,
                type = BomButtonType.Assistive,
                size = BomButtonSize.Small,
            )
            BomButton(text = stringResource(Res.string.partner_save), onClick = { onIntent(PartnerIntent.SaveFact) }, enabled = state.canSaveFact, size = BomButtonSize.Small)
            // 되돌릴 수 없는 지우기는 저장, 취소와 떨어진 끝에 빨간 글자로 둔다.
            Spacer(Modifier.weight(1f))
            BomButton(
                text = stringResource(Res.string.partner_delete),
                onClick = { state.editing?.let { onIntent(PartnerIntent.Delete(it)) } },
                variant = BomButtonVariant.Text,
                type = BomButtonType.Negative,
                size = BomButtonSize.Small,
                modifier = Modifier.testTag(PARTNER_DELETE_TAG).semantics { contentDescription = delete },
            )
        }
    }
}

internal const val PARTNER_FACT_TAG = "partner-fact"
internal const val PARTNER_DELETE_TAG = "partner-delete"
internal const val PARTNER_SAVED_TAG = "partner-saved"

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
    val saved = list.copy(wishesSaved = true)
}

@Preview
@Composable
private fun PartnerScreenPreview() {
    BomTheme { PartnerScreen(PartnerSamples.list, {}) }
}
