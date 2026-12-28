package view.components

import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.PlugDisconnected
import io.github.composefluent.icons.regular.UsbPlug
import io.github.composefluent.icons.regular.Wifi1

import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Text
import io.github.composefluent.component.Icon
import view.fluent.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import data.remote.adb.PendingAdbDevice
import data.remote.adb.WirelessEndpoint
import data.remote.adb.WirelessQrPairing
import data.remote.adb.WirelessQrStage
import kotlinx.coroutines.CancellationException
import model.StringsManager
import kotlin.math.floor

/**
 * 设备连接向导
 */
@Composable
fun DeviceConnectionWizard(
    onRefresh: () -> Unit,
    onPairAndConnectDevice: (ipAddress: String, port: String, pairingPort: String, pairingCode: String) -> Unit,
    onPairAndConnectWithQrCode: suspend (WirelessQrPairing, (WirelessQrStage) -> Unit) -> Unit,
    discoveredEndpoints: List<WirelessEndpoint> = emptyList(),
    pendingDevices: List<PendingAdbDevice> = emptyList(),
    onOpenWirelessDiscovery: () -> Unit = {}
) {
    var showWizard by remember { mutableStateOf(false) }
    var showWirelessDialog by remember { mutableStateOf(false) }
    var ipAddress by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var pairingCode by remember { mutableStateOf("") }
    var pairingPort by remember { mutableStateOf("") }
    val strings by StringsManager.strings.collectAsState()

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = FluentTheme.colors.background.mica.base
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Regular.PlugDisconnected,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = FluentTheme.colors.text.accent.primary
            )
            Spacer(Modifier.height(24.dp))

            // 标题和描述
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = FluentTheme.colors.background.card.default
                ),
                shape = FluentTheme.shapes.overlay,
                modifier = Modifier
                    .padding(horizontal = 32.dp)
                    .widthIn(max = 400.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = strings.deviceNotConnected,
                        style = FluentTheme.typography.subtitle,
                        color = FluentTheme.colors.text.text.primary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = strings.deviceSelectMethod,
                        style = FluentTheme.typography.body,
                        color = FluentTheme.colors.text.text.secondary,
                        textAlign = TextAlign.Center
                    )

                    if (pendingDevices.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Surface(
                            color = FluentTheme.colors.system.cautionBackground,
                            shape = FluentTheme.shapes.control,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                pendingDevices.forEach { pending ->
                                    val hint = when (pending.state) {
                                        "unauthorized" -> strings.devicePendingUnauthorized(pending.deviceId)
                                        "offline" -> strings.devicePendingOffline(pending.deviceId)
                                        else -> "${pending.deviceId} (${pending.state})"
                                    }
                                    Text(
                                        text = hint,
                                        style = FluentTheme.typography.caption,
                                        color = FluentTheme.colors.text.text.primary
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    // 连接方式按钮
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // USB连接按钮
                        OutlinedButton(
                            onClick = { showWizard = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Regular.UsbPlug,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.deviceConnectUSB)
                        }

                        // 无线连接按钮
                        Button(
                            onClick = { showWirelessDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Regular.Wifi1,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.deviceConnectWireless)
                        }
                    }
                }
            }
        }
    }

    // USB连接向导对话框
    if (showWizard) {
        AlertDialog(
            onDismissRequest = { showWizard = false },
            title = { Text(strings.deviceUSBGuide) },
            text = {
                Column {
                    Text(strings.deviceUSBGuideStep1())
                    Text("   - Settings > About phone")
                    Text("   - Tap 'Build number' 7 times")
                    Spacer(modifier = Modifier.height(8.dp))

                    Text(strings.deviceUSBGuideStep2())
                    Text("   - Settings > System > Developer options")
                    Text("   - Enable 'USB debugging'")
                    Spacer(modifier = Modifier.height(8.dp))

                    Text(strings.deviceUSBGuideStep3())
                    Text("   - Use USB cable to connect device")
                    Text("   - Allow USB debugging on device")
                    Spacer(modifier = Modifier.height(8.dp))

                    Text(strings.deviceUSBGuideStep4())
                }
            },
            confirmButton = {
                TextButton(onClick = { showWizard = false }) {
                    Text(strings.aboutClose)
                }
            },
            dismissButton = {
                TextButton(onClick = onRefresh) {
                    Text(strings.deviceRefresh)
                }
            }
        )
    }

    // 无线连接对话框
    if (showWirelessDialog) {
        var qrPairing by remember { mutableStateOf<WirelessQrPairing?>(null) }
        val pairing = qrPairing
        var stage by remember(pairing) { mutableStateOf(WirelessQrStage.WAITING_FOR_SCAN) }
        var failed by remember(pairing) { mutableStateOf(false) }

        LaunchedEffect(showWirelessDialog) {
            if (showWirelessDialog) onOpenWirelessDiscovery()
        }

        if (pairing != null) {
            LaunchedEffect(pairing) {
                try {
                    onPairAndConnectWithQrCode(pairing) { stage = it }
                    showWirelessDialog = false
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed = true
                }
            }
        }

        AlertDialog(
            onDismissRequest = { showWirelessDialog = false },
            title = { Text(strings.deviceWirelessGuide) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = pairing == null, onClick = { qrPairing = null }) {
                            Text(strings.deviceWirelessManual)
                        }
                        FilterChip(selected = pairing != null, onClick = {
                            if (pairing == null) qrPairing = WirelessQrPairing.create()
                        }) {
                            Text(strings.deviceWirelessQr)
                        }
                    }
                    Text(strings.deviceWirelessGuideStep1())
                    if (pairing != null) {
                        val status = if (failed) {
                            when (stage) {
                                WirelessQrStage.WAITING_FOR_SCAN -> strings.deviceWirelessQrScanFailed
                                WirelessQrStage.PAIRING -> strings.deviceWirelessQrPairFailed
                                WirelessQrStage.CONNECTING -> strings.deviceWirelessQrConnectFailed
                            }
                        } else {
                            when (stage) {
                                WirelessQrStage.WAITING_FOR_SCAN -> strings.deviceWirelessQrWaiting
                                WirelessQrStage.PAIRING -> strings.deviceWirelessQrPairing
                                WirelessQrStage.CONNECTING -> strings.deviceWirelessQrConnecting
                            }
                        }
                        if (!failed) {
                            Text(strings.deviceWirelessQrInstructions)
                            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                WirelessPairingQrCode(pairing, strings.deviceWirelessQr)
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        ) {
                            if (!failed) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(status)
                        }
                    } else {
                        if (discoveredEndpoints.isNotEmpty()) {
                            Text(
                                text = strings.wirelessDiscoveredTitle,
                                style = FluentTheme.typography.bodyStrong,
                                color = FluentTheme.colors.text.text.primary
                            )
                            Surface(
                                color = FluentTheme.colors.background.card.secondary,
                                shape = FluentTheme.shapes.control,
                                modifier = Modifier.fillMaxWidth().heightIn(max = 120.dp)
                            ) {
                                LazyColumn(
                                    modifier = Modifier.fillMaxWidth().padding(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(discoveredEndpoints, key = { "${it.host}:${it.port}" }) { endpoint ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = endpoint.name,
                                                    style = FluentTheme.typography.bodyStrong,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    text = "${endpoint.host}:${endpoint.port}",
                                                    style = FluentTheme.typography.caption,
                                                    color = FluentTheme.colors.text.text.secondary
                                                )
                                            }
                                            TextButton(
                                                onClick = {
                                                    ipAddress = endpoint.host
                                                    port = endpoint.port.toString()
                                                    onPairAndConnectDevice(endpoint.host, endpoint.port.toString(), "", "")
                                                    showWirelessDialog = false
                                                }
                                            ) {
                                                Text(strings.wirelessConnectAction)
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (model.AppSettings.useKadbWireless) {
                            Text(
                                text = strings.wirelessDiscoveredEmpty,
                                style = FluentTheme.typography.caption,
                                color = FluentTheme.colors.text.text.secondary
                            )
                        }

                        Column {
                            Text(strings.deviceWirelessGuideStep2())
                            Text("   - Settings > System > Developer options")
                            Text("   - Enable 'Wireless debugging'")
                        }
                        Column {
                            Text(strings.deviceWirelessGuideStep3())
                            Text("   - ${strings.deviceWirelessGuideStep4()}")
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = ipAddress,
                                onValueChange = { ipAddress = it },
                                singleLine = true,
                                label = { Text(strings.deviceWirelessGuideIP) },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = port,
                                onValueChange = { port = it },
                                singleLine = true,
                                label = { Text(if (model.AppSettings.useKadbWireless) strings.deviceWirelessAutoPort else strings.deviceWirelessGuidePort) },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = pairingPort,
                                onValueChange = { pairingPort = it },
                                singleLine = true,
                                label = { Text(strings.deviceWirelessGuidePairPort) },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = pairingCode,
                                onValueChange = { pairingCode = it },
                                singleLine = true,
                                label = { Text(strings.deviceWirelessGuidePairCode) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (pairing == null) {
                    Button(
                        onClick = { onPairAndConnectDevice(ipAddress, port, pairingPort, pairingCode) },
                        enabled = ipAddress.isNotEmpty()
                    ) {
                        Text(strings.deviceConnect)
                    }
                } else if (failed) {
                    Button(onClick = { qrPairing = WirelessQrPairing.create() }) {
                        Text(strings.deviceWirelessQrRetry)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showWirelessDialog = false }) {
                    Text(strings.fileCancel)
                }
            }
        )
    }
}

@Composable
private fun WirelessPairingQrCode(pairing: WirelessQrPairing, description: String) {
    val modules = remember(pairing) { QRCodeWriter().encode(pairing.payload, BarcodeFormat.QR_CODE, 0, 0) }
    Canvas(Modifier.size(216.dp).semantics { contentDescription = description }) {
        val moduleSize = floor(size.minDimension / modules.width)
        val offset = floor((size.minDimension - moduleSize * modules.width) / 2)
        val module = Size(moduleSize, moduleSize)
        drawRect(Color.White)
        for (y in 0 until modules.height) {
            for (x in 0 until modules.width) {
                if (modules[x, y]) {
                    drawRect(Color.Black, Offset(offset + x * moduleSize, offset + y * moduleSize), module)
                }
            }
        }
    }
}
