package io.github.nosorae.aiopic.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

enum class BomButtonVariant { Solid, Outlined, Text }

/** Assistive 는 회색 보조 버튼, Negative 는 지우기처럼 되돌릴 수 없는 동작이다(Solid 만). */
enum class BomButtonType { Primary, Assistive, Negative }

/** Text 변형은 배경이 없어 Montage 가 높이를 따로 둔다([textMinHeight]). */
enum class BomButtonSize(
    internal val minHeight: Dp,
    internal val textMinHeight: Dp,
    internal val horizontalPadding: Dp,
    internal val iconSize: Dp,
) {
    Large(48.dp, 40.dp, 20.dp, 20.dp),
    Medium(40.dp, 32.dp, 16.dp, 18.dp),
    Small(32.dp, 28.dp, 12.dp, 16.dp),
}

/**
 * Montage 버튼. 모양은 Montage 값을 따르고, 눈에 보이는 높이가 48dp 보다 작아도 눌리는 영역은 48dp 로 넓힌다.
 * [loading] 이면 글자 대신 진행 표시를 보이고 누를 수 없다. 글자는 투명하게 남겨 버튼 크기가 바뀌지 않게 한다.
 * [fill] 을 주면 배경 위에 왼쪽부터 그 비율(0~1)만큼 옅은 강조색을 채운다. 버튼이 켜지기까지 남은 시간을 보일 때 쓰고, 그리는 단계에서만 읽는다.
 * 누르는 동안 살짝 줄어 눌린 것이 손가락 밑에서도 보인다. 꺼져 있던 버튼이 켜지면 한 번 살짝 튀어 이제 누를 수 있다는 것이 보인다.
 * 처음 그릴 때 이미 켜져 있으면 튀지 않는다. 동작 줄이기면 둘 다 없다.
 * [onLongClick] 을 주면 길게 누를 때 부른다. 화면 읽기 도구에는 길게 누르기 동작으로 읽힌다.
 */
@Composable
fun BomButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: BomButtonVariant = BomButtonVariant.Solid,
    type: BomButtonType = BomButtonType.Primary,
    size: BomButtonSize = BomButtonSize.Large,
    enabled: Boolean = true,
    leadingIcon: DrawableResource? = null,
    loading: Boolean = false,
    fill: (() -> Float)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = BomTheme.colors
    val typography = BomTheme.typography
    val content = buttonContentColor(variant, type, enabled)
    val background = when {
        variant != BomButtonVariant.Solid -> Color.Transparent
        !enabled -> colors.surfaceDisablePrimary
        type == BomButtonType.Assistive -> colors.surfaceNeutralSecondary
        type == BomButtonType.Negative -> colors.foregroundNegativePrimary
        else -> colors.surfaceBrandPrimary
    }
    val isText = variant == BomButtonVariant.Text
    val interaction = remember { MutableInteractionSource() }
    val press = rememberPressScale(interaction)
    val pop = rememberEnablePop(enabled)
    val shape = RoundedCornerShape(
        when (size) {
            BomButtonSize.Large -> if (isText) BomRadius.radius10 else BomRadius.radius14
            BomButtonSize.Medium -> if (isText) BomRadius.radius8 else BomRadius.radius12
            BomButtonSize.Small -> if (isText) BomRadius.radius8 else BomRadius.radius10
        },
    )
    val textStyle = when {
        isText && size == BomButtonSize.Small -> typography.label1.bold
        isText -> typography.body1.bold
        size == BomButtonSize.Large -> typography.body2.bold
        size == BomButtonSize.Medium -> typography.label1.bold
        else -> typography.caption1.bold
    }
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .graphicsLayer {
                scaleX = press.value * pop.value
                scaleY = scaleX
            }
            .clip(shape)
            .background(background)
            .then(
                if (fill != null) {
                    val color = colors.surfaceBrandPrimaryOpacity12
                    Modifier.drawBehind { drawRect(color, size = this.size.copy(width = this.size.width * fill().coerceIn(0f, 1f))) }
                } else {
                    Modifier
                },
            )
            .then(
                if (variant == BomButtonVariant.Outlined) {
                    Modifier.border(BorderStroke(1.dp, colors.lineNeutralSecondary), shape)
                } else {
                    Modifier
                },
            )
            // 화면 읽기 도구가 처리 중인 버튼을 "처리 중, 사용할 수 없음" 으로 읽게 버튼에 설명을 단다.
            // ponytail: 앱이 한국어 하나라 문구를 여기 둔다. 언어를 더하면 리소스로 옮긴다.
            .then(if (loading) Modifier.semantics { contentDescription = "처리 중" } else Modifier)
            .combinedClickable(
                enabled = enabled && !loading,
                role = Role.Button,
                interactionSource = interaction,
                indication = ripple(color = content),
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .heightIn(min = if (isText) size.textMinHeight else size.minHeight)
            .padding(horizontal = if (isText) 7.dp else size.horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(BomSpacing.spacing4, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Row(
                modifier = if (loading) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier,
                horizontalArrangement = Arrangement.spacedBy(BomSpacing.spacing4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leadingIcon != null) {
                    Icon(painterResource(leadingIcon), contentDescription = null, tint = content, modifier = Modifier.size(size.iconSize))
                }
                Text(text = text, style = textStyle, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (loading) {
                CircularProgressIndicator(
                    color = content,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(size.iconSize).clearAndSetSemantics {},
                )
            }
        }
    }
}

/** 누르는 동안 0.96 으로 줄었다가 떼면 돌아오는 크기. 그리는 단계에서 읽는다. 버튼과 칩이 같이 쓴다. */
@Composable
internal fun rememberPressScale(interaction: MutableInteractionSource): State<Float> {
    val pressed by interaction.collectIsPressedAsState()
    return animateFloatAsState(if (pressed && !BomMotion.reduceMotion) PRESSED_SCALE else 1f, BomMotion.spec(BomMotion.SHORT_MILLIS), label = "press")
}

/** 꺼졌다 켜지는 순간 작게 줄었다가 스프링으로 한 번 지나쳐 제 크기로 돌아온다. */
@Composable
private fun rememberEnablePop(enabled: Boolean): State<Float> {
    val reduceMotion = BomMotion.reduceMotion
    val spec = BomMotion.settle<Float>()
    val pop = remember { Animatable(1f) }
    val wasEnabled = remember { booleanArrayOf(enabled) }
    LaunchedEffect(enabled) {
        if (enabled && !wasEnabled[0] && !reduceMotion) {
            pop.snapTo(POP_FROM)
            pop.animateTo(1f, spec)
        }
        wasEnabled[0] = enabled
    }
    return pop.asState()
}

private const val PRESSED_SCALE = 0.96f
private const val POP_FROM = 0.92f

@Composable
private fun buttonContentColor(variant: BomButtonVariant, type: BomButtonType, enabled: Boolean): Color {
    val colors = BomTheme.colors
    return when {
        !enabled -> colors.foregroundDisablePrimary

        variant == BomButtonVariant.Solid -> when (type) {
            BomButtonType.Primary -> colors.onBrand
            BomButtonType.Assistive -> colors.foregroundNeutralSecondary
            BomButtonType.Negative -> colors.onBrand
        }

        variant == BomButtonVariant.Outlined && type == BomButtonType.Assistive -> colors.foregroundNeutralPrimary

        variant == BomButtonVariant.Text && type == BomButtonType.Assistive -> colors.foregroundNeutralTertiary

        type == BomButtonType.Negative -> colors.foregroundNegativePrimary

        else -> colors.foregroundBrandPrimary
    }
}
