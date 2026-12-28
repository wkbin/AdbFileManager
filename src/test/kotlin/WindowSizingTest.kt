import view.components.detectResizeEdge
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WindowSizingTest {
    @Test
    fun `uses screen-relative size on a scaled desktop`() {
        val size = calculateInitialWindowSize(1536, 864)

        assertEquals(1260, size.width)
        assertEquals(726, size.height)
    }

    @Test
    fun `never exceeds available work area on a small display`() {
        val size = calculateInitialWindowSize(800, 600)

        assertTrue(size.width <= 752)
        assertTrue(size.height <= 564)
    }

    @Test
    fun `keeps a useful minimum on a regular desktop`() {
        val size = calculateInitialWindowSize(1366, 768)

        assertTrue(size.width >= 960)
        assertTrue(size.height >= 640)
    }

    @Test
    fun `detects undecorated window resize edges and corners accurately`() {
        // Interior
        assertEquals(0, detectResizeEdge(100, 100, 800, 600, border = 6))
        // 4 edges: left=1, right=2, top=4, bottom=8
        assertEquals(1, detectResizeEdge(2, 100, 800, 600, border = 6))
        assertEquals(2, detectResizeEdge(798, 100, 800, 600, border = 6))
        assertEquals(4, detectResizeEdge(100, 3, 800, 600, border = 6))
        assertEquals(8, detectResizeEdge(100, 597, 800, 600, border = 6))
        // 4 corners
        assertEquals(1 or 4, detectResizeEdge(1, 1, 800, 600, border = 6))
        assertEquals(2 or 4, detectResizeEdge(799, 2, 800, 600, border = 6))
        assertEquals(1 or 8, detectResizeEdge(0, 599, 800, 600, border = 6))
        assertEquals(2 or 8, detectResizeEdge(800, 600, 800, 600, border = 6))
        // Invalid dimensions
        assertEquals(0, detectResizeEdge(0, 0, 0, 600, border = 6))
    }
}
