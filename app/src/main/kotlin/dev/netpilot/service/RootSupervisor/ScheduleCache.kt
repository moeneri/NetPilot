package dev.netpilot.service.RootSupervisor

import dev.netpilot.core.model.ScheduleDocument
import dev.netpilot.core.schedule.ScheduleCalculator
import dev.netpilot.core.schedule.ScheduleEvaluation
import java.time.Instant
import java.time.ZoneId

/** Owned by the engine thread. Detect clock jumps in either direction. */
internal class ScheduleCache {
    private var previous: ScheduleDocument? = null
    private var previousZone: ZoneId? = null
    private var minute = Long.MIN_VALUE
    private var result: ScheduleEvaluation? = null

    fun evaluate(document: ScheduleDocument, now: Long, zone: ZoneId): ScheduleEvaluation {
        val currentMinute = now / 60_000L
        val cached = result
        if (cached != null && currentMinute == minute && zone == previousZone && document == previous) return cached
        val updated = ScheduleCalculator.evaluate(document.slots, Instant.ofEpochMilli(now), zone)
        minute = currentMinute
        previousZone = zone
        previous = document
        result = updated
        return updated
    }
}
