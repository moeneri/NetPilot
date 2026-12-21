package dev.netpilot.data.logs

import dev.netpilot.core.model.*

/** Only the separately confirmed diagnostics action includes raw system service dumps. */
internal object LogPrivacy {
    private val networkAddress = Regex("""(?i)(?<![\w:])(?:[0-9a-f]{2}[:-]){5}[0-9a-f]{2}(?!\w)|(?<![\w.])(?:\d{1,3}\.){3}\d{1,3}(?![\w.])|(?<![\w:])(?=[0-9a-f:]*::|(?:[0-9a-f]{1,4}:){7})(?:[0-9a-f]{0,4}:){2,7}[0-9a-f]{0,4}(?:%[\w.-]+)?""")
    private val credential = Regex("""(?i)\b(pass(?:word|phrase)|psk|ssid|token|secret|serialnumber)\s*[:=].*""")

    fun snapshot(value: Snapshot): Snapshot {
        val state = value.state
        fun clean(status: TetherStatus) = status.copy(addresses = emptyList(), detail = status.phase.name)
        return Snapshot(
            state.copy(
                supervisor = state.supervisor.copy(bootId = "", lastError = null, nextTransitionAt = null),
                usb = clean(state.usb), wifi = clean(state.wifi),
                usbAutomation = state.usbAutomation.copy(detail = state.usbAutomation.code),
                usbSignals = state.usbSignals.copy(monitorError = null),
                usbDecision = state.usbDecision.copy(evidence = emptyList()),
                upstream = state.upstream.copy(monitorError = null), mobile = state.mobile.copy(monitorError = null),
            ),
            value.config.copy(oem = OemSettings(), tetheringAdapter = value.config.tetheringAdapter.takeUnless { it == AdapterMode.OEM } ?: AdapterMode.AUTO),
            ScheduleDocument(slots = emptyList()),
        )
    }

    fun logs(text: String, oem: OemSettings): String {
        val commands = listOf(oem.usbStartCommand, oem.usbStopCommand, oem.wifiStartCommand, oem.wifiStopCommand)
            .filter(String::isNotBlank).sortedByDescending(String::length)
        var skipSection = false
        return text.lineSequence().mapNotNull { line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("[Root ") || trimmed.startsWith("[supervisor identity]")) {
                skipSection = !trimmed.startsWith("[Root runtime logs]")
            }
            if (skipSection) return@mapNotNull null
            // The offline bootstrap also contains raw config, schedule, state, and JSONL.
            if (trimmed.startsWith("{") || trimmed.startsWith("[Root snapshot]") ||
                trimmed.contains("StartCommand") || trimmed.contains("StopCommand") ||
                trimmed.contains("OEM_COMMAND_FAILED")) return@mapNotNull null
            val masked = commands.fold(line) { result, command -> result.replace(command, "[redacted]") }
            networkAddress.replace(credential.replace(masked, "[redacted]"), "[address]")
        }.joinToString("\n")
    }
}
