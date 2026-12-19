package io.github.nosorae.aiopic.ui.featuretalk

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nosorae.aiopic.engine.talk.TalkLine
import io.github.nosorae.aiopic.engine.talk.TalkPhase
import io.github.nosorae.aiopic.engine.talk.TalkState
import io.github.nosorae.aiopic.engine.talk.TodayPatterns
import io.github.nosorae.aiopic.ui.design.BomButton
import io.github.nosorae.aiopic.ui.design.BomButtonType
import io.github.nosorae.aiopic.ui.design.BomButtonVariant
import io.github.nosorae.aiopic.ui.design.BomCheckbox
import io.github.nosorae.aiopic.ui.design.BomDialog
import io.github.nosorae.aiopic.ui.design.BomIconButton
import io.github.nosorae.aiopic.ui.design.BomMotion
import io.github.nosorae.aiopic.ui.design.BomRadius
import io.github.nosorae.aiopic.ui.design.BomSpacing
import io.github.nosorae.aiopic.ui.design.BomTheme
import io.github.nosorae.aiopic.ui.design.icon_normal_document_text
import io.github.nosorae.aiopic.ui.design.icon_normal_refresh
import io.github.nosorae.aiopic.ui.design.rememberMicPermission
import io.github.nosorae.aiopic.ui.design.rememberOpenAppSettings
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant
import io.github.nosorae.aiopic.ui.design.Res as DesignRes

/** 원어민 캐릭터를 그리는 자리. 앱 층이 렌더러를 넣고, 렌더러가 오기 전에는 비워 둔다(F21.7). */
typealias TalkAvatar = @Composable (Modifier) -> Unit

/**
 * 대화 탭의 바깥 겹. 시작할 때 마이크 권한을 먼저 받는다(F21.10). 탭을 옮겨도 대화는 계속된다(F21.5). 대화 끝과 정리 화면은 없다(ADR 0058).
 */
@Composable
fun TalkRoute(viewModel: TalkViewModel, avatar: TalkAvatar, onOpenKeySettings: () -> Unit, onOpenPartner: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val requestMic = rememberMicPermission()
    LaunchedEffect(state.needsMic) {
        if (state.needsMic) viewModel.onIntent(if (requestMic()) TalkIntent.MicGranted else TalkIntent.MicDenied)
    }
    TalkScreen(state, viewModel::onIntent, avatar, onOpenKeySettings, rememberOpenAppSettings(), onOpenPartner, modifier)
}

/**
 * 대화 탭(S23, F21.8). 가운데 원어민 캐릭터, 아래에서 올라와 캐릭터 머리 위를 살짝 덮는 그라데이션, 그 위에 원어민 말은 왼쪽,
 * 내 말은 오른쪽 말풍선이 쌓이고 위로 스크롤해 지난 말을 본다. 오른쪽 위 버튼은 캐릭터를 빼고 말풍선만 보는 채팅 화면과 오간다.
 * 시작, 끝 버튼은 없다. 캐릭터를 처음 누르면 대화가 열리고, 다시 누르면 멈추고 또 누르면 이어 간다. 오른쪽 위 비우기는 말풍선을 지우고 새로 시작한다.
 * 아래에 그 안내 한 줄과 막힌 이유(키 없음, 마이크 거부, 한도, 연결 실패)만 보인다.
 * 말풍선을 누르는 것은 캐릭터를 누른 것으로 치지 않는다. 채팅만 보기에서는 아래 안내 줄을 누른다.
 */
