package data.remote.adb

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import model.AppInfo
import model.AppListFilter
import model.RemoteAccessMode
import model.TransferConflictAction
import model.chooseTransferDestination
import net.dongliu.apk.parser.ApkFile
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.skiko.hostOs
import top.wkbin.filemanager.generated.resources.Res
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AdbFileOperations(
    private val adb: Adb,
    private val currentDeviceProvider: () -> AdbDevice?,
    private val windowsPushWorkaroundEnabled: Boolean = hostOs.isWindows,
    private val stagingFileFactory: () -> File = { File.createTempFile(LOCAL_STAGE_PREFIX, ".tmp") },
    private val clipboardHelperLoader: suspend () -> ByteArray = { loadClipboardHelper() }
) {
    suspend fun delete(
        filePath: String,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val abs = absoluteRemotePath(filePath)
        if (accessMode == RemoteAccessMode.STANDARD) {
            adb.shell(device, "rm", "-rf", "--", shellQuote(abs), throwOnError = true)
        } else {
            runElevated(device, "rm -rf -- ${shellQuote(abs)}", accessMode, runAsPackage, throwOnError = true)
        }
    }

    suspend fun loadFiles(
        directoryPath: String,
        showHiddenFiles: Boolean = true,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ): List<String> {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val safePath = if (directoryPath.isEmpty()) "/" else "/${directoryPath.trimStart('/')}"
        val statFormat = "%F|%A|%h|%U|%G|%s|%Y|%n|%N"
        val escapedFormat = statFormat.replace("|", "\\|")
        val targetPath = shellQuote(safePath)
        val hiddenFilter = if (showHiddenFiles) "" else "! -name '.*'"
        if (accessMode == RemoteAccessMode.STANDARD) {
            return if (hiddenFilter.isEmpty()) {
                adb.shell(device, "cd", targetPath, "&&", "find", ".", "-maxdepth", "1", "-mindepth", "1", "-exec", "stat", "-L", "-c", escapedFormat, "{}", "+", "2>/dev/null")
            } else {
                adb.shell(device, "cd", targetPath, "&&", "find", ".", "-maxdepth", "1", "-mindepth", "1", "!", "-name", "'.*'", "-exec", "stat", "-L", "-c", escapedFormat, "{}", "+", "2>/dev/null")
            }
        }
        val inner = "cd $targetPath && find . -maxdepth 1 -mindepth 1 $hiddenFilter -exec stat -L -c '$statFormat' {} + 2>/dev/null"
        return runElevated(device, inner, accessMode, runAsPackage, throwOnError = false)
    }

    suspend fun suggestDirectories(
        parent: String,
        prefix: String,
        accessMode: RemoteAccessMode,
        runAsPackage: String
    ): List<String> {
        val device = currentDeviceProvider() ?: return emptyList()
        val path = absoluteRemotePath(parent)
        val lines = runElevated(
            device, "find -L ${shellQuote(path)} -mindepth 1 -maxdepth 1 -type d 2>/dev/null",
            accessMode, runAsPackage, throwOnError = false
        )
        return lines.filter { it.startsWith("/") && it.substringAfterLast('/').startsWith(prefix, ignoreCase = true) }
            .sorted().take(6)
    }

    suspend fun searchFiles(
        directoryPath: String,
        query: String,
        maxDepth: Int = 4,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ): List<String> {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val safePath = if (directoryPath.isEmpty()) "/" else "/${directoryPath.trimStart('/')}"
        val statFormat = "%F|%A|%h|%U|%G|%s|%Y|%n|%N"
        val escapedFormat = statFormat.replace("|", "\\|")
        val targetPath = shellQuote(safePath)
        val findPattern = "*$query*"
        if (accessMode == RemoteAccessMode.STANDARD) {
            return adb.shell(
                device,
                "find", targetPath,
                "-maxdepth", maxDepth.toString(),
                "-iname", shellQuote(findPattern),
                "-exec", "stat", "-L", "-c", escapedFormat, "{}", "+",
                "2>/dev/null"
            )
        }
        val inner = "find $targetPath -maxdepth $maxDepth -iname ${shellQuote(findPattern)} -exec stat -L -c '$statFormat' {} + 2>/dev/null"
        return runElevated(device, inner, accessMode, runAsPackage, throwOnError = false)
    }

    suspend fun listFilesForSync(
        directoryPath: String,
        maxDepth: Int = 5,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ): List<model.SyncFileEntry> {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val safePath = absoluteRemotePath(directoryPath)
        val inner = "cd ${shellQuote(safePath)} && find . -maxdepth $maxDepth -type f -exec stat -L -c '%s|%Y|%n' {} + 2>/dev/null"
        val raw = runElevated(device, inner, accessMode, runAsPackage, throwOnError = false, quiet = true)
        return raw.mapNotNull { line ->
            val first = line.indexOf('|')
            val second = if (first >= 0) line.indexOf('|', first + 1) else -1
            if (first <= 0 || second <= first) return@mapNotNull null
            val size = line.substring(0, first).trim().toLongOrNull() ?: return@mapNotNull null
            val mtime = line.substring(first + 1, second).trim().toLongOrNull() ?: 0L
            val rel = line.substring(second + 1).trim().removePrefix("./")
            if (rel.isEmpty() || rel.contains("..")) null
            else model.SyncFileEntry(relativePath = rel, size = size, modifiedEpochSeconds = mtime)
        }
    }

    suspend fun checkPermission(
        directoryPath: String,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ): Boolean {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val safePath = if (directoryPath.isEmpty()) "/" else "/${directoryPath.trimStart('/')}"
        return try {
            val result = if (accessMode == RemoteAccessMode.STANDARD) {
                adb.shell(device, "cd", "'$safePath'", "&&", "echo", "SUCCESS", "||", "echo", "FAILURE")
            } else {
                runElevated(device, "cd ${shellQuote(safePath)} && echo SUCCESS || echo FAILURE", accessMode, runAsPackage, throwOnError = false)
            }
            result.any { it.contains("SUCCESS") } && !result.any { it.contains("Permission denied") || it.contains("FAILURE") }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun renameFile(
        directoryPath: String,
        oldName: String,
        newName: String,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val safePath = if (directoryPath.isEmpty()) "/" else "/${directoryPath.trimStart('/')}"
        val oldFull = shellQuote(appendRemotePath(safePath, oldName))
        val newFull = shellQuote(appendRemotePath(safePath, newName))
        if (accessMode == RemoteAccessMode.STANDARD) {
            adb.shell(device, "mv", "--", oldFull, newFull, throwOnError = true)
        } else {
            runElevated(device, "mv -- $oldFull $newFull", accessMode, runAsPackage, throwOnError = true)
        }
    }

    suspend fun createDirectory(
        directoryPath: String,
        dirName: String,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val safePath = if (directoryPath.isEmpty()) "/" else "/${directoryPath.trimStart('/')}"
        val target = shellQuote(appendRemotePath(safePath, dirName))
        if (accessMode == RemoteAccessMode.STANDARD) {
            adb.shell(device, "mkdir", "-p", "--", target, throwOnError = true)
        } else {
            runElevated(device, "mkdir -p -- $target", accessMode, runAsPackage, throwOnError = true)
        }
    }

    private suspend fun runElevated(
        device: AdbDevice,
        innerCommand: String,
        accessMode: RemoteAccessMode,
        runAsPackage: String,
        throwOnError: Boolean,
        quiet: Boolean = false
    ): List<String> {
        val args = when (accessMode) {
            RemoteAccessMode.STANDARD -> arrayOf("sh", "-c", shellQuote(innerCommand))
            RemoteAccessMode.ROOT_SU -> arrayOf("su", "-c", shellQuote(innerCommand))
            RemoteAccessMode.RUN_AS -> {
                require(runAsPackage.isNotBlank()) { "请先填写调试包名 (run-as package)" }
                arrayOf("run-as", shellQuote(runAsPackage.trim()), "sh", "-c", shellQuote(innerCommand))
            }
        }
        return if (quiet) adb.shellQuiet(device, *args, throwOnError = throwOnError)
            else adb.shell(device, *args, throwOnError = throwOnError)
    }

    suspend fun push(
        originPath: String,
        destinationPath: String,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val safeDestPath = absoluteRemotePath(destinationPath)
        val source = File(originPath)
        if (accessMode != RemoteAccessMode.STANDARD) {
            pushPathElevated(device, source, safeDestPath, accessMode, runAsPackage)
        } else if (windowsPushWorkaroundEnabled) {
            pushPathFromWindows(device, source, safeDestPath)
        } else {
            adb.push(device, originPath, safeDestPath, throwOnError = true)
        }
    }

    fun pushWithProgress(
        originPath: String,
        destinationPath: String,
        progressCallback: AdbTransferProgress
    ): Flow<String> {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val safeDestPath = absoluteRemotePath(destinationPath)
        if (!windowsPushWorkaroundEnabled) {
            return adb.pushWithProgress(device, originPath, safeDestPath, progressCallback)
        }

        return flow {
            val source = File(originPath)
            require(source.isFile) { "Progress upload requires a file: $originPath" }
            pushFileFromWindows(device, source, safeDestPath, progressCallback) { emit(it) }
        }
    }

    suspend fun pull(
        originPath: String,
        destinationPath: String,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val safeOriginPath = if (originPath.isEmpty()) "/" else "/${originPath.trimStart('/')}"
        if (accessMode == RemoteAccessMode.STANDARD) {
            adb.pull(device, safeOriginPath, destinationPath, throwOnError = true)
            return
        }
        val remoteStage = "$REMOTE_STAGE_DIRECTORY/$REMOTE_STAGE_PREFIX${UUID.randomUUID()}"
        try {
            runElevated(device, "cp -r -- ${shellQuote(safeOriginPath)} ${shellQuote(remoteStage)} && chmod -R a+rX -- ${shellQuote(remoteStage)}", accessMode, runAsPackage, throwOnError = true)
            adb.pull(device, remoteStage, destinationPath, throwOnError = true)
        } finally {
            withContext(NonCancellable) {
                runCatching {
                    runElevated(device, "rm -rf -- ${shellQuote(remoteStage)}", accessMode, runAsPackage, throwOnError = false)
                    adb.shell(device, "rm", "-rf", "--", shellQuote(remoteStage), throwOnError = false)
                }
            }
        }
    }

    suspend fun readFilePrefix(
        path: String,
        maxBytes: Int,
        accessMode: RemoteAccessMode,
        runAsPackage: String
    ): ByteArray {
        require(maxBytes > 0)
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val source = shellQuote(absoluteRemotePath(path))
        val encoded = runElevated(
            device, "set -o pipefail; head -c $maxBytes < $source | base64",
            accessMode, runAsPackage, throwOnError = true, quiet = true
        ).joinToString("") { it.trim() }
        return java.util.Base64.getDecoder().decode(encoded)
    }

    suspend fun measureDirectory(
        path: String,
        accessMode: RemoteAccessMode,
        runAsPackage: String
    ): Long {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        return runElevated(device, directorySizeCommand(absoluteRemotePath(path)), accessMode, runAsPackage,
            throwOnError = true).firstNotNullOfOrNull { it.trim().toLongOrNull() } ?: 0L
    }

    suspend fun pullTransfer(
        source: String,
        staged: File,
        isDirectory: Boolean,
        accessMode: RemoteAccessMode,
        runAsPackage: String,
        onProgress: AdbTransferProgress
    ) {
        if (accessMode != RemoteAccessMode.STANDARD) {
            pull(source, staged.absolutePath, accessMode, runAsPackage)
        } else {
            val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
            adb.pullWithProgress(device, absoluteRemotePath(source), staged.absolutePath, onProgress).collect { }
        }
        check(if (isDirectory) staged.isDirectory else staged.isFile) { "Downloaded item is missing or has changed type: $source" }
    }

    suspend fun pushTransfer(
        source: File,
        destination: String,
        onConflict: suspend (String) -> TransferConflictAction,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = "",
        onProgress: AdbTransferProgress
    ): String? {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val target = absoluteRemotePath(destination)
        val parent = target.substringBeforeLast('/').ifEmpty { "/" }
        val isDirectory = source.isDirectory
        require(source.isFile || isDirectory) { "Upload source does not exist: ${source.absolutePath}" }
        suspend fun choose() = chooseTransferDestination(
            target, target.substringAfterLast('/'), isDirectory,
            sibling = { appendRemotePath(parent, it) },
            exists = { path ->
                transferShell(
                    device,
                    "if ${remotePathExists(path)}; then echo exists; fi",
                    accessMode,
                    runAsPackage
                ).any { it.trim() == "exists" }
            },
            onConflict = onConflict
        )

        var selected = choose() ?: return null
        val temporary = appendRemotePath(parent, ".afm-transfer-${UUID.randomUUID()}")
        val staged = appendRemotePath(temporary, "incoming")
        val backup = appendRemotePath(temporary, "original")
        try {
            transferShell(device, "mkdir -p -- ${shellQuote(temporary)}", accessMode, runAsPackage)
            if (accessMode != RemoteAccessMode.STANDARD) {
                onProgress.onProgress(0)
                pushPathElevated(device, source, staged, accessMode, runAsPackage)
                onProgress.onProgress(100)
            } else if (isDirectory) {
                pushDirectoryWithProgress(source, staged) { _, completedBytes, totalBytes, _, _ ->
                    onProgress.onProgress((completedBytes * 100 / totalBytes).toInt())
                }
            } else {
                pushWithProgress(source.absolutePath, staged, onProgress).collect { }
            }
            while (true) {
                currentCoroutineContext().ensureActive()
                val path = shellQuote(selected.path)
                val from = shellQuote(staged)
                val saved = shellQuote(backup)
                // Keep a saved original on the device if publication and rollback both fail.
                val move = "mv -nT -- $from $path && ! ${remotePathExists(staged)}"
                val script = if (selected.replace) {
                    "if ${remotePathExists(selected.path)}; then mv -T -- $path $saved || exit 1; fi; " +
                        "if $move; then echo committed; " +
                        "else if ${remotePathExists(backup)}; then " +
                        "mv -nT -- $saved $path; " +
                        "if ${remotePathExists(backup)}; then echo ${shellQuote("Original kept at $backup")} >&2; fi; " +
                        "fi; exit 1; fi"
                } else {
                    "if $move; then echo committed; " +
                        "elif ${remotePathExists(selected.path)}; then echo conflict; else exit 1; fi"
                }
                val committed = withContext(NonCancellable) {
                    val result = transferShell(device, script, accessMode, runAsPackage)
                    if (result.any { it.trim() == "committed" }) {
                        runCatching { transferShell(device, "rm -rf -- $saved", accessMode, runAsPackage) }
                        true
                    } else {
                        check(result.any { it.trim() == "conflict" }) { "Could not publish ${selected.path}" }
                        false
                    }
                }
                if (committed) return selected.path
                selected = choose() ?: return null
            }
        } finally {
            withContext(NonCancellable) {
                runCatching {
                    transferShell(
                        device,
                        "if ! ${remotePathExists(backup)}; then rm -rf -- ${shellQuote(temporary)}; fi",
                        accessMode,
                        runAsPackage
                    )
                }
            }
        }
    }

    private fun remotePathExists(path: String): String {
        val quoted = shellQuote(path)
        return "{ [ -e $quoted ] || [ -L $quoted ]; }"
    }

    private suspend fun transferShell(
        device: AdbDevice,
        script: String,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ): List<String> =
        if (accessMode == RemoteAccessMode.STANDARD) {
            adb.shell(device, "sh", "-c", shellQuote(script), throwOnError = true)
        } else {
            runElevated(device, script, accessMode, runAsPackage, throwOnError = true)
        }

    suspend fun pushDirectoryWithProgress(
        originDir: File,
        destinationPath: String,
        onProgress: (currentFile: String, completedBytes: Long, totalBytes: Long, completedFiles: Int, totalFiles: Int) -> Unit
    ) {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val safeDestRoot = absoluteRemotePath(destinationPath)
        val entries = withContext(Dispatchers.IO) {
            originDir.walkTopDown().onFail { _, error -> throw error }.toList()
        }
        val allFiles = entries.filter { it.isFile }
        val totalFiles = allFiles.size.coerceAtLeast(1)
        val totalBytes = allFiles.sumOf { it.length() }.coerceAtLeast(1L)
        if (allFiles.size in 24..20_000 && totalBytes <= 256L * 1024 * 1024) {
            val hasUnzip = adb.shell(device, "command", "-v", "unzip", throwOnError = false)
                .any { it.trim().endsWith("/unzip") }
            if (hasUnzip) {
                pushDirectoryArchive(device, originDir, entries, safeDestRoot) { percent ->
                    onProgress(originDir.name, totalBytes * percent / 100, totalBytes,
                        if (percent == 100) allFiles.size else 0, allFiles.size)
                }
                return
            }
            val hasTar = adb.shell(device, "command", "-v", "tar", throwOnError = false)
                .any { it.trim().endsWith("/tar") }
            if (hasTar) {
                pushDirectoryTarArchive(device, originDir, safeDestRoot) { percent ->
                    onProgress(originDir.name, totalBytes * percent / 100, totalBytes,
                        if (percent == 100) allFiles.size else 0, allFiles.size)
                }
                return
            }
        }
        val createdDirs = mutableSetOf<String>()
        var completedBytes = 0L

        adb.shell(device, "mkdir", "-p", "--", shellQuote(safeDestRoot), throwOnError = true)
        createdDirs += safeDestRoot

        for (directory in entries.filter { it != originDir && it.isDirectory }) {
            currentCoroutineContext().ensureActive()
            val relative = originDir.toPath().relativize(directory.toPath()).toString().replace(File.separatorChar, '/')
            val target = appendRemotePath(safeDestRoot, relative)
            adb.shell(device, "mkdir", "-p", "--", shellQuote(target), throwOnError = true)
            createdDirs += target
        }

        allFiles.forEachIndexed { index, file ->
            currentCoroutineContext().ensureActive()
            val relPath = originDir.toPath().relativize(file.toPath()).toString().replace(File.separatorChar, '/')
            val targetPath = appendRemotePath(safeDestRoot, relPath)
            val parentDir = targetPath.substringBeforeLast('/', "/").ifEmpty { "/" }
            if (createdDirs.add(parentDir)) {
                adb.shell(device, "mkdir", "-p", "--", shellQuote(parentDir), throwOnError = true)
            }
            val fileSize = file.length()
            if (windowsPushWorkaroundEnabled) {
                pushFileFromWindows(
                    device = device,
                    source = file,
                    destinationPath = targetPath,
                    ensureParentDir = false,
                    progressCallback = AdbTransferProgress { percent ->
                        val currentBytes = completedBytes + (fileSize * percent / 100L)
                        onProgress(file.name, currentBytes, totalBytes, index, totalFiles)
                    }
                )
            } else {
                adb.pushWithProgress(device, file.absolutePath, targetPath) { percent ->
                    val currentBytes = completedBytes + (fileSize * percent / 100L)
                    onProgress(file.name, currentBytes, totalBytes, index, totalFiles)
                }.collect { }
            }
            completedBytes += fileSize
            onProgress(file.name, completedBytes, totalBytes, index + 1, totalFiles)
        }
    }

    private suspend fun pushDirectoryArchive(
        device: AdbDevice,
        origin: File,
        entries: List<File>,
        destination: String,
        onProgress: (Int) -> Unit
    ) {
        val archive = withContext(Dispatchers.IO) { Files.createTempFile("afm-directory-", ".zip").toFile() }
        val remoteArchive = "$REMOTE_STAGE_DIRECTORY/afm-directory-${UUID.randomUUID()}.zip"
        try {
            withContext(Dispatchers.IO) {
                ZipOutputStream(archive.outputStream().buffered()).use { zip ->
                    zip.setLevel(java.util.zip.Deflater.NO_COMPRESSION)
                    for (entry in entries) {
                        currentCoroutineContext().ensureActive()
                        if (entry == origin) continue
                        val path = origin.toPath().relativize(entry.toPath()).toString().replace(File.separatorChar, '/')
                        val directory = entry.isDirectory
                        zip.putNextEntry(ZipEntry(if (directory) "$path/" else path).apply { time = entry.lastModified() })
                        if (!directory) entry.inputStream().use { input -> input.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
            adb.pushWithProgress(device, archive.absolutePath, remoteArchive) { onProgress(it.coerceIn(0, 99)) }.collect { }
            val target = shellQuote(destination)
            transferShell(device, "mkdir -p -- $target && unzip -oq ${shellQuote(remoteArchive)} -d $target")
            onProgress(100)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                archive.delete()
                runCatching { adb.shell(device, "rm", "-f", "--", shellQuote(remoteArchive), throwOnError = false) }
            }
        }
    }

    private suspend fun pushDirectoryTarArchive(
        device: AdbDevice,
        origin: File,
        destination: String,
        onProgress: (Int) -> Unit
    ) {
        val archive = withContext(Dispatchers.IO) { Files.createTempFile("afm-directory-", ".tar.gz").toFile() }
        val remoteArchive = "$REMOTE_STAGE_DIRECTORY/afm-directory-${UUID.randomUUID()}.tar.gz"
        try {
            withContext(Dispatchers.IO) {
                utils.TarArchiveUtils.createTarGz(origin, archive)
            }
            adb.pushWithProgress(device, archive.absolutePath, remoteArchive) { onProgress(it.coerceIn(0, 99)) }.collect { }
            val target = shellQuote(destination)
            transferShell(device, "mkdir -p -- $target && tar -xzf ${shellQuote(remoteArchive)} -C $target")
            onProgress(100)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                archive.delete()
                runCatching { adb.shell(device, "rm", "-f", "--", shellQuote(remoteArchive), throwOnError = false) }
            }
        }
    }

    suspend fun pullDirectoryWithProgress(
        remoteDir: String,
        localDir: File,
        onProgress: (currentFile: String, completedBytes: Long, totalBytes: Long, completedFiles: Int, totalFiles: Int) -> Unit
    ) {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val safeRemoteRoot = absoluteRemotePath(remoteDir)
        val raw = adb.shell(
            device,
            "cd", shellQuote(safeRemoteRoot), "&&", "find", ".", "-type", "f", "-exec", "stat", "-c", "%s\\|%n", "{}", "+", "2>/dev/null",
            throwOnError = false
        )
        val entries = raw.mapNotNull { line ->
            val sep = line.indexOf('|')
            if (sep <= 0) return@mapNotNull null
            val size = line.substring(0, sep).trim().toLongOrNull() ?: 0L
            val rel = line.substring(sep + 1).trim().removePrefix("./")
            if (rel.isEmpty() || rel.contains("..")) null else rel to size
        }
        if (entries.isEmpty()) {
            adb.pull(device, safeRemoteRoot, localDir.absolutePath, throwOnError = true)
            return
        }
        withContext(Dispatchers.IO) { localDir.mkdirs() }
        val totalFiles = entries.size
        val totalBytes = entries.sumOf { it.second }.coerceAtLeast(1L)
        var completedBytes = 0L
        entries.forEachIndexed { index, (rel, fileSize) ->
            currentCoroutineContext().ensureActive()
            val targetLocal = File(localDir, rel)
            targetLocal.parentFile?.mkdirs()
            val remoteFile = appendRemotePath(safeRemoteRoot, rel)
            adb.pullWithProgress(device, remoteFile, targetLocal.absolutePath) { percent ->
                val currentBytes = completedBytes + (fileSize * percent / 100L)
                onProgress(targetLocal.name, currentBytes, totalBytes, index, totalFiles)
            }.collect { }
            completedBytes += fileSize
            onProgress(targetLocal.name, completedBytes, totalBytes, index + 1, totalFiles)
        }
    }

    suspend fun createFile(
        directoryPath: String,
        fileName: String,
        content: String,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) {
        val tempFile = withContext(Dispatchers.IO) {
            File.createTempFile("create_", ".tmp")
        }
        try {
            withContext(Dispatchers.IO) { tempFile.writeText(content) }
            val destPath = if (directoryPath.isEmpty()) "/" else "/$directoryPath"
            val remoteFilePath = appendRemotePath(destPath, fileName)
            push(tempFile.absolutePath, remoteFilePath, accessMode, runAsPackage)
        } finally {
            tempFile.delete()
        }
    }

    private suspend fun pushPathElevated(
        device: AdbDevice,
        source: File,
        destinationPath: String,
        accessMode: RemoteAccessMode,
        runAsPackage: String
    ) {
        require(source.exists()) { "Local path does not exist: ${source.absolutePath}" }
        if (source.isDirectory) {
            runElevated(device, "mkdir -p -- ${shellQuote(destinationPath)}", accessMode, runAsPackage, throwOnError = true)
            source.listFiles()
                ?.sortedBy { it.name }
                ?.forEach { child ->
                    pushPathElevated(device, child, appendRemotePath(destinationPath, child.name), accessMode, runAsPackage)
                }
        } else {
            pushFileElevated(device, source, destinationPath, accessMode, runAsPackage)
        }
    }

    private suspend fun pushFileElevated(
        device: AdbDevice,
        source: File,
        destinationPath: String,
        accessMode: RemoteAccessMode,
        runAsPackage: String
    ) {
        val localStage = stagingFileFactory()
        val remoteStage = "$REMOTE_STAGE_DIRECTORY/$REMOTE_STAGE_PREFIX${UUID.randomUUID()}"
        val parentPath = destinationPath.substringBeforeLast('/', missingDelimiterValue = "/").ifEmpty { "/" }
        try {
            withContext(Dispatchers.IO) { source.copyTo(localStage, overwrite = true) }
            adb.push(device, localStage.absolutePath, remoteStage, throwOnError = true)
            if (accessMode == RemoteAccessMode.ROOT_SU) {
                runElevated(
                    device,
                    "mkdir -p -- ${shellQuote(parentPath)} && cp -f -- ${shellQuote(remoteStage)} ${shellQuote(destinationPath)}",
                    accessMode,
                    runAsPackage,
                    throwOnError = true
                )
            } else {
                val pkg = runAsPackage.trim()
                require(pkg.isNotBlank()) { "请先填写调试包名 (run-as package)" }
                val quotedPkg = shellQuote(pkg)
                val script = "run-as $quotedPkg mkdir -p -- ${shellQuote(parentPath)} && " +
                    "cat ${shellQuote(remoteStage)} | run-as $quotedPkg sh -c ${shellQuote("cat > ${shellQuote(destinationPath)}")}"
                adb.shell(device, "sh", "-c", shellQuote(script), throwOnError = true)
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                localStage.delete()
                runCatching {
                    adb.shell(device, "rm", "-f", "--", shellQuote(remoteStage), throwOnError = false)
                }
            }
        }
    }

    private suspend fun pushPathFromWindows(device: AdbDevice, source: File, destinationPath: String) {
        require(source.exists()) { "Local path does not exist: ${source.absolutePath}" }
        if (source.isDirectory) {
            adb.shell(device, "mkdir", "-p", shellQuote(destinationPath), throwOnError = true)
            source.listFiles()
                ?.sortedBy { it.name }
                ?.forEach { child ->
                    pushPathFromWindows(device, child, appendRemotePath(destinationPath, child.name))
                }
        } else {
            pushFileFromWindows(device, source, destinationPath)
        }
    }

    private suspend fun pushFileFromWindows(
        device: AdbDevice,
        source: File,
        destinationPath: String,
        progressCallback: AdbTransferProgress? = null,
        ensureParentDir: Boolean = true,
        emitOutput: suspend (String) -> Unit = {}
    ) {
        val localStage = stagingFileFactory()
        val remoteStage = "$REMOTE_STAGE_DIRECTORY/$REMOTE_STAGE_PREFIX${UUID.randomUUID()}"

        try {
            withContext(Dispatchers.IO) { source.copyTo(localStage, overwrite = true) }
            if (progressCallback == null) {
                adb.push(device, localStage.absolutePath, remoteStage, throwOnError = true)
            } else {
                adb.pushWithProgress(device, localStage.absolutePath, remoteStage, progressCallback)
                    .collect { emitOutput(it) }
            }

            if (ensureParentDir) {
                val parentPath = destinationPath.substringBeforeLast('/', missingDelimiterValue = "/")
                    .ifEmpty { "/" }
                adb.shell(device, "mkdir", "-p", shellQuote(parentPath), throwOnError = true)
            }
            adb.shell(
                device,
                "mv", "-f", "--",
                shellQuote(remoteStage),
                shellQuote(destinationPath),
                throwOnError = true
            )
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                localStage.delete()
                runCatching {
                    adb.shell(device, "rm", "-f", "--", shellQuote(remoteStage), throwOnError = false)
                }
            }
        }
    }

    private fun appendRemotePath(parent: String, name: String): String =
        if (parent == "/") "/$name" else "${parent.trimEnd('/')}/$name"

    private fun absoluteRemotePath(path: String): String =
        if (path.isEmpty()) "/" else "/${path.trimStart('/')}"

    private fun shellQuote(value: String): String = "'${value.replace("'", "'\\''")}'"

    suspend fun installApk(filePath: String): String {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val safePath = if (filePath.startsWith("/")) filePath else "/$filePath"
        val result = adb.shell(device, "pm", "install", "-r", shellQuote(safePath), throwOnError = true)
        return result.joinToString("\n")
    }

    suspend fun copyFile(
        sourcePath: String,
        destDirectory: String,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val srcPath = if (sourcePath.startsWith("/")) sourcePath else "/$sourcePath"
        val destPath = if (destDirectory.startsWith("/")) destDirectory else "/$destDirectory"
        if (accessMode == RemoteAccessMode.STANDARD) {
            adb.shell(device, "cp", "-r", "--", shellQuote(srcPath), shellQuote(destPath), throwOnError = true)
        } else {
            runElevated(device, "cp -r -- ${shellQuote(srcPath)} ${shellQuote(destPath)}", accessMode, runAsPackage, throwOnError = true)
        }
    }

    suspend fun moveFile(
        sourcePath: String,
        destDirectory: String,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val srcPath = if (sourcePath.startsWith("/")) sourcePath else "/$sourcePath"
        val destPath = if (destDirectory.startsWith("/")) destDirectory else "/$destDirectory"
        if (accessMode == RemoteAccessMode.STANDARD) {
            adb.shell(device, "mv", "--", shellQuote(srcPath), shellQuote(destPath), throwOnError = true)
        } else {
            runElevated(device, "mv -- ${shellQuote(srcPath)} ${shellQuote(destPath)}", accessMode, runAsPackage, throwOnError = true)
        }
    }

    suspend fun changePermissions(
        directoryPath: String,
        fileName: String,
        permissions: String,
        accessMode: RemoteAccessMode = RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val safePath = if (directoryPath.isEmpty()) "" else "/$directoryPath"
        val fullPath = if (safePath.isEmpty()) "/$fileName" else "$safePath/$fileName"
        if (accessMode == RemoteAccessMode.STANDARD) {
            adb.shell(device, "chmod", permissions, "--", shellQuote(fullPath), throwOnError = true)
        } else {
            runElevated(device, "chmod ${shellQuote(permissions)} -- ${shellQuote(fullPath)}", accessMode, runAsPackage, throwOnError = true)
        }
    }

    // ── App management ──────────────────────────────────────────────

    suspend fun getInstalledPackages(filter: AppListFilter = AppListFilter.THIRD_PARTY): List<String> {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val currentUser = adb.shell(
            device,
            "am", "get-current-user",
            throwOnError = true
        ).firstOrNull()?.trim()?.toIntOrNull() ?: 0
        val args = buildList {
            addAll(listOf("pm", "list", "packages"))
            when (filter) {
                AppListFilter.THIRD_PARTY -> add("-3")
                AppListFilter.SYSTEM -> add("-s")
                AppListFilter.DISABLED -> add("-d")
                AppListFilter.ALL -> Unit
            }
            addAll(listOf("--user", currentUser.toString()))
        }
        val result = adb.shell(device, *args.toTypedArray(), throwOnError = true)
        return parsePackageLines(result)
    }

    suspend fun getPackageFlags(): Pair<Set<String>, Set<String>> {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val currentUser = adb.shell(device, "am", "get-current-user", throwOnError = false)
            .firstOrNull()?.trim()?.toIntOrNull() ?: 0
        val systemPkgs = parsePackageLines(
            adb.shell(device, "pm", "list", "packages", "-s", "--user", currentUser.toString(), throwOnError = false)
        ).toSet()
        val disabledPkgs = parsePackageLines(
            adb.shell(device, "pm", "list", "packages", "-d", "--user", currentUser.toString(), throwOnError = false)
        ).toSet()
        return systemPkgs to disabledPkgs
    }

    private fun parsePackageLines(lines: List<String>): List<String> = lines.mapNotNull { line ->
        line.trim().takeIf { it.startsWith("package:") }
            ?.removePrefix("package:")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    suspend fun getAppInfo(
        packageName: String,
        includeIcon: Boolean = true,
        isSystemApp: Boolean = false,
        isEnabled: Boolean = true
    ): AppInfo {
        require(packageName.isNotBlank()) { "Package name must not be blank" }
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val apkPath = getAppApkPath(packageName)
            ?: return AppInfo(
                packageName = packageName,
                detailsLoaded = includeIcon,
                isSystemApp = isSystemApp,
                isEnabled = isEnabled
            )
        val apkSize = adb.shell(device, "stat", "-c", "%s", shellQuote(apkPath), throwOnError = false)
            .firstOrNull()?.trim()?.toLongOrNull() ?: 0L
        val currentUser = adb.shell(device, "am", "get-current-user", throwOnError = false)
            .firstNotNullOfOrNull { it.trim().toIntOrNull() } ?: 0
        val packageLine = adb.shell(
            device, "pm", "list", "packages", "--show-versioncode", "-i", "--user", currentUser.toString(),
            shellQuote(packageName), throwOnError = false
        ).firstOrNull { it.substringBefore(' ').trim() == "package:$packageName" }.orEmpty()
        val versionCode = Regex("""versionCode:(\d+)""").find(packageLine)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val installer = Regex("""installer=(\S+)""").find(packageLine)?.groupValues?.get(1)?.takeUnless { it == "null" }
        val cacheKey = java.security.MessageDigest.getInstance("SHA-256")
            .digest("$packageName:$versionCode:$apkPath".toByteArray()).joinToString("") { "%02x".format(it) }
        val iconCacheFile = File(appIconCacheDir(), "$cacheKey.png")
        val cachedIcon = withContext(Dispatchers.IO) {
            if (includeIcon && versionCode > 0L) runCatching { iconCacheFile.readBytes() }.getOrNull() else null
        }
        val metadataApk = withContext(Dispatchers.IO) { Files.createTempFile("afm-app-meta-", ".apk").toFile() }
        val fallback = AppInfo(
            packageName = packageName,
            detailsLoaded = includeIcon,
            isSystemApp = isSystemApp,
            isEnabled = isEnabled,
            apkSizeBytes = apkSize,
            apkPath = apkPath,
            versionCode = versionCode,
            installSource = installer,
            iconData = cachedIcon
        )
        return try {
            if (includeIcon && cachedIcon == null) {
                // A single pull preserves all resource paths used by adaptive and density-specific icons.
                adb.pull(device, apkPath, metadataApk.absolutePath, throwOnError = true)
            } else {
                extractApkManifestAndResources(device, apkPath, metadataApk)
            }
            val resolved = readApkMetadata(
                metadataApk, packageName, includeIcon && cachedIcon == null, apkPath, apkSize, isSystemApp, isEnabled
            ).let {
                it.copy(
                    detailsLoaded = includeIcon,
                    versionCode = it.versionCode.takeIf { code -> code > 0L } ?: versionCode,
                    installSource = installer,
                    iconData = cachedIcon ?: it.iconData
                )
            }
            val icon = resolved.iconData
            if (versionCode > 0L && cachedIcon == null && icon != null) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        iconCacheFile.parentFile.mkdirs()
                        val staging = Files.createTempFile(iconCacheFile.parentFile.toPath(), "icon-", ".tmp")
                        try {
                            Files.write(staging, icon)
                            Files.move(staging, iconCacheFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                        } finally {
                            Files.deleteIfExists(staging)
                        }
                    }
                }
            }
            resolved
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            fallback
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { metadataApk.delete() }
        }
    }

    private suspend fun extractApkManifestAndResources(device: AdbDevice, apkPath: String, destination: File) {
        val entries = listOf("AndroidManifest.xml", "resources.arsc")
        val script = entries.joinToString("; ") { entry ->
            "echo AFM-APK:$entry; unzip -p ${shellQuote(apkPath)} $entry 2>/dev/null | base64"
        }
        val output = runElevated(device, script, RemoteAccessMode.STANDARD, "", throwOnError = true, quiet = true)
        val contents = linkedMapOf<String, StringBuilder>()
        var currentEntry: StringBuilder? = null
        for (line in output) {
            if (line.startsWith("AFM-APK:")) {
                val name = line.removePrefix("AFM-APK:")
                currentEntry = if (name in entries) contents.getOrPut(name) { StringBuilder() } else null
            } else {
                currentEntry?.append(line.trim())
            }
        }
        require(contents["AndroidManifest.xml"]?.isNotEmpty() == true) { "APK manifest is unavailable" }
        withContext(Dispatchers.IO) {
            ZipOutputStream(destination.outputStream().buffered()).use { zip ->
                for ((name, encoded) in contents) {
                    if (encoded.isEmpty()) continue
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(java.util.Base64.getDecoder().decode(encoded.toString()))
                    zip.closeEntry()
                }
            }
        }
    }

    private suspend fun readApkMetadata(
        apkFile: File,
        packageName: String,
        includeIcon: Boolean,
        apkPath: String = "",
        apkSizeBytes: Long = 0L,
        isSystemApp: Boolean = false,
        isEnabled: Boolean = true
    ): AppInfo = withContext(Dispatchers.IO) {
        ApkFile(apkFile).use { apk ->
            apk.preferredLocale = Locale.getDefault()
            val meta = runCatching { apk.apkMeta }.getOrNull()
            val label = meta?.label?.trim()?.takeIf { it.isNotEmpty() } ?: packageName
            val iconData = if (includeIcon) {
                utils.ApkInspector.extractBestIcon(apk)
            } else {
                null
            }
            AppInfo(
                packageName = packageName,
                label = label,
                iconData = iconData,
                versionName = meta?.versionName.orEmpty(),
                versionCode = meta?.versionCode ?: 0L,
                isSystemApp = isSystemApp,
                isEnabled = isEnabled,
                apkSizeBytes = apkSizeBytes,
                apkPath = apkPath,
                minSdkVersion = meta?.minSdkVersion.orEmpty(),
                targetSdkVersion = meta?.targetSdkVersion.orEmpty(),
                requestedPermissions = meta?.usesPermissions?.distinct()?.sorted()
            )
        }
    }

    private fun appIconCacheDir(): File =
        File(System.getProperty("user.home"), ".adbfilemanager/app-icons")

    suspend fun installLocalPackage(
        localFile: File,
        onProgress: (Int) -> Unit = {}
    ): String {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        require(localFile.isFile) { "APK file does not exist: ${localFile.absolutePath}" }
        val ext = localFile.extension.lowercase()
        if (ext == "apk") {
            val remoteStage = "$REMOTE_STAGE_DIRECTORY/afm-install-${UUID.randomUUID()}.apk"
            try {
                if (windowsPushWorkaroundEnabled) {
                    pushFileFromWindows(device, localFile, remoteStage, progressCallback = AdbTransferProgress { onProgress(it) })
                } else {
                    adb.pushWithProgress(device, localFile.absolutePath, remoteStage) { onProgress(it) }.collect { }
                }
                val output = adb.shell(device, "pm", "install", "-r", "-t", shellQuote(remoteStage), throwOnError = true)
                return output.joinToString("\n")
            } finally {
                withContext(NonCancellable) {
                    runCatching { adb.shell(device, "rm", "-f", "--", shellQuote(remoteStage), throwOnError = false) }
                }
            }
        }

        require(ext in setOf("apks", "xapk")) { "Unsupported APK package: ${localFile.name}" }
        // Split APK (.apks / .xapk) via pm install-create / install-write / install-commit
        val tempDir = withContext(Dispatchers.IO) { Files.createTempDirectory("afm-split-").toFile() }
        val remoteFiles = mutableListOf<String>()
        var sessionId: String? = null
        try {
            val abis = adb.shellQuiet(device, "getprop", "ro.product.cpu.abilist")
                .firstOrNull().orEmpty().split(',').filter(String::isNotBlank)
            val density = adb.shellQuiet(device, "wm", "density").asReversed()
                .firstNotNullOfOrNull { it.substringAfter(':', "").trim().toIntOrNull() }
            val language = adb.shellQuiet(device, "getprop", "persist.sys.locale").firstOrNull()?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: adb.shellQuiet(device, "getprop", "ro.product.locale").firstOrNull()?.trim().orEmpty()
            val extractedApks = withContext(Dispatchers.IO) {
                val list = mutableListOf<File>()
                java.util.zip.ZipFile(localFile).use { zip ->
                    val entries = zip.entries().asSequence()
                        .filter { !it.isDirectory && it.name.endsWith(".apk", ignoreCase = true) }
                        .associateBy { it.name }
                    utils.selectApkBundleEntries(entries.keys.toList(), abis, density, language)
                        .forEachIndexed { idx, name ->
                            val entry = entries.getValue(name)
                            val outFile = File(tempDir, "split_$idx.apk")
                            zip.getInputStream(entry).use { input ->
                                outFile.outputStream().use { output -> input.copyTo(output) }
                            }
                            list += outFile
                        }
                }
                list
            }
            require(extractedApks.isNotEmpty()) { "No .apk files found in ${localFile.name}" }
            val createOut = adb.shell(device, "pm", "install-create", "-r", "-t", throwOnError = true)
                .joinToString("\n")
            sessionId = Regex("""\[(\d+)]""").find(createOut)?.groupValues?.get(1)
                ?: throw AdbException("Unable to create install session: $createOut")

            val totalBytes = extractedApks.sumOf { it.length() }.coerceAtLeast(1L)
            var uploadedBytes = 0L
            extractedApks.forEachIndexed { idx, apkPart ->
                val remotePart = "$REMOTE_STAGE_DIRECTORY/afm-split-${UUID.randomUUID()}-$idx.apk"
                remoteFiles += remotePart
                adb.pushWithProgress(device, apkPart.absolutePath, remotePart) { pct ->
                    onProgress(((uploadedBytes + apkPart.length() * pct / 100L) * 100 / totalBytes).toInt().coerceIn(0, 99))
                }.collect { }
                uploadedBytes += apkPart.length()
                adb.shell(
                    device,
                    "pm", "install-write", "-S", apkPart.length().toString(),
                    sessionId, "part_$idx.apk", shellQuote(remotePart),
                    throwOnError = true
                )
            }
            val commitOut = adb.shell(device, "pm", "install-commit", sessionId, throwOnError = true)
            onProgress(100)
            sessionId = null
            return commitOut.joinToString("\n")
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                tempDir.deleteRecursively()
                sessionId?.let { sid ->
                    runCatching { adb.shell(device, "pm", "install-abandon", sid, throwOnError = false) }
                }
                remoteFiles.forEach { path ->
                    runCatching { adb.shell(device, "rm", "-f", "--", shellQuote(path), throwOnError = false) }
                }
            }
        }
    }

    suspend fun getAppApkPath(packageName: String): String? {
        require(packageName.isNotBlank()) { "Package name must not be blank" }
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val result = adb.shell(device, "pm", "path", packageName, throwOnError = false)
        return result.firstOrNull()?.removePrefix("package:")?.trim()
    }

    suspend fun uninstallApp(packageName: String) {
        require(packageName.isNotBlank()) { "Package name must not be blank" }
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        adb.shell(device, "pm", "uninstall", packageName, throwOnError = true)
    }

    suspend fun backupApk(
        packageName: String,
        destinationPath: String,
        onProgress: (Int) -> Unit = {}
    ) {
        require(packageName.isNotBlank()) { "Package name must not be blank" }
        require(destinationPath.isNotBlank()) { "Backup destination must not be blank" }
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val apkPath = getAppApkPath(packageName)
            ?: throw IllegalStateException("APK path not found for $packageName")
        withContext(Dispatchers.IO) {
            File(destinationPath).parentFile?.mkdirs()
        }
        adb.pullWithProgress(device, apkPath, destinationPath) { onProgress(it) }.collect { }
    }

    // ── Advanced App Actions ────────────────────────────────────────

    suspend fun launchApp(packageName: String) {
        require(packageName.isNotBlank()) { "Package name must not be blank" }
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        adb.shell(device, "monkey", "-p", shellQuote(packageName), "-c", "android.intent.category.LAUNCHER", "1", throwOnError = false)
    }

    suspend fun forceStopApp(packageName: String) {
        require(packageName.isNotBlank()) { "Package name must not be blank" }
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        adb.shell(device, "am", "force-stop", shellQuote(packageName), throwOnError = true)
    }

    suspend fun clearAppData(packageName: String) {
        require(packageName.isNotBlank()) { "Package name must not be blank" }
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        adb.shell(device, "pm", "clear", shellQuote(packageName), throwOnError = true)
    }

    suspend fun setAppEnabled(packageName: String, enabled: Boolean) {
        require(packageName.isNotBlank()) { "Package name must not be blank" }
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val action = if (enabled) "enable" else "disable-user"
        adb.shell(device, "pm", action, shellQuote(packageName), throwOnError = true)
    }

    // ── Device Info & Reboot ────────────────────────────────────────

    suspend fun rebootDevice(mode: model.RebootMode) {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        if (mode.commandArg != null) {
            adb.shell(device, "reboot", mode.commandArg, throwOnError = false)
        } else {
            adb.shell(device, "reboot", throwOnError = false)
        }
    }

    suspend fun getDeviceDetailedInfo(): model.DeviceDetailedInfo {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()

        // 1. Get properties
        val propLines = adb.shell(device, "getprop", throwOnError = false)
        val props = mutableMapOf<String, String>()
        val propRegex = Regex("""\[(.*?)\]:\s*\[(.*?)\]""")
        propLines.forEach { line ->
            propRegex.find(line)?.let { match ->
                props[match.groupValues[1]] = match.groupValues[2]
            }
        }

        val modelName = props["ro.product.model"] ?: ""
        val manufacturer = props["ro.product.manufacturer"] ?: ""
        val brand = props["ro.product.brand"] ?: ""
        val deviceName = props["ro.product.name"] ?: ""
        val androidVersion = props["ro.build.version.release"] ?: ""
        val sdkInt = props["ro.build.version.sdk"]?.toIntOrNull() ?: 0
        val abi = props["ro.product.cpu.abi"] ?: ""

        // 2. Screen size & density
        val sizeLines = adb.shell(device, "wm", "size", throwOnError = false)
        val screenSize = sizeLines.firstOrNull()?.substringAfter("Physical size:")?.trim()
            ?: sizeLines.firstOrNull()?.substringAfter("size:")?.trim() ?: ""
        val densityLines = adb.shell(device, "wm", "density", throwOnError = false)
        val density = densityLines.firstOrNull()?.substringAfter("Physical density:")?.trim()
            ?: densityLines.firstOrNull()?.substringAfter("density:")?.trim() ?: ""

        // 3. Battery info
        val batteryLines = adb.shell(device, "dumpsys", "battery", throwOnError = false)
        var level = -1
        var scale = 100
        var tempRaw = 0
        var voltage = 0
        var statusStr = "未充电"
        var powerSource = "电池供电"
        var healthStr = "良好"

        batteryLines.forEach { rawLine ->
            val line = rawLine.trim()
            when {
                line.startsWith("level:") -> level = line.substringAfter("level:").trim().toIntOrNull() ?: -1
                line.startsWith("scale:") -> scale = line.substringAfter("scale:").trim().toIntOrNull() ?: 100
                line.startsWith("temperature:") -> tempRaw = line.substringAfter("temperature:").trim().toIntOrNull() ?: 0
                line.startsWith("voltage:") -> voltage = line.substringAfter("voltage:").trim().toIntOrNull() ?: 0
                line.startsWith("AC powered: true") -> powerSource = "交流电源 (AC)"
                line.startsWith("USB powered: true") -> powerSource = "USB 供电"
                line.startsWith("Wireless powered: true") -> powerSource = "无线充电"
                line.startsWith("status:") -> {
                    statusStr = when (line.substringAfter("status:").trim()) {
                        "2" -> "充电中"
                        "3" -> "放电中"
                        "4" -> "未充电"
                        "5" -> "已充满"
                        else -> "正常"
                    }
                }
                line.startsWith("health:") -> {
                    healthStr = when (line.substringAfter("health:").trim()) {
                        "2" -> "良好 (Good)"
                        "3" -> "过热 (Overheat)"
                        "4" -> "损坏 (Dead)"
                        "5" -> "过压 (Over voltage)"
                        "6" -> "故障 (Failure)"
                        "7" -> "过冷 (Cold)"
                        else -> "正常"
                    }
                }
            }
        }
        val batteryInfo = model.BatteryInfo(
            level = level,
            scale = scale,
            temperature = tempRaw / 10f,
            voltage = voltage,
            health = healthStr,
            status = statusStr,
            powerSource = powerSource
        )

        // 4. Storage info from df /data
        val dfLines = adb.shell(device, "df", "-k", "/data", throwOnError = false)
        var totalBytes = 0L
        var usedBytes = 0L
        var freeBytes = 0L
        if (dfLines.size >= 2) {
            val dataLine = dfLines[1].trim().split(Regex("""\s+"""))
            if (dataLine.size >= 4) {
                val totalKb = dataLine[1].toLongOrNull() ?: 0L
                val usedKb = dataLine[2].toLongOrNull() ?: 0L
                val freeKb = dataLine[3].toLongOrNull() ?: 0L
                totalBytes = totalKb * 1024L
                usedBytes = usedKb * 1024L
                freeBytes = freeKb * 1024L
            }
        }
        val storageInfo = model.StorageInfo(totalBytes = totalBytes, usedBytes = usedBytes, freeBytes = freeBytes)

        // 5. Root check
        val suCheck = adb.shell(device, "which", "su", throwOnError = false)
        val isRooted = suCheck.any { it.contains("/su") }

        return model.DeviceDetailedInfo(
            model = modelName,
            manufacturer = manufacturer,
            brand = brand,
            deviceName = deviceName,
            androidVersion = androidVersion,
            sdkInt = sdkInt,
            abi = abi,
            screenSize = screenSize,
            density = density,
            battery = batteryInfo,
            internalStorage = storageInfo,
            isRooted = isRooted
        )
    }

    // ── Screenshot ──────────────────────────────────────────────────

    suspend fun takeScreenshot(destinationPath: String) {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        if ((adb as? KadbAdb)?.screenshot(device, File(destinationPath)) == true) return
        withContext(Dispatchers.IO) {
            val file = File(destinationPath)
            file.parentFile?.mkdirs()
            file.outputStream().use { output ->
                val process = ProcessBuilder(
                    adb.getAdbPath(), "-s", device.deviceId, "exec-out", "screencap", "-p"
                ).start()
                process.inputStream.copyTo(output)
                val exitCode = process.waitFor()
                if (exitCode != 0) {
                    val err = process.errorStream.bufferedReader().readText()
                    throw AdbException("screencap failed (exit $exitCode): $err")
                }
            }
        }
    }

    fun logcatFlow(): Flow<String> {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        return adb.logcatFlow(device)
    }

    suspend fun logcatProcesses(): Map<String, String> {
        val device = currentDeviceProvider() ?: return emptyMap()
        return adb.shellQuiet(device, "ps", "-A", "-o", "PID,ARGS", throwOnError = false)
            .mapNotNull { line ->
                val fields = line.trim().split(Regex("\\s+"), limit = 2)
                val pid = fields.firstOrNull()?.takeIf { it.toLongOrNull() != null }
                val process = fields.getOrNull(1)?.substringBefore(' ')
                if (pid != null && !process.isNullOrBlank()) pid to process else null
            }.toMap()
    }

    suspend fun clearLogcat() {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        adb.shell(device, "logcat", "-c", throwOnError = false)
    }

    suspend fun readClipboardAttempt(): String? {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val strings = model.StringsManager.strings.value
        val user = adb.shell(device, "am", "get-current-user", throwOnError = true)
            .firstNotNullOfOrNull { it.trim().toIntOrNull() }?.toString() ?: "0"
        val request = UUID.randomUUID().toString().replace("-", "")
        val responseFile = "cache/$request"
        val installed = adb.shell(device, "pm", "path", "--user", user, CLIPBOARD_READER_PACKAGE, throwOnError = false)
            .any { it.startsWith("package:") }
        if (!installed) {
            val local = withContext(Dispatchers.IO) { Files.createTempFile("afm-clipboard-reader-", ".apk").toFile() }
            try {
                withContext(Dispatchers.IO) { local.writeBytes(loadClipboardReader()) }
                installLocalPackage(local)
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { local.delete() }
            }
        }
        val runAs = arrayOf("run-as", CLIPBOARD_READER_PACKAGE, "--user", user)
        try {
            adb.shell(
                device, "am", "start", "--user", user, "-n", "$CLIPBOARD_READER_PACKAGE/.ReadClipboardActivity",
                "--es", "request", request, throwOnError = true
            ).firstOrNull { it.contains("Error", ignoreCase = true) }?.let { error(it) }
            val response = kotlinx.coroutines.withTimeoutOrNull(50_000) {
                var output: String
                do {
                    output = adb.shellQuiet(device, *runAs, "cat", responseFile, throwOnError = false).firstOrNull().orEmpty()
                    if (output.startsWith("run-as:")) error(output)
                    if (output.startsWith("OK:") || output in CLIPBOARD_READER_RESULTS) break
                    kotlinx.coroutines.delay(350)
                } while (true)
                output
            } ?: error(strings.clipboardReadTimeout)
            return when (response) {
                "CANCELLED" -> null
                "UNAVAILABLE" -> error(strings.clipboardReadUnavailable)
                "TOO_LARGE" -> error(strings.clipboardTextTooLarge)
                else -> java.util.Base64.getDecoder().decode(response.removePrefix("OK:")).toString(Charsets.UTF_8)
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { adb.shell(device, "am", "force-stop", "--user", user, CLIPBOARD_READER_PACKAGE, throwOnError = false) }
                runCatching { adb.shell(device, *runAs, "rm", "-f", responseFile, throwOnError = false) }
            }
        }
    }

    suspend fun startScreenRecord(remotePath: String): Int {
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val path = shellQuote(remotePath)
        val output = transferShell(device, "screenrecord --time-limit 180 $path </dev/null >/dev/null 2>&1 & echo \$!")
        return output.firstNotNullOfOrNull { it.trim().toIntOrNull() }?.takeIf { it > 1 }
            ?: error(model.StringsManager.strings.value.screenRecordFailed)
    }

    suspend fun isScreenRecorderRunning(pid: Int, remotePath: String): Boolean {
        val device = currentDeviceProvider() ?: return false
        return adb.shell(device, "grep", "-aFq", "--", shellQuote(remotePath), "/proc/$pid/cmdline",
            "&&", "echo", "recording", throwOnError = false).any { it.trim() == "recording" }
    }

    suspend fun requestScreenRecordStop(pid: Int, remotePath: String) {
        val device = currentDeviceProvider() ?: return
        if (isScreenRecorderRunning(pid, remotePath)) adb.shell(device, "kill", "-INT", pid.toString(), throwOnError = true)
    }

    /**
     * Writes the Android system clipboard through a tiny app_process helper running as shell UID.
     * Android's `cmd clipboard` service is commonly listed but has no shell implementation.
     */
    suspend fun pushClipboard(text: String) {
        require(text.isNotBlank()) { "Clipboard text must not be blank" }
        val device = currentDeviceProvider() ?: throw AdbDeviceNotFoundException()
        val id = UUID.randomUUID().toString()
        val localHelper = File.createTempFile("afm-clipboard-helper-", ".dex")
        val localText = File.createTempFile("afm-clipboard-text-", ".txt")
        val remoteHelper = "/data/local/tmp/adb-file-manager-clipboard-$id.dex"
        val remoteText = "/data/local/tmp/adb-file-manager-clipboard-$id.txt"

        try {
            localHelper.writeBytes(clipboardHelperLoader())
            localText.writeText(text, StandardCharsets.UTF_8)
            adb.push(device, localHelper.absolutePath, remoteHelper, throwOnError = true)
            adb.push(device, localText.absolutePath, remoteText, throwOnError = true)

            val userId = adb.shell(device, "am", "get-current-user", throwOnError = true)
                .firstNotNullOfOrNull { it.trim().toIntOrNull() }
                ?: 0
            val output = adb.shell(
                device,
                "CLASSPATH=$remoteHelper",
                "app_process",
                "/system/bin",
                CLIPBOARD_HELPER_CLASS,
                remoteText,
                userId.toString(),
                throwOnError = true
            )
            if (output.none { it.trim() == CLIPBOARD_SUCCESS_MARKER }) {
                throw AdbException("设备未确认剪切板写入成功")
            }
        } finally {
            localHelper.delete()
            localText.delete()
            runCatching {
                adb.shell(device, "rm", "-f", remoteHelper, remoteText, throwOnError = false)
            }
        }
    }

    companion object {
        private const val LOCAL_STAGE_PREFIX = "afm_push_"
        private const val REMOTE_STAGE_DIRECTORY = "/data/local/tmp"
        private const val REMOTE_STAGE_PREFIX = "adb-file-manager-"
        private const val CLIPBOARD_READER_PACKAGE = "top.wkbin.filemanager.clipboard"
        private val CLIPBOARD_READER_RESULTS = setOf("CANCELLED", "UNAVAILABLE", "TOO_LARGE")

        @OptIn(ExperimentalResourceApi::class)
        private suspend fun loadClipboardReader(): ByteArray =
            java.util.Base64.getMimeDecoder().decode(Res.readBytes("files/android/clipboard-reader.apk.b64"))

        private const val CLIPBOARD_HELPER_CLASS = "top.wkbin.clipboard.ClipboardHelper"
        private const val CLIPBOARD_SUCCESS_MARKER = "CLIPBOARD_SET_OK"

        @OptIn(ExperimentalResourceApi::class)
        private suspend fun loadClipboardHelper(): ByteArray {
            val encoded = Res.readBytes("files/android/clipboard-helper.dex.b64")
                .toString(StandardCharsets.US_ASCII)
                .trim()
            return Base64.getDecoder().decode(encoded)
        }
    }
}
