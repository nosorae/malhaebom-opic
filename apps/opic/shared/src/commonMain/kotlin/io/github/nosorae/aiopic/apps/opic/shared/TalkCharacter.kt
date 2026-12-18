package io.github.nosorae.aiopic.apps.opic.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.nosorae.aiopic.engine.talk.TalkPhase
import io.github.nosorae.aiopic.libs.lipsync.api.AvatarState
import io.github.nosorae.aiopic.ui.avatar.AvatarDriver
import io.github.nosorae.aiopic.ui.avatar.VrmAvatar
import io.github.nosorae.aiopic.ui.design.MontageTheme
import kotlinx.coroutines.launch

/** 대화 탭 캐릭터 자리(F21.7). 앱 범위 대화의 재생 소리, 자막, 상태, 내 목소리 크기를 캐릭터에 잇는다. */
@Composable
internal fun TalkCharacter(
    talk: RunningTalk,
    modifier: Modifier = Modifier,
) {
    val session by talk.current.collectAsState()
    val current = session
    // 대화마다 재생 위치가 0 에서 다시 시작하므로 시간표도 새로 둔다.
    val driver = remember(current) { AvatarDriver() }
    LaunchedEffect(current) {
        current ?: return@LaunchedEffect
        launch { current.playback.collect { driver.onPlayback(it, current.playedSamples) } }
        launch { current.captions.collect(driver::onCaption) }
        launch { current.micLevel.collect(driver::onUserLevel) }
        current.state.collect { state ->
            if (state != null) driver.onState(state.phase.avatar(), state.paused, current.playedSamples)
        }
    }
    VrmAvatar(driver, { current?.playedSamples ?: 0L }, MontageTheme.colors.backgroundNeutralPrimary, modifier)
}

private fun TalkPhase.avatar() = when (this) {
    TalkPhase.Idle -> AvatarState.Idle
    TalkPhase.Listening -> AvatarState.Listening
    TalkPhase.Thinking -> AvatarState.Thinking
    TalkPhase.Speaking -> AvatarState.Speaking
}
