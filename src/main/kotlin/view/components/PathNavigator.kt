package view.components

import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.Edit

import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Text
import io.github.composefluent.component.Icon
import view.fluent.*

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import model.StringsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * 路径导航组件
 *
 * @param currentPath 当前路径列表
 * @param onPathClick 路径点击回调，参数为路径索引
 * @param onPathInput 路径输入回调，参数为输入的完整路径
 */
@Composable
fun PathNavigator(
    currentPath: List<String>,
    onPathClick: (Int) -> Unit,
    onPathInput: (String) -> Unit,
    modifier: Modifier = Modifier,
    rootLabel: String? = null,
    showPathEditor: Boolean = true,
    onEditClick: (() -> Unit)? = null,
    suggestPaths: (suspend (String) -> List<String>)? = null
) {
    val strings by StringsManager.strings.collectAsState()
    var showFullPath by remember { mutableStateOf(false) }
    var showPathInputDialog by remember { mutableStateOf(false) }
    val breadcrumbScroll = rememberScrollState()

    LaunchedEffect(currentPath) {
        breadcrumbScroll.scrollTo(breadcrumbScroll.maxValue)
    }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .horizontalScroll(breadcrumbScroll),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 根目录按钮
                PathItem(
                    text = rootLabel ?: strings.navRoot,
                    onClick = { onPathClick(-1) },
                    isLast = currentPath.isEmpty()
                )

                // 路径分隔符
                if (currentPath.isNotEmpty()) {
                    Text(modifier = Modifier.padding(horizontal = 6.dp), text = "/", fontSize = 12.sp)
                }

                // 检查路径长度，如果过长则折叠
                if (currentPath.size > 3 && !showFullPath) {
                    PathItem(
                        text = "...",
                        onClick = { showFullPath = true },
                        isSpecial = true
                    )
                    Text(modifier = Modifier.padding(horizontal = 6.dp), text = "/", fontSize = 12.sp)

                    currentPath.takeLast(2).forEachIndexed { i, pathSegment ->
                        val index = currentPath.size - 2 + i
                        PathItem(
                            text = pathSegment,
                            onClick = { onPathClick(index) },
                            isLast = index == currentPath.size - 1
                        )
                        if (index < currentPath.size - 1) {
                            Text(
                                modifier = Modifier.padding(horizontal = 6.dp),
                                text = "/",
                                fontSize = 12.sp
                            )
                        }
                    }
                } else {
                    currentPath.forEachIndexed { index, pathSegment ->
                        PathItem(
                            text = pathSegment,
                            onClick = { onPathClick(index) },
                            isLast = index == currentPath.size - 1
                        )
                        if (index < currentPath.size - 1) {
                            Text(
                                modifier = Modifier.padding(horizontal = 6.dp),
                                text = "/",
                                fontSize = 12.sp
                            )
                        }
                    }

                    if (currentPath.size > 3 && showFullPath) {
                        TextButton(
                            onClick = { showFullPath = false },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text(
                                text = strings.pathCollapse,
                                style = FluentTheme.typography.caption,
                                color = FluentTheme.colors.text.accent.primary
                            )
                        }
                    }
                }
            }

            // 固定在右侧的编辑路径按钮，不随深层路径被挤出可视区域
            if (showPathEditor) {
                Spacer(Modifier.width(4.dp))
                TooltipIconButton(
                    tooltip = strings.pathEdit,
                    onClick = {
                        if (onEditClick != null) onEditClick() else showPathInputDialog = true
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Regular.Edit,
                        contentDescription = strings.pathEdit,
                        tint = FluentTheme.colors.text.text.secondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }

    // 路径输入对话框
    if (showPathInputDialog) {
        val focusRequester = remember { FocusRequester() }

        // 使用 rememberUpdatedState 确保获取最新的路径值
        val currentPathValue by rememberUpdatedState(currentPath.joinToString("/"))

        // 只在对话框首次显示时初始化文本框状态
        var textFieldValue by remember(showPathInputDialog) {
            mutableStateOf(TextFieldValue(currentPathValue))
        }

        // 只在对话框显示时执行一次聚焦和光标定位
        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
            val text = textFieldValue.text
            textFieldValue = textFieldValue.copy(
                selection = TextRange(text.length)
            )
        }

        var suggestions by remember { mutableStateOf(emptyList<String>()) }
        LaunchedEffect(textFieldValue.text, suggestPaths) {
            suggestions = emptyList()
            if (suggestPaths != null) {
                delay(220)
                try {
                    suggestions = suggestPaths(textFieldValue.text)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    suggestions = emptyList()
                }
            }
        }

        Dialog(onDismissRequest = { showPathInputDialog = false }) {
            DialogSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                shape = FluentTheme.shapes.overlay,
                color = FluentTheme.colors.background.solid.tertiary
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = strings.pathInput,
                        style = FluentTheme.typography.bodyStrong,
                        color = FluentTheme.colors.text.text.primary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedTextField(
                        value = textFieldValue,
                        onValueChange = { textFieldValue = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                onPathInput(textFieldValue.text)
                                showPathInputDialog = false
                            }
                        ),
                        singleLine = true,
                        placeholder = { Text(strings.pathInputPlaceholder) }
                    )
                    suggestions.forEach { path ->
                        TextButton(onClick = {
                            val value = "$path/"
                            textFieldValue = TextFieldValue(value, TextRange(value.length))
                        }) { Text(path, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showPathInputDialog = false }) {
                            Text(strings.fileCancel)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(
                            onClick = {
                                onPathInput(textFieldValue.text)
                                showPathInputDialog = false
                            }
                        ) {
                            Text(strings.fileSave)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 路径项组件
 */
@Composable
private fun PathItem(
    text: String,
    onClick: () -> Unit,
    isLast: Boolean = false,
    isSpecial: Boolean = false
) {
    val backgroundColor = when {
        isLast -> FluentTheme.colors.subtleFill.secondary
        isSpecial -> FluentTheme.colors.subtleFill.secondary
        else -> Color.Transparent
    }

    val contentColor = when {
        isLast -> FluentTheme.colors.text.accent.primary
        isSpecial -> FluentTheme.colors.text.accent.primary
        else -> FluentTheme.colors.text.text.secondary
    }

    Surface(
        shape = FluentTheme.shapes.overlay,
        color = backgroundColor,
        modifier = Modifier.padding(horizontal = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 文本
            Text(
                text = text,
                style = FluentTheme.typography.caption.copy(
                    fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
} 