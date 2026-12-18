package io.github.nosorae.aiopic.ui.avatar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

// ponytail: iOS 는 Metal VRM 렌더러 노드가 오기 전까지 빈 자리다.
@Composable
actual fun VrmAvatar(
    driver: AvatarDriver,
    played: () -> Long,
    background: Color,
    modifier: Modifier,
) {
    Box(modifier.background(background))
}
