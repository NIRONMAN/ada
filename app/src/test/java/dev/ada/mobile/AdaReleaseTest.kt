package dev.ada.mobile

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class AdaReleaseTest {
    private val tag = "ada-ci-47661449215-12-v42"
    private val assetUrl = "https://github.com/NIRONMAN/ada/releases/download/$tag/Ada.apk"

    @Test
    fun releaseMustBeNewerThanInstalledBuild() {
        assertEquals(AdaRelease(tag, 42, 9000), AdaRelease.parse(metadata(), 41))
        assertNull(AdaRelease.parse(metadata(), 42))
        assertNull(AdaRelease.parse(metadata(), 43))
        assertNull(AdaRelease.parse(metadata().put("tag_name", "ada-ci-47661449215-1"), 2))
    }

    @Test
    fun metadataCannotSelectAnotherOriginOrAsset() {
        assertThrows(IOException::class.java) {
            AdaRelease.parse(metadata("https://github.com/another/ada/releases/download/$tag/Ada.apk"), 2)
        }
        assertThrows(IOException::class.java) {
            AdaRelease.parse(metadata().put("prerelease", true), 2)
        }
        assertThrows(IOException::class.java) {
            AdaRelease.parse(metadata().put("assets", JSONArray()), 2)
        }
        assertNull(AdaRelease.from("ada-ci-1-1-v2147483648", 9000))
        assertNull(AdaRelease.from(tag, AdaRelease.MAX_APK_BYTES + 1))
    }

    @Test
    fun redirectsRequireAnExactHttpsAssetHost() {
        val start = assetUrl.toHttpUrl()
        val location = "https://release-assets.githubusercontent.com/github-production-release-asset/ada"
        assertEquals(location.toHttpUrl(), AdaReleaseChannel.allowedRedirect(start, location))
        assertNull(AdaReleaseChannel.allowedRedirect(start, location.replace("https", "http")))
        assertNull(AdaReleaseChannel.allowedRedirect(start, location.replace(".com/", ".com.example.com/")))
        assertNull(AdaReleaseChannel.allowedRedirect(start, location.replace(".com/", ".com:8443/")))
        assertNull(AdaReleaseChannel.allowedRedirect(start, location.replace("://", "://user@")))
        assertNull(AdaReleaseChannel.allowedRedirect(start, "/NIRONMAN/another/releases/download/Ada.apk"))
    }

    private fun metadata(url: String = assetUrl): JSONObject = JSONObject()
        .put("tag_name", tag)
        .put("draft", false)
        .put("prerelease", false)
        .put("assets", JSONArray().put(JSONObject()
            .put("name", "Ada.apk")
            .put("state", "uploaded")
            .put("size", 9000)
            .put("browser_download_url", url)))
}
