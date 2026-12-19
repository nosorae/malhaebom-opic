package io.github.nosorae.aiopic.ui.featuretalk

import io.github.nosorae.aiopic.engine.answer.store.OpicDatabase
import io.github.nosorae.aiopic.engine.talk.TalkState
import io.github.nosorae.aiopic.engine.talk.TodayPatterns
import io.github.nosorae.aiopic.ui.featurelive.LiveConsent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.coroutines.CoroutineContext

expect fun inMemoryDatabase(context: CoroutineContext? = null): OpicDatabase

class FakeTalkControl : TalkControl {
    override val state = MutableStateFlow<TalkState?>(null)
    val started = mutableListOf<String>()
    val sent = mutableListOf<TalkCommand>()

    override suspend fun start(id: String) {
        started += id
    }

    override suspend fun command(command: TalkCommand) {
        sent += command
    }
}

class FakeStartInfo(var hasKey: Boolean = true, var today: TodayPatterns = TodayPatterns(listOf("p1", "p2", "p3", "p4", "p5"), 0, 30)) : TalkStartInfo {
    override suspend fun hasKey() = hasKey

    override suspend fun todayPatterns() = today
}

class FakeConsent(var given: Boolean = true) : LiveConsent {
    override suspend fun isLiveGiven() = given

    override suspend fun giveLive() {
        given = true
    }
}

class FakeSeenStore : MistakesSeenStore {
    override val seenMistakeId = MutableStateFlow(0L)

    override suspend fun markMistakesSeen(id: Long) {
        seenMistakeId.value = id
    }
}
