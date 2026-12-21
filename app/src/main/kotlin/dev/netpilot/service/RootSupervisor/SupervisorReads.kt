package dev.netpilot.service.RootSupervisor

import dev.netpilot.core.model.*
import dev.netpilot.core.root.RootCommandExecutor
import dev.netpilot.data.logs.RuntimeLogger
import kotlinx.serialization.encodeToString
import java.util.concurrent.atomic.AtomicBoolean

/** Read-only IPC uses a completed snapshot. Only mutations enter the actor queue. */
internal class SupervisorReads(private val executor: RootCommandExecutor, private val logger: RuntimeLogger) {
    private val diagnosticsRunning = AtomicBoolean(false)
    fun request(request: IpcRequest, published: Snapshot, dispatchMutation: (IpcRequest) -> IpcResponse): IpcResponse = try {
        when (request.command) {
            "PING" -> IpcResponse(true, "pong")
            "SNAPSHOT" -> IpcResponse(true, NetPilotJson.encodeToString(published))
            "LOGS" -> IpcResponse(true, NetPilotJson.encodeToString(logger.entries()))
            "EXPORT_LOGS" -> IpcResponse(true, "[Root snapshot]\n${NetPilotJson.encodeToString(published)}\n\n[Root runtime logs]\n${logger.export()}")
            "DIAGNOSTICS" -> {
                if (!diagnosticsRunning.compareAndSet(false, true)) IpcResponse(false, error = "Diagnostics already running")
                else try { IpcResponse(true, diagnostics(published)) } finally { diagnosticsRunning.set(false) }
            }
            else -> dispatchMutation(request)
        }
    } catch (error: Exception) { IpcResponse(false, error = "${error.javaClass.simpleName}: ${error.cause?.message ?: error.message}") }

    private fun diagnostics(snapshot: Snapshot): String {
        val usbDump = executor.execute(listOf("dumpsys", "usb"), 8).output.take(25_000)
        val tetherDump = executor.execute(listOf("dumpsys", "tethering"), 8).output.take(25_000)
        val connectivityDump = executor.execute(listOf("dumpsys", "connectivity"), 8).output.take(25_000)
        return "NetPilot ${dev.netpilot.BuildConfig.VERSION_NAME}\n[Root snapshot]\n${NetPilotJson.encodeToString(snapshot)}\n\nUSB service\n$usbDump\n\nTethering service\n$tetherDump\n\nConnectivity service\n$connectivityDump\n\n${logger.export().takeLast(40_000)}"
    }
}
