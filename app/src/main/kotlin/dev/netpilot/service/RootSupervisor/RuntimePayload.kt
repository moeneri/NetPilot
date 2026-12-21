package dev.netpilot.service.RootSupervisor

import android.system.Os
import dev.netpilot.compat.root.bootAdapter
import dev.netpilot.core.model.RootProvider
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.zip.ZipFile

/** Stage beside each target before teardown. Commit the version marker last. */
internal class RuntimePayload(private val root: File, provider: RootProvider) {
    private val adapter = bootAdapter(provider)
    private val boot = adapter.startupPath?.let(::File)
    private val marker = File(root, "runtime/scripts.version")
    private val files = linkedMapOf<File, File>()
    private val version = "${dev.netpilot.BuildConfig.VERSION_CODE}:${adapter.name}"
    fun current() = marker.isFile && runCatching { marker.readText() }.getOrNull() == version &&
        (boot == null || (boot.canExecute() && (!adapter.moduleBased || File(boot.parentFile, "uninstall.sh").canExecute()))) &&
        listOf("start.sh", "supervise.sh", "uninstall.sh").all { File(root, it).canExecute() }

    private fun stage(target: File, mode: Int, write: (FileOutputStream) -> Unit) {
        val staged = File(target.parentFile, target.name + ".update")
        Files.deleteIfExists(staged.toPath())
        files[target] = staged
        FileOutputStream(staged).use { out -> write(out); out.fd.sync() }
        Os.chmod(staged.path, mode)
    }

    fun prepare(source: String) {
        val apk = File(source)
        require(apk.isFile && source.startsWith("/data/app/") && source.endsWith(".apk"))
        ZipFile(apk).use { zip ->
            fun script(name: String, target: File) {
                val entry = requireNotNull(zip.getEntry("assets/scripts/$name"))
                require(entry.size in 1..32768)
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                require(bytes.size.toLong() == entry.size && 13.toByte() !in bytes)
                stage(target, 493) { it.write(bytes) }
            }
            for (name in listOf("start.sh", "supervise.sh", "uninstall.sh")) script(name, File(root, name))
            if (boot != null) {
                script("90-netpilot.sh", boot)
                if (adapter.moduleBased) {
                    script("uninstall.sh", File(boot.parentFile, "uninstall.sh"))
                    val metadata = File(boot.parentFile, "module.prop")
                    val lines = metadata.readLines()
                    require("id=netpilot-guardian" in lines)
                    val updated = lines.map {
                        when {
                            it.startsWith("version=") -> "version=${dev.netpilot.BuildConfig.VERSION_NAME}"
                            it.startsWith("versionCode=") -> "versionCode=${dev.netpilot.BuildConfig.VERSION_CODE}"
                            else -> it
                        }
                    }.joinToString("\n", postfix = "\n")
                    stage(metadata, 420) { it.write(updated.toByteArray()) }
                }
            }
        }
        stage(File(root, "runtime/netpilot.apk"), 292) { out -> apk.inputStream().use { it.copyTo(out) } }
        stage(File(root, "runtime/source.path"), 384) { it.write(source.toByteArray()) }
        stage(marker, 384) { it.write(version.toByteArray()) }
    }
    fun commit() = replacePayload(files)
    fun discard() { files.values.forEach { it.delete() } }
}

internal fun replacePayload(files: Map<File, File>) {
    val undo = linkedMapOf<File, File?>()
    fun move(from: File, to: File) { Files.move(from.toPath(), to.toPath(), ATOMIC_MOVE, REPLACE_EXISTING) }
    try {
        for ((target, staged) in files) {
            val previous = File(target.parentFile, target.name + ".previous")
            if (target.exists()) {
                Files.deleteIfExists(previous.toPath())
                Files.createLink(previous.toPath(), target.toPath())
                undo[target] = previous
            } else undo[target] = null
            move(staged, target)
        }
    } catch (error: Exception) {
        undo.entries.reversed().forEach { (target, old) ->
            runCatching { if (old == null) Files.deleteIfExists(target.toPath()) else move(old, target) }
                .onFailure { error.addSuppressed(it) }
        }
        throw error
    }
    undo.values.filterNotNull().forEach { it.delete() }
}
