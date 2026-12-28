package view.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.window.FrameWindowScope
import org.jetbrains.skiko.hostOs
import java.awt.AWTEvent
import java.awt.Component
import java.awt.Cursor
import java.awt.Frame
import java.awt.Point
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.Window
import java.awt.event.AWTEventListener
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseMotionAdapter
import javax.swing.SwingUtilities
import kotlin.math.abs

internal fun isWindowMaximized(frame: Frame): Boolean =
    (frame.extendedState and Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH

internal fun toggleWindowMaximize(frame: Frame) {
    if (isWindowMaximized(frame)) {
        frame.extendedState = Frame.NORMAL
    } else {
        applyWorkAreaMaximizedBounds(frame)
        frame.extendedState = Frame.MAXIMIZED_BOTH
    }
}

internal fun applyWorkAreaMaximizedBounds(frame: Frame) {
    if (!hostOs.isWindows) return
    val gc = frame.graphicsConfiguration ?: return
    val screenBounds = gc.bounds
    val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
    frame.maximizedBounds = Rectangle(
        insets.left,
        insets.top,
        (screenBounds.width - insets.left - insets.right).coerceAtLeast(400),
        (screenBounds.height - insets.top - insets.bottom).coerceAtLeast(300)
    )
}

/**
 * 为修饰符添加窗口拖拽与双击最大化功能 - 使用 AWT 事件处理实现平滑拖动
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.moveableWindow(window: Window) = composed {
    var isDragging by remember { mutableStateOf(false) }
    val activeListeners = remember { mutableListOf<Any>() }

    DisposableEffect(Unit) {
        onDispose {
            activeListeners.forEach { listener ->
                when (listener) {
                    is MouseMotionAdapter -> window.removeMouseMotionListener(listener)
                    is MouseAdapter -> window.removeMouseListener(listener)
                }
            }
            activeListeners.clear()
            if (isDragging) {
                window.cursor = Cursor.getDefaultCursor()
            }
        }
    }

    then(
        Modifier.pointerHoverIcon(PointerIcon(Cursor(if (isDragging) Cursor.MOVE_CURSOR else Cursor.DEFAULT_CURSOR)))
            .onPointerEvent(PointerEventType.Press) {
                val awtEvent = it.awtEventOrNull ?: return@onPointerEvent
                if (awtEvent.button != MouseEvent.BUTTON1) return@onPointerEvent
                if (awtEvent.clickCount >= 2 && window is Frame) {
                    toggleWindowMaximize(window)
                    return@onPointerEvent
                }

                var offsetX = awtEvent.x
                var offsetY = awtEvent.y
                val pressScreen = awtEvent.locationOnScreen
                val widthAtPress = window.width.coerceAtLeast(1)
                val xRatio = (awtEvent.x.toDouble() / widthAtPress.toDouble()).coerceIn(0.1, 0.9)

                val mouseMoveListener = object : MouseMotionAdapter() {
                    override fun mouseDragged(e: MouseEvent) {
                        if (window is Frame && isWindowMaximized(window)) {
                            if (abs(e.locationOnScreen.x - pressScreen.x) < 6 &&
                                abs(e.locationOnScreen.y - pressScreen.y) < 6
                            ) {
                                return
                            }
                            window.extendedState = Frame.NORMAL
                            offsetX = (window.width * xRatio).toInt()
                            offsetY = offsetY.coerceIn(4, 36)
                        }
                        isDragging = true
                        val newX = e.locationOnScreen.x - offsetX
                        val newY = e.locationOnScreen.y - offsetY
                        window.setLocation(newX, newY)
                    }
                }

                val mouseReleaseListener = object : MouseAdapter() {
                    override fun mouseReleased(e: MouseEvent) {
                        window.removeMouseMotionListener(mouseMoveListener)
                        window.removeMouseListener(this)
                        activeListeners.remove(mouseMoveListener)
                        activeListeners.remove(this)
                        isDragging = false
                        window.cursor = Cursor.getDefaultCursor()
                    }
                }

                activeListeners.add(mouseMoveListener)
                activeListeners.add(mouseReleaseListener)
                window.addMouseMotionListener(mouseMoveListener)
                window.addMouseListener(mouseReleaseListener)
            }
    )
}

/**
 * 创建一个可拖动的窗口区域
 */
@Composable
fun FrameWindowScope.MoveableWindowArea(
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit
) {
    val dragModifier = remember(window) {
        modifier.moveableWindow(window)
    }
    content(dragModifier)
}

private const val RESIZE_EDGE_NONE = 0
private const val RESIZE_EDGE_LEFT = 1
private const val RESIZE_EDGE_RIGHT = 2
private const val RESIZE_EDGE_TOP = 4
private const val RESIZE_EDGE_BOTTOM = 8
private const val RESIZE_BORDER_PX = 6

internal fun detectResizeEdge(x: Int, y: Int, width: Int, height: Int, border: Int = RESIZE_BORDER_PX): Int {
    if (width <= 0 || height <= 0) return RESIZE_EDGE_NONE
    var edge = RESIZE_EDGE_NONE
    if (x in 0 until border) edge = edge or RESIZE_EDGE_LEFT
    else if (x in (width - border)..width) edge = edge or RESIZE_EDGE_RIGHT
    if (y in 0 until border) edge = edge or RESIZE_EDGE_TOP
    else if (y in (height - border)..height) edge = edge or RESIZE_EDGE_BOTTOM
    return edge
}

private fun cursorForResizeEdge(edge: Int): Int = when (edge) {
    RESIZE_EDGE_LEFT -> Cursor.W_RESIZE_CURSOR
    RESIZE_EDGE_RIGHT -> Cursor.E_RESIZE_CURSOR
    RESIZE_EDGE_TOP -> Cursor.N_RESIZE_CURSOR
    RESIZE_EDGE_BOTTOM -> Cursor.S_RESIZE_CURSOR
    RESIZE_EDGE_TOP or RESIZE_EDGE_LEFT -> Cursor.NW_RESIZE_CURSOR
    RESIZE_EDGE_TOP or RESIZE_EDGE_RIGHT -> Cursor.NE_RESIZE_CURSOR
    RESIZE_EDGE_BOTTOM or RESIZE_EDGE_LEFT -> Cursor.SW_RESIZE_CURSOR
    RESIZE_EDGE_BOTTOM or RESIZE_EDGE_RIGHT -> Cursor.SE_RESIZE_CURSOR
    else -> Cursor.DEFAULT_CURSOR
}

/**
 * 为无边框窗口（undecorated = true）提供四边与四角鼠标拖拽缩放能力。
 */
@Composable
fun InstallUndecoratedWindowResizer(window: Frame) {
    DisposableEffect(window) {
        var activeEdge = RESIZE_EDGE_NONE
        var resizing = false
        var startScreen = Point(0, 0)
        var startBounds = Rectangle(0, 0, 0, 0)
        var wasOnEdge = false

        val listener = AWTEventListener { rawEvent ->
            val event = rawEvent as? MouseEvent ?: return@AWTEventListener
            val component = event.component ?: return@AWTEventListener
            val owner = (component as? Window) ?: SwingUtilities.getWindowAncestor(component)
            if (owner !== window) return@AWTEventListener
            if (isWindowMaximized(window)) {
                if (wasOnEdge) {
                    window.cursor = Cursor.getDefaultCursor()
                    wasOnEdge = false
                }
                resizing = false
                return@AWTEventListener
            }

            val windowPoint = SwingUtilities.convertPoint(component, event.point, window)
            when (event.id) {
                MouseEvent.MOUSE_MOVED -> {
                    if (!resizing) {
                        val edge = detectResizeEdge(windowPoint.x, windowPoint.y, window.width, window.height)
                        if (edge != RESIZE_EDGE_NONE) {
                            window.cursor = Cursor.getPredefinedCursor(cursorForResizeEdge(edge))
                            wasOnEdge = true
                        } else if (wasOnEdge) {
                            window.cursor = Cursor.getDefaultCursor()
                            wasOnEdge = false
                        }
                    }
                }
                MouseEvent.MOUSE_PRESSED -> {
                    if (event.button == MouseEvent.BUTTON1) {
                        val edge = detectResizeEdge(windowPoint.x, windowPoint.y, window.width, window.height)
                        if (edge != RESIZE_EDGE_NONE) {
                            activeEdge = edge
                            resizing = true
                            startScreen = event.locationOnScreen
                            startBounds = window.bounds
                            event.consume()
                        }
                    }
                }
                MouseEvent.MOUSE_DRAGGED -> {
                    if (resizing && activeEdge != RESIZE_EDGE_NONE) {
                        val dx = event.locationOnScreen.x - startScreen.x
                        val dy = event.locationOnScreen.y - startScreen.y
                        val minSize = window.minimumSize
                        val minW = (minSize?.width ?: 640).coerceAtLeast(480)
                        val minH = (minSize?.height ?: 480).coerceAtLeast(360)

                        var newX = startBounds.x
                        var newY = startBounds.y
                        var newW = startBounds.width
                        var newH = startBounds.height

                        if ((activeEdge and RESIZE_EDGE_RIGHT) != 0) {
                            newW = (startBounds.width + dx).coerceAtLeast(minW)
                        }
                        if ((activeEdge and RESIZE_EDGE_BOTTOM) != 0) {
                            newH = (startBounds.height + dy).coerceAtLeast(minH)
                        }
                        if ((activeEdge and RESIZE_EDGE_LEFT) != 0) {
                            val candidateW = (startBounds.width - dx).coerceAtLeast(minW)
                            newX = startBounds.x + (startBounds.width - candidateW)
                            newW = candidateW
                        }
                        if ((activeEdge and RESIZE_EDGE_TOP) != 0) {
                            val candidateH = (startBounds.height - dy).coerceAtLeast(minH)
                            newY = startBounds.y + (startBounds.height - candidateH)
                            newH = candidateH
                        }

                        window.setBounds(newX, newY, newW, newH)
                        event.consume()
                    }
                }
                MouseEvent.MOUSE_RELEASED -> {
                    if (resizing) {
                        resizing = false
                        activeEdge = RESIZE_EDGE_NONE
                        val edge = detectResizeEdge(windowPoint.x, windowPoint.y, window.width, window.height)
                        if (edge == RESIZE_EDGE_NONE) {
                            window.cursor = Cursor.getDefaultCursor()
                            wasOnEdge = false
                        }
                        event.consume()
                    }
                }
            }
        }

        val mask = AWTEvent.MOUSE_EVENT_MASK or AWTEvent.MOUSE_MOTION_EVENT_MASK
        Toolkit.getDefaultToolkit().addAWTEventListener(listener, mask)
        onDispose {
            Toolkit.getDefaultToolkit().removeAWTEventListener(listener)
        }
    }
} 