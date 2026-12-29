package com.agon.app.root

import com.agon.app.model.ShellLogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

class RootShellManager {

    private val _logsFlow = MutableStateFlow<List<ShellLogEntry>>(emptyList())
    val logsFlow: StateFlow<List<ShellLogEntry>> = _logsFlow.asStateFlow()

    private val _isRootAvailable = MutableStateFlow(false)
    val isRootAvailable: StateFlow<Boolean> = _isRootAvailable.asStateFlow()

    private val _rootMethod = MutableStateFlow("غير متوفر")
    val rootMethod: StateFlow<String> = _rootMethod.asStateFlow()

    init { checkRoot() }

    fun checkRoot(): Boolean {
        return try {
            val process = ProcessBuilder("su", "-c", "id && (magisk -v 2>/dev/null || which su 2>/dev/null || true)")
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(4, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                _isRootAvailable.value = false
                _rootMethod.value = "انتهت مهلة Root"
                return false
            }
            val out = process.inputStream.bufferedReader().use { it.readText() }.trim()
            val exit = process.exitValue()
            val available = exit == 0 && out.contains("uid=0")
            _isRootAvailable.value = available
            _rootMethod.value = when {
                !available -> "غير متوفر"
                out.contains("MAGISKSU", ignoreCase = true) || out.contains("magisk", ignoreCase = true) -> "Magisk Root"
                out.contains("ksu", ignoreCase = true) || out.contains("kernelsu", ignoreCase = true) -> "KernelSU"
                out.contains("apatch", ignoreCase = true) -> "APatch"
                else -> "Root (su)"
            }
            addLog(ShellLogEntry(command = "su -c id", exitCode = exit, stdout = out, stderr = "", isRoot = available))
            available
        } catch (e: Exception) {
            _isRootAvailable.value = false
            _rootMethod.value = "غير متوفر"
            addLog(ShellLogEntry(command = "su -c id", exitCode = -1, stdout = "", stderr = e.message ?: "No su", isRoot = false))
            false
        }
    }

    suspend fun execute(
        command: String,
        requireRoot: Boolean = true,
        timeoutSeconds: Long = 10L
    ): ShellLogEntry = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val useRoot = requireRoot && _isRootAvailable.value
        try {
            val process = ProcessBuilder(
                if (useRoot) "su" else "sh", "-c", command
            ).redirectErrorStream(true).start()

            val builder = StringBuilder()
            val readerThread = Thread {
                try {
                    BufferedReader(InputStreamReader(process.inputStream)).useLines { lines ->
                        lines.forEach {
                            if (builder.length < 32_000) builder.append(it).append('\n')
                        }
                    }
                } catch (_: Exception) {}
            }.apply { start() }

            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                readerThread.join(300)
                val entry = ShellLogEntry(
                    timestamp = startTime,
                    command = command.take(240),
                    exitCode = -2,
                    stdout = builder.toString().trim(),
                    stderr = "Timeout after ${timeoutSeconds}s",
                    isRoot = useRoot
                )
                addLog(entry)
                return@withContext entry
            }

            readerThread.join(500)
            val exitCode = process.exitValue()
            val entry = ShellLogEntry(
                timestamp = startTime,
                command = command.take(400),
                exitCode = exitCode,
                stdout = builder.toString().trim(),
                stderr = "",
                isRoot = useRoot
            )
            addLog(entry)
            entry
        } catch (e: Exception) {
            val entry = ShellLogEntry(
                timestamp = startTime,
                command = command.take(240),
                exitCode = -1,
                stdout = "",
                stderr = e.message ?: "Execution error",
                isRoot = useRoot
            )
            addLog(entry)
            entry
        }
    }

    /** Executes multiple commands in ONE shell process with timeout protection. */
    suspend fun executeBatch(commands: List<String>, requireRoot: Boolean = true): List<ShellLogEntry> {
        if (commands.isEmpty()) return emptyList()
        if (commands.size <= 2 || commands.any { it.contains('\n') }) {
            return commands.map { execute(it, requireRoot) }
        }
        val script = commands.joinToString("\n")
        return listOf(execute(script, requireRoot, timeoutSeconds = 15L))
    }

    private fun addLog(entry: ShellLogEntry) {
        val current = _logsFlow.value.toMutableList()
        current.add(0, entry)
        if (current.size > 150) current.removeAt(current.size - 1)
        _logsFlow.value = current
    }

    fun clearLogs() { _logsFlow.value = emptyList() }
}
