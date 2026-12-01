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

import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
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
    // 关于对话框状态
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
                MoveableWindowArea { dragModifier ->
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

                        // 应用标题
                        val deviceLabel = remember(currentDevice, aliasVersion) {
                            currentDevice?.let { it.displayName(AppSettings.deviceAlias(it.deviceId)) }
                        } ?: strings.deviceNotConnected
                        Text(
                            text = "$title - $deviceLabel",
                            style = FluentTheme.typography.bodyStrong.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = FluentTheme.colors.text.text.primary
                        )

                        Spacer(modifier = Modifier.weight(1f))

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
                        IconButton(
                            onClick = onTerminalClick,
                            enabled = currentDevice != null,
                            modifier = Modifier.size(40.dp)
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
                        IconButton(
                            onClick = onSettingsClick,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Regular.Settings,
                                contentDescription = strings.settingsTitle,
                                tint = FluentTheme.colors.text.accent.primary
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))
                        // 关于按钮
                        IconButton(
                            onClick = { showAboutDialog = true },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Regular.Info,
                                contentDescription = strings.aboutTitle,
                                tint = FluentTheme.colors.text.accent.primary
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        // 窗口控制按钮区域
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 最小化按钮
                            IconButton(
                                onClick = { window.isMinimized = true },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Regular.Subtract,
                                    contentDescription = strings.windowMinimize,
                                    tint = FluentTheme.colors.text.text.secondary
                                )
                            }

                            Spacer(modifier = Modifier.width(4.dp))

                            // 关闭按钮
                            Surface(
                                color = Color.Transparent,
                                shape = FluentTheme.shapes.control,
                                modifier = Modifier.size(40.dp)
                            ) {
                                IconButton(
                                    onClick = onCloseRequest
                                ) {
                                    Icon(
                                        imageVector = Icons.Regular.Dismiss,
                                        contentDescription = strings.windowClose,
                                        tint = FluentTheme.colors.system.critical
                                    )
                                }
                            }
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
        IconButton(
            onClick = { showThemeMenu = true }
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
        IconButton(
            onClick = { showLanguageMenu = true }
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
        IconButton(
            onClick = { showDevicesMenu = true }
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
