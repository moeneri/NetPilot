package dev.netpilot.data.repository

import dev.netpilot.core.model.*
import dev.netpilot.core.schedule.ScheduleCalculator
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

/** Store both versions so a reconnect can preserve unrelated changes made by the guardian. */
@Serializable
internal data class OfflineEdit(
    val baseConfig: AppConfig,
    val baseSchedule: ScheduleDocument,
    val config: AppConfig = baseConfig,
    val schedule: ScheduleDocument = baseSchedule,
    val restore: Boolean = false,
    val forcePauseValue: Boolean = false,
    val version: Int = 1,
) {
    fun mergeConfig(remote: AppConfig): AppConfig {
        fun merge(before: JsonElement, local: JsonElement, current: JsonElement): JsonElement {
            if (before == local) return current
            if (before !is JsonObject || local !is JsonObject || current !is JsonObject) return local
            return JsonObject(current.mapValues { (key, old) ->
                merge(before.getValue(key), local.getValue(key), old)
            })
        }
        val merged = if (restore) config else NetPilotJson.decodeFromJsonElement<AppConfig>(
            merge(NetPilotJson.encodeToJsonElement(baseConfig), NetPilotJson.encodeToJsonElement(config), NetPilotJson.encodeToJsonElement(remote))
        )
        return merged.copy(rootProvider = remote.rootProvider, guardian = merged.guardian.copy(
            installed = remote.guardian.installed, dozeWhitelistAddedByUs = remote.guardian.dozeWhitelistAddedByUs,
            paused = if (forcePauseValue) config.guardian.paused else merged.guardian.paused,
        )).also { require(it.validate() == null) }
    }
    fun mergeSchedule(remote: ScheduleDocument): ScheduleDocument {
        if (restore || remote == baseSchedule) return schedule
        if (schedule == baseSchedule) return remote
        val before = baseSchedule.slots.associateBy { it.id }
        val local = schedule.slots.associateBy { it.id }
        val changed = (before.keys + local.keys).filter { before[it] != local[it] }.toSet()
        val next = remote.copy(slots = remote.slots.filterNot { it.id in changed } + schedule.slots.filter { it.id in changed })
        ScheduleCalculator.validate(next)?.let { error(it) }
        return next
    }
}

internal class OfflineSync(private val store: AtomicJsonStore) {
    private val file = "sync.pending"
    fun pending(config: AppConfig, schedule: ScheduleDocument): OfflineEdit? {
        if (!store.child(file).isFile) return null
        val text = store.readText(file) ?: return null
        // 1.0.7 recorded only a flag, with no base version available for merging.
        if (text == "true") return OfflineEdit(config, schedule, restore = true)
        return runCatching {
            NetPilotJson.decodeFromString<OfflineEdit>(text).also {
                require(it.version == 1 && it.config.validate() == null && ScheduleCalculator.validate(it.schedule) == null)
            }
        }.getOrElse {
            // A corrupt pending edit must not prevent opening the application.
            store.writeText("sync.rejected", text)
            clear()
            null
        }
    }
    fun enqueue(state: AppUiState, config: AppConfig = state.config, schedule: ScheduleDocument = state.schedule,
                restore: Boolean = false, forcePause: Boolean = false) {
        val old = pending(state.config, state.schedule) ?: OfflineEdit(state.config, state.schedule)
        val edit = old.copy(config = config, schedule = schedule, restore = restore || old.restore,
            forcePauseValue = forcePause || old.forcePauseValue)
        store.writeText(file, NetPilotJson.encodeToString(edit))
    }
    fun clear() {
        val marker = store.child(file)
        if (marker.exists()) check(marker.delete())
    }
}
