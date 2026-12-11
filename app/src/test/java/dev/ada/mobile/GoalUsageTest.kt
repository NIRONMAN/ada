package dev.ada.mobile

import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalUsageTest {
    @Test fun selectedForegroundTimeIsClippedAndOverlapsCountOnce() {
        val events = sequenceOf(
            GoalUsageEvent(5, UsageTransition.RESUME, "first"),
            GoalUsageEvent(15, UsageTransition.RESUME, "second"),
            GoalUsageEvent(20, UsageTransition.PAUSE, "first"),
            GoalUsageEvent(25, UsageTransition.PAUSE, "second"),
            GoalUsageEvent(40, UsageTransition.RESUME, "first"),
            GoalUsageEvent(60, UsageTransition.PAUSE, "first"),
        )
        assertEquals(25L, selectedForegroundMillis(events, start = 10, end = 50))
    }

    @Test fun screenOffOrRestartClosesIntervals() {
        val events = sequenceOf(
            GoalUsageEvent(15, UsageTransition.RESUME, "app"),
            GoalUsageEvent(20, UsageTransition.RESET),
            GoalUsageEvent(35, UsageTransition.PAUSE, "app"),
        )
        assertEquals(5L, selectedForegroundMillis(events, start = 0, end = 60))
        assertEquals(0L, selectedForegroundMillis(events, start = 30, end = 60))
    }

    @Test fun appUsageOnlyCountsForegroundWithinTheRequestedDay() {
        val transitions = listOf(
            GoalUsageEvent(10_000, UsageTransition.RESUME, "first"),
            GoalUsageEvent(22_000, UsageTransition.RESUME, "second"),
            GoalUsageEvent(25_000, UsageTransition.PAUSE, "first"),
            GoalUsageEvent(40_000, UsageTransition.RESUME, "first"),
        )
        val resets = listOf(GoalUsageEvent(30_000, UsageTransition.RESET))
        assertEquals(15L, appForegroundSeconds(transitions, resets, start = 20_000, end = 45_000))
    }

    @Test fun quietHoursAndSnoozeUsePhoneLocalTime() {
        val morning = ZonedDateTime.parse("2026-12-06T08:00:00+05:30[Asia/Kolkata]")
        assertTrue(coachingAllowed(morning, 0))
        assertFalse(coachingAllowed(morning.minusSeconds(1), 0))
        assertFalse(coachingAllowed(morning.plusHours(14), 0))
        assertFalse(coachingAllowed(morning, morning.plusMinutes(1).toInstant().toEpochMilli()))
    }
}
