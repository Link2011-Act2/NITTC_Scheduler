package jp.linkserver.nittcsc.reminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import jp.linkserver.nittcsc.logic.ReminderDeliveryGate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class LessonDeliveryLifecycleTest {
    @Test fun stoppingReplanningAndRestartOnlyCancelTheOwnedLive(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val key = UUID.randomUUID().toString()
        val visible = mutableSetOf<Int>()
        val gate = ReminderDeliveryGate()
        var current = "first"
        var standard = 0
        fun coordinator(id: Int, signature: String) = LessonNotificationDeliveryCoordinator(
            context, "$key/$id", "target", signature, id, gate, { it in visible }, { visible.remove(it) }
        ) { signature == current }
        suspend fun recover(id: Int, remaining: Long) {
            coordinator(id, current).deliverStandard(true, { remaining }, {}, {}, {}, {}, { standard++; true })
        }
        try {
            val old = coordinator(1, current)
            assertFalse(old.postLive("expired", System.currentTimeMillis() - 1) { error("expired") })
            assertTrue(old.postLive("A") { visible.add(1) })
            assertFalse(old.postLive("duplicate") { error("duplicate") })
            current = "second"
            val next = coordinator(1, current)
            assertTrue(next.postLive("B") { true })
            assertTrue(coordinator(2, current).postLive("C") { visible.add(2) })
            assertFalse(old.finishLive("A", false))
            assertFalse(old.postLive("A") { error("retired") })
            assertEquals(setOf(1,2), visible)
            recover(1, 0)
            assertEquals(setOf(2), visible)
            assertFalse(next.finishLive("B", false))
            recover(1, -5_481_000)
            assertEquals(0, standard)
            assertTrue(coordinator(2,current).finishLive("C", false))
            assertTrue(visible.isEmpty())
            recover(2, 5000)
            recover(2, 0)
            assertEquals(1, standard)
            assertFalse(coordinator(3,current).postLive("restricted") { false })
            assertTrue(coordinator(3,current).finishLive("restricted",false))
            recover(3, 5000)
            assertEquals(2,standard)
            val deadline = System.currentTimeMillis() + 60_000
            assertTrue(coordinator(4,current).postLive("D", deadline) { visible.add(4) })
            val restarted = coordinator(4,current)
            restarted.expireLive("other", deadline, deadline) { error("wrong owner") }
            restarted.expireLive("D", deadline, deadline - 1) { error("too early") }
            assertTrue(4 in visible)
            var stopped = false
            restarted.expireLive("D", deadline, deadline + 5_481_000) { stopped = true }
            assertTrue(stopped)
            assertFalse(4 in visible)
            assertFalse(restarted.postLive("D") { error("expired owner") })
            recover(4, 0)
            assertEquals(2,standard)
        } finally {
            for (id in 1..4) {
                context.getSharedPreferences("lesson_notification_delivery_state_v3",0).edit().remove("$key/$id").commit()
                context.getSharedPreferences("lesson_notification_deliveries",0).edit().remove("$key/$id|false").commit()
            }
        }
    }
}
