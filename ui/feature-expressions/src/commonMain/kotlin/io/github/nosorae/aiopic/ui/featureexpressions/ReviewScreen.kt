package io.github.nosorae.aiopic.ui.featureexpressions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nosorae.aiopic.engine.review.CardKind
import io.github.nosorae.aiopic.engine.review.ExpressionCard
import io.github.nosorae.aiopic.engine.review.Rating
import io.github.nosorae.aiopic.ui.design.BomButton
import io.github.nosorae.aiopic.ui.design.BomButtonType
import io.github.nosorae.aiopic.ui.design.BomButtonVariant
import io.github.nosorae.aiopic.ui.design.BomCelebration
import io.github.nosorae.aiopic.ui.design.BomCelebrationSize
import io.github.nosorae.aiopic.ui.design.BomChip
import io.github.nosorae.aiopic.ui.design.BomChipVariant
import io.github.nosorae.aiopic.ui.design.BomScreen
import io.github.nosorae.aiopic.ui.design.BomSpacing
import io.github.nosorae.aiopic.ui.design.BomTheme
import io.github.nosorae.aiopic.ui.design.BomTopBar
import org.jetbrains.compose.resources.stringResource

/** 복습 화면의 바깥 겹. [onExit] 는 끝내기로 나간다. */
@Composable
fun ReviewRoute(viewModel: ReviewViewModel, onExit: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ReviewScreen(state, viewModel::onIntent, onExit, modifier)
}

/**
 * 복습(S21, F18.4~F18.8). 처음 봄 카드는 정답을 가리지 않고 다음 버튼 하나를 둔다. 그 밖은 종류별 앞면에서 정답 보기를 누르면
 * 더 나은 표현과 내가 한 말을 위아래로 보이고 다시와 알았음을 둔다. 평가 버튼을 길게 누르면 어려움과 쉬움이 더 나온다.
 * 묶음을 끝내면 같은 자리에 복습 끝을 보인다.
 */
@Composable
fun ReviewScreen(state: ReviewUiState, onIntent: (ReviewIntent) -> Unit, onExit: () -> Unit, modifier: Modifier = Modifier) {
    val card = state.current
    BomScreen(
        modifier = modifier,
        topBar = { BomTopBar(title = stringResource(Res.string.review_title)) },
        bottomBar = { if (state.loaded) Actions(state, card, onIntent, onExit) },
    ) {
        if (!state.loaded) return@BomScreen
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Gutter, vertical = BomSpacing.spacing16),
            verticalArrangement = Arrangement.spacedBy(BomSpacing.spacing16),
        ) {
            when {
                card != null -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(BomSpacing.spacing8)) {
                        Text(
                            stringResource(Res.string.review_progress, state.results.size + 1, state.total),
                            style = BomTheme.typography.body2.bold,
                            color = BomTheme.colors.foregroundNeutralSecondary,
                            modifier = Modifier.weight(1f).padding(top = BomSpacing.spacing8),
                        )
                        BomChip(
                            text = stringResource(Res.string.review_silent),
                            onClick = { onIntent(ReviewIntent.SetSilent(!state.silent)) },
                            active = state.silent,
                            variant = BomChipVariant.Outlined,
                        )
                    }
                    if (card.firstSeen || state.revealed) Answer(card, state.silent, prompt = card.firstSeen) else Front(card, state.silent)
                }

                state.total == 0 -> Prompt(stringResource(Res.string.review_empty))

                else -> Done(state)
            }
        }
    }
}

/** 정답을 가린 앞면(F18.4). 몰랐던 표현과 정형 표현은 뜻과 상황, 고칠 표현은 빈칸으로 가린 내가 한 말과 틀린 유형, 더 자연스럽게는 내가 한 말이다. */
@Composable
private fun Front(card: ExpressionCard, silent: Boolean) {
    val typography = BomTheme.typography
    when (card.kind) {
        CardKind.UnknownExpression, CardKind.Formulaic -> {
            Sentence(card.meaning)
            Caption(card.context)
            Prompt(stringResource(if (silent) Res.string.review_silent_prompt else Res.string.review_say_english))
        }

        CardKind.Correction -> {
            Sentence(maskedSaid(diffWords(card.said, card.better)))
            card.errorType?.let { Caption(stringResource(it.label)) }
            Prompt(stringResource(if (silent) Res.string.review_silent_prompt else Res.string.review_fix_sentence))
        }

        CardKind.MoreNatural -> {
            Text(card.said, style = typography.title3.bold, color = BomTheme.colors.foregroundNeutralPrimary)
            Prompt(stringResource(if (silent) Res.string.review_silent_prompt else Res.string.review_more_natural))
        }
    }
}

/** 더 나은 표현을 위에, 내가 한 말을 아래에 두고 다른 부분을 칠한다(F18.5). 처음 봄 카드는 따라 말하라는 문구를 붙인다(F18.4). */
@Composable
private fun Answer(card: ExpressionCard, silent: Boolean, prompt: Boolean) {
    val typography = BomTheme.typography
    DiffText(card, better = true, style = typography.title3.bold)
    DiffText(card, better = false, style = typography.body1Reading.regular)
    Caption(card.meaning)
    if (prompt) Prompt(stringResource(if (silent) Res.string.review_silent_prompt else Res.string.review_repeat))
}

