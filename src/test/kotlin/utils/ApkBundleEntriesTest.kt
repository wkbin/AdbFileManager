package utils

import kotlin.test.Test
import kotlin.test.assertEquals

class ApkBundleEntriesTest {
    @Test
    fun `picks compatible split APKs per module and keeps masters`() {
        val entries = listOf(
            "splits/base-master.apk", "splits/base-arm64_v8a.apk", "splits/base-x86_64.apk",
            "splits/base-mdpi.apk", "splits/base-xhdpi.apk", "splits/base-en.apk", "splits/base-fr.apk",
            "splits/feature-master.apk", "splits/feature-x86_64.apk", "standalones/standalone-arm64_v8a.apk"
        )
        assertEquals(
            listOf("splits/base-master.apk", "splits/base-x86_64.apk", "splits/base-xhdpi.apk",
                "splits/base-fr.apk", "splits/feature-master.apk", "splits/feature-x86_64.apk"),
            selectApkBundleEntries(entries, listOf("x86_64", "arm64-v8a"), 300, "fr-FR")
        )
    }

    @Test
    fun `keeps XAPK base and selects configuration APKs`() {
        val entries = listOf("com.example.apk", "config.arm64_v8a.apk", "config.x86.apk", "config.en.apk")
        assertEquals(
            listOf("com.example.apk", "config.arm64_v8a.apk", "config.en.apk"),
            selectApkBundleEntries(entries, listOf("arm64-v8a"), 320, "en-US")
        )
    }
}
