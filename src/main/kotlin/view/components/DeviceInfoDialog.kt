package view.components

import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.ArrowClockwise
import io.github.composefluent.icons.regular.ArrowSync
import io.github.composefluent.icons.regular.BatteryCharge
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.Flash
import io.github.composefluent.icons.regular.Phone
import io.github.composefluent.icons.regular.Power
import io.github.composefluent.icons.regular.Storage
import io.github.composefluent.icons.regular.Warning
import io.github.composefluent.icons.regular.Wrench

import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Text
import io.github.composefluent.component.Icon
import view.fluent.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import model.BatteryInfo
import model.DeviceDetailedInfo
import model.RebootMode
import model.StorageInfo
import model.Strings
import model.StringsManager

@Composable
fun DeviceInfoDialog(
    visible: Boolean,
    deviceInfo: DeviceDetailedInfo?,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onReboot: (RebootMode) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DeviceInfoDialogContent(
            deviceInfo = deviceInfo,
            isLoading = isLoading,
            onRefresh = onRefresh,
            onReboot = onReboot,
            onDismiss = onDismiss
        )
    }
}

@Composable
internal fun DeviceInfoDialogContent(
    deviceInfo: DeviceDetailedInfo?,
    isLoading: Boolean,
    onRefresh: () -> Unit = {},
    onReboot: (RebootMode) -> Unit = {},
    onDismiss: () -> Unit = {}
) {
    val strings by StringsManager.strings.collectAsState()
    var confirmRebootMode by remember { mutableStateOf<RebootMode?>(null) }
    val scrollState = rememberScrollState()

    DialogSurface(
            modifier = Modifier
                .padding(horizontal = 16.dp).widthIn(max = 960.dp).fillMaxWidth()
                .heightIn(max = 820.dp).fillMaxHeight(0.92f),
            shape = FluentTheme.shapes.overlay,

            color = FluentTheme.colors.background.solid.tertiary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Regular.Phone,
                        contentDescription = null,
                        tint = FluentTheme.colors.text.accent.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.deviceInfoTitle,
                            style = FluentTheme.typography.subtitle,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (deviceInfo != null && deviceInfo.model.isNotEmpty())
                                "${deviceInfo.manufacturer} ${deviceInfo.model} (${deviceInfo.deviceName})"
                            else strings.panelRight,
                            style = FluentTheme.typography.caption,
                            color = FluentTheme.colors.text.text.secondary
                        )
                    }
                    IconButton(onClick = onRefresh, enabled = !isLoading) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Regular.ArrowClockwise, contentDescription = strings.commonRefresh)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Regular.Dismiss, contentDescription = strings.appClose)
                    }
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = FluentTheme.colors.stroke.divider.default)
                Spacer(Modifier.height(10.dp))

                if (isLoading && deviceInfo == null) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text(strings.deviceInfoLoading, style = FluentTheme.typography.body)
                        }
                    }
                } else if (deviceInfo != null) {
                    ScrollableColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        scrollState = scrollState,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // 1. Basic Device Specs Card
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = FluentTheme.shapes.overlay,
                            colors = CardDefaults.cardColors(containerColor = FluentTheme.colors.subtleFill.secondary)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Regular.Phone, contentDescription = null, tint = FluentTheme.colors.text.accent.primary)
                                    Spacer(Modifier.width(8.dp))
                                    Text(strings.deviceInfoSpecs, style = FluentTheme.typography.bodyStrong, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.weight(1f))
                                    Surface(
                                        shape = FluentTheme.shapes.control,
                                        color = if (deviceInfo.isRooted) FluentTheme.colors.system.successBackground else FluentTheme.colors.subtleFill.secondary
                                    ) {
                                        Text(
                                            text = if (deviceInfo.isRooted) strings.deviceRooted else strings.deviceUnrooted,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (deviceInfo.isRooted) FluentTheme.colors.system.success else FluentTheme.colors.text.text.secondary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(12.dp))

                                Row(modifier = Modifier.fillMaxWidth()) {
                                    InfoItem(label = strings.deviceModelLabel, value = deviceInfo.model.ifEmpty { strings.appManagerUnknown }, modifier = Modifier.weight(1f))
                                    InfoItem(label = strings.deviceBrandLabel, value = "${deviceInfo.manufacturer} / ${deviceInfo.brand}".trim(' ', '/').ifEmpty { strings.appManagerUnknown }, modifier = Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    InfoItem(label = strings.deviceOsLabel, value = "Android ${deviceInfo.androidVersion} (API ${deviceInfo.sdkInt})", modifier = Modifier.weight(1f))
                                    InfoItem(label = strings.deviceAbiLabel, value = deviceInfo.abi.ifEmpty { strings.appManagerUnknown }, modifier = Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    InfoItem(label = strings.deviceScreenSizeLabel, value = deviceInfo.screenSize.ifEmpty { strings.appManagerUnknown }, modifier = Modifier.weight(1f))
                                    InfoItem(label = strings.deviceScreenDensityLabel, value = deviceInfo.density.ifEmpty { strings.appManagerUnknown }, modifier = Modifier.weight(1f))
                                }
                            }
                        }

                        // 2. Battery & Health Card
                        BatteryCard(deviceInfo.battery, strings)

                        // 3. Storage Card
                        StorageCard(deviceInfo.internalStorage, strings)

                        // 4. Quick Power Controls
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = FluentTheme.shapes.overlay,
                            colors = CardDefaults.cardColors(containerColor = FluentTheme.colors.subtleFill.secondary)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Regular.Power, contentDescription = null, tint = FluentTheme.colors.text.accent.primary)
                                    Spacer(Modifier.width(8.dp))
                                    Text(strings.deviceInfoPower, style = FluentTheme.typography.bodyStrong, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { confirmRebootMode = RebootMode.NORMAL },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Regular.ArrowSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.rebootNormal)
                                    }
                                    OutlinedButton(
                                        onClick = { confirmRebootMode = RebootMode.RECOVERY },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Regular.Wrench, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.rebootRecovery)
                                    }
                                    OutlinedButton(
                                        onClick = { confirmRebootMode = RebootMode.BOOTLOADER },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Regular.Flash, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.rebootBootloader)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(onClick = onDismiss) {
                        Text(strings.appClose)
                    }
                }
            }
        }

    // Confirmation dialog for reboot
    confirmRebootMode?.let { mode ->
        AlertDialog(
            onDismissRequest = { confirmRebootMode = null },
            icon = { Icon(Icons.Regular.Warning, contentDescription = null, tint = FluentTheme.colors.system.critical) },
            title = { Text(strings.rebootConfirmTitle(mode.localizedName(strings))) },
            text = { Text(strings.rebootConfirmMessage) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = FluentTheme.colors.system.critical),
                    onClick = {
                        val selected = confirmRebootMode
                        confirmRebootMode = null
                        if (selected != null) {
                            onReboot(selected)
                            onDismiss()
                        }
                    }
                ) {
                    Text(strings.rebootConfirmNow)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRebootMode = null }) {
                    Text(strings.fileCancel)
                }
            }
        )
    }
}

