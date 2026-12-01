package data.remote.adb

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.Decoder
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class WirelessQrPairingTest {
    @Test
    fun `QR code contains Android pairing credentials that change for each session`() {
        val pairing = WirelessQrPairing.create()
        val nextPairing = WirelessQrPairing.create()
        assertTrue(pairing.serviceName.matches(Regex("studio-[a-zA-Z0-9]{10}")))
        assertTrue(pairing.password.matches(Regex("[a-zA-Z0-9]{16}")))
        assertNotEquals(pairing.serviceName, nextPairing.serviceName)
        assertNotEquals(pairing.password, nextPairing.password)

        val image = QRCodeWriter().encode(pairing.payload, BarcodeFormat.QR_CODE, 0, 0)
        val bounds = image.enclosingRectangle
        val modules = Array(bounds[3]) { y -> BooleanArray(bounds[2]) { x -> image[bounds[0] + x, bounds[1] + y] } }
        assertEquals("WIFI:T:ADB;S:${pairing.serviceName};P:${pairing.password};;", Decoder().decode(modules).text)
    }

    @Test
    fun `scan pairs with the matching service and connects to the device TLS port`() = runBlocking {
        val pairing = WirelessQrPairing.create()
        val services = parseAdbMdnsServices(listOf(
            "List of discovered mdns services",
            "some-other-pairing\t_adb-tls-pairing._tcp\t192.0.2.5:38123",
            "${pairing.serviceName}\t_adb-tls-pairing._tcp\t192.0.2.9:47000",
            "legacy\t_adb._tcp\t192.0.2.9:5555",
            "adb-other\t_adb-tls-connect._tcp\t192.0.2.8:43000",
            "adb-phone2\t_adb-tls-connect._tcp\t192.0.2.7:43003",
            "adb-phone-qk6Lm9\t_adb-tls-connect._tcp\t192.0.2.9:43001",
            "adb-invalid\t_adb-tls-connect._tcp\t192.0.2.9:70000"
        ))
        assertEquals(5, services.size)
        val scanned = awaitQrPairingEndpoint(pairing) { services }
        assertEquals(WirelessEndpoint(pairing.serviceName, "192.0.2.9", 47000, ADB_TLS_PAIRING), scanned)
        val expected = WirelessEndpoint("adb-phone-qk6Lm9", "192.0.2.9", 43001, ADB_TLS_CONNECT)
        assertEquals(expected, awaitQrConnectionEndpoint(scanned, { services }, "adb-phone"))
        assertEquals(expected, awaitQrConnectionEndpoint(scanned, { services }))
    }
}
