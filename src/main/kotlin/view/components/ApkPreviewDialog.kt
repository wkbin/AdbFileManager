package view.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Icon
import io.github.composefluent.component.Text
import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.Apps
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.Play
import model.ApkPreviewInfo
import model.StringsManager
import model.formatBytes
import org.jetbrains.skia.Image as SkiaImage
import view.fluent.Button
import view.fluent.Card
import view.fluent.CardDefaults
import view.fluent.DialogSurface
import view.fluent.HorizontalDivider
import view.fluent.IconButton
import view.fluent.OutlinedButton
import view.fluent.ScrollableList
import view.fluent.Surface

@Composable
fun ApkPreviewDialog(
    apkInfo: ApkPreviewInfo?,
    onDismiss: () -> Unit,
    onInstall: (ApkPreviewInfo) -> Unit
) {
    if (apkInfo == null) return
    val strings by StringsManager.strings.collectAsState()
    val iconBitmap = remember(apkInfo.iconData) {
        apkInfo.iconData?.let { data ->
            runCatching { SkiaImage.makeFromEncoded(data).toComposeImageBitmap() }.getOrNull()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogSurface(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .heightIn(max = 680.dp),
            shape = FluentTheme.shapes.overlay
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.size(48.dp).clip(FluentTheme.shapes.control),
                        color = FluentTheme.colors.subtleFill.secondary,
                        shape = FluentTheme.shapes.control
                    ) {
                        if (iconBitmap != null) {
                            Image(
                                bitmap = iconBitmap,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize().padding(4.dp),
                                contentScale = ContentScale.Fit
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Regular.Apps, contentDescription = null, modifier = Modifier.size(28.dp))
                            }
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = apkInfo.label.ifEmpty { apkInfo.fileName },
                            style = FluentTheme.typography.subtitle,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = strings.apkInspectTitle,
                            style = FluentTheme.typography.caption,
                            color = FluentTheme.colors.text.text.secondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Regular.Dismiss, contentDescription = strings.appClose)
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(Modifier.height(12.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = FluentTheme.colors.subtleFill.secondary)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ApkMetaRow(strings.apkPackageName, apkInfo.packageName.ifEmpty { "-" })
                        ApkMetaRow(
                            strings.apkVersion,
                            "${apkInfo.versionName.ifEmpty { "-" }} (${apkInfo.versionCode})"
                        )
                        ApkMetaRow(
                            strings.apkSdk,
                            "minSdk ${apkInfo.minSdk.ifEmpty { "?" }} / targetSdk ${apkInfo.targetSdk.ifEmpty { "?" }}"
                        )
                        ApkMetaRow(strings.fileName, "${apkInfo.fileName} (${formatBytes(apkInfo.sizeBytes)})")
                        if (apkInfo.splitEntries.isNotEmpty()) {
                            ApkMetaRow(strings.apkSplitEntries, apkInfo.splitEntries.size.toString())
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "${strings.apkPermissions} (${apkInfo.permissions.size})",
                    style = FluentTheme.typography.bodyStrong
                )
                Spacer(Modifier.height(6.dp))

                val baseline = apkInfo.installedPermissions
                val added = baseline?.let { apkInfo.permissions - it.toSet() }.orEmpty()
                val removed = baseline?.let { it - apkInfo.permissions.toSet() }.orEmpty()
                if (baseline != null) {
                    Text("${strings.apkPermissionsAdded} ${added.size}   ·   ${strings.apkPermissionsRemoved} ${removed.size}",
                        style = FluentTheme.typography.caption)
                }

                if (apkInfo.permissions.isEmpty() && removed.isEmpty()) {
                    Text(
                        text = "-",
                        style = FluentTheme.typography.caption,
                        color = FluentTheme.colors.text.text.secondary
                    )
                } else {
                    ScrollableList(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(apkInfo.permissions + removed) { perm ->
                            Text(
                                text = when (perm) {
                                    in added -> "+ $perm"
                                    in removed -> "− $perm"
                                    else -> perm
                                },
                                style = FluentTheme.typography.caption,
                                color = FluentTheme.colors.text.text.secondary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                ) {
                    OutlinedButton(onClick = onDismiss) {
                        Text(strings.fileCancel)
                    }
                    Button(onClick = { onInstall(apkInfo) }) {
                        Icon(Icons.Regular.Play, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.apkInstallNow)
                    }
                }
            }
        }
    }
}

@Composable
private fun ApkMetaRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = label,
            style = FluentTheme.typography.caption,
            color = FluentTheme.colors.text.text.secondary
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = FluentTheme.typography.caption,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
