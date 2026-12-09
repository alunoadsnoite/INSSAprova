package com.inssaprova.app

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class AppUpdateTest {
    @Test fun comparesBetaVersions() {
        assertTrue(compareVersions("3.3.0-beta.1", "3.2.0-beta.2") > 0)
        assertTrue(compareVersions("v3.3.0", "3.3.0-beta.9") > 0)
        assertEquals(0, compareVersions("3.3.0-beta.1", "v3.3.0-beta.1"))
    }
    @Test fun picksNewestNonDraftReleaseAndApkAsset() {
        val json = """[
          {"tag_name":"v3.2.0-beta.2","html_url":"https://example/old","assets":[]},
          {"tag_name":"v3.3.0-beta.1","html_url":"https://example/new","assets":[
            {"name":"notes.txt","browser_download_url":"https://example/notes"},
            {"name":"INSSAprova-3.3.0-beta.1-release.apk","browser_download_url":"https://example/app.apk"}]},
          {"tag_name":"v9.9.9","draft":true,"html_url":"https://example/draft","assets":[]}
        ]"""
        val release = parseLatestRelease(json)
        assertEquals("3.3.0-beta.1", release?.version)
        assertEquals("https://example/app.apk", release?.downloadUrl)
    }
    @Test fun throttleIsDaily() {
        assertFalse(shouldCheckUpdate(1_000L, 1_000L + 60_000L))
        assertTrue(shouldCheckUpdate(0L, 25 * 60 * 60 * 1000L))
    }
}
