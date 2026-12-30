package model

interface Strings {
    val appTitle: String
    fun appVersion(version: String): String
    val appDescription: String
    val appChecking: String
    val appCheckUpdate: String
    val appViewOnGithub: String
    val appClose: String
    val appLater: String
    val appUpdateNow: String
    val appNewVersion: String
    fun appNewVersionDetail(version: String): String
    val appUpdateContent: String
    val appDontPromptAgain: String

    val navRoot: String
    val navBack: String
    val navGoBack: String

    val fileDeleteConfirm: String
    fun fileDeleteMessage(fileName: String): String
    val fileDelete: String
    val fileCancel: String
    val fileSave: String
    val fileRename: String
    val fileCopy: String
    val fileMove: String
    val fileDragToCopy: String
    val fileCopyTo: String
    val fileMoveTo: String
    val copySuccess: String
    fun copyFailed(error: String): String
    val moveSuccess: String
    fun moveFailed(error: String): String
    val destinationPath: String
    val fileImportSuccess: String
    fun fileImportFailed(error: String): String
    fun fileExportFailed(error: String): String
    val fileDeleteSuccess: String
    fun fileDeleteFailed(error: String): String
    val fileSaveSuccess: String
    fun fileSaveFailed(error: String): String
    val fileDownload: String
    val fileInstallApk: String
    val apkInstallSuccess: String
    fun apkInstallFailed(error: String): String
    val fileEdit: String
    val fileNewFolder: String
    val fileNewFile: String
    val fileFolderName: String
    val fileFolderNameInput: String
    val fileFolderNameErrorInvalid: String
    val fileName: String
    val fileNameInput: String
    val fileContent: String
    val fileContentInput: String
    val fileCreate: String
    val fileNameEmptyError: String
    val fileNameInvalidError: String
    val fileLink: String
    val fileLinkDirectory: String
    val fileDirectory: String
    val fileModified: String
    fun fileCharactersLines(chars: Int, lines: Int): String

    val changePermissions: String
    val permissionChangeSuccess: String
    fun permissionChangeFailed(error: String): String
    fun permissionCurrent(permissions: String): String
    val permissionUseOctal: String
    val permissionOctalLabel: String
    val permissionOwner: String
    val permissionGroup: String
    val permissionOther: String
    val permissionRead: String
    val permissionWrite: String
    val permissionExecute: String

    val addBookmark: String
    val removeBookmark: String
    val bookmark: String
    fun bookmarkPath(currentPath: String): String
    val bookmarkNameLabel: String
    val bookmarkGlobalScope: String
    val bookmarkDeviceScope: String
    val bookmarkConfirm: String
    val bookmarkCancel: String
    val bookmarkEmpty: String
    val bookmarkAddCurrentPath: String
    val bookmarkAddedSuccess: String
    fun bookmarkAddedFailed(error: String): String
    val bookmarkRemovedSuccess: String
    fun bookmarkRemovedFailed(error: String): String
    val folderCreatedSuccess: String
    fun folderCreatedFailed(error: String): String
    val fileCreatedSuccess: String
    fun fileCreatedFailed(error: String): String
    val renameSuccess: String
    fun renameFailed(error: String): String

    val editorTitle: String
    fun editorTitleWithName(name: String): String
    val editorFileEditor: String
    fun editorEncoding(encoding: String): String
    val editorEncodingLabel: String
    val editorClose: String
    val editorFileContent: String
    val editorModified: String
    val editorCharactersLines: String
    fun editorPosition(line: Int, column: Int, lines: Int, characters: Int): String
    val editorUndo: String
    val editorRedo: String
    val editorFind: String
    val editorFindNext: String
    val editorReplace: String
    val editorReplaceWith: String
    val editorReplaceAll: String
    val editorNoMatch: String
    val editorCloseFind: String
    val editorDiscardTitle: String
    val editorDiscardMessage: String
    val editorDiscard: String
    val editorContinueEditing: String
    fun editorUnsupportedEncoding(encoding: String): String
    fun editorReloadEncodingFailed(encoding: String, error: String): String
    fun editorSavedAsUtf8(originalEncoding: String): String

    val sortTitle: String
    val sortTypeFolderFirst: String
    val sortTypeFileFirst: String
    val sortNameAZ: String
    val sortDateOldest: String
    val sortDateNewest: String
    val sortSizeSmallest: String
    val sortSizeLargest: String

    val pathEdit: String
    val pathInput: String
    val pathInputPlaceholder: String
    fun pathInvalid(path: String): String
    val pathAlreadyRoot: String
    val pathInvalidIndex: String
    val pathCollapse: String

