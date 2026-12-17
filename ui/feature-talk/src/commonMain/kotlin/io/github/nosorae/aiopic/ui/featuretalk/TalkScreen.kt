package io.github.nosorae.aiopic.ui.featuretalk

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nosorae.aiopic.engine.talk.TalkLine
import io.github.nosorae.aiopic.engine.talk.TalkPhase
import io.github.nosorae.aiopic.engine.talk.TalkState
import io.github.nosorae.aiopic.engine.talk.TodayPatterns
import io.github.nosorae.aiopic.ui.design.MontageButton
import io.github.nosorae.aiopic.ui.design.MontageButtonType
import io.github.nosorae.aiopic.ui.design.MontageButtonVariant
import io.github.nosorae.aiopic.ui.design.MontageIconButton
import io.github.nosorae.aiopic.ui.design.MontageProgressBar
import io.github.nosorae.aiopic.ui.design.MontageRadius
import io.github.nosorae.aiopic.ui.design.MontageSpacing
import io.github.nosorae.aiopic.ui.design.MontageTheme
import io.github.nosorae.aiopic.ui.design.icon_normal_document_text
import io.github.nosorae.aiopic.ui.design.rememberMicPermission
import io.github.nosorae.aiopic.ui.design.rememberOpenAppSettings
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant
import io.github.nosorae.aiopic.ui.design.Res as DesignRes

/** 원어민 캐릭터를 그리는 자리. 앱 층이 렌더러를 넣고, 렌더러가 오기 전에는 비워 둔다(F21.7). */
typealias TalkAvatar = @Composable (Modifier) -> Unit

/**
 * 대화 탭의 바깥 겹. 대화가 끝나면 [onFinish] 로 그 대화의 정리 화면을 연다. 시작을 누르면 마이크 권한을 먼저 받는다(F21.10).
 * 탭을 옮겨도 대화는 계속된다(F21.5).
 */
@Composable
fun TalkRoute(viewModel: TalkViewModel, avatar: TalkAvatar, onOpenKeySettings: () -> Unit, onFinish: (talkId: String) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnFinish by rememberUpdatedState(onFinish)
    LaunchedEffect(state.navigation) {
        when (val navigation = state.navigation ?: return@LaunchedEffect) {
            is TalkDestination.Summary -> currentOnFinish(navigation.talkId)
        }
        viewModel.onIntent(TalkIntent.NavigationHandled)
    }
    val requestMic = rememberMicPermission()
    LaunchedEffect(state.needsMic) {
        if (state.needsMic) viewModel.onIntent(if (requestMic()) TalkIntent.MicGranted else TalkIntent.MicDenied)
    }
    TalkScreen(state, viewModel::onIntent, avatar, onOpenKeySettings, rememberOpenAppSettings(), modifier)
}

/**
 * 대화 탭(S23, F21.8). 가운데 원어민 캐릭터, 아래에서 올라와 캐릭터 머리 위를 살짝 덮는 그라데이션, 그 위에 원어민 말은 왼쪽,
 * 내 말은 오른쪽 말풍선이 쌓인다. 오른쪽 위 버튼은 캐릭터를 빼고 말풍선만 보는 채팅 화면과 오간다.
 * 대화 전에는 오늘의 패턴과 진행 막대, 시작 버튼을 보인다(F26.3).
 */
