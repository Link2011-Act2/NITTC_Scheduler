package jp.linkserver.nittcsc.widget

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetUpdateReceiverTest {
    @Test fun onlyRepeatedBootBroadcastsCanReuseUnchangedSchedules() {
        assertTrue(shouldReplaceReminderWork(Intent.ACTION_BOOT_COMPLETED, 8, -1))
        assertTrue(shouldReplaceReminderWork(Intent.ACTION_BOOT_COMPLETED, 8, 7))
        assertTrue(shouldReplaceReminderWork(Intent.ACTION_BOOT_COMPLETED, -1, -1))
        assertFalse(shouldReplaceReminderWork(Intent.ACTION_BOOT_COMPLETED, 8, 8))
    }

    @Test fun clockAndTimeZoneChangesAlwaysRecalculateDelays() {
        assertTrue(shouldReplaceReminderWork(Intent.ACTION_TIME_CHANGED, 8, 8))
        assertTrue(shouldReplaceReminderWork(Intent.ACTION_TIMEZONE_CHANGED, 8, 8))
        assertFalse(shouldReplaceReminderWork(Intent.ACTION_DATE_CHANGED, 8, 8))
        assertFalse(shouldReplaceReminderWork(Intent.ACTION_MY_PACKAGE_REPLACED, 8, 8))
    }
}
