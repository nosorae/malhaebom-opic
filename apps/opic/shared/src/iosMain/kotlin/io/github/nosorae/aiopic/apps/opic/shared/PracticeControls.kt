package io.github.nosorae.aiopic.apps.opic.shared

import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import platform.MediaPlayer.MPMediaItemPropertyTitle
import platform.MediaPlayer.MPNowPlayingInfoCenter
import platform.MediaPlayer.MPRemoteCommandCenter
import platform.MediaPlayer.MPRemoteCommandHandlerStatusSuccess

/**
 * 원어민 대화의 iOS 조작(F21.5). 화면이 꺼져도 대화가 이어지는 것은 백그라운드 오디오 모드(Info.plist)와
 * 대화 동안 열려 있는 말하면서 듣는 오디오 세션 덕분이다. 이어폰 버튼은 원격 명령으로 받아 같은 명령 입구에 넣는다(ADR 0038).
 */
internal fun watchLiveControls(graph: AppGraph) {
    val center = MPRemoteCommandCenter.sharedCommandCenter()
    val remotes = mapOf(center.togglePlayPauseCommand to LiveCommand.Toggle, center.pauseCommand to LiveCommand.Pause, center.playCommand to LiveCommand.Resume)
    remotes.forEach { (remote, command) ->
        remote.addTargetWithHandler {
            MainScope().launch { graph.liveCommand(command) }
            MPRemoteCommandHandlerStatusSuccess
        }
    }
    // 대화 중일 때만 버튼을 켜고 잠금 화면에 대화 중임을 보인다. 지금 재생 중인 앱이어야 이어폰 버튼이 이 앱으로 온다.
    MainScope().launch {
        graph.liveNotice().map { it?.title }.distinctUntilChanged().collect { title ->
            remotes.keys.forEach { it.enabled = title != null }
            MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = title?.let { mapOf<Any?, Any?>(MPMediaItemPropertyTitle to it) }
        }
    }
}