@Composable
fun TalkScreen(state: TalkUiState, onIntent: (TalkIntent) -> Unit, avatar: TalkAvatar, onOpenKeySettings: () -> Unit, onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MontageTheme.colors
    val talk = state.talk
    Box(modifier.fillMaxSize().background(colors.backgroundNeutralPrimary)) {
        if (!state.chatOnly) {
            avatar(Modifier.fillMaxSize())
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(GRADIENT_HEIGHT).background(
                    Brush.verticalGradient(0f to Color.Transparent, GRADIENT_SOLID_FROM to colors.backgroundNeutralPrimary),
                ),
            )
        }
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))) {
            TopRow(talk, state.chatOnly) { onIntent(TalkIntent.ToggleChatOnly) }
            if (talk != null) {
                Bubbles(talk.lines, Modifier.weight(1f))
                Controls(talk) { onIntent(TalkIntent.Send(it)) }
            } else {
                StartPanel(state, onIntent, onOpenKeySettings, onOpenSettings, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TopRow(talk: TalkState?, chatOnly: Boolean, onToggle: () -> Unit) {
    val description = stringResource(Res.string.talk_chat_only)
    val toggle = stringResource(if (chatOnly) Res.string.talk_chat_only_on else Res.string.talk_chat_only_off)
    Row(Modifier.fillMaxWidth().padding(start = MontageSpacing.spacing20, end = MontageSpacing.spacing8), verticalAlignment = Alignment.CenterVertically) {
        Text(
            talk?.let { stringResource(it.phaseLabel) }.orEmpty(),
            style = MontageTheme.typography.label1.bold,
            color = MontageTheme.colors.foregroundNeutralSecondary,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        MontageIconButton(
            icon = DesignRes.drawable.icon_normal_document_text,
            contentDescription = description,
            onClick = onToggle,
            tint = if (chatOnly) MontageTheme.colors.foregroundBrandPrimary else MontageTheme.colors.foregroundNeutralPrimary,
            modifier = Modifier.semantics { stateDescription = toggle },
        )
    }
}

/** 말풍선 목록. 새 줄이 오면 맨 아래로 내린다. */
@Composable
private fun Bubbles(lines: List<TalkLine>, modifier: Modifier = Modifier) {
    val list = rememberLazyListState()
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) list.animateScrollToItem(lines.lastIndex) }
    LazyColumn(
        modifier.fillMaxWidth(),
        state = list,
        verticalArrangement = Arrangement.spacedBy(MontageSpacing.spacing8, Alignment.Bottom),
        contentPadding = PaddingValues(horizontal = MontageSpacing.spacing16, vertical = MontageSpacing.spacing12),
    ) {
        itemsIndexed(lines, key = { index, _ -> index }) { _, line -> Bubble(line) }
    }
}

@Composable
private fun Bubble(line: TalkLine) {
    val colors = MontageTheme.colors
    val who = stringResource(if (line.fromUser) Res.string.talk_me else Res.string.talk_partner)
    Box(Modifier.fillMaxWidth(), contentAlignment = if (line.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth(BUBBLE_WIDTH), contentAlignment = if (line.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
            Text(
                line.text,
                style = MontageTheme.typography.body1.regular,
                color = colors.foregroundNeutralPrimary,
                modifier = Modifier
                    .background(if (line.fromUser) colors.surfaceBrandSubtle else colors.surfaceNeutralSecondary, RoundedCornerShape(MontageRadius.radius16))
                    .padding(horizontal = MontageSpacing.spacing16, vertical = MontageSpacing.spacing12)
                    .clearAndSetSemantics { contentDescription = "$who: ${line.text}" },
            )
        }
    }
}

/** 일시정지와 끝내기. 화면을 꺼도 대화가 이어진다는 안내를 함께 둔다(F21.5). */
@Composable
private fun Controls(talk: TalkState, onCommand: (TalkCommand) -> Unit) {
    Column(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)).padding(horizontal = MontageSpacing.spacing20, vertical = MontageSpacing.spacing12),
        verticalArrangement = Arrangement.spacedBy(MontageSpacing.spacing8),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(Res.string.talk_screen_off), style = MontageTheme.typography.label1.regular, color = MontageTheme.colors.foregroundNeutralSecondary)
        // 위아래로 쌓는다. 나란히 두면 큰 글자에서 끝내기 글자가 잘린다.
        MontageButton(
            text = stringResource(if (talk.paused) Res.string.talk_resume else Res.string.talk_pause),
            onClick = { onCommand(if (talk.paused) TalkCommand.Resume else TalkCommand.Pause) },
            variant = MontageButtonVariant.Outlined,
            type = MontageButtonType.Assistive,
            modifier = Modifier.fillMaxWidth(),
        )
        MontageButton(text = stringResource(Res.string.talk_finish), onClick = { onCommand(TalkCommand.Finish) }, modifier = Modifier.fillMaxWidth())
    }
}

