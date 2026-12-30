package view.components

import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.Checkmark
import io.github.composefluent.icons.regular.Code
import io.github.composefluent.icons.regular.DarkTheme
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.Edit
import io.github.composefluent.icons.regular.Info
import io.github.composefluent.icons.regular.Phone
import io.github.composefluent.icons.regular.PlugConnected
import io.github.composefluent.icons.regular.Settings
import io.github.composefluent.icons.regular.Subtract
import io.github.composefluent.icons.regular.Translate
import io.github.composefluent.icons.regular.WeatherMoon
import io.github.composefluent.icons.regular.WeatherSunny

import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Text
import io.github.composefluent.component.Icon
import view.fluent.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import java.awt.event.WindowStateListener
import org.jetbrains.compose.resources.painterResource
import top.wkbin.filemanager.generated.resources.Res
import top.wkbin.filemanager.generated.resources.app_logo
import model.AppSettings
import model.Language
import model.StringsManager
import data.remote.adb.AdbDevice
import view.theme.ThemeState

/**
 * 自定义窗口框架，提供自定义标题栏和内容区域
 */
@Composable
fun FrameWindowScope.CustomWindowFrame(
    title: String,
    currentDevice: AdbDevice?,
    devices: List<AdbDevice>,
    onConnect: (device: AdbDevice) -> Unit,
    onTerminalClick: () -> Unit,
    onSettingsClick: () -> Unit = {},
    onMultiDeviceClick: (() -> Unit)? = null,
    onCloseRequest: () -> Unit,
    content: @Composable () -> Unit
) {
    var isMaximized by remember { mutableStateOf(isWindowMaximized(window)) }

    InstallUndecoratedWindowResizer(window)

    DisposableEffect(window) {
        val stateListener = WindowStateListener {
            isMaximized = isWindowMaximized(window)
        }
        window.addWindowStateListener(stateListener)
        onDispose {
            window.removeWindowStateListener(stateListener)
        }
    }

    CustomWindowChrome(
        title = title,
        currentDevice = currentDevice,
        devices = devices,
        isMaximized = isMaximized,
        onConnect = onConnect,
        onTerminalClick = onTerminalClick,
        onSettingsClick = onSettingsClick,
        onMultiDeviceClick = onMultiDeviceClick,
        onMinimizeClick = { window.isMinimized = true },
        onToggleMaximizeClick = {
            toggleWindowMaximize(window)
            isMaximized = isWindowMaximized(window)
        },
        onCloseRequest = onCloseRequest,
        dragAreaWrapper = { inner -> MoveableWindowArea(content = inner) },
        content = content
    )
}

