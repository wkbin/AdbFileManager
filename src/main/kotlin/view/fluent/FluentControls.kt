package view.fluent

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.composefluent.FluentTheme
import io.github.composefluent.ProvideTextStyle
import io.github.composefluent.background.Layer
import io.github.composefluent.component.*
import io.github.composefluent.scheme.VisualStateScheme
import io.github.composefluent.scheme.collectVisualState

// Shared application layouts keep existing action/state contracts while Fluent owns controls.
@Composable
fun Surface(
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    color: Color = FluentTheme.colors.background.solid.tertiary,
    content: @Composable () -> Unit
) {
    Layer(modifier = modifier, shape = shape, color = color, border = null,
        content = content)
}

/** Shared opaque Fluent overlay for application dialogs. */
@Composable
fun DialogSurface(
    modifier: Modifier = Modifier,
    shape: Shape = FluentTheme.shapes.overlay,
    color: Color = FluentTheme.colors.background.solid.tertiary,
    content: @Composable () -> Unit
) {
    Layer(
        modifier = modifier,
        shape = shape,
        color = color,
        border = BorderStroke(1.dp, FluentTheme.colors.stroke.surface.default),
        content = content
    )
}

@Composable
fun ScrollableColumn(
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit
) {
    ScrollbarContainer(adapter = rememberScrollbarAdapter(scrollState), modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(scrollState),
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            content = content
        )
    }
}

@Composable
fun ScrollableList(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: LazyListScope.() -> Unit
) {
    ScrollbarContainer(adapter = rememberScrollbarAdapter(state), modifier = modifier) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = state,
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            content = content
        )
    }
}

object CardDefaults {
    @Composable
    fun cardColors(containerColor: Color = FluentTheme.colors.background.card.default) = containerColor
}

@Composable
fun Card(
    modifier: Modifier = Modifier,
    shape: Shape = FluentTheme.shapes.overlay,
    colors: Color = FluentTheme.colors.background.card.default,
    border: BorderStroke? = BorderStroke(1.dp, FluentTheme.colors.stroke.card.default),
    content: @Composable ColumnScope.() -> Unit
) {
    Layer(modifier = modifier, shape = shape, color = colors, border = border) { Column(content = content) }
}

object ButtonDefaults {
    @Composable
    fun buttonColors(
        containerColor: Color = FluentTheme.colors.fillAccent.default,
        contentColor: Color = FluentTheme.colors.text.onAccent.primary
    ): VisualStateScheme<ButtonColor> = io.github.composefluent.component.ButtonDefaults.accentButtonColors(
        default = ButtonColor(containerColor, contentColor, SolidColor(Color.Transparent)),
        hovered = ButtonColor(containerColor.copy(alpha = 0.9f), contentColor, SolidColor(Color.Transparent)),
        pressed = ButtonColor(containerColor.copy(alpha = 0.8f), contentColor, SolidColor(Color.Transparent))
    )

    @Composable
    fun textButtonColors(contentColor: Color = FluentTheme.colors.text.text.primary) =
        io.github.composefluent.component.ButtonDefaults.subtleButtonColors(
            default = ButtonColor(Color.Transparent, contentColor, SolidColor(Color.Transparent))
        )
}

@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: VisualStateScheme<ButtonColor> = io.github.composefluent.component.ButtonDefaults.accentButtonColors(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable RowScope.() -> Unit
) {
    AccentButton(onClick, modifier, disabled = !enabled, buttonColors = colors) {
        Row(Modifier.padding(contentPadding), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: VisualStateScheme<ButtonColor> = io.github.composefluent.component.ButtonDefaults.subtleButtonColors(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable RowScope.() -> Unit
) {
    SubtleButton(onClick, modifier, disabled = !enabled, buttonColors = colors) {
        Row(Modifier.padding(contentPadding), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit) {
    io.github.composefluent.component.Button(onClick, modifier, disabled = !enabled, content = content)
}

@Composable
fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit) {
    io.github.composefluent.component.Button(onClick, modifier, disabled = !enabled, content = content)
}

@Composable
fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable () -> Unit) {
    SubtleButton(onClick, modifier, disabled = !enabled, iconOnly = true) { content() }
}

@Composable
fun Checkbox(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    CheckBox(checked = checked, modifier = modifier, onCheckStateChange = onCheckedChange)
}

@Composable
fun Switch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switcher(checked = checked, onCheckStateChange = onCheckedChange)
}

@Composable
fun FilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit) {
    ToggleButton(checked = selected, onCheckedChanged = { onClick() }) { label() }
}

@Composable
fun HorizontalDivider(modifier: Modifier = Modifier, color: Color = FluentTheme.colors.stroke.divider.default,
    thickness: Dp = 1.dp) {
    androidx.compose.foundation.layout.Box(modifier.fillMaxWidth().height(thickness)
        .background(color))
}

@Composable
fun VerticalDivider(modifier: Modifier = Modifier, color: Color = FluentTheme.colors.stroke.divider.default,
    thickness: Dp = 1.dp) {
    Box(modifier.fillMaxHeight().width(thickness).background(color))
}

@Composable
fun CircularProgressIndicator(modifier: Modifier = Modifier, color: Color = FluentTheme.colors.fillAccent.default,
    strokeWidth: Dp = 3.dp) {
    ProgressRing(modifier = modifier, color = color, width = strokeWidth)
}

@Composable
fun LinearProgressIndicator(modifier: Modifier = Modifier, color: Color = FluentTheme.colors.fillAccent.default) {
    ProgressBar(modifier = modifier, color = color)
}

@Composable
fun LinearProgressIndicator(progress: () -> Float, modifier: Modifier = Modifier,
    color: Color = FluentTheme.colors.fillAccent.default) {
    ProgressBar(progress = progress().coerceIn(0f, 1f), modifier = modifier, color = color)
}

@Composable
fun DropdownMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable MenuFlyoutScope.() -> Unit) {
    MenuFlyout(visible = expanded, onDismissRequest = onDismissRequest, content = content)
}

