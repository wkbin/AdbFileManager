package model

import data.remote.adb.AdbDevice

data class RemoteFileTransfer(
    val device: AdbDevice,
    val path: String,
    val fileName: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val accessMode: RemoteAccessMode,
    val runAsPackage: String
)
