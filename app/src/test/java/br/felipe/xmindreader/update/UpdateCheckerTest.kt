package br.felipe.xmindreader.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateCheckerTest {

    @Test
    fun compareVersionsHandlesNumericSegments() {
        assertTrue(UpdateChecker.compareVersions("1.10.0", "1.9.9") > 0)
        assertTrue(UpdateChecker.compareVersions("1.9.9", "1.10.0") < 0)
        assertTrue(UpdateChecker.compareVersions("2.0", "1.99.99") > 0)
        assertEquals(0, UpdateChecker.compareVersions("1.2", "1.2.0"))
        assertEquals(0, UpdateChecker.compareVersions("v1.2.0", "1.2.0"))
        assertEquals(0, UpdateChecker.compareVersions("1.0.0", "v1.0.0"))
        assertTrue(UpdateChecker.compareVersions("1.0.1", "1.0.0") > 0)
    }

    @Test
    fun parseLatestReleaseExtractsApkAsset() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "name": "v1.2.0 — Recursos novos",
              "html_url": "https://github.com/HornetoMano/xmind-reader-android/releases/tag/v1.2.0",
              "published_at": "2026-12-15T00:00:00Z",
              "assets": [
                { "name": "checksums.txt",
                  "browser_download_url": "https://example.com/checksums.txt" },
                { "name": "xmind-reader-debug.apk",
                  "browser_download_url": "https://example.com/xmind-reader-debug.apk" }
              ]
            }
        """.trimIndent()

        val update = UpdateChecker.parseLatestRelease(json)
        assertEquals("v1.2.0", update?.tagName)
        assertEquals("1.2.0", update?.versionName)
        assertEquals("v1.2.0 — Recursos novos", update?.releaseName)
        assertEquals("https://example.com/xmind-reader-debug.apk", update?.apkUrl)
        assertEquals("2026-12-15T00:00:00Z", update?.publishedAt)
    }

    @Test
    fun parseLatestReleaseToleratesMissingFields() {
        assertNull(UpdateChecker.parseLatestRelease("{}"))
        assertNull(UpdateChecker.parseLatestRelease("isso não é json"))
        val minimal = UpdateChecker.parseLatestRelease("""{"tag_name":"v2.0"}""")
        assertEquals("2.0", minimal?.versionName)
        assertEquals("v2.0", minimal?.releaseName)
        assertNull(minimal?.apkUrl)
        assertEquals(UpdateChecker.RELEASES_PAGE_URL, minimal?.releaseUrl)
    }
}