@Composable
internal fun CustomWindowChrome(
    title: String,
    currentDevice: AdbDevice?,
    devices: List<AdbDevice>,
    isMaximized: Boolean = false,
    onConnect: (device: AdbDevice) -> Unit = {},
    onTerminalClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onMultiDeviceClick: (() -> Unit)? = null,
    onMinimizeClick: () -> Unit = {},
    onToggleMaximizeClick: () -> Unit = {},
    onCloseRequest: () -> Unit = {},
    dragAreaWrapper: @Composable (@Composable (Modifier) -> Unit) -> Unit = { inner -> inner(Modifier) },
    content: @Composable () -> Unit
) {
    var showAboutDialog by remember { mutableStateOf(false) }
    var aliasVersion by remember { mutableStateOf(0) }
    var renamingDevice by remember { mutableStateOf<AdbDevice?>(null) }
    val strings by StringsManager.strings.collectAsState()

    Surface(
        modifier = Modifier
            .fillMaxSize(),

        color = FluentTheme.colors.background.mica.base
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 自定义标题栏 - 可拖动
            Surface(
                color = FluentTheme.colors.background.mica.base,

                modifier = Modifier.fillMaxWidth()
            ) {
                // 可拖动区域
                dragAreaWrapper { dragModifier ->
                    Row(
                        modifier = dragModifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 应用图标
                        Image(
                            painter = painterResource(Res.drawable.app_logo),
                            contentDescription = null,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(FluentTheme.shapes.control)
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        // 应用标题（长无线设备名自动省略号截断，防止挤压右侧按钮）
                        val deviceLabel = remember(currentDevice, aliasVersion) {
                            currentDevice?.let { it.displayName(AppSettings.deviceAlias(it.deviceId)) }
                        } ?: strings.deviceNotConnected
                        Text(
                            text = "$title - $deviceLabel",
                            style = FluentTheme.typography.bodyStrong.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = FluentTheme.colors.text.text.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 12.dp)
                        )

                        ThemeMenuView()

                        Spacer(modifier = Modifier.width(4.dp))

                        LanguageSwitchButton()

                        Spacer(modifier = Modifier.width(4.dp))

                        DeviceMenuView(
                            currentDevice = currentDevice,
                            devices = devices,
                            aliasVersion = aliasVersion,
                            onConnect = onConnect,
                            onRenameDevice = { renamingDevice = it },
                            onMultiDeviceClick = onMultiDeviceClick
                        )

                        Spacer(modifier = Modifier.width(4.dp))
                        TooltipIconButton(
                            tooltip = strings.terminalOpen,
                            onClick = onTerminalClick,
                            enabled = currentDevice != null,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Regular.Code,
                                contentDescription = strings.terminalOpen,
                                tint = if (currentDevice != null) {
                                    FluentTheme.colors.text.accent.primary
                                } else {
                                    FluentTheme.colors.text.text.disabled
                                }
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))
                        // 设置按钮
                        TooltipIconButton(
                            tooltip = strings.settingsTitle,
                            onClick = onSettingsClick,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Regular.Settings,
                                contentDescription = strings.settingsTitle,
                                tint = FluentTheme.colors.text.accent.primary
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))
                        // 关于按钮
                        TooltipIconButton(
                            tooltip = strings.aboutTitle,
                            onClick = { showAboutDialog = true },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Regular.Info,
                                contentDescription = strings.aboutTitle,
                                tint = FluentTheme.colors.text.accent.primary
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // 窗口控制按钮区域（最小化 / 最大化还原 / 悬停红底关闭）
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            TooltipIconButton(
                                tooltip = strings.windowMinimize,
                                onClick = onMinimizeClick,
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Regular.Subtract,
                                    contentDescription = strings.windowMinimize,
                                    tint = FluentTheme.colors.text.text.secondary
                                )
                            }

                            val maxTooltip = if (isMaximized) strings.windowRestore else strings.windowMaximize
                            TooltipIconButton(
                                tooltip = maxTooltip,
                                onClick = onToggleMaximizeClick,
                                modifier = Modifier.size(38.dp)
                            ) {
                                WindowMaxRestoreGlyph(
                                    isMaximized = isMaximized,
                                    color = FluentTheme.colors.text.text.secondary
                                )
                            }

                            WindowCloseCaptionButton(
                                tooltip = strings.windowClose,
                                onClick = onCloseRequest
                            )
                        }
                    }
                }
            }

            // 内容区域
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
            ) {
                content()
            }

            if (showAboutDialog) {
                // 关于对话框
                AboutDialog(
                    onDismiss = { showAboutDialog = false }
                )
            }

            renamingDevice?.let { targetDevice ->
                var aliasDraft by remember(targetDevice) {
                    mutableStateOf(AppSettings.deviceAlias(targetDevice.deviceId))
                }
                AlertDialog(
                    onDismissRequest = { renamingDevice = null },
                    title = { Text(strings.deviceRenameAlias) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = targetDevice.modelName.ifBlank { targetDevice.deviceId },
                                style = FluentTheme.typography.caption,
                                color = FluentTheme.colors.text.text.secondary
                            )
                            OutlinedTextField(
                                value = aliasDraft,
                                onValueChange = { aliasDraft = it },
                                singleLine = true,
                                placeholder = { Text(strings.deviceAliasPlaceholder) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                AppSettings.setDeviceAlias(targetDevice.deviceId, aliasDraft)
                                aliasVersion++
                                renamingDevice = null
                            }
                        ) {
                            Text(strings.commonConfirm)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { renamingDevice = null }) {
                            Text(strings.fileCancel)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ThemeMenuView() {
    // 获取当前主题模式状态
    val isSystemDark = isSystemInDarkTheme()
    val isDarkValue = ThemeState.isDarkMode.value
    val isDark = isDarkValue ?: isSystemDark
    // 主题切换菜单状态
    var showThemeMenu by remember { mutableStateOf(false) }
    val strings by StringsManager.strings.collectAsState()

    // 确定主题图标
    val themeIcon = when {
        isDarkValue == null -> Icons.Regular.DarkTheme // 跟随系统
        isDark -> Icons.Regular.WeatherMoon // 暗色模式
        else -> Icons.Regular.WeatherSunny // 亮色模式
    }
    Box {
        TooltipIconButton(
            tooltip = strings.themeToggle,
            onClick = { showThemeMenu = true },
            modifier = Modifier.size(38.dp)
        ) {
            Icon(
                imageVector = themeIcon,
                contentDescription = strings.themeToggle,
                tint = FluentTheme.colors.text.accent.primary
            )
        }

        // 主题切换菜单
        DropdownMenu(
            expanded = showThemeMenu,
            onDismissRequest = { showThemeMenu = false }
        ) {
            // 跟随系统选项
            DropdownMenuItem(
                text = { Text(strings.themeFollowSystem) },
                onClick = {
                    ThemeState.useSystemTheme()
                    showThemeMenu = false
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Regular.DarkTheme,
                        contentDescription = null
                    )
                },
                trailingIcon = if (isDarkValue == null) {
                    {
                        Icon(
                            imageVector = Icons.Regular.Checkmark,
                            contentDescription = null,
                            tint = FluentTheme.colors.text.accent.primary
                        )
                    }
                } else null
            )

            // 亮色模式选项
            DropdownMenuItem(
                text = { Text(strings.themeLight) },
                onClick = {
                    ThemeState.setDarkMode(false)
                    showThemeMenu = false
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Regular.WeatherSunny,
                        contentDescription = null
                    )
                },
                trailingIcon = if (isDarkValue == false) {
                    {
                        Icon(
                            imageVector = Icons.Regular.Checkmark,
                            contentDescription = null,
                            tint = FluentTheme.colors.text.accent.primary
                        )
                    }
                } else null
            )

            // 暗色模式选项
            DropdownMenuItem(
                text = { Text(strings.themeDark) },
                onClick = {
                    ThemeState.setDarkMode(true)
                    showThemeMenu = false
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Regular.WeatherMoon,
                        contentDescription = null
                    )
                },
                trailingIcon = if (isDarkValue == true) {
                    {
                        Icon(
                            imageVector = Icons.Regular.Checkmark,
                            contentDescription = null,
                            tint = FluentTheme.colors.text.accent.primary
                        )
                    }
                } else null
            )
        }
    }
}

