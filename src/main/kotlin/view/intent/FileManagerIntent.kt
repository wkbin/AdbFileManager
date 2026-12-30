package view.intent

import model.AppListFilter
import model.Bookmark
import model.FileItem
import model.RemoteAccessMode
import model.SortType
import java.io.File

sealed class FileManagerIntent {
    data class ResetDirectory(val path: String) : FileManagerIntent()
    object NavigateUp : FileManagerIntent()
    object NavigateBackHistory : FileManagerIntent()
    object NavigateForwardHistory : FileManagerIntent()
    data class NavigateToPathIndex(val index: Int) : FileManagerIntent()
    data class SetAccessMode(val mode: RemoteAccessMode, val runAsPackage: String = "") : FileManagerIntent()
    object LoadFiles : FileManagerIntent()
    data class ImportFiles(val files: List<File>) : FileManagerIntent()
    data class DeleteFile(val fileName: String) : FileManagerIntent()
    data class RequestDeleteConfirmation(val fileName: String) : FileManagerIntent()
    object CancelDeleteConfirmation : FileManagerIntent()
    data class NavigateTo(val directoryName: String) : FileManagerIntent()
    data class ResetSortType(val type: SortType) : FileManagerIntent()
    data class ExportFile(
        val fileName: String,
        val destinationPath: String,
        val deleteRemoteAfterExport: Boolean = false
    ) : FileManagerIntent()
    data class LoadFileContent(val fileName: String, val useDetectedEncoding: Boolean = true) :
        FileManagerIntent()
    data class OpenTruncatedLargeFile(val fileName: String) : FileManagerIntent()
    object DismissLargeFilePrompt : FileManagerIntent()
    data class OpenWithSystemApp(val fileName: String) : FileManagerIntent()

    data class SaveFile(val newContent: String) : FileManagerIntent()
    object CloseEditor : FileManagerIntent()
    data class ChangeEncoding(val encoding: String) : FileManagerIntent()
    
    data class RequestRename(val file: FileItem) : FileManagerIntent()
    object DismissRenameDialog : FileManagerIntent()
    data class RenameFile(val oldName: String, val newName: String) : FileManagerIntent()
    object ShowCreateDirectoryDialog : FileManagerIntent()
    object ShowCreateFileDialog : FileManagerIntent()
    object DismissCreateDialogs : FileManagerIntent()
    data class CreateDirectory(val dirName: String) : FileManagerIntent()
    data class CreateFile(val fileName: String, val content: String) : FileManagerIntent()

    object RequestBookmarkMenu : FileManagerIntent()
    object DismissBookmarkMenu : FileManagerIntent()
    object RequestAddBookmarkDialog : FileManagerIntent()
    object DismissAddBookmarkDialog : FileManagerIntent()
    data class AddBookmark(val name: String, val deviceOnly: Boolean = false) : FileManagerIntent()
    data class RemoveBookmark(val bookmark: Bookmark) : FileManagerIntent()
    data class NavigateToBookmark(val bookmark: Bookmark) : FileManagerIntent()
    
    data class RequestChangePermissions(val file: FileItem) : FileManagerIntent()
    object DismissChangePermissionsDialog : FileManagerIntent()
    data class ChangePermissions(val fileName: String, val permissions: String) : FileManagerIntent()
    
    data class StartTransfer(val fileName: String) : FileManagerIntent()
    object EndTransfer : FileManagerIntent()

    data class InstallApk(val fileName: String) : FileManagerIntent()

    data class RequestCopy(val file: FileItem) : FileManagerIntent()
    data class RequestMove(val file: FileItem) : FileManagerIntent()
    object DismissCopyMoveDialog : FileManagerIntent()
    data class CopyFile(val fileName: String, val destPath: String) : FileManagerIntent()
    data class MoveFile(val fileName: String, val destPath: String) : FileManagerIntent()

