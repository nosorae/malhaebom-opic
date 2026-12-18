package io.github.nosorae.aiopic.ui.avatar

import android.content.Context
import android.util.Log
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import kotlin.time.Duration.Companion.nanoseconds

/** 앱 assets 의 모델 파일. 저장소에 넣지 않고 `scripts/avatar/fetch_model.sh` 로 내려받는다. */
private const val MODEL = "avatar.vrm"

/**
 * 앱이 도는 동안 하나만 둔다. 탭을 오갈 때마다 엔진을 새로 만들면 셰이더를 다시 만드느라 몇 초 동안 빈 화면이었다.
 * ponytail: 엔진과 모델(수십 MB)을 프로세스가 끝날 때까지 들고 있다. 메모리가 문제가 되면 앱이 뒤로 갈 때 놓는다.
 */
private var shared: VrmRenderer? = null

@Composable
actual fun VrmAvatar(
    driver: AvatarDriver,
    played: () -> Long,
    background: Color,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val renderer by produceState(shared) { if (value == null) value = load(context) }
    val current = renderer
    if (current == null) {
        Box(modifier.background(background))
        return
    }
    val currentPlayed by rememberUpdatedState(played)
    // 대화가 바뀌면 앱이 새 driver 를 넘긴다. 프레임 고리는 다시 돌지 않으므로 늘 최신 것을 읽는다.
    val currentDriver by rememberUpdatedState(driver)
    val mine = remember { arrayOfNulls<TextureView>(1) }
    AndroidView(
        factory = { TextureView(it).also { view -> current.attach(view) }.also { view -> mine[0] = view } },
        modifier = modifier,
        update = { current.setBackground(background.toArgb()) },
        onRelease = { current.detach(it) },
    )
    // Compose 프레임 시계는 화면이 보이지 않으면 멈추므로 뒤로 간 앱은 그리지 않는다.
    LaunchedEffect(current) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                // 앱이 뒤로 갔다 오면 간격이 몇 분이 된다. 깜빡임과 시선 타이머가 한꺼번에 터지지 않게 자른다.
                val dt = if (last == 0L) FRAME else minOf(now - last, MAX_STEP)
                last = now
                current.render(mine[0], now, currentDriver.frame(dt.nanoseconds, currentPlayed()))
            }
        }
    }
}

/**
 * 10MB 를 읽는 동안 화면이 멈추지 않게 IO 에서 읽고 엔진은 메인에서 만든다.
 * 파일이 없거나 VRM 1.0 이 아니거나 head 뼈가 없으면 null 이다. 렌더러 안에서 터지면 대화 탭이 죽는다.
 */
private suspend fun load(context: Context): VrmRenderer? {
    val bytes =
        withContext(Dispatchers.IO) {
            runCatching { context.assets.open(MODEL).use { it.readBytes() } }
                .getOrNull()
                ?.takeIf { runCatching { "head" in readVrm(ByteBuffer.wrap(it)).bones }.getOrDefault(false) }
        } ?: return null
    val materials =
        withContext(Dispatchers.IO) {
            listOf("toon_opaque", "toon_masked", "toon_transparent", "outline").map { name -> context.assets.open("materials/$name.filamat").use { it.readBytes() } }
        }
    return shared ?: runCatching { VrmRenderer(bytes, materials.dropLast(1), materials.last()) }
        .onFailure { Log.e("VrmAvatar", "캐릭터 모델을 그리지 못했다", it) }
        .getOrNull()
        .also { shared = it }
}

private const val FRAME = 16_666_667L
private const val MAX_STEP = 100_000_000L
