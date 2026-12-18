package io.github.nosorae.aiopic.ui.avatar

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * 원어민 캐릭터(F21.7, ADR 0050). 프레임마다 [driver] 에 지금 재생 위치 [played] 를 넘겨 받은 자세를 그린다.
 * 모델이 없거나 렌더러가 없는 플랫폼(iOS)에서는 [background] 로 칠한 빈 자리다.
 */
@Composable
expect fun VrmAvatar(
    driver: AvatarDriver,
    played: () -> Long,
    background: Color,
    modifier: Modifier = Modifier,
)
