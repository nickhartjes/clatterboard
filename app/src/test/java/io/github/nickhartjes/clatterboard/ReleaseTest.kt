package io.github.nickhartjes.clatterboard

import io.github.nickhartjes.clatterboard.update.Release
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    @Test fun comparesVersionsByNumber() {
        assertTrue(Release.isNewer("1.10.0", "1.9.9"))
        assertTrue(Release.isNewer("2.0", "1.99.99"))
        assertFalse(Release.isNewer("1.1", "1.1.0"))
        assertFalse(Release.isNewer("1.0.9", "1.1.0"))
        assertFalse(Release.isNewer("nonsense", "1.0.0"))
    }

    @Test fun readsTheAppFileOfARelease() {
        val r = Release.parse(
            """{"tag_name":"v1.2.0","assets":[{"name":"notes.txt","browser_download_url":"x"},
               {"name":"split-flap-1.2.0.apk","browser_download_url":"https://example.com/a.apk","digest":"sha256:ab12"}]}""",
        )
        assertEquals(Release("1.2.0", "https://example.com/a.apk", "ab12"), r)
        assertNull(Release.parse("""{"tag_name":"v1.2.0","assets":[]}"""))
    }
}
