package viewmodel

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import model.AppSettings
import model.RebootMode
import model.ScrcpyManager
import model.StringsManager
import model.TransferConflictAction
import model.stageLocalTransfer
import view.effect.FileManagerEffect
import view.state.ScrcpyPhase
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.UUID

internal fun FileManagerViewModel.loadDeviceInfo() {
    _state.update { it.copy(isDeviceInfoLoading = true) }
    deviceScope.launch(Dispatchers.IO) {
        try {
            val info = adbDevicePoller.getDeviceDetailedInfo()
            _state.update { it.copy(detailedDeviceInfo = info, isDeviceInfoLoading = false) }
        } catch (e: Exception) {
            _state.update { it.copy(isDeviceInfoLoading = false) }
            _effect.emit(FileManagerEffect.ShowErrorTips("${strings.loadDeviceInfoFailed}: ${e.message.orEmpty()}"))
        }
    }
}

internal fun FileManagerViewModel.rebootDevice(mode: RebootMode) {
    deviceScope.launch(Dispatchers.IO) {
        try {
            adbDevicePoller.rebootDevice(mode)
            _effect.emit(FileManagerEffect.ShowSuccessTips(strings.rebootRequested))
        } catch (e: Exception) {
            _effect.emit(FileManagerEffect.ShowErrorTips("${strings.rebootFailed}: ${e.message.orEmpty()}"))
        }
    }
}

internal fun FileManagerViewModel.takeScreenshot() {
    _state.update { it.copy(operationInProgress = true) }
    deviceScope.launch(Dispatchers.IO) {
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss").format(Date())
            val exportDir = AppSettings.getExportDirectory()
            val destFile = File(exportDir, "screenshot_$timestamp.png")
            adbDevicePoller.takeScreenshot(destFile.absolutePath)
            _effect.emit(FileManagerEffect.LocalFilesChanged)
            _effect.emit(FileManagerEffect.ShowSuccessTips("${strings.screenshotSaved}: ${destFile.name}"))
        } catch (e: Exception) {
            _effect.emit(FileManagerEffect.ShowErrorTips(e.message ?: strings.screenshotFailed))
        } finally {
            _state.update { it.copy(operationInProgress = false) }
        }
    }
}

