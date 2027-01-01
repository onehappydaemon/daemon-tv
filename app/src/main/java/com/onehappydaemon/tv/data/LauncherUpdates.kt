package com.onehappydaemon.tv.data

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.onehappydaemon.tv.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal object LauncherUpdates {
    private const val REPOSITORY = "onehappydaemon/daemon-tv"
    private const val APK_NAME = "daemon-tv.apk"
    private const val HOME_APK_PREFIX = "daemon-tv-home-"
    private const val HOME_PACKAGE = "com.onehappydaemon.tv.homebutton"
    private val homeAssetPattern = Regex("daemon-tv-home-([0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9})(?:-release)?\\.apk")
    private const val MAX_APK_BYTES = 64L * 1024 * 1024
    private const val MAX_RELEASE_BYTES = 512L * 1024
    private const val APK_MIME = "application/vnd.android.package-archive"
    private val versionPattern = Regex("v?([0-9]{1,9})\\.([0-9]{1,9})\\.([0-9]{1,9})")
    private val assetNamePattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]*\\.apk")
    private val digestPattern = Regex("sha256:[0-9a-f]{64}")
    private val assetHosts = setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com")
    private val json = Json { ignoreUnknownKeys = true }
    private val downloadLock = Mutex()
    private val http by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .callTimeout(2, TimeUnit.MINUTES)
            .build()
    }

    data class Release(
        val packageName: String,
        @StringRes val label: Int,
        val version: String,
        val url: HttpUrl,
        val size: Long,
        val digest: String?,
    )
    class UpdateException(@StringRes val messageRes: Int) : Exception()

    @Serializable
    private data class PublishedRelease(@SerialName("tag_name") val tag: String, val assets: List<Asset>)

    @Serializable
    private data class Asset(
        val name: String,
        val state: String,
        val size: Long,
        val digest: String? = null,
    )

    suspend fun check(context: Context): List<Release> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val installed = pm.getPackageInfo(context.packageName, 0)
        val home = try {
            pm.getPackageInfo(HOME_PACKAGE, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
        val request = Request.Builder()
            .url("https://api.github.com/repos/$REPOSITORY/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .build()
        val body = http.newCall(request).execute().use { response ->
            if (response.code == 404) throw UpdateException(R.string.update_release_unavailable)
            if (!response.isSuccessful) throw IOException("GitHub release request failed")
            val source = response.body?.source() ?: throw IOException("Missing release body")
            if (source.request(MAX_RELEASE_BYTES + 1)) throw IOException("Release response is too large")
            source.readUtf8()
        }
        selectReleases(body, installed.packageName, installed.versionName.orEmpty(), home?.versionName)
    }

    private fun selectReleases(
        body: String,
        launcherPackage: String,
        launcherVersion: String,
        homeVersion: String?,
    ): List<Release> {
        val published = json.decodeFromString<PublishedRelease>(body)
        val version = published.tag.removePrefix("v")
        val apkAssets = published.assets.filter { it.state == "uploaded" && assetNamePattern.matches(it.name) }
        val launcherAssets = apkAssets.filterNot { it.name.startsWith(HOME_APK_PREFIX) }
        val launcherAsset = launcherAssets.singleOrNull { it.name == "daemon-tv-$version-release.apk" }
            ?: launcherAssets.singleOrNull { it.name == APK_NAME }
            ?: launcherAssets.singleOrNull()
        val launcherNeedsUpdate = compareVersions(version, launcherVersion) > 0

        val homeUpdate = homeVersion?.let { current ->
            apkAssets.mapNotNull { asset ->
                val assetVersion = homeAssetPattern.matchEntire(asset.name)?.groupValues?.get(1)
                    ?: return@mapNotNull null
                if (compareVersions(assetVersion, current) > 0) assetVersion to asset else null
            }.maxWithOrNull { left, right ->
                val versionOrder = compareVersions(left.first, right.first)
                if (versionOrder != 0) versionOrder
                else left.second.name.endsWith("-release.apk").compareTo(right.second.name.endsWith("-release.apk"))
            }?.let { (assetVersion, asset) ->
                release(published.tag, HOME_PACKAGE, R.string.update_home_name, assetVersion, asset)
            }
        }

        if (launcherNeedsUpdate && launcherAsset == null && homeUpdate == null) {
            throw UpdateException(R.string.update_missing_apk)
        }
        return listOfNotNull(
            if (launcherNeedsUpdate && launcherAsset != null) {
                release(published.tag, launcherPackage, R.string.app_name, version, launcherAsset)
            } else null,
            homeUpdate,
        )
    }

    private fun release(tag: String, packageName: String, @StringRes label: Int, version: String, asset: Asset): Release {
        val url = "https://github.com/$REPOSITORY/releases/download".toHttpUrl().newBuilder()
            .addPathSegment(tag)
            .addPathSegment(asset.name)
            .build()
        return Release(packageName, label, version, url, asset.size, asset.digest)
    }

    private fun compareVersions(left: String, right: String): Int {
        val lhs = versionParts(left)
        val rhs = versionParts(right)
        val firstDifference = lhs.indices.firstOrNull { lhs[it] != rhs[it] } ?: return 0
        return lhs[firstDifference].compareTo(rhs[firstDifference])
    }

    private fun versionParts(version: String): List<Int> =
        versionPattern.matchEntire(version)?.groupValues?.drop(1)?.map(String::toInt)
            ?: throw UpdateException(R.string.update_invalid_version)

    suspend fun download(context: Context, release: Release): File = withContext(Dispatchers.IO) {
        downloadLock.withLock {
            if (release.size !in 1..MAX_APK_BYTES || release.digest?.let(digestPattern::matches) == false) {
                throw UpdateException(R.string.update_invalid_apk)
            }
            val root = File(context.cacheDir, "updates")
            val ready = File(root, "ready")
            if (!ready.mkdirs() && !ready.isDirectory) throw IOException("Cannot create update directory")
            val partial = File(root, "download.apk")
            try {
                downloadApk(release, partial)
                verifyApk(context, partial, release)
                currentCoroutineContext().ensureActive()
                val apk = File(ready, "${release.packageName}.apk")
                if (!partial.renameTo(apk)) throw IOException("Cannot stage update APK")
                apk
            } finally {
                partial.delete()
            }
        }
    }

    private suspend fun downloadApk(release: Release, destination: File) {
        val digest = release.digest?.let { MessageDigest.getInstance("SHA-256") }
        openAsset(release.url).use { response ->
            val body = response.body ?: throw IOException("Missing APK body")
            if (!response.isSuccessful) throw IOException("GitHub APK request failed")
            val size = body.contentLength()
            if (size >= 0 && size != release.size) throw UpdateException(R.string.update_invalid_apk)
            body.byteStream().use { input ->
                destination.outputStream().buffered().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > release.size) throw UpdateException(R.string.update_invalid_apk)
                        digest?.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                    if (total != release.size) throw UpdateException(R.string.update_invalid_apk)
                }
            }
        }
        if (digest != null) {
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if ("sha256:$actual" != release.digest) throw UpdateException(R.string.update_invalid_apk)
        }
    }

    private fun openAsset(downloadUrl: HttpUrl): Response {
        var url = downloadUrl
        repeat(4) {
            val response = http.newCall(Request.Builder().url(url).build()).execute()
            if (!response.isRedirect) return response
            val next = response.use { it.header("Location")?.let(url::resolve) }
            if (next == null || !next.isHttps || next.port != 443 || next.host !in assetHosts ||
                next.username.isNotEmpty() || next.password.isNotEmpty()
            ) throw IOException("Unexpected APK redirect")
            url = next
        }
        throw IOException("Too many APK redirects")
    }

    @Suppress("DEPRECATION")
    private fun verifyApk(context: Context, apk: File, release: Release) {
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else PackageManager.GET_SIGNATURES
        val pm = context.packageManager
        val installed = try {
            pm.getPackageInfo(release.packageName, flags)
        } catch (_: PackageManager.NameNotFoundException) {
            throw UpdateException(R.string.update_invalid_apk)
        }
        val update = pm.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: throw UpdateException(R.string.update_invalid_apk)
        if (update.packageName != installed.packageName || update.versionName != release.version ||
            PackageInfoCompat.getLongVersionCode(update) <= PackageInfoCompat.getLongVersionCode(installed)
        ) throw UpdateException(R.string.update_invalid_apk)

        val signers = signers(installed)
        if (signers.isEmpty() || signers(update) != signers) {
            throw UpdateException(R.string.update_wrong_signature)
        }
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<Signature> = if (Build.VERSION.SDK_INT >= 28) {
        info.signingInfo?.apkContentsSigners.orEmpty().toSet()
    } else {
        info.signatures.orEmpty().toSet()
    }

    fun openInstallPermissionSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()) return false
        val packageUri = Uri.fromParts("package", context.packageName, null)
        return try {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri))
            true
        } catch (_: ActivityNotFoundException) {
            // Some TV firmware only offers this permission through the installer.
            false
        }
    }

    fun installerIntent(context: Context, apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = ClipData.newRawUri(apk.name, uri) }
    }
}