/** 대화 전. 오늘의 패턴 5개와 진행 막대, 시작 버튼, 시작 전에 할 일(F21.10, F21.12, F26.3). */
@Composable
private fun StartPanel(state: TalkUiState, onIntent: (TalkIntent) -> Unit, onOpenKeySettings: () -> Unit, onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MontageTheme.colors
    val typography = MontageTheme.typography
    val start = state.start
    // 큰 글자에서 안내가 길어져도 시작 버튼은 늘 보이고, 패턴 목록만 스크롤된다.
    Column(
        modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)).padding(horizontal = MontageSpacing.spacing20, vertical = MontageSpacing.spacing16),
        verticalArrangement = Arrangement.spacedBy(MontageSpacing.spacing8, Alignment.Bottom),
    ) {
        if (start != null && start.today.patterns.isNotEmpty()) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(MontageSpacing.spacing8)) {
                Text(stringResource(Res.string.talk_today), style = typography.heading2.bold, color = colors.foregroundNeutralPrimary, modifier = Modifier.semantics { heading() })
                start.today.patterns.forEach { Text(it, style = typography.body1.medium, color = colors.foregroundNeutralPrimary) }
            }
            Text(stringResource(Res.string.talk_progress, start.today.total, start.today.done), style = typography.label1.regular, color = colors.foregroundNeutralSecondary)
            MontageProgressBar(start.today.progress)
        }
        state.notice?.let { Text(stringResource(it.text), style = typography.body2.regular, color = colors.foregroundNegativePrimary) }
        when {
            start != null && !start.hasKey -> {
                Text(stringResource(Res.string.talk_no_key), style = typography.body2.regular, color = colors.foregroundNeutralSecondary)
                MontageButton(text = stringResource(Res.string.talk_key), onClick = onOpenKeySettings, variant = MontageButtonVariant.Outlined, type = MontageButtonType.Assistive, modifier = Modifier.fillMaxWidth())
            }

            state.micDenied -> {
                Text(stringResource(Res.string.talk_mic_denied), style = typography.body2.regular, color = colors.foregroundNeutralSecondary)
                MontageButton(text = stringResource(Res.string.talk_open_settings), onClick = onOpenSettings, variant = MontageButtonVariant.Outlined, type = MontageButtonType.Assistive, modifier = Modifier.fillMaxWidth())
            }

            start != null && !start.consented -> Text(stringResource(Res.string.talk_consent), style = typography.body2.regular, color = colors.foregroundNeutralSecondary)
        }
        MontageButton(
            text = stringResource(if (start?.consented == false) Res.string.talk_start_consent else Res.string.talk_start),
            onClick = { onIntent(TalkIntent.Start) },
            enabled = start?.hasKey == true,
            loading = state.starting,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 그라데이션이 화면 아래에서 차지하는 높이. 캐릭터 머리 위를 살짝 덮는다(F21.8). */
private const val GRADIENT_HEIGHT = 0.72f

/** 그라데이션이 배경색으로 다 차는 지점. 그 아래 말풍선 글자의 대비가 배경과 같아진다. */
private const val GRADIENT_SOLID_FROM = 0.45f

/** 말풍선 최대 폭. 좌우로 갈린 말풍선이 겹쳐 보이지 않게 한다. */
private const val BUBBLE_WIDTH = 0.82f

private val TalkState.phaseLabel
    get() = when {
        paused -> Res.string.talk_paused
        phase == TalkPhase.Listening -> Res.string.talk_listening
        phase == TalkPhase.Thinking -> Res.string.talk_thinking
        phase == TalkPhase.Speaking -> Res.string.talk_speaking
        else -> Res.string.talk_idle
    }

private val TalkNotice.text
    get() = when (this) {
        TalkNotice.Quota -> Res.string.talk_quota
        TalkNotice.Failed -> Res.string.talk_failed
    }

private val TodayPatterns.progress: Float get() = if (total == 0) 0f else done.toFloat() / total

/** 미리보기와 스크린샷 테스트가 함께 쓰는 고정 상태. */
internal object TalkSamples {
    private val today = TodayPatterns(listOf("I ended up ~ing", "It turns out ~", "I used to ~", "The thing is, ~", "I'm thinking about ~ing"), done = 10, total = 30)
    private val talk = TalkState(
        id = "t1",
        startedAt = Instant.parse("2026-12-17T09:00:00Z"),
        phase = TalkPhase.Listening,
        lines = listOf(
            TalkLine(false, "Hey! How was your weekend?", 1),
            TalkLine(true, "I went to Busan with my sister. 바다가 정말 좋았어요.", 2),
            TalkLine(false, "Oh nice, the sea in Busan is beautiful. What did you two end up doing there?", 3),
            TalkLine(true, "We ended up eating a lot of seafood.", 4),
        ),
    )
    val ready = TalkUiState(start = TalkStart(hasKey = true, consented = true, today = today))
    val consent = ready.copy(start = TalkStart(hasKey = true, consented = false, today = today))
    val noKey = ready.copy(start = TalkStart(hasKey = false, consented = true, today = today))
    val quota = ready.copy(notice = TalkNotice.Quota)
    val running = ready.copy(talk = talk)
    val paused = ready.copy(talk = talk.copy(paused = true))
    val chatOnly = running.copy(chatOnly = true)
}

/** 캐릭터 렌더러가 붙기 전에 앱이 넘기는 빈 자리. 미리보기와 스크린샷도 쓴다. */
val PlaceholderAvatar: TalkAvatar = { modifier -> Box(modifier.background(MontageTheme.colors.surfaceNeutralTertiary)) }

@Preview
@Composable
private fun TalkScreenPreview() {
    MontageTheme { TalkScreen(TalkSamples.running, {}, PlaceholderAvatar, {}, {}) }
}
