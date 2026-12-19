package io.github.nosorae.aiopic.apps.opic.shared

import io.github.nosorae.aiopic.engine.answer.model.AnalysisJob
import io.github.nosorae.aiopic.engine.answer.model.JobKind
import io.github.nosorae.aiopic.engine.answer.model.JobState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class AnalysisNoticeTest {
    private val start = Instant.fromEpochSeconds(1_000)
    private fun job(id: String, state: JobState, at: Long, kind: JobKind = JobKind.Talk) = AnalysisJob(kind, id, state, updatedAt = Instant.fromEpochSeconds(at))

    @Test
    fun `229 진행은 비우기를 시작한 뒤 끝난 작업 수와 남은 작업 수로 센다`() {
        val jobs = listOf(
            job("old", JobState.Succeeded, at = 10),
            job("a1", JobState.Succeeded, at = 1_001),
            job("a2", JobState.Failed, at = 1_002),
            job("a3", JobState.Running, at = 1_003),
            job("a4", JobState.Queued, at = 500),
        )

        assertEquals(AnalysisProgress(done = 2, total = 4), analysisProgress(jobs, since = start))
    }

    @Test
    fun `229 남은 작업이 없으면 진행을 내린다`() {
        assertNull(analysisProgress(listOf(job("a1", JobState.Succeeded, at = 1_001)), since = start))
    }
}
