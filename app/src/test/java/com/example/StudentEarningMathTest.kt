package com.example

import com.example.ui.components.formatBcp
import com.example.ui.screens.formatCountdown
import com.example.ui.screens.millisUntilNextLocalMidnight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class StudentEarningMathTest {

    @Test
    fun `countdown calculation returns bounded duration until local midnight`() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 30)
            set(Calendar.MILLISECOND, 0)
        }
        val remaining = millisUntilNextLocalMidnight(cal.timeInMillis)
        assertEquals(30_000L, remaining)
        assertEquals("00h 00m 30s", formatCountdown(remaining))
    }

    @Test
    fun `formatCountdown never goes negative and formats hours correctly`() {
        assertEquals("00h 00m 00s", formatCountdown(-500L))
        assertEquals("01h 05m 09s", formatCountdown((3600L + 300L + 9L) * 1000L))
    }

    @Test
    fun `formatBcp formats thousands cleanly`() {
        assertEquals("0", formatBcp(0L))
        assertEquals("1,250", formatBcp(1250L))
        assertTrue(formatBcp(100_000L).contains("100"))
    }
}