@Composable
fun TalkScreen(state: TalkUiState, onIntent: (TalkIntent) -> Unit, avatar: TalkAvatar, onOpenKeySettings: () -> Unit, onOpenSettings: () -> Unit, onOpenPartner: () -> Unit, modifier: Modifier = Modifier) {
    val colors = BomTheme.colors
    val talk = state.talk
    val tap = { onIntent(TalkIntent.TapCharacter) }
    val tapLabel = stringResource(
        when {
            talk == null -> Res.string.talk_start_action
            talk.paused -> Res.string.talk_resume_action
            else -> Res.string.talk_pause_action
        },
    )
    val character = stringResource(Res.string.talk_character)
    // 말풍선 목록이 화면을 덮어도 누름은 목록을 지나 여기까지 온다(목록은 끌기만 쓴다).
    Box(modifier.fillMaxSize().background(colors.bgLayerDefault).pointerInput(Unit) { detectTapGestures { tap() } }) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))) {
            TopRow(talk, state.chatOnly, canClear = state.lines.isNotEmpty(), onToggle = { onIntent(TalkIntent.ToggleChatOnly) }, onClear = { onIntent(TalkIntent.Clear) })
            // 캐릭터는 위 버튼 줄 아래부터 그린다. 말풍선은 그 아래쪽을 덮으며 내용만큼 자라고, 최대 높이부터 스크롤된다(F21.8).
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                if (!state.chatOnly) {
                    avatar(
                        Modifier.fillMaxSize().testTag(TALK_CHARACTER_TAG).semantics {
                            contentDescription = character
                            role = Role.Button
                            onClick(tapLabel) {
                                tap()
                                true
                            }
                        },
                    )
                    // 일시정지면 캐릭터를 흐리게 덮고 큰 일시정지 표시를 둔다. 말풍선이 아래 절반을 덮으므로 표시는 위쪽 절반 가운데다. 멈춘 것이 한눈에 보인다(F21.8).
                    if (talk?.paused == true) {
                        Box(Modifier.fillMaxSize().testTag(TALK_PAUSED_SCRIM_TAG).background(colors.bgLayerDefault.copy(alpha = PAUSED_SCRIM_ALPHA)), contentAlignment = BiasAlignment(0f, -0.5f)) {
                            Box(Modifier.size(72.dp).background(colors.bgLayerFloating, CircleShape), contentAlignment = Alignment.Center) { PauseBars(colors.fgNeutral, Modifier, big = true) }
                        }
                    }
                    // 렌더러 배경은 Compose 배경과 아주 조금 달라 위 버튼 줄과 맞닿는 곳에 금이 보인다. 위쪽을 배경색에서 흐리게 이어 붙인다.
                    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(EDGE_FADE).background(Brush.verticalGradient(listOf(colors.bgLayerDefault, Color.Transparent))))
                }
                val maxBubbles = if (state.chatOnly) maxHeight else maxHeight * BUBBLES_MAX_HEIGHT
                val maxBlocked = maxHeight * BUBBLES_MAX_HEIGHT
                // 말풍선 뒤만 배경색으로 덮고 그 위를 흐리게 이어 캐릭터와 만나게 한다. 말풍선이 없으면 아무것도 깔지 않아 캐릭터가 아래 끝까지 그대로 보인다.
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    if (!state.chatOnly && state.lines.isNotEmpty()) Box(Modifier.fillMaxWidth().height(EDGE_FADE).testTag(TALK_BUBBLES_FADE_TAG).background(Brush.verticalGradient(listOf(Color.Transparent, colors.bgLayerDefault))))
                    // 안내 줄을 먼저 재고 말풍선은 남은 높이만 쓴다. 채팅만 보기에서 말풍선이 많아도 안내 줄이 밀려나지 않는다.
                    Bubbles(state.lines, Modifier.weight(1f, fill = false).heightIn(max = maxBubbles).background(colors.bgLayerDefault).testTag(TALK_BUBBLES_TAG))
                    // 안내 줄도 캐릭터 위에 겹쳐 띄운다. 캐릭터가 탭 바 바로 위까지 이어진다. 글자가 커져도 얼굴을 가리지 않게 절반까지만 자라고 스크롤된다.
                    Blocked(state, onIntent, onOpenKeySettings, onOpenSettings, tap, Modifier.heightIn(max = maxBlocked))
                }
            }
        }
    }
    if (state.askClear) {
        BomDialog(
            title = stringResource(Res.string.talk_clear_title),
            message = stringResource(Res.string.talk_clear_message),
            confirm = stringResource(Res.string.talk_clear_confirm),
            cancel = stringResource(Res.string.talk_clear_cancel),
            onConfirm = { onIntent(TalkIntent.ClearConfirmed) },
            onCancel = { onIntent(TalkIntent.ClearCanceled) },
            negative = true,
        )
    }
    if (state.showGuide) {
        val close = { onIntent(TalkIntent.CloseGuide) }
        BomDialog(
            title = stringResource(Res.string.talk_guide_title),
            message = stringResource(Res.string.talk_guide_message),
            confirm = stringResource(Res.string.talk_guide_partner),
            cancel = stringResource(Res.string.talk_guide_skip),
            onConfirm = {
                close()
                onOpenPartner()
            },
            onCancel = close,
            extra = { NeverAgain(state.guideNeverAgain) { onIntent(TalkIntent.ToggleGuideNeverAgain) } },
        )
    }
    if (state.askConsent) {
        BomDialog(
            title = stringResource(Res.string.talk_consent_title),
            message = stringResource(Res.string.talk_consent),
            confirm = stringResource(Res.string.talk_consent_agree),
            cancel = stringResource(Res.string.talk_consent_later),
            onConfirm = { onIntent(TalkIntent.ConsentAccepted) },
            onCancel = { onIntent(TalkIntent.ConsentDeclined) },
        )
    }
}