/** 복습 끝(F18.8). 알았음, 다시, 처음 본 장 수와 이번 주 며칠째인지. 이번 주 처음 복습한 날이면 축하한다. */
@Composable
private fun Done(state: ReviewUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(BomSpacing.spacing16)) {
        Box {
            Text(stringResource(Res.string.review_done_title), style = BomTheme.typography.title3.bold, color = BomTheme.colors.foregroundNeutralPrimary)
            // 이번 주 처음 복습한 날에만 제목 둘레에 작은 축하가 한 번 터진다. 조각은 자리를 차지하지 않는다.
            if (state.celebrate) BomCelebration(BomCelebrationSize.Small, Modifier.matchParentSize().wrapContentSize(unbounded = true).requiredSize(BomSpacing.spacing48 * 2))
        }
        Prompt(stringResource(Res.string.review_done_counts, state.knewCount, state.againCount, state.firstSeenCount))
        Prompt(stringResource(Res.string.review_done_week, state.weekDays))
    }
}

@Composable
private fun Actions(state: ReviewUiState, card: ExpressionCard?, onIntent: (ReviewIntent) -> Unit, onExit: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = BomSpacing.spacing16),
        verticalArrangement = Arrangement.spacedBy(BomSpacing.spacing8),
    ) {
        when {
            card == null -> {
                if (state.total > 0 && state.canDoMore) BomButton(stringResource(Res.string.review_more), onClick = { onIntent(ReviewIntent.MoreCards) }, modifier = Modifier.fillMaxWidth())
                BomButton(stringResource(Res.string.review_close), onClick = onExit, type = BomButtonType.Assistive, modifier = Modifier.fillMaxWidth())
            }

            card.firstSeen -> BomButton(stringResource(Res.string.review_next), onClick = { onIntent(ReviewIntent.Next) }, modifier = Modifier.fillMaxWidth())

            !state.revealed -> BomButton(stringResource(Res.string.review_reveal), onClick = { onIntent(ReviewIntent.Reveal) }, modifier = Modifier.fillMaxWidth())

            else -> {
                val ratings = if (state.allRatings) Rating.entries else listOf(Rating.Again, Rating.Good)
                Row(horizontalArrangement = Arrangement.spacedBy(BomSpacing.spacing8)) {
                    ratings.forEach { rating ->
                        BomButton(
                            text = stringResource(rating.label),
                            onClick = { onIntent(ReviewIntent.Rate(rating)) },
                            onLongClick = { onIntent(ReviewIntent.ShowAllRatings) },
                            type = if (rating == Rating.Again) BomButtonType.Assistive else BomButtonType.Primary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (!state.allRatings) {
                    BomButton(
                        text = stringResource(Res.string.review_long_press),
                        onClick = { onIntent(ReviewIntent.ShowAllRatings) },
                        variant = BomButtonVariant.Text,
                        type = BomButtonType.Assistive,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private val Rating.label
    get() = when (this) {
        Rating.Again -> Res.string.review_again
        Rating.Hard -> Res.string.review_hard
        Rating.Good -> Res.string.review_good
        Rating.Easy -> Res.string.review_easy
    }

@Composable
private fun Sentence(text: String) {
    Text(text, style = BomTheme.typography.title3.bold, color = BomTheme.colors.foregroundNeutralPrimary)
}

@Composable
private fun Caption(text: String) {
    Text(text, style = BomTheme.typography.body2.regular, color = BomTheme.colors.foregroundNeutralSecondary)
}

@Composable
private fun Prompt(text: String) {
    Text(text, style = BomTheme.typography.body1.regular, color = BomTheme.colors.foregroundNeutralPrimary)
}

internal object ReviewSamples {
    private val batch = listOf(ExpressionSamples.correction, ExpressionSamples.unknown, ExpressionSamples.natural)
    val firstSeen = ReviewUiState(loaded = true, remaining = listOf(ExpressionSamples.firstSeen) + batch)
    val correctionFront = ReviewUiState(loaded = true, remaining = batch, results = listOf(null))
    val unknownFront = ReviewUiState(loaded = true, remaining = batch.drop(1), results = listOf(null, Rating.Good))
    val naturalFront = ReviewUiState(loaded = true, remaining = batch.drop(2), results = listOf(null, Rating.Good, Rating.Again), silent = true)
    val revealed = correctionFront.copy(revealed = true)
    val allRatings = revealed.copy(allRatings = true)
    val done = ReviewUiState(loaded = true, results = listOf(null, Rating.Good, Rating.Again, Rating.Easy, Rating.Good, Rating.Hard), todayCount = 4, weekDays = 3)
    val empty = ReviewUiState(loaded = true)
}

@Preview
@Composable
private fun ReviewScreenPreview() {
    BomTheme { ReviewScreen(ReviewSamples.revealed, {}, {}) }
}
