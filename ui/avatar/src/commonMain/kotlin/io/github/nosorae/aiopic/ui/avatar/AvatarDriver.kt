package io.github.nosorae.aiopic.ui.avatar

import io.github.nosorae.aiopic.libs.lipsync.api.AvatarDirector
import io.github.nosorae.aiopic.libs.lipsync.api.AvatarPose
import io.github.nosorae.aiopic.libs.lipsync.api.AvatarState
import io.github.nosorae.aiopic.libs.lipsync.api.EnglishVowels
import io.github.nosorae.aiopic.libs.lipsync.api.LipSync
import io.github.nosorae.aiopic.libs.lipsync.api.VowelProfile
import kotlin.random.Random
import kotlin.time.Duration

/**
 * 대화의 재생 소리, 자막, 상태를 받아 프레임마다 캐릭터 자세를 낸다(F21.7).
 * 입 모양은 재생 대기열에 넣은 순서대로 쌓은 시간표에서 실제 재생 위치로 찾는다.
 * 재생 위치는 쉬기로 버린 소리를 세지 않으므로, 시간표가 재생 위치보다 앞서 있으면 재생 위치에서 다시 시작한다.
 */
class AvatarDriver(
    random: Random = Random.Default,
    profile: VowelProfile = EnglishVowels,
) {
    private val director = AvatarDirector(random)
    private val lipSync = LipSync(profile)

    /** 시간표에 넣은 마지막 샘플 다음 위치. 재생 위치와 같은 기준(마이크를 연 뒤 재생한 샘플 수)이다. */
    private var written = 0L

    /** 재생 대기열에 넣은 조각. [played] 는 지금 재생 위치다. */
    fun onPlayback(
        pcm: ByteArray,
        played: Long,
    ) {
        // 화면이 없는 동안 놓친 조각이 있으면 시간표가 재생 위치보다 뒤처진다. 그대로 쌓으면 입이 소리보다 앞서 간다.
        if (written < played) restart(played)
        lipSync.push(pcm)
        written += pcm.size / 2
    }

    fun onCaption(text: String) = director.onSpokenText(text)

    fun onUserLevel(level: Float) = director.onUserLevel(level)

    /** 대화 상태가 바뀔 때. 쉬기로 들어가면 재생 대기열이 비워지므로 시간표도 비운다. */
    fun onState(
        state: AvatarState,
        paused: Boolean,
        played: Long,
    ) {
        if (paused) restart(played)
        director.setState(state)
    }

    fun frame(
        dt: Duration,
        played: Long,
    ): AvatarPose = director.update(dt, lipSync.mouthAt(played + LEAD))

    private fun restart(at: Long) {
        lipSync.flush(at)
        written = at
    }

    private companion object {
        /** 사람은 입이 소리보다 30ms 먼저 움직일 때 덜 어색하게 느낀다(ADR 0050). */
        const val LEAD = 24_000L * 30 / 1000
    }
}
