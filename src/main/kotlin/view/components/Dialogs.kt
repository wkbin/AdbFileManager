package view.components

import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.ArrowDownload
import io.github.composefluent.icons.regular.ArrowSync
import io.github.composefluent.icons.regular.Code
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.Edit
import io.github.composefluent.icons.regular.FolderOpen
import io.github.composefluent.icons.regular.Phone

import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Text
import io.github.composefluent.component.Icon
import view.fluent.*

import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import model.StringsManager
import org.jetbrains.compose.resources.painterResource
import top.wkbin.filemanager.generated.resources.Res
import top.wkbin.filemanager.generated.resources.app_logo
import java.awt.Desktop
import java.net.URI
import utils.UpdateInfo
import utils.VersionChecker

/**
 * 创建目录对话框
 */
@Composable
fun CreateDirectoryDialog(
    visible: Boolean,
    onDismiss: () -> Unit = {},
    onDismissRequest: () -> Unit = onDismiss,
    onConfirm: (dirName: String) -> Unit
) {
    if (!visible) return
    val strings by StringsManager.strings.collectAsState()
    var dirName by remember { mutableStateOf("") }
    val isInputValid = dirName.isNotEmpty() && !dirName.contains("/") && !dirName.contains("\\")
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    // 自动聚焦到输入框
    LaunchedEffect(visible) {
        delay(100) // 短暂延迟以确保UI完全渲染
        focusRequester.requestFocus()
    }
    
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false
        )
    ) {
        DialogSurface(
            modifier = Modifier
                .widthIn(max = 480.dp).fillMaxWidth()
                .wrapContentHeight()
                .padding(16.dp),
            shape = FluentTheme.shapes.overlay,
            color = FluentTheme.colors.background.solid.tertiary
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 标题和图标
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Regular.FolderOpen,
                        contentDescription = null,
                        tint = FluentTheme.colors.text.accent.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = strings.fileNewFolder,
                        style = FluentTheme.typography.subtitle.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = FluentTheme.colors.text.text.primary
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismissRequest) {
                        Icon(
                            imageVector = Icons.Regular.Dismiss,
                            contentDescription = strings.editorClose,
                            tint = FluentTheme.colors.text.text.secondary
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(24.dp))
                
                // 输入框
                OutlinedTextField(
                    value = dirName,
                    onValueChange = { dirName = it },
                    label = { 
                        Text(strings.fileFolderName) 
                    },
                    placeholder = {
                        Text(
                            strings.fileFolderNameInput,
                            color = FluentTheme.colors.text.text.secondary.copy(alpha = 0.6f)
                        )
                    },
                    singleLine = true,
                    isError = dirName.isNotEmpty() && !isInputValid,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onKeyEvent {
                            if (it.key == Key.Enter && isInputValid) {
                                onConfirm(dirName)
                                true
                            } else {
                                false
                            }
                        },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (isInputValid) {
                                focusManager.clearFocus()
                                onConfirm(dirName)
                            }
                        }
                    ),
                    supportingText = {
                        if (dirName.isNotEmpty() && !isInputValid) {
                            Text(
                                strings.fileFolderNameErrorInvalid,
                                color = FluentTheme.colors.system.critical
                            )
                        }
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Regular.Edit,
                            contentDescription = null
                        )
                    }
                )
                
                Spacer(modifier = Modifier.height(24.dp))
                
                // 按钮
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismissRequest,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = FluentTheme.colors.text.text.secondary
                        )
                    ) {
                        Text(strings.fileCancel)
                    }
                    Spacer(Modifier.width(16.dp))
                    Button(
                        onClick = { 
                            if (isInputValid) {
                                onConfirm(dirName)
                                dirName = ""
                            }
                        },
                        enabled = isInputValid,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FluentTheme.colors.text.accent.primary
                        )
                    ) {
                        Text(strings.fileCreate)
                    }
                }
            }
        }
    }
}

/**
 * 创建文件对话框
 */
