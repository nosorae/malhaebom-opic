package io.github.nosorae.aiopic.apps.opic.shared

import io.github.nosorae.aiopic.engine.answer.model.AnalysisJob
import io.github.nosorae.aiopic.engine.answer.store.OpicStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.getString
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * 앱 밖에서 보이는 대화 정리 진행(#229, F25.1). Android 는 포그라운드 서비스 알림, iOS 26 이상은 시스템 진행 표시에 쓴다.
 * 상태는 분석 작업 표에서만 읽는다(ADR 0032).
 */
data class AnalysisProgress(val done: Int, val total: Int)

/** 진행 알림에 그대로 띄울 값. 문구는 Compose 리소스에서 읽어 둔다. 기다리면 무엇이 나오는지와 몇 개 남았는지를 함께 쓴다. */
data class ProgressNotice(val done: Int, val total: Int, val title: String, val text: String)

suspend fun AnalysisProgress.notice(): ProgressNotice = ProgressNotice(done, total, getString(Res.string.analysis_progress_title), getString(Res.string.analysis_progress_text, total, done))

/**
 * [since] 에 비우기를 시작한 뒤의 진행. 그 뒤 끝난 작업과 아직 남은 작업을 센다. 남은 작업이 없으면 null 이다.
 * ponytail: 비우기 한 번을 한 묶음으로 센다. 다시 보내기로 비우기가 나뉘면 뒤 비우기는 남은 것만 센다.
 */
fun analysisProgress(jobs: List<AnalysisJob>, since: Instant): AnalysisProgress? {
    val left = jobs.count { it.state.active }
    if (left == 0) return null
    val done = jobs.count { !it.state.active && it.updatedAt >= since }
    return AnalysisProgress(done, done + left)
}

/** 지금부터 시작하는 비우기의 진행. 작업 표가 바뀔 때마다 새 값을 낸다. */
fun OpicStore.analysisProgress(clock: Clock): Flow<ProgressNotice?> {
    val since = clock.nowMillis()
    return jobs().map { analysisProgress(it, since) }.distinctUntilChanged().map { it?.notice() }
}

/** 기다리거나 보내는 작업이 있는가. 첫 정리를 시작할 때 알림 권한을 묻는 데 쓴다. */
fun OpicStore.analyzing(): Flow<Boolean> = jobs().map { jobs -> jobs.any { it.state.active } }.distinctUntilChanged()

/** 작업 표는 시각을 밀리초로 저장한다. 시작 시각도 밀리초로 잘라야 같은 밀리초에 끝난 작업을 놓치지 않는다. */
private fun Clock.nowMillis(): Instant = Instant.fromEpochMilliseconds(now().toEpochMilliseconds())
