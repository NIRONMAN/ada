package dev.ada.mobile

internal enum class UsageTransition { RESUME, PAUSE, RESET }

internal data class GoalUsageEvent(
    val time: Long,
    val transition: UsageTransition,
    val activity: String = "",
)

/** Measure the union of selected apps' foreground intervals, including overlapping windows. */
internal fun selectedForegroundMillis(
    events: Sequence<GoalUsageEvent>,
    start: Long,
    end: Long,
): Long {
    val active = mutableSetOf<String>()
    var total = 0L
    var previous = start
    for (event in events) {
        if (event.time > end) break
        if (event.time >= start) {
            if (active.isNotEmpty()) total += (event.time - previous).coerceAtLeast(0L)
            previous = maxOf(previous, event.time)
        }
        when (event.transition) {
            UsageTransition.RESUME -> active.add(event.activity)
            UsageTransition.PAUSE -> active.remove(event.activity)
            UsageTransition.RESET -> active.clear()
        }
    }
    if (active.isNotEmpty()) total += (end - previous).coerceAtLeast(0L)
    return total
}

internal fun appForegroundSeconds(
    transitions: List<GoalUsageEvent>,
    resets: List<GoalUsageEvent>,
    start: Long,
    end: Long,
): Long = selectedForegroundMillis(
    (transitions + resets).sortedWith(compareBy<GoalUsageEvent> { it.time }
        .thenBy { it.transition == UsageTransition.RESET }).asSequence(),
    start,
    end,
) / 1_000

internal fun coachingAllowed(now: java.time.ZonedDateTime, snoozedUntil: Long): Boolean =
    now.hour in 8..21 && now.toInstant().toEpochMilli() >= snoozedUntil
