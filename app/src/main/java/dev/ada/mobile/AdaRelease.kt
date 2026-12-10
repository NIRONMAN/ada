package dev.ada.mobile

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

internal data class AdaRelease(val tag: String, val version: Int, val size: Long) {
    val url: HttpUrl get() = "https://github.com/NIRONMAN/ada/releases/download/$tag/Ada.apk".toHttpUrl()

    companion object {
        private val versionedTag = Regex("ada-ci-[1-9][0-9]*-[1-9][0-9]*-v([1-9][0-9]*)")
        private val legacyTag = Regex("ada-ci-[1-9][0-9]*-[1-9][0-9]*")
        const val MAX_APK_BYTES = 128L * 1024 * 1024

        fun from(tag: String, size: Long): AdaRelease? {
            val version = versionedTag.matchEntire(tag)?.groupValues?.get(1)?.toIntOrNull()
                ?: return null
            return if (version in 3..2_100_000_000 && size in 1..MAX_APK_BYTES) {
                AdaRelease(tag, version, size)
            } else null
        }

        fun parse(json: JSONObject, installedVersion: Long): AdaRelease? {
            val tag = json.getString("tag_name")
            if (json.getBoolean("draft") || json.getBoolean("prerelease")) throw IOException("Unexpected release")
            if (legacyTag.matches(tag)) return null
            val assets = json.getJSONArray("assets")
            val asset = (0 until assets.length()).map(assets::getJSONObject)
                .singleOrNull { it.optString("name") == "Ada.apk" && it.optString("state") == "uploaded" }
                ?: throw IOException("Missing Ada APK")
            val release = from(tag, asset.getLong("size")) ?: throw IOException("Invalid release version or size")
            if (asset.getString("browser_download_url") != release.url.toString()) {
                throw IOException("Unexpected APK location")
            }
            return release.takeIf { it.version > installedVersion }
        }
    }
}

internal object AdaReleaseChannel {
    private val api = "https://api.github.com/repos/NIRONMAN/ada/releases/latest".toHttpUrl()
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .callTimeout(3, TimeUnit.MINUTES)
        .build()
    private val assetHosts = setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com")

    fun latest(installedVersion: Long): AdaRelease? {
        return client.newCall(Request.Builder().url(api).build()).execute().use { response ->
            val body = response.body
            if (!response.isSuccessful || body == null) throw IOException("Release lookup failed")
            val source = body.source()
            if (source.request(256 * 1024 + 1L)) throw IOException("Release metadata is too large")
            AdaRelease.parse(JSONObject(source.readUtf8()), installedVersion)
        }
    }

    fun download(release: AdaRelease, destination: File) {
        var url = release.url
        repeat(4) {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isRedirect) {
                    saveApk(response, destination, release.size)
                    return
                }
                url = allowedRedirect(url, response.header("Location"))
                    ?: throw IOException("Unexpected download redirect")
            }
        }
        throw IOException("Too many download redirects")
    }

    internal fun allowedRedirect(from: HttpUrl, location: String?): HttpUrl? {
        val target = location?.let(from::resolve) ?: return null
        return target.takeIf {
            it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty() &&
                it.host in assetHosts
        }
    }

    private fun saveApk(response: Response, destination: File, size: Long) {
        val body = response.body
        if (!response.isSuccessful || body == null) throw IOException("APK download failed")
        var received = 0L
        body.byteStream().use { input ->
            destination.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    received += count
                    if (received > size) throw IOException("APK exceeds the advertised size")
                    output.write(buffer, 0, count)
                }
            }
        }
        if (received != size) throw IOException("Incomplete APK download")
    }
}
