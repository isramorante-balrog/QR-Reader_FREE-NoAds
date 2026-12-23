package io.github.isramorantebalrog.qrreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    @Test
    fun comparesVersionsByNumber() {
        assertTrue(Updates.isNewer("1.10.0", "1.9.9"))
        assertTrue(Updates.isNewer("2", "1.9"))
        assertTrue(Updates.isNewer("1.1.1", "1.1"))
        assertFalse(Updates.isNewer("1.1", "1.1.0"))
        assertFalse(Updates.isNewer("1.0.9", "1.1.0"))
    }

    @Test
    fun readsTheVersionFromTheRedirect() {
        val base = "https://github.com/isramorante-balrog/QR-Reader_FREE-NoAds"
        assertEquals("1.2.3", Updates.versionIn("$base/releases/tag/v1.2.3"))
        assertEquals("2.0", Updates.versionIn("$base/releases/tag/2.0"))
        for (other in listOf(null, "", "$base/releases", "$base/releases/tag/beta", "$base/releases/tag/v1.2-rc1", "https://github.com/login")) {
            assertEquals(null, Updates.versionIn(other))
        }
    }
}
