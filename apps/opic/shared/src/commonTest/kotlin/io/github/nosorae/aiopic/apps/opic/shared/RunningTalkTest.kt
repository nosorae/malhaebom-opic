package io.github.nosorae.aiopic.apps.opic.shared

import io.github.nosorae.aiopic.apps.opic.shared.data.inMemoryDatabase
import io.github.nosorae.aiopic.engine.talk.TalkLink
import io.github.nosorae.aiopic.engine.talk.TalkProfile
import io.github.nosorae.aiopic.engine.talk.TalkSession
import io.github.nosorae.aiopic.engine.talk.TalkState
import io.github.nosorae.aiopic.engine.talk.TalkStore
import io.github.nosorae.aiopic.libs.duplexaudio.api.AudioInterruption
import io.github.nosorae.aiopic.libs.livegemini.LiveEvent
import io.github.nosorae.aiopic.ui.featurespeaking.PracticeCommand
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant

/** 화면, 알림, 이어폰 버튼, 오디오 끼어듦이 모두 앱 범위 대화 하나에 들어간다(ADR 0038, F21.5). */
class RunningTalkTest {
    private val db = inMemoryDatabase()

    @AfterTest fun close() = db.close()

    private val start = Instant.parse("2026-12-17T10:00:00Z")
    private val clock = object : Clock {
        override fun now() = start
    }
    private val store = TalkStore(db)

    private fun TestScope.talk() = RunningTalk(
        newSession = { scope -> TalkSession(TalkProfile("Be a friend.", "Keep going."), QuietTalkLink, FakeDuplexAudio, store, AppSettings.inMemory(), clock, scope, onFinished = {}) },
        closeOpen = { store.closeOpenTalks() },
        audio = FakeDuplexAudio,
        scope = backgroundScope,
    )

    private val RunningTalk.paused get() = current.value?.state?.value?.paused

    @Test
    fun `F21_5 이어폰 한 번 누르기는 일시정지와 다시 시작을 번갈아 한다`() = runTest {
        val talk = talk()
        talk.start("t1")

        talk.command(PracticeCommand.Toggle)
        val paused = talk.paused
        talk.command(PracticeCommand.Toggle)

        assertEquals(true to false, paused to talk.paused)
    }

    @Test
    fun `전화가 끼어들면 일시정지하고 끝나면 다시 시작한다`() = runTest {
        val talk = talk()
        talk.start("t1")

        talk.interrupted(AudioInterruption.Began)
        val paused = talk.paused
        talk.interrupted(AudioInterruption.Ended)

        assertEquals(true to false, paused to talk.paused)
    }

    @Test
    fun `F21_9 앱을 켜면 끝나지 않고 남은 대화를 끝낸다`() = runTest {
        store.saveTalk(TalkState("t0", start))

        talk().recover()

        assertEquals(start, store.talk("t0")?.endedAt)
    }

    @Test
    fun `알림 끝내기는 도는 대화를 끝낸다`() = runTest {
        val talk = talk()
        talk.start("t1")

        talk.command(PracticeCommand.Finish)

        assertEquals(start, store.talk("t1")?.endedAt)
        assertEquals(false, talk.running)
    }
}

/** 연결만 되고 아무 말도 오지 않는 duplex 연결. */
private object QuietTalkLink : TalkLink {
    override fun connect(instruction: String): Flow<LiveEvent> = flow {
        emit(LiveEvent.Connected)
        awaitCancellation()
    }

    override suspend fun sendAudio(pcm: ByteArray) = Unit

    override suspend fun complete() = Unit
}
