package io.github.nosorae.aiopic.ui.avatar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIView
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import kotlin.time.Duration.Companion.nanoseconds

/** Swift 가 만든 VRM 화면 하나. iosApp 의 VrmAvatarView 가 구현한다(VRMKit, RealityKit). */
interface VrmNativeView {
    val view: UIView

    /** 프레임마다 부른다. 표정은 VRM 1.0 프리셋 이름, 머리는 도 단위, 시선은 -1~1, 숨은 0~1 이다. */
    fun pose(
        expressions: Map<String, Float>,
        headYaw: Float,
        headPitch: Float,
        headRoll: Float,
        lookX: Float,
        lookY: Float,
        breath: Float,
    )

    /** Compose 배경(sRGB 0~1). 다크 모드가 바뀌면 다시 부른다. */
    fun setBackground(
        red: Float,
        green: Float,
        blue: Float,
    )
}

/**
 * iosApp 이 앱을 켤 때 [factory] 를 넣는다. 모델이 없으면 factory 가 null 을 돌려 빈 자리로 둔다.
 * 화면은 앱에 하나만 만든다. 탭에 올 때마다 새로 만들면 모델을 다시 읽고 셰이더를 다시 만든다(Android 에서 본 몇 초 빈 화면).
 */
object VrmViews {
    var factory: (() -> VrmNativeView?)? = null

    internal val shared: VrmNativeView? by lazy { factory?.invoke() }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun VrmAvatar(
    driver: AvatarDriver,
    played: () -> Long,
    background: Color,
    modifier: Modifier,
) {
    val native = VrmViews.shared
    if (native == null) {
        Box(modifier.background(background))
        return
    }
    val currentPlayed by rememberUpdatedState(played)
    val currentDriver by rememberUpdatedState(driver)
    // 탭 전환 동안 두 자리가 겹친다. 자리마다 빈 상자를 두고 공유 화면을 옮겨 단다. 옛 자리가 떨어져도 공유 화면은 새 자리에 남는다.
    val holder = remember { UIView() }
    UIKitView(
        factory = {
            native.view.setFrame(holder.bounds)
            native.view.autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
            holder.addSubview(native.view)
            holder
        },
        modifier = modifier,
        update = { native.setBackground(background.red, background.green, background.blue) },
    )
    LaunchedEffect(native) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                // 앱이 뒤로 갔다 오면 간격이 몇 분이 된다. 깜빡임과 시선 타이머가 한꺼번에 터지지 않게 자른다.
                val dt = if (last == 0L) FRAME else minOf(now - last, MAX_STEP)
                last = now
                val pose = currentDriver.frame(dt.nanoseconds, currentPlayed())
                // 지금 공유 화면을 단 자리만 그린다. 옛 자리의 프레임 고리가 자세를 덮어쓰지 않게 한다.
                if (native.view.superview == holder) {
                    native.pose(mouthFirst(pose.expressions), pose.headYaw, pose.headPitch, pose.headRoll, pose.lookX, pose.lookY, pose.breath)
                }
            }
        }
    }
}

/**
 * 입이 열린 만큼 감정 표정을 줄인다. VRoid 계열 감정 표정은 입까지 바꿔 립싱크를 덮는다.
 * Android 는 감정을 눈과 눈썹 모프로 옮기지만 iOS 렌더러(VRMKit)는 표정 단위로만 건다. 그래서 3할만 남긴다.
 */
internal fun mouthFirst(expressions: Map<String, Float>): Map<String, Float> {
    val open = MOUTH.sumOf { (expressions[it] ?: 0f).toDouble() }.toFloat()
    val talk = (open * 5f).coerceIn(0f, 1f)
    if (talk == 0f) return expressions
    return expressions.mapValues { (name, value) -> if (name in EMOTIONS) value * (1 - 0.7f * talk) else value }
}

private val MOUTH = listOf("aa", "ih", "ou", "ee", "oh")
private val EMOTIONS = setOf("happy", "angry", "sad", "relaxed", "surprised")
private const val FRAME = 16_666_667L
private const val MAX_STEP = 100_000_000L