@Composable
private fun InfoItem(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(end = 8.dp)) {
        Text(label, style = FluentTheme.typography.caption, color = FluentTheme.colors.text.text.secondary)
        Text(value, style = FluentTheme.typography.body, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun BatteryCard(battery: BatteryInfo, strings: Strings) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FluentTheme.shapes.overlay,
        colors = CardDefaults.cardColors(containerColor = FluentTheme.colors.subtleFill.secondary)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Regular.BatteryCharge, contentDescription = null, tint = FluentTheme.colors.text.accent.primary)
                Spacer(Modifier.width(8.dp))
                Text(strings.batterySectionTitle, style = FluentTheme.typography.bodyStrong, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (battery.level >= 0) "${battery.percentage}%" else strings.appManagerUnknown,
                    style = FluentTheme.typography.subtitle,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        battery.percentage > 50 -> FluentTheme.colors.system.success
                        battery.percentage > 20 -> FluentTheme.colors.system.caution
                        else -> FluentTheme.colors.system.critical
                    }
                )
            }

            if (battery.level >= 0) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (battery.percentage / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(FluentTheme.shapes.control),
                    color = when {
                        battery.percentage > 50 -> FluentTheme.colors.system.success
                        battery.percentage > 20 -> FluentTheme.colors.system.caution
                        else -> FluentTheme.colors.system.critical
                    }
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                InfoItem(label = strings.batteryStatusLabel, value = battery.status.ifEmpty { strings.appManagerUnknown }, modifier = Modifier.weight(1f))
                InfoItem(label = strings.batteryPowerSourceLabel, value = battery.powerSource.ifEmpty { strings.appManagerUnknown }, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                InfoItem(label = strings.batteryTempLabel, value = if (battery.temperature > 0) "${battery.temperature} °C" else strings.appManagerUnknown, modifier = Modifier.weight(1f))
                InfoItem(label = strings.batteryVoltageHealthLabel, value = "${if (battery.voltage > 0) "${battery.voltage} mV" else strings.appManagerUnknown} / ${battery.health.ifEmpty { strings.appManagerUnknown }}", modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StorageCard(storage: StorageInfo, strings: Strings) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FluentTheme.shapes.overlay,
        colors = CardDefaults.cardColors(containerColor = FluentTheme.colors.subtleFill.secondary)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Regular.Storage, contentDescription = null, tint = FluentTheme.colors.text.accent.primary)
                Spacer(Modifier.width(8.dp))
                Text(strings.storageSectionTitle, style = FluentTheme.typography.bodyStrong, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(
                    text = strings.storageUsedPercentText((storage.usedPercent * 100).toInt()),
                    style = FluentTheme.typography.body,
                    fontWeight = FontWeight.SemiBold,
                    color = if (storage.usedPercent > 0.9f) FluentTheme.colors.system.critical else FluentTheme.colors.text.accent.primary
                )
            }

            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { storage.usedPercent },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(FluentTheme.shapes.control),
                color = if (storage.usedPercent > 0.9f) FluentTheme.colors.system.critical else FluentTheme.colors.text.accent.primary
            )

            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                InfoItem(label = strings.storageUsedLabel, value = storage.usedFormatted, modifier = Modifier.weight(1f))
                InfoItem(label = strings.storageFreeLabel, value = storage.freeFormatted, modifier = Modifier.weight(1f))
                InfoItem(label = strings.storageTotalLabel, value = storage.totalFormatted, modifier = Modifier.weight(1f))
            }
        }
    }
}
