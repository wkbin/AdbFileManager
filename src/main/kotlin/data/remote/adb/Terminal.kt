package data.remote.adb

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.job
import model.StringsManager
import kotlin.time.Duration.Companion.milliseconds

class Terminal(
    private val defaultTimeoutMs: Long = DEFAULT_TIMEOUT_MS
) {
    suspend fun runSafe(
        commandArgs: List<String>,
        throwOnError: Boolean = false,
        timeoutMs: Long = defaultTimeoutMs,
        stdin: String? = null,
        logOutput: Boolean = true
    ): List<String> = withContext(Dispatchers.IO) {
        if (commandArgs.isEmpty()) {
            logWarning("Command args are empty.")
            return@withContext emptyList()
        }

        executeProcess(commandArgs, commandArgs.joinToString(" "), throwOnError, timeoutMs, stdin, logOutput)
    }

    @OptIn(InternalCoroutinesApi::class)
    private suspend fun executeProcess(
        commandArgs: List<String>,
        commandLog: String,
        throwOnError: Boolean,
        timeoutMs: Long,
        stdin: String?,
        logOutput: Boolean
    ): List<String> {
        var process: java.lang.Process? = null
        return try {
            withTimeout(timeoutMs.milliseconds) {
                currentCoroutineContext().ensureActive()
                val child = ProcessBuilder(commandArgs)
                    .redirectErrorStream(true)
                    .start()
                process = child
                val cancellationHandle = currentCoroutineContext().job.invokeOnCompletion(
                    onCancelling = true,
                    invokeImmediately = true
                ) { cause ->
                    if (cause != null) child.destroyForcibly()
                }
                try {
                    currentCoroutineContext().ensureActive()
                    if (stdin != null) {
                        child.outputStream.bufferedWriter().use { writer ->
                            writer.write(stdin)
                            writer.newLine()
                        }
                    }
                    val output = child.inputStream.bufferedReader().use { it.readLines() }

                    if (throwOnError) {
                        val exitCode = child.waitFor()
                        if (exitCode != 0) {
                            val visibleOutput = if (logOutput) output else emptyList()
                            val msg = visibleOutput.joinToString("\n")
                            throw AdbCommandException(
                                exitCode,
                                visibleOutput,
                                StringsManager.strings.value.terminalCommandFailed(exitCode, msg)
                            )
                        }
                    }

                    if (logOutput) logCommandOutput(commandLog, output)
                    output
                } finally {
                    cancellationHandle.dispose()
                }
            }
        } catch (e: TimeoutCancellationException) {
            process?.destroyForcibly()
            throw AdbException("Command timed out after ${timeoutMs}ms", e)
        } catch (e: Exception) {
            process?.destroyForcibly()
            throw e
        }
    }

    @OptIn(InternalCoroutinesApi::class)
    fun connectSafe(commandArgs: List<String>): Flow<String> = channelFlow {
        if (commandArgs.isEmpty()) {
            logWarning("Command args are empty.")
            return@channelFlow
        }

        val commandLog = commandArgs.joinToString(" ")
        logInfo(commandLog)

        val output = ArrayDeque<String>()
        val process = ProcessBuilder(commandArgs).redirectErrorStream(true).start()
        val cancellationHandle = currentCoroutineContext().job.invokeOnCompletion(
            onCancelling = true,
            invokeImmediately = true
        ) { cause ->
            if (cause != null && process.isAlive) {
                process.destroyForcibly()
            }
        }
        try {
            currentCoroutineContext().ensureActive()
            withContext(Dispatchers.IO) {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if (output.size == 64) output.removeFirst()
                        output.addLast(line)
                        send(line)
                    }
                }
            }
            val exitCode = withContext(Dispatchers.IO) { process.waitFor() }
            if (exitCode != 0) {
                throw AdbCommandException(
                    exitCode,
                    output,
                    StringsManager.strings.value.terminalCommandFailed(exitCode, output.joinToString("\n"))
                )
            }
        } finally {
            cancellationHandle.dispose()
            if (process.isAlive) process.destroyForcibly()
            logInfo("""COMPLETED EXECUTE ADB\n$commandLog""".trimIndent())
        }
    }.flowOn(Dispatchers.IO)



    private fun logCommandOutput(command: String, output: List<String>) {
        val summary = if (output.size <= MAX_LOGGED_OUTPUT_LINES) {
            output.toString()
        } else {
            "${output.take(MAX_LOGGED_OUTPUT_LINES)} ... (${output.size} lines total)"
        }
        println(
            """
                -- ADB OUTPUT --
                EXECUTE: $command
                OUTPUT: $summary
                -- END --
            """.trimIndent()
        )
    }

    private fun logInfo(message: String) {
        println("[INFO] $message")
    }

    private fun logWarning(message: String) {
        println("[WARNING] $message")
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 30000L
        private const val MAX_LOGGED_OUTPUT_LINES = 8
    }
}