/** 첫 안내의 다시 보지 않기 줄. 줄 전체가 체크박스 하나라 화면 읽기가 "다시 보지 않기, 체크됨" 으로 한 번 읽는다. */
@Composable
private fun NeverAgain(checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BomCheckbox(checked = checked, onCheckedChange = { onToggle() }, modifier = Modifier.clearAndSetSemantics {})
        Text(stringResource(Res.string.talk_guide_never_again), style = BomTheme.typography.t5.regular, color = BomTheme.colors.fgNeutral)
    }
}

@Composable
private fun TopRow(talk: TalkState?, chatOnly: Boolean, canClear: Boolean, onToggle: () -> Unit, onClear: () -> Unit) {
    val description = stringResource(Res.string.talk_chat_only)
    val toggle = stringResource(if (chatOnly) Res.string.talk_chat_only_on else Res.string.talk_chat_only_off)
    // 상태 글은 줄 가운데에 둔다. 오른쪽 버튼 두 개와 끝 여백 폭만큼 양쪽을 비워 겹치지 않게 한다(F21.8).
    Box(Modifier.fillMaxWidth().testTag(TALK_TOP_ROW_TAG).heightIn(min = 48.dp)) {
        if (talk != null) Status(talk, Modifier.align(Alignment.Center).padding(horizontal = TOP_BUTTONS_WIDTH))
        Row(Modifier.align(Alignment.CenterEnd).padding(end = BomSpacing.spacing8), verticalAlignment = Alignment.CenterVertically) { TopButtons(chatOnly, canClear, description, toggle, onToggle, onClear) }
    }
}

/** 위 줄 가운데 상태. 진행 중에는 깜박이는 점, 일시정지에는 일시정지 표시를 글 앞에 둔다(F21.8). */
@Composable
private fun Status(talk: TalkState, modifier: Modifier = Modifier) {
    val colors = BomTheme.colors
    Row(modifier.testTag(TALK_STATUS_TAG).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
        if (talk.paused) {
            PauseBars(colors.fgNeutral, Modifier.testTag(TALK_PAUSE_MARK_TAG))
        } else {
            // 동작 줄이기면 깜박이지 않고 켜진 채로 둔다.
            val still = BomMotion.reduceMotion
            val pulse = if (still) null else rememberInfiniteTransition().animateFloat(1f, 0.3f, infiniteRepeatable(tween(800), RepeatMode.Reverse))
            Box(Modifier.testTag(TALK_LIVE_DOT_TAG).size(10.dp).graphicsLayer { alpha = pulse?.value ?: 1f }.background(colors.fgCritical, CircleShape))
        }
        Spacer(Modifier.width(BomSpacing.spacing8))
        Text(stringResource(talk.phaseLabel), style = BomTheme.typography.t5.bold, color = colors.fgNeutral, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 일시정지 표시. 세로 막대 둘이다. */
@Composable
private fun PauseBars(color: Color, modifier: Modifier = Modifier, big: Boolean = false) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(if (big) 8.dp else 3.dp)) {
        repeat(2) { Box(Modifier.size(width = if (big) 8.dp else 4.dp, height = if (big) 26.dp else 12.dp).background(color, RoundedCornerShape(2.dp))) }
    }
}

@Composable
private fun TopButtons(chatOnly: Boolean, canClear: Boolean, description: String, toggle: String, onToggle: () -> Unit, onClear: () -> Unit) {
    // 비우기: 말풍선을 지우고 원어민 기억을 새로 시작한다. 실수 목록에 넣은 교정은 그대로라 되돌리기를 두지 않는다.
    if (canClear) BomIconButton(icon = DesignRes.drawable.icon_normal_refresh, contentDescription = stringResource(Res.string.talk_clear), onClick = onClear)
    BomIconButton(
        icon = DesignRes.drawable.icon_normal_document_text,
        contentDescription = description,
        onClick = onToggle,
        tint = if (chatOnly) BomTheme.colors.fgBrand else BomTheme.colors.fgNeutral,
        modifier = Modifier.semantics { stateDescription = toggle },
    )
}

/** 말풍선 목록. 새 줄이 오면 맨 아래로 내린다. */
@Composable
private fun Bubbles(lines: List<TalkLine>, modifier: Modifier = Modifier) {
    val list = rememberLazyListState()
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) list.animateScrollToItem(lines.lastIndex) }
    // 말풍선이 없으면 여백도 두지 않아 높이가 0 이다. 캐릭터가 아래까지 보인다.
    if (lines.isEmpty()) {
        Spacer(modifier)
        return
    }
    LazyColumn(
        modifier.fillMaxWidth(),
        state = list,
        verticalArrangement = Arrangement.spacedBy(BomSpacing.spacing8, Alignment.Bottom),
        contentPadding = PaddingValues(horizontal = BomSpacing.spacing16, vertical = BomSpacing.spacing12),
    ) {
        itemsIndexed(lines, key = { index, _ -> index }) { _, line -> Bubble(line) }
    }
}