@Composable
fun MenuFlyoutScope.DropdownMenuItem(text: @Composable () -> Unit, onClick: () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null) {
    MenuFlyoutItem(onClick = onClick, text = text, icon = leadingIcon, trailing = trailingIcon)
}

@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = FluentTheme.shapes.overlay,
    containerColor: Color = FluentTheme.colors.background.solid.base,
    titleContentColor: Color = FluentTheme.colors.text.text.primary,
    textContentColor: Color = FluentTheme.colors.text.text.primary
) {
    Dialog(onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        DialogSurface(modifier = modifier.widthIn(max = 540.dp).heightIn(max = 720.dp), shape = shape, color = containerColor) {
            Column {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    title?.let {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            icon?.let { symbol ->
                                Box(Modifier.size(24.dp), propagateMinConstraints = true) { symbol() }
                            }
                            Box(Modifier.weight(1f)) {
                                androidx.compose.runtime.CompositionLocalProvider(io.github.composefluent.LocalContentColor provides titleContentColor) {
                                    ProvideTextStyle(FluentTheme.typography.subtitle, it)
                                }
                            }
                        }
                    }
                    if (title == null) icon?.invoke()
                    text?.let {
                        androidx.compose.runtime.CompositionLocalProvider(io.github.composefluent.LocalContentColor provides textContentColor) { it() }
                    }
                }
                HorizontalDivider()
                Surface(color = FluentTheme.colors.background.solid.base) {
                    Row(
                        Modifier.fillMaxWidth().padding(24.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        dismissButton?.invoke()
                        confirmButton()
                    }
                }
            }
        }
    }
}

@Composable
fun OutlinedTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null, placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false, maxLines: Int = Int.MAX_VALUE, minLines: Int = 1,
    isError: Boolean = false, supportingText: (@Composable () -> Unit)? = null,
    textStyle: TextStyle = FluentTheme.typography.body,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions()
) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = if (isError) errorTextFieldColors() else TextFieldDefaults.defaultTextFieldColors()
    val color = colors.schemeFor(interactionSource.collectVisualState(false, focusFirst = true))
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ProvideTextStyle(textStyle) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = singleLine,
                minLines = if (singleLine) 1 else minLines,
                maxLines = if (singleLine) 1 else maxLines,
                textStyle = textStyle.copy(color = color.contentColor),
                cursorBrush = color.cursorBrush,
                interactionSource = interactionSource,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                decorationBox = { innerTextField ->
                    TextFieldDefaults.DecorationBox(
                        value = value,
                        interactionSource = interactionSource,
                        enabled = true,
                        color = color,
                        shape = FluentTheme.shapes.control,
                        header = label,
                        placeholder = placeholder?.takeIf { singleLine }?.let { hint ->
                            { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopStart) { hint() } }
                        },
                        leadingIcon = leadingIcon,
                        trailing = trailingIcon?.let { { it() } },
                        innerTextField = {
                            Box {
                                innerTextField()
                                if (!singleLine && value.isEmpty()) {
                                    ProvideTextStyle(textStyle.copy(color = color.placeholderColor)) {
                                        placeholder?.invoke()
                                    }
                                }
                            }
                        }
                    )
                },
            )
        }
        androidx.compose.runtime.CompositionLocalProvider(io.github.composefluent.LocalContentColor provides
            if (isError) FluentTheme.colors.system.critical else FluentTheme.colors.text.text.secondary) {
            ProvideTextStyle(FluentTheme.typography.caption.copy(
                color = if (isError) FluentTheme.colors.system.critical else FluentTheme.colors.text.text.secondary
            )) { supportingText?.invoke() }
        }
    }
}

@Composable
fun OutlinedTextField(value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier, singleLine: Boolean = false, placeholder: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions()) {
    TextField(value, onValueChange, modifier, singleLine = singleLine, placeholder = placeholder?.let { hint ->
            { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) { hint() } }
        },
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, isClearable = false)
}

@Composable
private fun errorTextFieldColors(): TextFieldColorScheme {
    val error = TextFieldColor(
        fillColor = FluentTheme.colors.control.default,
        contentColor = FluentTheme.colors.text.text.primary,
        placeholderColor = FluentTheme.colors.text.text.secondary,
        bottomLineFillColor = FluentTheme.colors.system.critical,
        borderBrush = SolidColor(FluentTheme.colors.system.critical),
        cursorBrush = SolidColor(FluentTheme.colors.text.text.primary)
    )
    return TextFieldDefaults.defaultTextFieldColors(
        default = error,
        hovered = error.copy(fillColor = FluentTheme.colors.control.secondary),
        focused = error.copy(fillColor = FluentTheme.colors.control.inputActive),
        pressed = error.copy(fillColor = FluentTheme.colors.control.inputActive)
    )
}
