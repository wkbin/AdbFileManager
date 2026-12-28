package data.remote.adb

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.Closeable
import java.io.OutputStreamWriter
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean

enum class TerminalMode {
    ADB,
    SHELL
}

data class AdbShellSessionState(
    val output: String = "",
    val mode: TerminalMode = TerminalMode.ADB,
    val currentDirectory: String = "/",
    val closed: Boolean = false,
    val outputOffset: Long = 0L,
    val outputGeneration: Long = 0L
)

data class TerminalCompletion(
    val command: String,
    val candidates: List<String> = emptyList()
)

/**
 * A terminal session that starts in ADB mode. `adb shell` opens a persistent
 * device shell; `exit` closes that shell and returns to ADB mode.
 */
class AdbShellSession internal constructor(
    private val adbPathProvider: () -> String,
    val device: AdbDevice,
    private val directClient: (() -> com.flyfishxu.kadb.Kadb?)? = null
) : Closeable {
    internal constructor(
        adbPath: String,
        device: AdbDevice,
        directClient: (() -> com.flyfishxu.kadb.Kadb?)? = null
    ) : this({ adbPath }, device, directClient)

    private val adbPath: String get() = adbPathProvider()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isClosed = AtomicBoolean(false)
    private val childProcesses = Collections.synchronizedSet(mutableSetOf<Process>())
    private val writerLock = Any()
    private val directCommands = Collections.synchronizedSet(mutableSetOf<com.flyfishxu.kadb.Kadb>())

    private val _state = MutableStateFlow(
        AdbShellSessionState(
            output = "ADB terminal for ${device.deviceId}\nType adb shell to enter the device shell.\n"
        )
    )
    val state: StateFlow<AdbShellSessionState> = _state.asStateFlow()

    @Volatile
    private var shellProcess: Process? = null

    @Volatile
    private var shellWriter: BufferedWriter? = null

    @Volatile
    private var kadbClient: com.flyfishxu.kadb.Kadb? = null

    fun send(command: String) {
        val normalizedCommand = command.trim()
        if (normalizedCommand.isEmpty() || isClosed.get()) return

        appendOutput("${prompt()}$normalizedCommand\n")

        if (normalizedCommand.equals("clear", ignoreCase = true)) {
            clear()
            return
        }

        when (_state.value.mode) {
            TerminalMode.SHELL -> sendToShell(normalizedCommand)
            TerminalMode.ADB -> sendAdbModeCommand(normalizedCommand)
        }
    }

    fun clear() {
        _state.update { it.copy(output = "", outputOffset = 0L, outputGeneration = it.outputGeneration + 1) }
    }

    fun interrupt() {
        if (isClosed.get()) return
        when (_state.value.mode) {
            TerminalMode.SHELL -> {
                val writer = shellWriter
                if (writer != null) {
                    scope.launch {
                        runCatching {
                            synchronized(writerLock) {
                                writer.write("\u0003")
                                writer.flush()
                            }
                            appendOutput("^C\n")
                        }
                    }
                }
            }
            TerminalMode.ADB -> {
                var interrupted = false
                synchronized(childProcesses) {
                    if (childProcesses.isNotEmpty()) {
                        childProcesses.forEach { runCatching { it.destroyForcibly() } }
                        childProcesses.clear()
                        interrupted = true
                    }
                }
                synchronized(directCommands) {
                    if (directCommands.isNotEmpty()) {
                        directCommands.forEach { runCatching { it.close() } }
                        directCommands.clear()
                        interrupted = true
                    }
                }
                if (interrupted) appendOutput("^C\n")
            }
        }
    }

    fun showCompletionCandidates(candidates: List<String>) {
        if (candidates.isNotEmpty()) appendOutput(candidates.joinToString("  ", postfix = "\n"))
    }

    fun prompt(): String = when (_state.value.mode) {
        TerminalMode.ADB -> "\$ "
        TerminalMode.SHELL -> "${_state.value.currentDirectory} \$ "
    }

    suspend fun complete(command: String): TerminalCompletion = withContext(Dispatchers.IO) {
        if (_state.value.mode != TerminalMode.SHELL) return@withContext TerminalCompletion(command)

        val token = findCompletionToken(command)
        val pathPrefix = token.value
        val slashIndex = pathPrefix.lastIndexOf('/')
        val directoryPart = if (slashIndex >= 0) pathPrefix.substring(0, slashIndex + 1) else ""
        val namePrefix = if (slashIndex >= 0) pathPrefix.substring(slashIndex + 1) else pathPrefix
        val directory = resolveCompletionDirectory(_state.value.currentDirectory, directoryPart)
        val names = listDirectory(directory)
            .filter { it.startsWith(namePrefix) }
            .sorted()

        if (names.isEmpty()) return@withContext TerminalCompletion(command)

        val commonName = longestCommonPrefix(names)
        val completedPath = directoryPart + commonName
        val unique = names.size == 1
        val uniquePath = if (unique) directoryPart + names.single() else completedPath
        val isDirectory = unique && isRemoteDirectory(resolveRemotePath(_state.value.currentDirectory, uniquePath))
        val replacement = when {
            !unique -> quoteForShellInput(completedPath)
            isDirectory -> quoteForShellInput(uniquePath) + "/"
            else -> quoteForShellInput(uniquePath) + " "
        }
        val completedCommand = command.replaceRange(token.startIndex, command.length, replacement)

        TerminalCompletion(
            command = completedCommand,
            candidates = if (names.size > 1) names.map { directoryPart + it } else emptyList()
        )
    }

    private fun sendAdbModeCommand(command: String) {
        val adbShellCommand = ADB_SHELL_REGEX.matchEntire(command)
        when {
            adbShellCommand != null && adbShellCommand.groupValues[1].isBlank() -> startShell()
            adbShellCommand != null -> runAdbCommand(command)
            isAdbCommand(command) -> runAdbCommand(command)
            else -> appendOutput("ADB mode only accepts adb commands. Type adb shell to enter the device shell.\n")
        }
    }

    private fun startShell() {
        if (shellProcess?.isAlive == true || kadbClient != null) return
        val client = directClient?.invoke()
        if (client != null) {
            kadbClient = client
            scope.launch {
                try {
                    client.open("shell:").use { stream ->
                        shellWriter = BufferedWriter(OutputStreamWriter(stream.sink.outputStream()))
                        _state.update { it.copy(mode = TerminalMode.SHELL) }
                        writeShellLine(PWD_INIT_COMMAND)
                        writeShellLine(PWD_COMMAND)
                        stream.source.inputStream().bufferedReader().use { streamShellLines(it) }
                    }
                } catch (exception: Exception) {
                    if (!isClosed.get()) appendOutput("Kadb shell: ${exception.message}\n")
                } finally {
                    client.close()
                    kadbClient = null
                    shellWriter = null
                    if (!isClosed.get()) _state.update { it.copy(mode = TerminalMode.ADB, currentDirectory = "/") }
                }
            }
            return
        }

        scope.launch {
            try {
                appendOutput("Entering device shell...\n")
                val process = ProcessBuilder(adbPath, "-s", device.deviceId, "shell")
                    .redirectErrorStream(true)
                    .start()
                shellProcess = process
                shellWriter = BufferedWriter(OutputStreamWriter(process.outputStream))
                _state.update { it.copy(mode = TerminalMode.SHELL) }
                writeShellLine(PWD_INIT_COMMAND)
                writeShellLine(PWD_COMMAND)
                streamShellOutput(process)
                val exitCode = process.waitFor()
                if (!isClosed.get() && exitCode != 0) {
                    appendOutput("\nShell exited with code $exitCode.\n")
                }
            } catch (exception: Exception) {
                if (!isClosed.get()) {
                    appendOutput("Unable to start shell: ${exception.message ?: "Unknown error"}\n")
                }
            } finally {
                shellWriter = null
                shellProcess = null
                if (!isClosed.get()) {
                    _state.update { it.copy(mode = TerminalMode.ADB, currentDirectory = "/") }
                    appendOutput("Returned to ADB mode.\n")
                }
            }
        }
    }

    private fun sendToShell(command: String) {
        scope.launch {
            val writer = shellWriter
            if (writer == null || (shellProcess?.isAlive != true && kadbClient == null)) {
                appendOutput("Shell is not ready.\n")
                return@launch
            }

            try {
                writeShellLine(command)
                if (shouldQueryPwdAfter(command)) writeShellLine(PWD_COMMAND)
            } catch (exception: Exception) {
                if (!isClosed.get()) {
                    appendOutput("Failed to send command: ${exception.message ?: "Unknown error"}\n")
                }
            }
        }
    }

    private fun runAdbCommand(command: String) {
        scope.launch {
            var process: Process? = null
            try {
                val arguments = CommandLineTokenizer.tokenize(command).drop(1)
                if (arguments.firstOrNull() == "shell") {
                    val client = directClient?.invoke()
                    if (client != null) {
                        directCommands += client
                        try {
                            client.use {
                                val response = it.shell(arguments.drop(1).joinToString(" "))
                                appendOutput(response.output + response.errorOutput)
                                if (response.exitCode != 0) appendOutput("\nShell exited with code ${response.exitCode}.\n")
                            }
                        } finally {
                            directCommands -= client
                        }
                        return@launch
                    }
                }
                process = ProcessBuilder(buildAdbCommandArgs(adbPath, device.deviceId, arguments))
                    .redirectErrorStream(true)
                    .start()
                childProcesses += process
                streamOutput(process)
                val exitCode = process.waitFor()
                if (exitCode != 0 && !isClosed.get()) {
                    appendOutput("\nadb exited with code $exitCode.\n")
                }
            } catch (exception: Exception) {
                if (!isClosed.get()) {
                    appendOutput("Failed to run adb: ${exception.message ?: "Unknown error"}\n")
                }
            } finally {
                process?.let { childProcesses -= it }
            }
        }
    }

    private fun streamOutput(process: Process) {
        process.inputStream.bufferedReader().use { reader ->
            val buffer = CharArray(OUTPUT_BUFFER_SIZE)
            while (!isClosed.get()) {
                val count = reader.read(buffer)
                if (count < 0) break
                appendOutput(String(buffer, 0, count))
            }
        }
    }

    private fun streamShellOutput(process: Process) {
        process.inputStream.bufferedReader().use { streamShellLines(it) }
    }

    private fun streamShellLines(reader: java.io.BufferedReader) {
        val filter = ShellOutputFilter { directory ->
            _state.update { it.copy(currentDirectory = directory) }
        }
        reader.useLines { lines ->
            lines.forEach { rawLine ->
                val filtered = filter.filter(rawLine)
                if (filtered != null) {
                    appendOutput("$filtered\n")
                }
            }
        }
    }

    private fun writeShellLine(command: String) {
        val writer = shellWriter ?: return
        synchronized(writerLock) {
            writer.write(command)
            writer.newLine()
            writer.flush()
        }
    }

    private fun listDirectory(directory: String): List<String> {
        directClient?.invoke()?.use {
            return it.shell("ls -1 -a -- ${shellQuote(directory)}").output.lines()
                .filter { name -> name.isNotEmpty() && name != "." && name != ".." }
        }
        val process = ProcessBuilder(
            adbPath,
            "-s",
            device.deviceId,
            "shell",
            "sh",
            "-c",
            "ls -1 -a -- ${shellQuote(directory)}"
        ).redirectErrorStream(true).start()
        return try {
            val output = process.inputStream.bufferedReader().use { it.readLines() }
            if (!process.waitFor(COMPLETION_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return emptyList()
            }
            if (process.exitValue() != 0) emptyList() else output.filterNot { it == "." || it == ".." }
        } catch (_: Exception) {
            process.destroyForcibly()
            emptyList()
        }
    }

    private fun isRemoteDirectory(path: String): Boolean {
        directClient?.invoke()?.use { return it.shell("test -d ${shellQuote(path)}").exitCode == 0 }
        val process = ProcessBuilder(
            adbPath,
            "-s",
            device.deviceId,
            "shell",
            "sh",
            "-c",
            "test -d ${shellQuote(path)}"
        ).redirectErrorStream(true).start()
        return try {
            process.inputStream.bufferedReader().use { it.readText() }
            if (!process.waitFor(COMPLETION_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return false
            }
            process.exitValue() == 0
        } catch (_: Exception) {
            process.destroyForcibly()
            false
        }
    }

    private fun appendOutput(text: String) {
        if (text.isEmpty()) return
        _state.update { state ->
            val combined = state.output + text
            val trimmed = if (combined.length > MAX_OUTPUT_CHARS) {
                val sliced = combined.takeLast(MAX_OUTPUT_CHARS)
                val firstNewline = sliced.indexOf('\n')
                if (firstNewline in 0 until 512) sliced.substring(firstNewline + 1) else sliced
            } else {
                combined
            }
            state.copy(output = trimmed, outputOffset = state.outputOffset + combined.length - trimmed.length)
        }
    }

    private fun isAdbCommand(command: String): Boolean =
        command.equals("adb", ignoreCase = true) ||
            (command.length > 3 &&
                command.regionMatches(0, "adb", 0, 3, ignoreCase = true) &&
                command[3].isWhitespace())

    override fun close() {
        if (!isClosed.compareAndSet(false, true)) return
        synchronized(writerLock) {
            runCatching { shellWriter?.close() }
        }
        kadbClient?.close()
        synchronized(directCommands) {
            directCommands.forEach { it.close() }
            directCommands.clear()
        }
        shellProcess?.destroyForcibly()
        synchronized(childProcesses) {
            childProcesses.forEach { it.destroyForcibly() }
            childProcesses.clear()
        }
        _state.update { it.copy(closed = true) }
        scope.cancel()
    }

    companion object {
        private val ADB_SHELL_REGEX = Regex("(?i)^adb\\s+shell(?:\\s+(.*))?$")
        internal const val PWD_INIT_COMMAND = "stty -echo 2>/dev/null; export PS1=''"
        internal const val PWD_MARKER = "__AFM_PWD__="
        internal const val PWD_COMMAND = "printf '${PWD_MARKER}%s\\n' \"\$PWD\""
        private const val OUTPUT_BUFFER_SIZE = 1024
        private const val MAX_OUTPUT_CHARS = 240_000
        private const val COMPLETION_TIMEOUT_SECONDS = 5L
    }
}

private val GLOBAL_ADB_SUBCOMMANDS = setOf(
    "devices", "connect", "disconnect", "pair", "mdns",
    "version", "help", "start-server", "kill-server"
)

private val TARGET_SELECTOR_FLAGS = setOf("-s", "-d", "-e", "-t")

internal fun buildAdbCommandArgs(adbPath: String, deviceId: String, arguments: List<String>): List<String> {
    if (arguments.isEmpty() || deviceId.isBlank()) return listOf(adbPath) + arguments
    val hasExplicitTarget = arguments.any { it in TARGET_SELECTOR_FLAGS }
    val firstSubcommand = arguments.firstOrNull { !it.startsWith("-") }?.lowercase()
    val isGlobalCommand = firstSubcommand in GLOBAL_ADB_SUBCOMMANDS
    return if (hasExplicitTarget || isGlobalCommand) {
        listOf(adbPath) + arguments
    } else {
        listOf(adbPath, "-s", deviceId) + arguments
    }
}

private val INTERACTIVE_OR_EXIT_COMMANDS = setOf(
    "exit", "logout", "su", "sh", "bash", "ash", "mksh",
    "top", "logcat", "vi", "vim", "nano", "less", "more", "read", "watch"
)

internal fun shouldQueryPwdAfter(command: String): Boolean {
    val trimmed = command.trim()
    if (trimmed.isEmpty()) return false
    val segments = trimmed.split(Regex("""\s*(?:&&|\|\||;|\|)\s*""")).filter { it.isNotBlank() }
    val lastSegment = segments.lastOrNull()?.trim() ?: return false
    val tokens = lastSegment.split(Regex("""\s+"""))
    val executable = tokens.firstOrNull()?.substringAfterLast('/')?.lowercase() ?: return false
    if (executable in INTERACTIVE_OR_EXIT_COMMANDS) return false
    if (executable == "tail" && tokens.any { it == "-f" || it == "-F" }) return false
    if (executable == "cat") {
        val nonFlagArgs = tokens.drop(1).filter { !it.startsWith("-") }
        // `cat` with no input file (e.g. `cat > foo.txt` or bare `cat`) reads stdin.
        val hasInputFile = nonFlagArgs.any { !it.startsWith(">") && !it.startsWith("<") } &&
            !lastSegment.matches(Regex("""^cat(?:\s+-[a-zA-Z]+)*\s*>>?.*"""))
        if (!hasInputFile) return false
    }
    return true
}

internal class ShellOutputFilter(
    private val onDirectoryDetected: (String) -> Unit
) {
    private val promptPattern = Regex("^(?:\\[?[a-zA-Z0-9_./~-]+@[a-zA-Z0-9_./~-]+.*[]#$]|(?:/[^\\s]*)?\\s*[$#])\\s*$")

    fun filter(rawLine: String): String? {
        val line = rawLine.replace("\r", "").trimEnd()
        if (line.contains(AdbShellSession.PWD_MARKER)) {
            val dir = line.substringAfter(AdbShellSession.PWD_MARKER).trim().ifEmpty { "/" }
            onDirectoryDetected(dir)
            return null
        }
        if (line.contains("__AFM_PWD__") ||
            line.contains("stty -echo") ||
            line.contains("export PS1=") ||
            line.contains("\$PWD\"") ||
            line.contains("'%s\\n'") ||
            line.contains("%s\\n")
        ) {
            return null
        }
        if (promptPattern.matches(line.trim())) {
            return null
        }
        return line
    }
}

internal data class CompletionToken(val startIndex: Int, val value: String)

internal fun findCompletionToken(command: String): CompletionToken {
    var quote: Char? = null
    var tokenStart = 0
    command.forEachIndexed { index, char ->
        when {
            quote != null && char == quote -> quote = null
            quote == null && (char == '\'' || char == '"') -> {
                quote = char
                tokenStart = index
            }
            quote == null && char.isWhitespace() -> tokenStart = index + 1
        }
    }
    val raw = command.substring(tokenStart)
    val value = raw.removePrefix("\"").removePrefix("'")
    return CompletionToken(tokenStart, value)
}

internal fun longestCommonPrefix(values: List<String>): String {
    if (values.isEmpty()) return ""
    var prefix = values.first()
    values.drop(1).forEach { value ->
        while (!value.startsWith(prefix) && prefix.isNotEmpty()) prefix = prefix.dropLast(1)
    }
    return prefix
}

private fun resolveCompletionDirectory(currentDirectory: String, directoryPart: String): String = when {
    directoryPart.startsWith("/") -> directoryPart.ifEmpty { "/" }
    directoryPart.isEmpty() -> currentDirectory
    else -> resolveRemotePath(currentDirectory, directoryPart)
}.trimEnd('/').ifEmpty { "/" }

private fun resolveRemotePath(currentDirectory: String, path: String): String =
    if (path.startsWith('/')) path else "${currentDirectory.trimEnd('/')}/$path"

private fun quoteForShellInput(path: String): String = when {
    path.isEmpty() -> path
    path.none { it.isWhitespace() || it == '\'' || it == '"' } -> path
    else -> "'${path.replace("'", "'\\''")}'"
}

private fun shellQuote(value: String): String = "'${value.replace("'", "'\\''")}'"

class AdbShellSessionFactory(private val adb: Adb) {
    fun create(device: AdbDevice): AdbShellSession =
        AdbShellSession(adb::getAdbPath, device) { (adb as? KadbAdb)?.openClient(device) }
}

/** Splits ADB arguments without invoking the host operating system shell. */
object CommandLineTokenizer {
    fun tokenize(command: String): List<String> {
        if (command.isBlank()) return emptyList()

        val result = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var tokenStarted = false
        var index = 0

        while (index < command.length) {
            val char = command[index]
            when {
                char == '\\' && quote != '\'' -> {
                    val next = command.getOrNull(index + 1)
                    if (next == '\\' || next == '"' || (quote == null && next?.isWhitespace() == true)) {
                        current.append(next)
                        index += 1
                    } else {
                        current.append(char)
                    }
                    tokenStarted = true
                }

                quote != null && char == quote -> {
                    quote = null
                    tokenStarted = true
                }

                quote != null -> {
                    current.append(char)
                    tokenStarted = true
                }

                char == '\'' || char == '"' -> {
                    quote = char
                    tokenStarted = true
                }

                char.isWhitespace() -> {
                    if (tokenStarted) {
                        result += current.toString()
                        current.clear()
                        tokenStarted = false
                    }
                }

                else -> {
                    current.append(char)
                    tokenStarted = true
                }
            }
            index += 1
        }

        require(quote == null) { "Unclosed quote in command" }
        if (tokenStarted) result += current.toString()
        return result
    }
}
