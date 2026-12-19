package io.github.nosorae.aiopic.engine.talk

import io.github.nosorae.aiopic.libs.duplexaudio.api.DuplexAudio
import io.github.nosorae.aiopic.libs.livegemini.LiveEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** 일시정지가 이만큼 이어지면 끝낸다(F21.11). */
internal val PAUSE_LIMIT = 10.minutes

/** 무료 키 한도에 걸리면 받는 HTTP 상태(F21.12). */
private const val TOO_MANY_REQUESTS = 429

/** 서버가 끝냄을 받아들이고 닫을 때의 WebSocket 닫기 코드. */
private const val NORMAL_CLOSE = 1000

/**
 * 원어민 대화 하나를 돌린다(design.md 13.3). 시작 때 지시를 다 만들고 연결 하나를 끝까지 쓴다. 마이크 조각은 모두 보내고
 * 일시정지 중에는 0 PCM 을 보낸다. 받은 소리를 재생하고, 말 한 줄이 끝날 때마다 대화를 저장한다(F21.9).
 * 앱 범위 객체가 들고 서비스가 붙잡는다(ADR 0038).
 */
class TalkSession(
    private val profile: TalkProfile,
    private val link: TalkLink,
    private val audio: DuplexAudio,
    private val store: TalkStore,
    private val wishes: WishesStore,
    private val clock: Clock,
    private val scope: CoroutineScope,
    /** 끝난 대화 id 로 부른다. 앱은 대화 정리 작업을 넣는다(F25.1). */
    private val onFinished: suspend (String) -> Unit,
    /** 내 말에 원어민이 답할 때마다 대화 id 로 부른다. 앱은 그때까지의 교정을 실수 목록에 넣는 정리를 넣는다(ADR 0058). */
    private val onTurn: suspend (String) -> Unit = {},
) {
    private val _state = MutableStateFlow<TalkState?>(null)

    /** 시작 전에는 null 이다. 끝나면 [TalkState.finished] 가 참인 마지막 상태가 남는다. */
    val state: StateFlow<TalkState?> = _state.asStateFlow()

    private val _playback = MutableSharedFlow<ByteArray>(extraBufferCapacity = BUFFER)

    /** 재생 대기열에 넣은 24kHz PCM 조각(F21.7). 캐릭터 입 모양이 읽는다. */
    val playback: SharedFlow<ByteArray> = _playback.asSharedFlow()

    private val _captions = MutableSharedFlow<String>(extraBufferCapacity = BUFFER)

    /** 원어민 자막 조각(F21.7). */
    val captions: SharedFlow<String> = _captions.asSharedFlow()

    /** 내 목소리 크기(0~1). */
    val micLevel: StateFlow<Float> = audio.micLevel

    /** 실제로 재생한 샘플 수(F21.7). 렌더러가 프레임마다 읽는다. */
    val playedSamples: Long get() = audio.playedSamples

    private val lock = Mutex()
    private var running: Job? = null
    private var pauseTimer: Job? = null
    private var speakDone: Job? = null
    private var speakUntil: Instant? = null
    private val userLine = StringBuilder()
    private val modelLine = StringBuilder()
    private var userInterim = ""
    private var modelInterim = ""
    private var userTalk = Duration.ZERO

    /** 지시를 만들고 대화를 저장한 뒤 연결한다(F21.3). */
    suspend fun start(id: String) {
        val targets = store.targets()
        val today = todayPatterns(profile.patterns, store.finishedTalks())
        val instruction = talkInstruction(profile, wishes.wishes(), store.facts().first().map { it.text }, targets, today.patterns)
        val talk = TalkState(id, clock.now(), targets.map { it.id })
        store.saveTalk(talk)
        _state.value = talk
        running = scope.launch {
            launch { connect(instruction) }
            launch { forwardMic() }
        }
    }

    /** 재생을 버리고 쉬기로 둔다. 연결은 0 PCM 으로 잇는다(F21.11). 10분 넘게 이어지면 끝낸다. */
    suspend fun pause() = lock.withLock {
        val talk = _state.value?.takeIf { !it.finished && !it.paused } ?: return@withLock
        audio.flush()
        speakDone?.cancel()
        speakUntil = null
        userLine.clear()
        modelLine.clear()
        userInterim = ""
        modelInterim = ""
        _state.value = talk.copy(paused = true, phase = TalkPhase.Idle, userDraft = "", partnerDraft = "")
        pauseTimer = scope.launch {
            delay(PAUSE_LIMIT)
            link.complete()
            end(TalkEnd.Finished)
        }
    }

    suspend fun resume() = lock.withLock {
        val talk = _state.value?.takeIf { !it.finished && it.paused } ?: return@withLock
        pauseTimer?.cancel()
        _state.value = talk.copy(paused = false, phase = TalkPhase.Listening)
    }

    /** 끝내기. 서버에 알리고 대화를 끝난 것으로 저장한다. */
    suspend fun finish() {
        if (_state.value?.finished != false) return
        link.complete()
        end(TalkEnd.Finished)
    }

    private suspend fun end(end: TalkEnd, failStatus: Int? = null) {
        lock.withLock {
            val talk = _state.value?.takeIf { !it.finished } ?: return
            val done = talk.copy(phase = TalkPhase.Idle, userTalk = userTalk, endedAt = clock.now(), end = end, failStatus = failStatus)
            store.saveTalk(done)
            _state.value = done
        }
        onFinished(_state.value!!.id)
        // 끝내기는 일시정지 시계나 연결 안에서도 불리므로 저장을 마친 뒤에 닫는다.
        speakDone?.cancel()
        running?.cancel()
        pauseTimer?.cancel()
    }

    private suspend fun update(change: (TalkState) -> TalkState) = lock.withLock {
        _state.value?.takeIf { !it.finished }?.let { _state.value = change(it) }
    }

    private suspend fun connect(instruction: String) {
        var end = TalkEnd.Dropped
        var failStatus: Int? = null
        try {
            link.connect(instruction).collect { event ->
                val paused = _state.value?.paused != false
                when (event) {
                    LiveEvent.Connected, LiveEvent.Resumed -> update { if (it.paused) it else it.copy(phase = TalkPhase.Listening) }

                    is LiveEvent.AudioChunk -> if (!paused) speak(event.pcm)

                    is LiveEvent.InputTranscript -> if (!paused) {
                        userLine.append(event.text)
                        userInterim = ""
                        drafts()
                    }

                    is LiveEvent.OutputTranscript -> if (!paused) {
                        modelLine.append(event.text)
                        modelInterim = ""
                        _captions.emit(event.text)
                        drafts()
                    }

                    is LiveEvent.InterimTranscript -> if (!paused) {
                        if (event.fromUser) userInterim = event.text else modelInterim = event.text
                        drafts()
                    }

                    is LiveEvent.TranscriptDone -> line(event.fromUser)

                    is LiveEvent.Disconnected -> if (event.code == NORMAL_CLOSE) end = TalkEnd.Finished

                    is LiveEvent.Failed -> {
                        failStatus = event.status
                        end = when (event.status) {
                            TOO_MANY_REQUESTS -> TalkEnd.Quota
                            400, 401, 403 -> TalkEnd.KeyRejected
                            else -> TalkEnd.Failed
                        }
                    }

                    else -> Unit
                }
            }
        } catch (e: Exception) {
            // 예외가 앱 범위까지 가면 앱이 꺼진다. 끊김으로 끝낸다.
            currentCoroutineContext().ensureActive()
        }
        end(end, failStatus)
    }

    /**
     * 받은 소리를 재생하고 말하는 중으로 둔다. 받은 길이만큼 재생이 끝나면 듣는 중으로 돌린다.
     * duplex 는 원어민이 말하지 않을 때도 무음 조각을 보내므로, 무음 조각은 재생만 하고 상태를 바꾸지 않는다(F21.7).
     */
    private suspend fun speak(pcm: ByteArray) {
        audio.play(pcm)
        _playback.emit(pcm)
        if (!pcm.audible()) return
        val now = clock.now()
        val until = maxOf(speakUntil ?: now, now) + (pcm.size / 2).seconds / DuplexAudio.PLAYBACK_SAMPLE_RATE
        speakUntil = until
        update { it.copy(phase = TalkPhase.Speaking) }
        speakDone?.cancel()
        speakDone = scope.launch {
            delay(until - clock.now())
            speakUntil = null
            update { if (it.phase == TalkPhase.Speaking) it.copy(phase = TalkPhase.Listening) else it }
        }
    }

    /** 말하는 동안의 글을 상태에 낸다. 확정 조각 뒤에 지금 들리는 글을 붙인다(F21.9). */
    private suspend fun drafts() = update { it.copy(userDraft = (userLine.toString() + userInterim).trim(), partnerDraft = (modelLine.toString() + modelInterim).trim()) }

    /** 말 한 줄을 대화에 붙여 저장한다. 확정 자막만 쓰고 진행 중 글은 비운다. 내 말이 끝났고 원어민이 아직 말하지 않으면 생각 중이다. */
    private suspend fun line(fromUser: Boolean) {
        val buffer = if (fromUser) userLine else modelLine
        val text = buffer.toString().trim()
        buffer.clear()
        if (fromUser) userInterim = "" else modelInterim = ""
        if (text.isEmpty()) {
            drafts()
            return
        }
        val saved = lock.withLock {
            val talk = _state.value?.takeIf { !it.finished && !it.paused } ?: return
            val phase = if (fromUser && talk.phase == TalkPhase.Listening) TalkPhase.Thinking else talk.phase
            val draft = if (fromUser) talk.copy(userDraft = "") else talk.copy(partnerDraft = "")
            draft.copy(lines = talk.lines + TalkLine(fromUser, text, clock.now().toEpochMilliseconds()), userTalk = userTalk, phase = phase).also { _state.value = it }
        }
        store.saveTalk(saved)
        val last = saved.lines.dropLast(1).lastOrNull()
        if (!fromUser && last?.fromUser == true) onTurn(saved.id)
    }

    /** 마이크 조각을 모두 보낸다. 일시정지 중에는 같은 길이의 0 PCM 을 보내고 내가 말한 시간을 세지 않는다(F21.11, F25.4). */
    private suspend fun forwardMic() {
        audio.mic.catch { pause() }.collect { chunk ->
            val talk = _state.value ?: return@collect
            if (talk.paused) return@collect link.sendAudio(ByteArray(chunk.pcm.size))
            link.sendAudio(chunk.pcm)
            if (chunk.speech) userTalk += (chunk.pcm.size / 2).seconds / DuplexAudio.MIC_SAMPLE_RATE
        }
    }

    /** 16비트 PCM 가운데 한 표본이라도 [AUDIBLE_PEAK] 를 넘으면 들리는 소리다. */
    private fun ByteArray.audible(): Boolean {
        for (i in 0 until size - 1 step 2) {
            val sample = (this[i].toInt() and 0xFF) or (this[i + 1].toInt() shl 8)
            if (sample > AUDIBLE_PEAK || sample < -AUDIBLE_PEAK) return true
        }
        return false
    }

    private companion object {
        const val BUFFER = 64

        /** 들리는 소리로 치는 표본 크기. 16비트 최대의 1.5%(약 -36dBFS)다. */
        const val AUDIBLE_PEAK = 500
    }
}