    val searchTitle: String
    val searchPlaceholder: String

    val errorTitle: String
    val errorEmptyDirectory: String
    val errorNoFiles: String
    val errorLoading: String

    val permissionDenied: String
    val permissionInvalid: String

    fun terminalCommandFailed(exitCode: Int, msg: String): String
    val terminalTitle: String
    val terminalOpen: String
    val terminalHint: String
    val terminalCommand: String
    val terminalPlaceholder: String
    val terminalRun: String
    val terminalClear: String
    val terminalClose: String
    val terminalNew: String
    val terminalFilesTab: String
    val panelLeft: String
    val panelRight: String
    val panelCopyToOther: String
    val panelMoveToOther: String
    val localCopyToAndroid: String
    val localDirectoryReadOnly: String
    val localPaneCollapse: String
    val localPaneExpand: String
    fun localDirectoryNotFound(path: String): String
    fun localDestinationNotDirectory(path: String): String
    fun localDirectoryNotWritable(path: String): String

    fun adbPermissionSet(path: String): String
    fun adbPermissionError(msg: String): String

    val aboutTitle: String
    val aboutDescription: String
    val aboutViewOnGithub: String
    val aboutCheckUpdate: String
    val aboutChecking: String
    val aboutClose: String

    val themeFollowSystem: String
    val themeLight: String
    val themeDark: String
    val themeToggle: String
    val languageToggle: String
    val deviceToggle: String

    val languageChinese: String
    val languageEnglish: String

    val deviceNotConnected: String
    val deviceSelectMethod: String

    val windowMinimize: String
    val windowMaximize: String
    val windowRestore: String
    val windowClose: String

    val deviceConnectUSB: String
    val deviceConnectWireless: String
    val deviceUSBGuide: String
    val deviceWirelessGuide: String
    val deviceRefresh: String
    val kadbWirelessTitle: String
    val kadbWirelessDescription: String
    val deviceConnectionFailed: String
    val deviceWirelessAutoPort: String
    val deviceConnect: String
    
    fun deviceUSBGuideStep1(): String
    fun deviceUSBGuideStep2(): String
    fun deviceUSBGuideStep3(): String
    fun deviceUSBGuideStep4(): String
    fun deviceWirelessGuideStep1(): String
    fun deviceWirelessGuideStep2(): String
    fun deviceWirelessGuideStep3(): String
    fun deviceWirelessGuideStep4(): String
    val deviceWirelessGuideIP: String
    val deviceWirelessGuidePort: String
    val deviceWirelessGuidePairPort: String
    val deviceWirelessGuidePairCode: String
    val deviceWirelessManual: String
    val deviceWirelessQr: String
    val deviceWirelessQrInstructions: String
    val deviceWirelessQrWaiting: String
    val deviceWirelessQrPairing: String
    val deviceWirelessQrConnecting: String
    val deviceWirelessQrScanFailed: String
    val deviceWirelessQrPairFailed: String
    val deviceWirelessQrConnectFailed: String
    val deviceWirelessQrRetry: String
    
    val transferFile: String
    val transferPreparing: String
    val transferComplete: String
    fun transferProgress(bytesTransferred: Long, totalBytes: Long): String
    fun transferInProgress(percent: Int): String
    fun transferQueuePending(count: Int): String
    fun transferQueueSummary(total: Int, failed: Int): String
    fun transferQueueTitle(total: Int): String
    val transferQueueClear: String
    val transferStatusQueued: String
    val transferStatusFailed: String
    val transferStatusCancelled: String
    val transferRetry: String
    val transferConflictTitle: String
    val transferConflictReplaceFolder: String
    val transferConflictApplyToRemaining: String
    val transferConflictSkip: String
    val transferConflictReplace: String
    val transferConflictKeepBoth: String
    fun transferDevice(deviceId: String): String
    fun transferSkipped(count: Int): String

    // Common & Selection
    val commonRefresh: String
    val commonMultiSelect: String
    val commonExitMultiSelect: String
    fun commonSelectedCount(count: Int): String
    val commonSelectAll: String
    val commonDeselectAll: String
    val commonExport: String
    val commonExit: String
    val commonMoreActions: String
    val commonClear: String
    val commonConfirm: String
    val commonPreviewImage: String
    val commonPreviewArchive: String
    val commonOpenWithSystem: String
    val commonOpenInExplorer: String
    val batchDeleteTitle: String
    fun batchDeleteMessage(count: Int): String