@Composable
private fun Bubble(line: TalkLine) {
    val colors = BomTheme.colors
    val who = stringResource(if (line.fromUser) Res.string.talk_me else Res.string.talk_partner)
    Box(Modifier.fillMaxWidth(), contentAlignment = if (line.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth(BUBBLE_WIDTH), contentAlignment = if (line.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
            Text(
                line.text,
                style = BomTheme.typography.t5.regular,
                color = colors.fgNeutral,
                modifier = Modifier
                    // 말풍선을 누르면 캐릭터 누름(대화 시작, 끝)으로 넘어가지 않게 여기서 받는다
                    .pointerInput(Unit) { detectTapGestures { } }
                    .background(if (line.fromUser) colors.bgBrandWeak else colors.bgNeutralWeak, RoundedCornerShape(BomRadius.radius16))
                    .padding(horizontal = BomSpacing.spacing16, vertical = BomSpacing.spacing12)
                    .clearAndSetSemantics { contentDescription = "$who: ${line.text}" },
            )
        }
    }
}

/**
 * 아래 한 줄. 막힌 것이 없으면 캐릭터를 누를 수 있다는 안내이고(채팅만 보기에서는 이 줄을 눌러 시작하고 끝낸다),
 * 막혔으면 대화를 열 수 없는 이유와 풀 방법이다(F21.10, F21.12).
 */
@Composable
private fun Blocked(state: TalkUiState, onIntent: (TalkIntent) -> Unit, onOpenKeySettings: () -> Unit, onOpenSettings: () -> Unit, onTap: () -> Unit, modifier: Modifier = Modifier) {
    val start = state.start
    val noKey = start != null && !start.hasKey
    val blocked = state.notice != null || noKey || state.micDenied
    // 캐릭터 위에 겹치므로 글이 읽히게 바탕을 깐다. 말풍선이 있거나 안내가 길면 줄 전체, 짧은 누름 안내만 있으면 그 글 뒤에만 깐다.
    val solid = blocked || state.lines.isNotEmpty()
    val colors = BomTheme.colors
    val typography = BomTheme.typography
    Column(
        modifier.fillMaxWidth().testTag(TALK_HINT_TAG).then(if (solid) Modifier.background(colors.bgLayerDefault) else Modifier).verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)).padding(horizontal = BomSpacing.spacing20, vertical = if (blocked) BomSpacing.spacing16 else 0.dp),
        verticalArrangement = Arrangement.spacedBy(BomSpacing.spacing8),
    ) {
        if (!blocked && start != null && !state.starting) {
            Box(
                Modifier.align(Alignment.CenterHorizontally).padding(bottom = BomSpacing.spacing8)
                    .testTag(TALK_HINT_PILL_TAG).clip(RoundedCornerShape(BomRadius.radius20)).then(if (solid) Modifier else Modifier.background(colors.bgLayerFloating))
                    .clickable(role = Role.Button, onClick = onTap).heightIn(min = 48.dp).padding(horizontal = BomSpacing.spacing16),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(
                        when {
                            state.talk == null -> Res.string.talk_tap_start
                            state.talk.paused -> Res.string.talk_tap_resume
                            else -> Res.string.talk_tap_pause
                        },
                    ),
                    style = typography.t4.regular,
                    color = colors.fgNeutralSubtle,
                    textAlign = TextAlign.Center,
                )
            }
        }
        state.notice?.let {
            val text = if (it == TalkNotice.Failed && state.failStatus != null) stringResource(Res.string.talk_failed_status, state.failStatus) else stringResource(it.text)
            Text(text, style = typography.t5.regular, color = if (it == TalkNotice.ConsentNeeded) colors.fgNeutralMuted else colors.fgCritical)
        }
        when {
            state.notice == TalkNotice.KeyRejected -> BomButton(text = stringResource(Res.string.talk_key), onClick = onOpenKeySettings, variant = BomButtonVariant.Outlined, type = BomButtonType.Assistive, modifier = Modifier.fillMaxWidth())

            state.notice == TalkNotice.ConsentNeeded -> BomButton(text = stringResource(Res.string.talk_consent_agree_again), onClick = { onIntent(TalkIntent.TapCharacter) }, variant = BomButtonVariant.Outlined, type = BomButtonType.Assistive, modifier = Modifier.fillMaxWidth())

            noKey -> {
                Text(stringResource(Res.string.talk_no_key), style = typography.t5.regular, color = colors.fgNeutralMuted)
                BomButton(text = stringResource(Res.string.talk_key), onClick = onOpenKeySettings, variant = BomButtonVariant.Outlined, type = BomButtonType.Assistive, modifier = Modifier.fillMaxWidth())
            }

            state.micDenied -> {
                Text(stringResource(Res.string.talk_mic_denied), style = typography.t5.regular, color = colors.fgNeutralMuted)
                BomButton(text = stringResource(Res.string.talk_open_settings), onClick = onOpenSettings, variant = BomButtonVariant.Outlined, type = BomButtonType.Assistive, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** 위 줄 오른쪽 버튼 두 개(48dp씩)와 끝 여백(spacing8)을 합친 폭. 상태 글이 이만큼 양쪽을 비운다. */
private val TOP_BUTTONS_WIDTH = 104.dp

/** 일시정지 때 캐릭터를 덮는 배경색의 불투명도. 캐릭터가 비쳐 보이되 멈춘 것이 분명하다. */
private const val PAUSED_SCRIM_ALPHA = 0.6f

/** 캐릭터 위아래 끝을 배경색으로 흐리게 잇는 높이(F21.8). */
private val EDGE_FADE = 64.dp

internal const val TALK_CHARACTER_TAG = "talk-character"
internal const val TALK_TOP_ROW_TAG = "talk-top-row"
internal const val TALK_STATUS_TAG = "talk-status"
internal const val TALK_LIVE_DOT_TAG = "talk-live-dot"
internal const val TALK_PAUSE_MARK_TAG = "talk-pause-mark"
internal const val TALK_PAUSED_SCRIM_TAG = "talk-paused-scrim"
internal const val TALK_BUBBLES_TAG = "talk-bubbles"
internal const val TALK_BUBBLES_FADE_TAG = "talk-bubbles-fade"
internal const val TALK_HINT_TAG = "talk-hint"
internal const val TALK_HINT_PILL_TAG = "talk-hint-pill"

/** 말풍선 영역의 최대 높이. 캐릭터 영역 높이에 대한 비율이다. 캐릭터는 영역 위쪽 절반에 얼굴과 어깨가 있어 그 아래만 덮는다. */
internal const val BUBBLES_MAX_HEIGHT = 0.5f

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
        TalkNotice.KeyRejected -> Res.string.talk_key_rejected
        TalkNotice.Network -> Res.string.talk_network
        TalkNotice.Failed -> Res.string.talk_failed
        TalkNotice.ConsentNeeded -> Res.string.talk_consent_needed
    }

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
    val micDenied = ready.copy(micDenied = true)
    val consentDeclined = ready.copy(notice = TalkNotice.ConsentNeeded)
    val noKey = ready.copy(start = TalkStart(hasKey = false, consented = true, today = today))
    val quota = ready.copy(notice = TalkNotice.Quota)
    val keyRejected = ready.copy(notice = TalkNotice.KeyRejected)
    val network = ready.copy(notice = TalkNotice.Network)
    val failed = ready.copy(notice = TalkNotice.Failed, failStatus = 500)
    val running = ready.copy(talk = talk)
    val paused = ready.copy(talk = talk.copy(paused = true))
    val chatOnly = running.copy(chatOnly = true)
    val askClear = running.copy(askClear = true)
    val guide = ready.copy(guide = true)
}

/** 캐릭터 렌더러가 붙기 전에 앱이 넘기는 빈 자리. 미리보기와 스크린샷도 쓴다. */
val PlaceholderAvatar: TalkAvatar = { modifier -> Box(modifier.background(BomTheme.colors.bgNeutralMuted)) }

@Preview
@Composable
private fun TalkScreenPreview() {
    BomTheme { TalkScreen(TalkSamples.running, {}, PlaceholderAvatar, {}, {}, {}) }
}
