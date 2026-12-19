package io.github.nosorae.aiopic.apps.opic.shared.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.nosorae.aiopic.engine.answer.store.OpicStore
import io.github.nosorae.aiopic.engine.session.model.ExamSession
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class AndroidDataTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `F3_1 파일 DB 에 저장한 회차를 DB 를 다시 열어도 읽는다`() = runTest {
        val session = ExamSession("s1", level = 2)
        opicDatabase(context).run {
            OpicStore(this).save(session)
            close()
        }

        val db = opicDatabase(context)
        assertEquals(session, OpicStore(db).session("s1").first())
        db.close()
    }
}