@Composable
private fun LanguageSwitchButton() {
    val currentLanguage by StringsManager.language.collectAsState()
    var showLanguageMenu by remember { mutableStateOf(false) }
    val strings by StringsManager.strings.collectAsState()
    Box {
        TooltipIconButton(
            tooltip = strings.languageToggle,
            onClick = { showLanguageMenu = true },
            modifier = Modifier.size(38.dp)
        ) {
            Icon(
                imageVector = Icons.Regular.Translate,
                contentDescription = strings.languageToggle,
                tint = FluentTheme.colors.text.accent.primary
            )
        }

        DropdownMenu(
            expanded = showLanguageMenu,
            onDismissRequest = { showLanguageMenu = false }
        ) {
            DropdownMenuItem(
                text = { Text(strings.languageChinese) },
                onClick = {
                    StringsManager.setLanguage(Language.ZH)
                    showLanguageMenu = false
                },
                trailingIcon = if (currentLanguage == Language.ZH) {
                    {
                        Icon(
                            imageVector = Icons.Regular.Checkmark,
                            contentDescription = null,
                            tint = FluentTheme.colors.text.accent.primary
                        )
                    }
                } else null
            )
            DropdownMenuItem(
                text = { Text(strings.languageEnglish) },
                onClick = {
                    StringsManager.setLanguage(Language.EN)
                    showLanguageMenu = false
                },
                trailingIcon = if (currentLanguage == Language.EN) {
                    {
                        Icon(
                            imageVector = Icons.Regular.Checkmark,
                            contentDescription = null,
                            tint = FluentTheme.colors.text.accent.primary
                        )
                    }
                } else null
            )
        }
    }
}

