package io.github.nosorae.aiopic.apps.opic.shared

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** 알림 문구는 Compose 리소스에서 읽는다. 호스트 JVM 테스트는 Android 리소스가 없어 못 읽으므로 iOS 에서 본다. */
class AnalysisNoticeTextIosTest {
    @Test
    fun `229 진행 알림 문구는 숫자에 단위를 붙여 몇 개 중 몇 개가 끝났는지 쓴다`() = runTest {
        assertEquals(
            ProgressNotice(3, 15, "대화를 정리하고 있어요", "15개 중 3개 끝. 새 실수와 새로 안 사실이 곧 나와요"),
            AnalysisProgress(done = 3, total = 15).notice(),
        )
    }
}