internal fun FileManagerViewModel.toggleScreenRecord() {
    val device = transferDevice() ?: return
    stopScreenRecording?.let {
        it.complete(Unit)
        return
    }
    val operations = adbDevicePoller.filesFor(device)
    val stop = CompletableDeferred<Unit>()
    stopScreenRecording = stop
    _state.update { it.copy(isRecordingScreen = true) }
    val remotePath = "/data/local/tmp/afm_record_${UUID.randomUUID()}.mp4"
    screenRecordJob = viewModelScope.launch(Dispatchers.IO) {
        val strings = StringsManager.strings.value
        var pid: Int? = null
        try {
            pid = operations.startScreenRecord(remotePath)
            delay(300)
            var stopSent = false
            while (operations.isScreenRecorderRunning(pid, remotePath)) {
                if (stop.isCompleted && !stopSent) {
                    operations.requestScreenRecordStop(pid, remotePath)
                    stopSent = true
                }
                delay(350)
            }
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS").format(Date())
            val destination = File(AppSettings.getExportDirectory(), "screenrecord_$timestamp.mp4")
            val saved = stageLocalTransfer(destination, false, { TransferConflictAction.KEEP_BOTH }) { staged ->
                operations.pull(remotePath, staged.absolutePath)
                check(staged.length() > 0L) { strings.screenRecordFailed }
            }
            if (saved != null) {
                _effect.emit(FileManagerEffect.LocalFilesChanged)
                _effect.emit(FileManagerEffect.ShowSuccessTips(strings.screenRecordSaved(saved.name)))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _effect.emit(FileManagerEffect.ShowErrorTips("${strings.screenRecordFailed}: ${error.message.orEmpty()}"))
        } finally {
            withContext(NonCancellable) {
                pid?.let { runCatching { operations.requestScreenRecordStop(it, remotePath) } }
                runCatching { operations.delete(remotePath) }
                withContext(Dispatchers.Main) {
                    if (stopScreenRecording === stop) {
                        stopScreenRecording = null
                        screenRecordJob = null
                        _state.update { it.copy(isRecordingScreen = false) }
                    }
                }
            }
        }
    }
}

internal fun FileManagerViewModel.pushClipboard(text: String) {
    if (text.isBlank()) return
    clipboardReadJob?.cancel()
    _state.update {
        it.copy(
            operationInProgress = true,
            showClipboardDialog = false,
            isReadingClipboard = false,
            clipboardReadText = null
        )
    }
    deviceScope.launch(Dispatchers.IO) {
        try {
            adbDevicePoller.pushClipboard(text)
            _effect.emit(FileManagerEffect.ShowSuccessTips(strings.clipboardSent))
        } catch (e: Exception) {
            _effect.emit(FileManagerEffect.ShowErrorTips("${strings.clipboardSendFailed}: ${e.message.orEmpty()}"))
        } finally {
            _state.update { it.copy(operationInProgress = false) }
        }
    }
}

internal fun FileManagerViewModel.readClipboard() {
    val device = transferDevice() ?: return
    if (clipboardReadJob?.isActive == true) return
    val operations = adbDevicePoller.filesFor(device)
    _state.update { it.copy(isReadingClipboard = true, clipboardReadText = null) }
    clipboardReadJob = deviceScope.launch(Dispatchers.IO) {
        try {
            val content = operations.readClipboardAttempt()
            _state.update { it.copy(isReadingClipboard = false, clipboardReadText = content) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _state.update { it.copy(isReadingClipboard = false) }
            _effect.emit(FileManagerEffect.ShowErrorTips(error.message ?: StringsManager.strings.value.clipboardReadUnavailable))
        }
    }
}

internal fun FileManagerViewModel.startScreenMirror() {
    val deviceId = adbDevicePoller.currentDevice.value?.deviceId ?: run {
        deviceScope.launch {
            _effect.emit(FileManagerEffect.ShowErrorTips(strings.deviceNotConnected))
        }
        return
    }

    val customPath = AppSettings.scrcpyCustomPath.trim()
    if (customPath.isNotEmpty()) {
        if (!File(customPath).isFile) {
            deviceScope.launch {
                _effect.emit(FileManagerEffect.ShowErrorTips(strings.mirrorCustomPathInvalid))
            }
            return
        }
        try {
            ScrcpyManager.launch(customPath, deviceId)
        } catch (e: Exception) {
            deviceScope.launch {
                _effect.emit(FileManagerEffect.ShowErrorTips("${strings.mirrorLaunchFailed}: ${e.message.orEmpty()}"))
            }
        }
        return
    }

    ScrcpyManager.findCachedExecutable()?.let { cachedPath ->
        try {
            ScrcpyManager.launch(cachedPath, deviceId)
        } catch (e: Exception) {
            deviceScope.launch {
                _effect.emit(FileManagerEffect.ShowErrorTips("${strings.mirrorLaunchFailed}: ${e.message.orEmpty()}"))
            }
        }
        return
    }

    if (screenMirrorJob?.isActive == true) return

    _state.update {
        it.copy(
            showScrcpyDialog = true,
            scrcpyPhase = ScrcpyPhase.CHECKING,
            scrcpyDownloadProgress = 0f,
            scrcpyDownloadedBytes = 0L,
            scrcpyTotalBytes = 0L,
            scrcpyStatusText = strings.scrcpyChecking,
            scrcpyError = null,
            scrcpyVersion = ""
        )
    }

    screenMirrorJob = deviceScope.launch(Dispatchers.IO) {
        try {
            val status = ScrcpyManager.checkStatus()
            _state.update { it.copy(scrcpyVersion = status.version) }

            if (status.executablePath != null) {
                _state.update { it.copy(showScrcpyDialog = false) }
                ScrcpyManager.launch(status.executablePath, deviceId)
            } else {
                _state.update {
                    it.copy(
                        scrcpyPhase = ScrcpyPhase.DOWNLOADING,
                        scrcpyStatusText = "${strings.scrcpyDownloading} v${status.version}…"
                    )
                }
                val executablePath = ScrcpyManager.downloadAndExtract(
                    status = status,
                    onProgress = { progress ->
                        _state.update {
                            it.copy(
                                scrcpyDownloadProgress = progress.fraction,
                                scrcpyDownloadedBytes = progress.downloadedBytes,
                                scrcpyTotalBytes = progress.totalBytes
                            )
                        }
                    },
                    onStatusText = { text ->
                        _state.update {
                            it.copy(
                                scrcpyStatusText = text,
                                scrcpyPhase = if (text == strings.scrcpyExtracting) {
                                    ScrcpyPhase.EXTRACTING
                                } else it.scrcpyPhase
                            )
                        }
                    }
                )
                _state.update { it.copy(showScrcpyDialog = false) }
                ScrcpyManager.launch(executablePath, deviceId)
            }
        } catch (_: CancellationException) {
            // User closed the checking dialog.
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    scrcpyPhase = ScrcpyPhase.ERROR,
                    scrcpyError = e.message ?: strings.actionFailed
                )
            }
        } finally {
            screenMirrorJob = null
        }
    }
}
