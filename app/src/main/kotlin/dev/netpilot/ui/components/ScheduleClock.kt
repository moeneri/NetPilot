package dev.netpilot.ui.components

import androidx.compose.runtime.*
import dev.netpilot.core.model.ScheduleDocument
import dev.netpilot.core.schedule.ScheduleCalculator
import dev.netpilot.core.schedule.ScheduleEvaluation
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay

/** A slot can only change on a minute boundary. Keep the seconds clock local to countdown text. */
@Composable
internal fun rememberSchedule(document: ScheduleDocument, fixedNow: Long?): ScheduleEvaluation {
    val minute by produceState((fixedNow ?: System.currentTimeMillis()) / 60_000L, fixedNow) {
        if (fixedNow != null) value = fixedNow / 60_000L
        else while (true) {
            val now = System.currentTimeMillis()
            value = now / 60_000L
            delay(60_000L - now % 60_000L)
        }
    }
    val zone = ZoneId.systemDefault()
    return remember(document, minute, zone) {
        ScheduleCalculator.evaluate(document.slots, Instant.ofEpochMilli(minute * 60_000L), zone)
    }
}

@Composable
internal fun Countdown(fixedNow: Long?, content: @Composable (Long) -> Unit) {
    val now by produceState(fixedNow ?: System.currentTimeMillis(), fixedNow) {
        if (fixedNow != null) value = fixedNow
        else while (true) {
            value = System.currentTimeMillis()
            delay(1000L - value % 1000L)
        }
    }
    content(now)
}