@Composable
fun CreateFileDialog(
    visible: Boolean,
    onDismiss: () -> Unit = {},
    onDismissRequest: () -> Unit = onDismiss,
    onConfirm: (fileName: String, content: String) -> Unit
) {
    val strings by StringsManager.strings.collectAsState()
    if (visible) {
        var fileName by remember { mutableStateOf("") }
        var fileContent by remember { mutableStateOf("") }
        var isError by remember { mutableStateOf(false) }
        var errorMessage by remember { mutableStateOf("") }
        
        // 验证文件名
        val validateFileName = {
            when {
                fileName.isBlank() -> {
                    isError = true
                    errorMessage = strings.fileNameEmptyError
                    false
                }
                fileName.contains("/") || fileName.contains("\\") -> {
                    isError = true
                    errorMessage = strings.fileNameInvalidError
                    false
                }
                else -> {
                    isError = false
                    errorMessage = ""
                    true
                }
            }
        }
        
        AlertDialog(
            onDismissRequest = onDismissRequest,
            title = {
                Text(
                    text = strings.fileNewFile,
                    style = FluentTheme.typography.subtitle
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    // 文件名输入框
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { 
                            fileName = it
                            if (isError) validateFileName()
                        },
                        label = { Text(strings.fileName) },
                        placeholder = { Text(strings.fileNameInput) },
                        singleLine = true,
                        isError = isError,
                        supportingText = {
                            if (isError) {
                                Text(
                                    text = errorMessage,
                                    color = FluentTheme.colors.system.critical
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    
                    Spacer(modifier = Modifier.height(16.dp))
                    
                    // 文件内容输入框
                    OutlinedTextField(
                        value = fileContent,
                        onValueChange = { fileContent = it },
                        label = { Text(strings.fileContent) },
                        placeholder = { Text(strings.fileContentInput) },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (validateFileName()) {
                            onConfirm(fileName, fileContent)
                        }
                    },
                    enabled = fileName.isNotBlank()
                ) {
                    Text(strings.fileCreate)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissRequest) {
                    Text(strings.fileCancel)
                }
            }
        )
    }
}

/**
 * 关于对话框
 */
@Composable
fun AboutDialog(
    onDismiss: () -> Unit
) {
    // 检查更新状态
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateAvailable by remember { mutableStateOf<UpdateInfo?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var alreadyLatestTip by remember { mutableStateOf<String?>(null) }
    
    val coroutineScope = rememberCoroutineScope()
    val strings by StringsManager.strings.collectAsState()
    Dialog(
        onDismissRequest = onDismiss
    ) {
        DialogSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = FluentTheme.shapes.overlay,
            color = FluentTheme.colors.background.solid.tertiary
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 应用图标
                Image(
                    painter = painterResource(Res.drawable.app_logo),
                    contentDescription = null,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(FluentTheme.shapes.overlay)
                )

                Spacer(modifier = Modifier.height(16.dp))

                // 应用名称
                Text(
                    text = strings.appTitle,
                    style = FluentTheme.typography.title,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(8.dp))

                // 版本信息
                Text(
                    text = strings.appVersion(Constants.VERSION),
                    style = FluentTheme.typography.body,
                    color = FluentTheme.colors.text.text.secondary
                )

                Spacer(modifier = Modifier.height(24.dp))

                // 描述
                Text(
                    text = strings.aboutDescription,
                    style = FluentTheme.typography.body,
                    textAlign = TextAlign.Center,
                    color = FluentTheme.colors.text.text.secondary
                )

                Spacer(modifier = Modifier.height(24.dp))

                // 按钮区域
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // GitHub 链接
                    Button(
                        onClick = {
                            try {
                                Desktop.getDesktop().browse(URI(Constants.GITHUB_URL))
                            } catch (e: Exception) {
                                // 处理打开链接失败的情况
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FluentTheme.colors.subtleFill.secondary,
                            contentColor = FluentTheme.colors.text.accent.primary
                        ),
                        modifier = Modifier.width(200.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Regular.Code,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.aboutViewOnGithub)
                    }
                    
                    Spacer(modifier = Modifier.height(12.dp))
                    
                    // 检查更新按钮
                    Button(
                        onClick = {
                            isCheckingUpdate = true
                            alreadyLatestTip = null
                            coroutineScope.launch {
                                val update = VersionChecker.checkForUpdates(forceCheck = true)
                                isCheckingUpdate = false
                                if (update != null) {
                                    updateAvailable = update
                                    showUpdateDialog = true
                                } else {
                                    alreadyLatestTip = strings.appAlreadyLatest(Constants.VERSION)
                                }
                            }
                        },
                        enabled = !isCheckingUpdate,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FluentTheme.colors.subtleFill.secondary,
                            contentColor = FluentTheme.colors.text.accent.primary
                        ),
                        modifier = Modifier.width(200.dp)
                    ) {
                        if (isCheckingUpdate) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = FluentTheme.colors.text.accent.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.aboutChecking)
                        } else {
                            Icon(
                                imageVector = Icons.Regular.ArrowSync,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.aboutCheckUpdate)
                        }
                    }

                    alreadyLatestTip?.let { tip ->
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = tip,
                            style = FluentTheme.typography.caption,
                            color = FluentTheme.colors.system.success
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 关闭按钮
                TextButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = FluentTheme.colors.text.accent.primary
                    )
                ) {
                    Text(strings.aboutClose)
                }
            }
        }
    }

    if (showUpdateDialog){
        // 显示更新对话框
        updateAvailable?.let { info ->
            UpdateDialog(
                updateInfo = info,
                onDismiss = { showUpdateDialog = false }
            )
        }
    }
}

/**
 * 更新提示对话框
 */
@Composable
fun UpdateDialog(updateInfo: UpdateInfo, onDismiss: () -> Unit) {
    var neverShowUpdates by remember { mutableStateOf(false) }
    val strings by StringsManager.strings.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Regular.ArrowSync, null, tint = FluentTheme.colors.text.accent.primary) },
        title = { Text(strings.appNewVersion, style = FluentTheme.typography.subtitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(strings.appNewVersionDetail(updateInfo.version), color = FluentTheme.colors.text.text.secondary)
                Text(strings.appUpdateContent, style = FluentTheme.typography.bodyStrong)
                Card(Modifier.fillMaxWidth()) {
                    ScrollableColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
                        Text(
                            updateInfo.releaseNotes,
                            style = FluentTheme.typography.body,
                            modifier = Modifier.fillMaxWidth().padding(16.dp)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Checkbox(neverShowUpdates, { neverShowUpdates = it })
                    Text(strings.appDontPromptAgain, style = FluentTheme.typography.body)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                if (neverShowUpdates) VersionChecker.saveUpdateConfig(neverShowUpdates = true)
                else VersionChecker.saveUpdateConfig(ignoredVersion = updateInfo.version)
                onDismiss()
            }) { Text(strings.appLater) }
        },
        confirmButton = {
            Button(onClick = {
                runCatching { Desktop.getDesktop().browse(URI(updateInfo.downloadUrl)) }
                if (neverShowUpdates) VersionChecker.saveUpdateConfig(neverShowUpdates = true)
                onDismiss()
            }) {
                Icon(Icons.Regular.ArrowDownload, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.appUpdateNow)
            }
        }
    )
}