    // Local Pane
    val localDisks: String
    val localOpenPath: String
    val localSearchPlaceholder: String
    val localQuickFolders: String
    val localHome: String
    val localDesktop: String
    val localDownloads: String
    val localDocuments: String
    val localSort: String

    // Settings
    val settingsTitle: String
    val settingsAdbSection: String
    val settingsAdbSectionDesc: String
    fun settingsAdbBundledDesc(path: String): String
    val settingsAdbCustomDesc: String
    val settingsAdbSystemDesc: String
    val settingsAdbCustomLabel: String
    val settingsAdbCustomPlaceholder: String
    val settingsBrowse: String
    val settingsTestAdb: String
    val settingsTestPassed: String
    val settingsTestFailed: String
    val settingsGeneralSection: String
    val settingsDefaultExportDir: String
    val settingsChange: String
    val settingsShowHidden: String
    val settingsShowHiddenDesc: String
    val settingsDefaultSort: String
    val settingsDefaultSortDesc: String
    val settingsScrcpySection: String
    val settingsScrcpyDesc: String
    val settingsScrcpyBitrate: String
    val settingsScrcpyMaxFps: String
    val settingsScrcpyTurnOff: String
    val settingsScrcpyStayAwake: String
    val settingsScrcpyCustomPath: String
    val settingsScrcpyRedownload: String
    val settingsResetDefaults: String
    val settingsSave: String
    val adbModeBundled: String
    val adbModeCustom: String
    val adbModeSystem: String

    // App Manager & APK Inspector
    val appManagerTitle: String
    val appManagerSearch: String
    val appManagerEmpty: String
    val appManagerNoMatch: String
    val appManagerLoadingInfo: String
    val appManagerFilterThirdParty: String
    val appManagerFilterSystem: String
    val appManagerFilterDisabled: String
    val appManagerFilterAll: String
    val appManagerInstallApk: String
    val appManagerBatchBackup: String
    val appManagerBatchUninstall: String
    val appManagerLaunch: String
    val appManagerBackupApk: String
    val appManagerForceStop: String
    val appManagerClearData: String
    val appManagerFreeze: String
    val appManagerUnfreeze: String
    val appManagerUninstall: String
    fun appManagerUninstallConfirm(label: String, packageName: String): String
    fun appManagerClearDataConfirm(label: String): String
    val apkInspectTitle: String
    val apkPackageName: String
    val apkVersion: String
    val apkSdk: String
    val apkPermissions: String
    val apkInstallNow: String

    // Access Mode & Quick Paths
    val accessModeStandard: String
    val accessModeRoot: String
    val accessModeRunAs: String
    val runAsPackageLabel: String
    val quickPathsTitle: String
    val navForward: String

    // Logcat, Screen Record, Clipboard
    val logcatTitle: String
    val logcatFilterPlaceholder: String
    val logcatPause: String
    val logcatResume: String
    val logcatExport: String
    val screenRecordStart: String
    val screenRecordStop: String
    fun screenRecordSaved(name: String): String
    val clipboardTitle: String
    val clipboardPrompt: String
    val clipboardPlaceholder: String
    val clipboardSend: String
    val clipboardRead: String
    val clipboardReadUnavailable: String

    // Editor & Archive Preview
    val editorLargeFileTitle: String
    fun editorLargeFileMessage(size: String): String
    val editorOpenTruncated: String
    val editorFormatCode: String
    val appManagerDetails: String
    val appManagerApkSize: String
    val appManagerInstallSource: String
    val appManagerUnknown: String
    val apkSplitEntries: String
    val apkPermissionsAdded: String
    val apkPermissionsRemoved: String
    val apkInspectFailed: String
    val androidPackageFilter: String
    val androidBundleFilter: String
    val clipboardConfirmOnDevice: String
    val clipboardReadTimeout: String
    val clipboardTextTooLarge: String
    val transferConcurrency: String
    val screenRecordFailed: String
    val prepareExternalDrag: String
    val externalDragReady: String
    val toolbarDeviceInfo: String
    val toolbarMirror: String
    val toolbarApps: String
    val toolbarScreenshot: String
    val toolbarClipboard: String
    val apkSaveTitle: String
    val backupDirectoryTitle: String
    val apkSelectTitle: String
    val actionFailed: String
    val clipboardSent: String
    val clipboardSendFailed: String
    val imagePreviewFailed: String
    val archiveReadFailed: String
    val archiveExtracted: String
    val archiveExtractFailed: String
    val searchFailed: String
    val loadDeviceInfoFailed: String
    val rebootFailed: String
    val rebootRequested: String
    val appLaunchSent: String
    val appLaunchFailed: String
    val appStopped: String
    val appStopFailed: String
    val appDataCleared: String
    val appClearFailed: String
    val appEnabled: String
    val appDisabled: String
    val appUninstalled: String
    val appUninstallFailed: String
    val mirrorCustomPathInvalid: String
    val mirrorLaunchFailed: String
    val scrcpyChecking: String
    val scrcpyConnecting: String
    val scrcpyDownloading: String
    val scrcpyExtracting: String
    val scrcpyReady: String
    val screenshotSaved: String
    val screenshotFailed: String
    val deletedItems: String
    val movedItems: String
    val copiedItems: String
    val failedItems: String
    val preparingAdb: String
    val editorMinifyCode: String
    val logcatProcessFilter: String
    val logcatAutoScroll: String
    val searchRecursivePlaceholder: String
    val archiveParent: String
    val selectExportDirectory: String
    fun editorFormatFailed(error: String): String
    val editorGoToLine: String
    val editorLineNumberLabel: String
    fun archiveTitle(name: String): String
    fun archiveEntryCount(count: Int): String
    val archiveExtractFile: String

