package dev.netpilot.service.RootSupervisor

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

/** Two separate successful health probes must agree before irreversible removal. */
internal class PackageMonitor(private val lookup: () -> ApplicationInfo) {
    private var missing = false
    sealed interface Result {
        data class Present(val app: ApplicationInfo) : Result
        data object Retry : Result
        data object Removed : Result
    }
    fun probe(): Result = try {
        Result.Present(lookup()).also { missing = false }
    } catch (_: PackageManager.NameNotFoundException) {
        if (missing) Result.Removed else Result.Retry.also { missing = true }
    } catch (_: Exception) {
        missing = false
        Result.Retry
    }
}