@Composable
private fun DeviceMenuView(
    currentDevice: AdbDevice?,
    devices: List<AdbDevice>,
    aliasVersion: Int,
    onConnect: (device: AdbDevice) -> Unit,
    onRenameDevice: (device: AdbDevice) -> Unit,
    onMultiDeviceClick: (() -> Unit)? = null
) {
    val strings by StringsManager.strings.collectAsState()
    Box {
        var showDevicesMenu by remember { mutableStateOf(false) }
        TooltipIconButton(
            tooltip = strings.deviceToggle,
            onClick = { showDevicesMenu = true },
            modifier = Modifier.size(38.dp)
        ) {
            Icon(
                imageVector = Icons.Regular.PlugConnected,
                contentDescription = strings.deviceToggle,
                tint = FluentTheme.colors.text.accent.primary
            )
        }
        DropdownMenu(
            expanded = showDevicesMenu,
            onDismissRequest = { showDevicesMenu = false }
        ) {
            devices.forEach { device ->
                val label = remember(device, aliasVersion) {
                    device.displayName(AppSettings.deviceAlias(device.deviceId))
                }
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(label, modifier = Modifier.weight(1f, fill = false))
                            IconButton(
                                onClick = {
                                    showDevicesMenu = false
                                    onRenameDevice(device)
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Regular.Edit,
                                    contentDescription = strings.deviceRenameAlias,
                                    modifier = Modifier.size(14.dp),
                                    tint = FluentTheme.colors.text.text.secondary
                                )
                            }
                        }
                    },
                    onClick = {
                        onConnect.invoke(device)
                        showDevicesMenu = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Regular.Phone,
                            contentDescription = null
                        )
                    },
                    trailingIcon = if (device.deviceId == currentDevice?.deviceId) {
                        {
                            Icon(
                                imageVector = Icons.Regular.Checkmark,
                                contentDescription = null,
                                tint = FluentTheme.colors.text.accent.primary
                            )
                        }
                    } else null
                )
            }
            if (onMultiDeviceClick != null && devices.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                DropdownMenuItem(
                    text = { Text(strings.multiDeviceBroadcast) },
                    onClick = {
                        showDevicesMenu = false
                        onMultiDeviceClick()
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Regular.PlugConnected,
                            contentDescription = null
                        )
                    }
                )
            }
        }
    }
}

@OptIn(io.github.composefluent.ExperimentalFluentApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun TooltipIconButton(
    tooltip: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    io.github.composefluent.component.TooltipBox(
        tooltip = {
            DialogSurface {
                Text(tooltip, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
            content = content
        )
    }
}

@Composable
private fun WindowMaxRestoreGlyph(
    isMaximized: Boolean,
    color: Color
) {
    Canvas(modifier = Modifier.size(12.dp)) {
        val stroke = Stroke(width = 1.35.dp.toPx())
        if (!isMaximized) {
            drawRect(
                color = color,
                topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                size = Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
                style = stroke
            )
        } else {
            val boxSize = size.width - 3.5.dp.toPx()
            val offset = 2.5.dp.toPx()
            // Back window outline (top-right)
            drawLine(color, Offset(offset, 0.8.dp.toPx()), Offset(offset + boxSize, 0.8.dp.toPx()), stroke.width)
            drawLine(color, Offset(offset + boxSize, 0.8.dp.toPx()), Offset(offset + boxSize, 0.8.dp.toPx() + boxSize), stroke.width)
            // Front window rect (bottom-left)
            drawRect(
                color = color,
                topLeft = Offset(0.8.dp.toPx(), offset),
                size = Size(boxSize, boxSize),
                style = stroke
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class, io.github.composefluent.ExperimentalFluentApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun WindowCloseCaptionButton(
    tooltip: String,
    onClick: () -> Unit
) {
    var hovered by remember { mutableStateOf(false) }
    io.github.composefluent.component.TooltipBox(
        tooltip = {
            DialogSurface {
                Text(tooltip, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }
    ) {
        Surface(
            color = if (hovered) Color(0xFFC42B1C) else Color.Transparent,
            shape = FluentTheme.shapes.control,
            modifier = Modifier
                .size(38.dp)
                .clip(FluentTheme.shapes.control)
                .onPointerEvent(PointerEventType.Enter) { hovered = true }
                .onPointerEvent(PointerEventType.Exit) { hovered = false }
                .clickable(onClick = onClick)
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Regular.Dismiss,
                    contentDescription = tooltip,
                    tint = if (hovered) Color.White else FluentTheme.colors.text.text.secondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