    object ToggleSelectionMode : FileManagerIntent()
    data class ToggleFileSelection(val fileName: String) : FileManagerIntent()
    data class SelectFilesWithMode(val fileNames: Set<String>, val toggleSingle: Boolean = false) : FileManagerIntent()
    object SelectAllFiles : FileManagerIntent()
    object ClearFileSelection : FileManagerIntent()
    object RequestBatchDeleteConfirmation : FileManagerIntent()
    object CancelBatchDeleteConfirmation : FileManagerIntent()
    object BatchDeleteFiles : FileManagerIntent()
    data class BatchExportFiles(val destinationPath: String) : FileManagerIntent()
    data class BatchMoveToLocal(val destinationPath: String) : FileManagerIntent()
    data class BatchCopyTo(val destinationPath: String) : FileManagerIntent()
    data class BatchMoveTo(val destinationPath: String) : FileManagerIntent()

    // App management
    object ShowAppManager : FileManagerIntent()
    object DismissAppManager : FileManagerIntent()
    data class ChangeAppListFilter(val filter: AppListFilter) : FileManagerIntent()
    data class LoadAppDetails(val packageName: String) : FileManagerIntent()
    data class UninstallApp(val packageName: String) : FileManagerIntent()
    data class BatchUninstallApps(val packageNames: List<String>) : FileManagerIntent()
    data class BackupApk(val packageName: String, val destinationPath: String) : FileManagerIntent()
    data class BatchBackupApks(val packageNames: List<String>, val destinationDirectory: String) : FileManagerIntent()
    data class LaunchApp(val packageName: String) : FileManagerIntent()
    data class ForceStopApp(val packageName: String) : FileManagerIntent()
    data class ClearAppData(val packageName: String) : FileManagerIntent()
    data class SetAppEnabled(val packageName: String, val enabled: Boolean) : FileManagerIntent()
    data class InspectLocalApk(val file: File) : FileManagerIntent()
    data class InspectRemoteApk(val fileName: String) : FileManagerIntent()
    object DismissApkPreview : FileManagerIntent()
    data class InstallLocalApk(val file: File) : FileManagerIntent()

    // Device info & reboot
    object ShowDeviceInfo : FileManagerIntent()
    object DismissDeviceInfo : FileManagerIntent()
    object RefreshDeviceInfo : FileManagerIntent()
    data class RebootDevice(val mode: model.RebootMode) : FileManagerIntent()

    // Screenshot & Screen Record & Logcat
    object TakeScreenshot : FileManagerIntent()
    object ToggleScreenRecord : FileManagerIntent()
    object ShowLogcat : FileManagerIntent()
    object DismissLogcat : FileManagerIntent()

    // Clipboard
    object ShowClipboardDialog : FileManagerIntent()
    object DismissClipboardDialog : FileManagerIntent()
    data class PushClipboard(val text: String) : FileManagerIntent()
    object ReadClipboard : FileManagerIntent()

    object ClearHighlightedFile : FileManagerIntent()

    // Image & Archive preview
    data class PreviewImage(val fileName: String) : FileManagerIntent()
    object DismissImagePreview : FileManagerIntent()
    data class PreviewArchive(val fileName: String) : FileManagerIntent()
    object DismissArchivePreview : FileManagerIntent()
    data class ExtractArchiveEntry(val entryName: String) : FileManagerIntent()

    // Transfer queue
    data class CancelTransferTask(val taskId: String) : FileManagerIntent()
    data class RetryTransferTask(val taskId: String) : FileManagerIntent()
    object ClearFinishedTransfers : FileManagerIntent()
    object ToggleTransferQueueExpanded : FileManagerIntent()

    // Search
    object ShowSearchDialog : FileManagerIntent()
    object DismissSearchDialog : FileManagerIntent()
    data class SearchRecursive(val query: String) : FileManagerIntent()
    data class NavigateToFileLocation(val fullPath: String) : FileManagerIntent()

    // Scrcpy screen mirroring
    object StartScreenMirror : FileManagerIntent()
    object DismissScrcpyDialog : FileManagerIntent()
    object RetryScrcpy : FileManagerIntent()

    // SQLite preview, Thumbnail Grid & Folder Sync
    data class PreviewSqlite(val fileName: String) : FileManagerIntent()
    object DismissSqlitePreview : FileManagerIntent()
    data class PreviewHex(val fileName: String) : FileManagerIntent()
    object DismissHexPreview : FileManagerIntent()
    object ToggleGridViewMode : FileManagerIntent()
    object ShowFolderSync : FileManagerIntent()
    object DismissFolderSync : FileManagerIntent()
}