    // Device Info & Search
    val deviceInfoTitle: String
    val deviceInfoSpecs: String
    val deviceInfoPower: String
    val rebootNormal: String
    val rebootRecovery: String
    val rebootBootloader: String
    val searchScopeCurrent: String
    val searchScopeRecursive: String
    val searchFilterAll: String
    fun searchResultCount(count: Int): String
    val searchEmptyPrompt: String
    val searchRecursiveRunning: String
    val searchNoMatches: String
    val sortNameZA: String

    // Wireless LAN Discovery & Device Alias
    val wirelessDiscoveredTitle: String
    val wirelessDiscoveredEmpty: String
    val wirelessConnectAction: String
    val deviceRenameAlias: String
    val deviceAliasPlaceholder: String

    // Desktop UX: Trash, Context Menu, Split Pane
    val localDeleteToTrash: String
    val localDeletePermanently: String
    val localDeleteTitle: String
    fun localDeleteTrashConfirm(name: String): String
    fun localDeletePermanentConfirm(name: String): String
    fun localDeleteBatchConfirm(count: Int, toTrash: Boolean): String
    val localTrashMoved: String
    val localResetSplitRatio: String

    // Docked Logcat, Custom Snippets & Multi-Device Broadcast
    val dockedLogcatTab: String
    val terminalAddSnippet: String
    val terminalSnippetPlaceholder: String
    val terminalRemoveSnippet: String
    val multiDeviceBroadcast: String
    val multiDeviceTargetDevices: String
    val multiDeviceSelectAll: String
    val multiDeviceShellTab: String
    val multiDeviceApkTab: String
    val multiDeviceCommandPlaceholder: String
    val multiDeviceRunCommand: String
    val multiDeviceChooseApkAndInstall: String
    val multiDeviceRunning: String
    fun multiDeviceSummary(success: Int, failed: Int): String

    // Thumbnails, SQLite Viewer & Folder Sync
    val viewModeList: String
    val viewModeGrid: String
    val commonPreviewSqlite: String
    fun sqliteTitle(name: String): String
    val sqliteTables: String
    val sqliteNoTables: String
    fun sqliteRowCount(count: Int): String
    val sqlitePrevPage: String
    val sqliteNextPage: String
    val sqliteReadFailed: String
    val folderSyncTitle: String
    val folderSyncButton: String
    val folderSyncScanning: String
    val folderSyncModeLabel: String
    val folderSyncModeTwoWay: String
    val folderSyncModeUploadOnly: String
    val folderSyncModeDownloadOnly: String
    val folderSyncUpload: String
    val folderSyncDownload: String
    val folderSyncSame: String
    val folderSyncExecute: String
    val folderSyncNoDiff: String
    fun folderSyncQueued(count: Int): String
    fun folderSyncSummary(uploads: Int, downloads: Int): String

    // Additional Polish: Cache, SQLite enhancements & Multi-Device File Push
    val settingsThumbnailCache: String
    fun settingsThumbnailCacheDesc(sizeText: String, fileCount: Int): String
    val settingsClearThumbnailCache: String
    val sqliteSearchPlaceholder: String
    val sqliteShowSchema: String
    val sqliteExportCsv: String
    fun sqliteCsvExported(path: String): String
    val sqliteCellDetail: String
    val multiDevicePushTab: String
    val multiDeviceRemoteDestLabel: String
    val multiDeviceChooseFileAndPush: String
    val multiDeviceChooseFolderAndPush: String
    fun logcatExportedInline(path: String): String

