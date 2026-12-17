package io.github.nosorae.aiopic.apps.opic.shared

import io.github.nosorae.aiopic.engine.talk.TalkSession
import io.github.nosorae.aiopic.engine.talk.TalkState
import io.github.nosorae.aiopic.libs.duplexaudio.api.AudioInterruption
import io.github.nosorae.aiopic.libs.duplexaudio.api.DuplexAudio
import io.github.nosorae.aiopic.ui.featurespeaking.PracticeCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.time.Clock

/**
 * 지금 도는 원어민 대화 하나(F21.5, ADR 0038). 앱 범위에 하나 두고 Android 포그라운드 서비스와 iOS 백그라운드 오디오가 붙잡는다.
 * 화면은 세션을 만들지 않고 [state] 를 지켜보며 명령만 넘긴다. 전화 같은 오디오 끼어듦도 여기서 일시정지로 넣는다.
 */
class RunningTalk(
    private val newSession: suspend (CoroutineScope) -> TalkSession,
    /** 앱 프로세스가 대화 중에 끝나 남은 대화를 끝낸다(F21.9). */
    private val closeOpen: suspend () -> Unit,
    audio: DuplexAudio,
    private val scope: CoroutineScope,
) {
    private val session = MutableStateFlow<TalkSession?>(null)

    /** 끼어듦으로 멈췄다. 끼어듦이 끝나면 이 경우에만 다시 시작한다. 사용자가 명령을 넣으면 지운다. */
    private var interruptedPause = false

    /** 지금 대화 세션. 캐릭터 렌더러가 재생 소리와 재생 위치를 읽는다(F21.7). */
    val current: StateFlow<TalkSession?> = session

    /** 시작 전에는 null 이고, 끝나면 끝난 마지막 상태가 다음 대화를 시작할 때까지 남는다. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: Flow<TalkState?> = session.flatMapLatest { it?.state ?: flowOf(null) }

    val running: Boolean get() = session.value?.state?.value?.finished == false

    init {
        scope.launch { audio.interruptions.collect(::interrupted) }
    }

    /** 앱을 켤 때 한 번 부른다. 대화가 돌기 전이어야 한다. */
    suspend fun recover() {
        if (!running) closeOpen()
    }

    /** 화면이 보일 때만 부른다(F21.5). 대화가 돌고 있으면 아무것도 하지 않는다. */
    suspend fun start(id: String) {
        if (running) return
        val next = newSession(scope)
        next.start(id)
        interruptedPause = false
        session.value = next
    }

    suspend fun command(command: PracticeCommand) {
        val running = session.value ?: return
        interruptedPause = false
        when (command) {
            PracticeCommand.Pause -> running.pause()
            PracticeCommand.Resume -> running.resume()
            PracticeCommand.Finish -> running.finish()
            PracticeCommand.Toggle -> if (running.state.value?.paused == true) running.resume() else running.pause()
        }
    }

    /** 끼어듦이 시작되면 멈추고, 끼어듦으로 멈췄던 대화만 끝날 때 다시 시작한다. 이어폰이 빠지면 멈추고 사용자를 기다린다. */
    internal suspend fun interrupted(interruption: AudioInterruption) {
        val running = session.value ?: return
        val paused = running.state.value?.paused == true
        when (interruption) {
            AudioInterruption.Began -> if (!paused) {
                interruptedPause = true
                running.pause()
            }

            AudioInterruption.Unplugged -> {
                interruptedPause = false
                running.pause()
            }

            AudioInterruption.Ended -> {
                if (interruptedPause && paused) running.resume()
                interruptedPause = false
            }
        }
    }
}

/** 진행 알림(F21.5)에 띄울 값. 대화 시간은 시작부터 지금까지다. */
suspend fun TalkState.notice(clock: Clock): PracticeNotice {
    val title = getString(if (paused) Res.string.practice_paused_title else Res.string.talk_running_title)
    val text = getString(if (paused) Res.string.talk_paused_text else Res.string.talk_running_text)
    val toggle = getString(if (paused) Res.string.practice_resume else Res.string.practice_pause)
    // ponytail: 일시정지한 시간도 대화 시간에 넣는다. 알림 시계가 어긋나 보이면 일시정지 시간을 상태에 모은다.
    val elapsed = (clock.now() - startedAt).inWholeMilliseconds
    return PracticeNotice(title, text, toggle, if (paused) PracticeCommand.Resume else PracticeCommand.Pause, getString(Res.string.practice_finish), counting = !paused, elapsedMs = elapsed)
}

/**
 * 서비스와 iOS 원격 명령이 보는 앱 범위 음성 일(ADR 0038). 원어민 대화가 돌면 대화를, 아니면 말하기 연습을 본다.
 * 둘은 같은 마이크를 써서 함께 돌지 않는다. 돌고 있는 일이 없으면 null 이다.
 */
fun AppGraph.liveNotice(): Flow<PracticeNotice?> = combine(runningTalk.state, runningPractice.state) { talk, practice ->
    talk?.takeUnless { it.finished }?.notice(clock) ?: practice?.takeUnless { it.finished }?.notice()
}

/** 알림 버튼과 이어폰 버튼 명령을 돌고 있는 일에 넘긴다(F21.5, F16.10). */
suspend fun AppGraph.liveCommand(command: PracticeCommand) {
    if (runningTalk.running) runningTalk.command(command) else runningPractice.command(command)
}
