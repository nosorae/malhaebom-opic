package io.github.nosorae.aiopic.ui.avatar

import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.nanoseconds

/** 앱 assets 의 모델 파일. 저장소에 넣지 않고 `scripts/avatar/fetch_model.sh` 로 내려받는다. */
private const val MODEL = "avatar.vrm"

@Composable
actual fun VrmAvatar(
    driver: AvatarDriver,
    played: () -> Long,
    background: Color,
    modifier: Modifier,
) {
    val context = LocalContext.current
    // 10MB 를 읽는 동안 화면이 멈추지 않게 IO 에서 읽는다. 없으면 빈 자리로 둔다.
    val model by produceState<ByteArray?>(null) {
        value = withContext(Dispatchers.IO) { runCatching { context.assets.open(MODEL).use { it.readBytes() } }.getOrNull() }
    }
    val bytes = model
    if (bytes == null) {
        Box(modifier.background(background))
        return
    }
    var renderer by remember { mutableStateOf<VrmRenderer?>(null) }
    val currentPlayed by rememberUpdatedState(played)
    AndroidView(
        factory = { SurfaceView(it).also { view -> renderer = VrmRenderer(view, bytes, background.toArgb()) } },
        modifier = modifier,
        onRelease = {
            renderer?.destroy()
            renderer = null
        },
    )
    // Compose 프레임 시계는 화면이 보이지 않으면 멈추므로 뒤로 간 앱은 그리지 않는다.
    LaunchedEffect(renderer) {
        val target = renderer ?: return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) FRAME else now - last
                last = now
                target.render(now, driver.frame(dt.nanoseconds, currentPlayed()))
            }
        }
    }
}

private const val FRAME = 16_666_667L