    // Final Closeout: Hex Viewer, Local parity, FolderSync Mirror, Broadcast Snippets
    val commonPreviewHex: String
    fun hexPreviewTitle(name: String): String
    fun hexPreviewSummary(bytes: Int, truncated: Boolean): String
    val hexPreviewEmpty: String
    val hexPreviewCopyHex: String
    val localNewFile: String
    val folderSyncRescan: String
    val folderSyncModeMirrorUpload: String
    val folderSyncModeMirrorDownload: String
    val folderSyncDeleteRemote: String
    val folderSyncDeleteLocal: String
    val folderSyncDepthLabel: String
    fun folderSyncSummaryAll(uploads: Int, downloads: Int, deletes: Int): String
    val multiDeviceSnippets: String

    // Pending devices, localized wireless errors, Device Info dashboard & Local pane feedback
    fun devicePendingUnauthorized(deviceId: String): String
    fun devicePendingOffline(deviceId: String): String
    val wirelessPairFieldsIncomplete: String
    val wirelessInvalidIp: String
    val wirelessPortNotFound: String
    val wirelessInvalidPairPort: String
    val wirelessInvalidPairCode: String
    val runAsPackageRequired: String
    val clipboardWriteUnconfirmed: String

    val deviceInfoLoading: String
    val deviceRooted: String
    val deviceUnrooted: String
    val deviceModelLabel: String
    val deviceBrandLabel: String
    val deviceOsLabel: String
    val deviceAbiLabel: String
    val deviceScreenSizeLabel: String
    val deviceScreenDensityLabel: String
    val batterySectionTitle: String
    val batteryStatusLabel: String
    val batteryPowerSourceLabel: String
    val batteryTempLabel: String
    val batteryVoltageHealthLabel: String
    val batteryStatusCharging: String
    val batteryStatusDischarging: String
    val batteryStatusNotCharging: String
    val batteryStatusFull: String
    val batteryStatusNormal: String
    val batterySourceBattery: String
    val batterySourceAc: String
    val batterySourceUsb: String
    val batterySourceWireless: String
    val batteryHealthGood: String
    val batteryHealthOverheat: String
    val batteryHealthDead: String
    val batteryHealthOverVoltage: String
    val batteryHealthFailure: String
    val batteryHealthCold: String
    val storageSectionTitle: String
    fun storageUsedPercentText(percent: Int): String
    val storageUsedLabel: String
    val storageFreeLabel: String
    val storageTotalLabel: String
    fun rebootConfirmTitle(modeName: String): String
    val rebootConfirmMessage: String
    val rebootConfirmNow: String
    fun localItemAlreadyExists(name: String): String
    fun appAlreadyLatest(version: String): String
    fun statusBarSummary(folders: Int, files: Int, totalSize: String): String
    fun statusBarSelectedSummary(selectedCount: Int, selectedSize: String): String
    fun transferMoreRoutes(count: Int): String
    val transferCollapseRoutes: String

    // Image Preview, Scrcpy i18n & Folder Sync batch filters
    val imageZoomOut: String
    val imageZoomIn: String
    val imageResetView: String
    val imageRotateRight: String
    val imageExportDialogTitle: String
    val imageExportToPc: String

    val scrcpyDialogTitle: String
    val scrcpyInitializing: String
    val scrcpyUnknownError: String
    val scrcpyKeepOpenHint: String
    val scrcpyDownloadFailedTitle: String
    val scrcpyErrorGuidance: String
    val scrcpySpecifyPath: String
    val commonRetry: String
    fun scrcpyUnsupportedPlatform(os: String, arch: String, version: String): String
    fun scrcpyUnsupportedArchive(name: String): String
    fun scrcpyHttpFailed(code: Int): String
    val scrcpyExecutableNotFound: String
    val scrcpyChmodFailed: String
    val scrcpyVerifyInstallFailed: String
    fun scrcpyInvalidExecutablePath(path: String): String
    fun scrcpyGitHubApiFailed(code: Int): String
    fun scrcpyTarExtractFailed(output: String): String
    val scrcpyTarReadFailed: String
    val scrcpyUnsafeArchivePath: String
    val appManagerLoadFailed: String

    val folderSyncFilterPlaceholder: String
    val folderSyncFilterAll: String
    val folderSyncSelectAllVisible: String
    val folderSyncClearVisible: String
}
