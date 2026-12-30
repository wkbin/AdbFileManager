package view.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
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
import io.github.composefluent.icons.regular.ArrowClockwise
import io.github.composefluent.icons.regular.ArrowDownload
import io.github.composefluent.icons.regular.ArrowMaximize
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.ZoomIn
import io.github.composefluent.icons.regular.ZoomOut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import model.AppSettings
import model.StringsManager
import org.jetbrains.skia.Image as SkiaImage
import view.fluent.*
import java.io.File
import javax.imageio.ImageIO
import javax.swing.JFileChooser

@Composable
fun ImagePreviewDialog(
    visible: Boolean,
    imageFile: File?,
    fileName: String,
    fileSize: String,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onExport: (destinationPath: String) -> Unit
) {
    if (!visible) return

    val strings by StringsManager.strings.collectAsState()
    var scale by remember(imageFile) { mutableFloatStateOf(1f) }
    var offset by remember(imageFile) { mutableStateOf(Offset.Zero) }
    var rotationDegrees by remember(imageFile) { mutableFloatStateOf(0f) }

    val decodeState by produceState<Pair<ImageBitmap?, Boolean>>(
        initialValue = null to (imageFile != null),
        key1 = imageFile
    ) {
        if (imageFile == null || !imageFile.isFile || imageFile.length() <= 0L) {
            value = null to false
            return@produceState
        }
        value = null to true
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                SkiaImage.makeFromEncoded(imageFile.readBytes()).use { it.toComposeImageBitmap() }
            }.getOrElse {
                runCatching { ImageIO.read(imageFile)?.toComposeImageBitmap() }.getOrNull()
            }
        }
        value = decoded to false
    }

    val imageBitmap = decodeState.first
    val isBusy = isLoading || decodeState.second

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogSurface(
            modifier = Modifier
                .padding(horizontal = 16.dp).widthIn(max = 960.dp).fillMaxWidth()
                .heightIn(max = 760.dp).fillMaxHeight(0.9f),
            shape = FluentTheme.shapes.overlay,
            color = FluentTheme.colors.background.solid.tertiary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = fileName,
                            style = FluentTheme.typography.subtitle,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = fileSize,
                                style = FluentTheme.typography.body,
                                color = FluentTheme.colors.text.text.secondary
                            )
                            if (imageBitmap != null) {
                                Text(
                                    text = "  •  ${imageBitmap.width} × ${imageBitmap.height} px",
                                    style = FluentTheme.typography.body,
                                    color = FluentTheme.colors.text.text.secondary
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TooltipIconButton(
                            tooltip = strings.imageZoomOut,
                            onClick = { scale = (scale - 0.25f).coerceAtLeast(0.25f) },
                            enabled = imageBitmap != null && !isBusy && scale > 0.25f
                        ) {
                            Icon(Icons.Regular.ZoomOut, contentDescription = strings.imageZoomOut)
                        }
                        Text(
                            text = "${(scale * 100).toInt()}%",
                            style = FluentTheme.typography.caption,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        TooltipIconButton(
                            tooltip = strings.imageZoomIn,
                            onClick = { scale = (scale + 0.25f).coerceAtMost(6f) },
                            enabled = imageBitmap != null && !isBusy && scale < 6f
                        ) {
                            Icon(Icons.Regular.ZoomIn, contentDescription = strings.imageZoomIn)
                        }
                        TooltipIconButton(
                            tooltip = strings.imageRotateRight,
                            onClick = { rotationDegrees = (rotationDegrees + 90f) % 360f },
                            enabled = imageBitmap != null && !isBusy
                        ) {
                            Icon(Icons.Regular.ArrowClockwise, contentDescription = strings.imageRotateRight)
                        }
                        TooltipIconButton(
                            tooltip = strings.imageResetView,
                            onClick = {
                                scale = 1f
                                offset = Offset.Zero
                                rotationDegrees = 0f
                            },
                            enabled = imageBitmap != null && !isBusy
                        ) {
                            Icon(Icons.Regular.ArrowMaximize, contentDescription = strings.imageResetView)
                        }
                    }

                    Spacer(Modifier.width(8.dp))
                    TooltipIconButton(
                        tooltip = strings.appClose,
                        onClick = onDismiss
                    ) {
                        Icon(Icons.Regular.Dismiss, contentDescription = strings.appClose)
                    }
                }

                Spacer(Modifier.height(16.dp))

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(FluentTheme.shapes.control)
                        .background(FluentTheme.colors.background.solid.baseAlt)
                        .pointerInput(imageFile) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.type == PointerEventType.Scroll) {
                                        val scrollY = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                        if (scrollY != 0f) {
                                            val factor = if (scrollY < 0f) 1.15f else 1f / 1.15f
                                            scale = (scale * factor).coerceIn(0.25f, 6f)
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                }
                            }
                        }
                        .pointerInput(imageFile) {
                            detectTapGestures(
                                onDoubleTap = {
                                    scale = 1f
                                    offset = Offset.Zero
                                    rotationDegrees = 0f
                                }
                            )
                        }
                        .pointerInput(imageFile) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(0.25f, 6f)
                                offset += pan
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isBusy -> {
                            CircularProgressIndicator()
                        }
                        imageBitmap != null -> {
                            Image(
                                bitmap = imageBitmap,
                                contentDescription = fileName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = offset.x
                                        translationY = offset.y
                                        rotationZ = rotationDegrees
                                    }
                            )
                        }
                        else -> {
                            Text(
                                text = strings.imagePreviewFailed,
                                style = FluentTheme.typography.body,
                                color = FluentTheme.colors.text.text.secondary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onDismiss) {
                        Text(strings.appClose)
                    }
                    Spacer(Modifier.width(12.dp))
                    Button(
                        enabled = imageBitmap != null && !isBusy,
                        onClick = {
                            val exportDir = AppSettings.getExportDirectory()
                            val chooser = JFileChooser().apply {
                                dialogTitle = strings.imageExportDialogTitle
                                currentDirectory = exportDir
                                selectedFile = File(exportDir, fileName)
                            }
                            if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                                onExport(chooser.selectedFile.absolutePath)
                            }
                        }
                    ) {
                        Icon(Icons.Regular.ArrowDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.imageExportToPc)
                    }
                }
            }
        }
    }
}
