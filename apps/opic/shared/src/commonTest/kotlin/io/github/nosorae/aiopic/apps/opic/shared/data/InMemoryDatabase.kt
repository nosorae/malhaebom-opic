package io.github.nosorae.aiopic.apps.opic.shared.data

import io.github.nosorae.aiopic.engine.answer.store.OpicDatabase
import io.github.nosorae.aiopic.libs.workqueue.api.WorkQueue

/** 플랫폼마다 메모리 DB 를 만든다. Android 는 호스트 JVM, iOS 는 시뮬레이터에서 같은 테스트를 돈다. */
expect fun inMemoryDatabase(): OpicDatabase

/** 깨운 횟수만 센다. 일은 DB 의 분석 작업 표에 있어서 테스트는 [io.github.nosorae.aiopic.engine.answer.analysis.AnalysisJobs.drain] 을 직접 부른다. */
class FakeWorkQueue : WorkQueue {
    var wakes = 0
    override var online = true

    override fun wake() {
        wakes++
    }
}
