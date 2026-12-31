package com.onehappydaemon.tv.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.buffer
import okio.sink
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.random.Random

internal object HomeBackgrounds {
    private val base = "https://raw.githubusercontent.com/onehappydaemon/daemon-tv-backgrounds/main/".toHttpUrl()
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
    private val downloads = Mutex()
    private val lastShown = LruCache<String, File>(64)
    private val decoded = object : LruCache<File, ImageBitmap>(20 * 1024 * 1024) {
        override fun sizeOf(key: File, value: ImageBitmap) = value.asAndroidBitmap().allocationByteCount
    }
    private const val CatalogRefreshMs = 30_000L
    private const val ImageRefreshMs = 60_000L
    private const val MaxCatalogBytes = 256L * 1024
    private const val MaxImageBytes = 12L * 1024 * 1024
    private const val MaxCacheBytes = 96L * 1024 * 1024
    private val supportedFormats = setOf("jpg", "jpeg", "png", "webp")

    class Selection internal constructor(
        val pkg: String,
        internal val previous: File?,
    ) {
        internal var path: String? = null
        internal var shown: File? = null
    }

    fun select(pkg: String) = Selection(pkg, lastShown.get(pkg))

    fun observe(context: Context, selection: Selection, online: Boolean) = flow<ImageBitmap?> {
        val pkg = selection.pkg
        val root = File(context.cacheDir, "home-backgrounds")
        val catalogFile = File(root, "backgrounds.json")
        val appDir = File(root, pkg)
        val metrics = context.resources.displayMetrics
        val width = metrics.widthPixels.coerceIn(1, 1920)
        val height = metrics.heightPixels.coerceIn(1, 1080)
        var paths = readCatalog(catalogFile)?.get(pkg).orEmpty()
        var visible: File? = null

        fun choose(candidates: List<String>): String? =
            candidates.filter { imageFile(appDir, it) != selection.previous }.randomOrNull(Random)
                ?: candidates.randomOrNull(Random)

        if (selection.path !in paths) selection.path = choose(paths)

        suspend fun show(file: File): Boolean {
            if (!file.isFile) return false
            val image = decoded.get(file) ?: (decode(file, width, height) ?: return false)
                .apply { prepareToDraw() }
                .asImageBitmap().also { decoded.put(file, it) }
            visible = file
            selection.shown = file
            lastShown.put(pkg, file)
            emit(image)
            return true
        }

        suspend fun showCached() {
            val shown = selection.shown?.takeIf { file -> paths.any { imageFile(appDir, it) == file } }
            val cached = (listOfNotNull(selection.path) + paths.shuffled()).map { imageFile(appDir, it) }
            val preferred = cached.filterNot { it == selection.previous } +
                cached.filter { it == selection.previous }
            for (file in (listOfNotNull(shown) + preferred).distinct()) if (show(file)) return
            visible = null
            selection.shown = null
            emit(null)
        }

        showCached()
        if (!online) return@flow

        // Skip downloads for cards passed over while the remote key is held.
        delay(200)
        while (true) {
            refresh(catalogFile, "backgrounds.json", MaxCatalogBytes) {
                readCatalog(it) != null
            }
            val catalog = readCatalog(catalogFile)
            if (catalog != null) {
                val updated = catalog[pkg].orEmpty()
                if (updated != paths) {
                    val added = updated - paths.toSet()
                    selection.path = choose(added) ?: selection.path?.takeIf { it in updated } ?: choose(updated)
                    paths = updated
                }
                val current = visible
                if (current != null && paths.none { imageFile(appDir, it) == current }) {
                    showCached()
                }
            }

            // Load the chosen image first, then cache the others for later selections.
            for (path in (listOfNotNull(selection.path) + paths).distinct()) {
                val file = imageFile(appDir, path)
                val result = refresh(file, path, MaxImageBytes) { temporary ->
                    val bitmap = decode(temporary, 256, 144) ?: return@refresh false
                    bitmap.recycle()
                    true
                }
                if (result == Fetch.Removed && visible == file) {
                    showCached()
                } else if (visible == null || (path == selection.path && (visible != file || result == Fetch.Updated))) {
                    show(file)
                }
            }
            delay(CatalogRefreshMs)
        }
    }.flowOn(Dispatchers.IO)

    private enum class Fetch { Current, Updated, Failed, Removed }

    private suspend fun refresh(file: File, path: String, limit: Long, validate: (File) -> Boolean): Fetch =
        downloads.withLock {
            val isImage = file.extension == "image"
            val interval = if (isImage) ImageRefreshMs else CatalogRefreshMs
            val age = System.currentTimeMillis() - file.lastModified()
            if (file.isFile && age in 0 until interval) return@withLock Fetch.Current

            val url = base.newBuilder().addPathSegments(path).apply {
                // GitHub can serve a cached raw manifest after a commit on main.
                if (!isImage) addQueryParameter("check", (System.currentTimeMillis() / interval).toString())
            }.build()
            val tag = File(file.parentFile, file.name + ".etag")
            val request = Request.Builder().url(url).header("Cache-Control", "no-cache")
            val coroutine = currentCoroutineContext()
            try {
                if (file.isFile && tag.isFile) request.header("If-None-Match", tag.readText())
                client.newCall(request.build()).execute().use { response ->
                    if (response.code == 304 && file.isFile) {
                        file.setLastModified(System.currentTimeMillis())
                        if (!isImage) pruneUnlisted(file)
                        return@withLock Fetch.Current
                    }
                    if (isImage && (response.code == 404 || response.code == 410)) {
                        evictImage(file)
                        return@withLock Fetch.Removed
                    }
                    val body = response.body
                    if (!response.isSuccessful || body == null || body.contentLength() > limit) {
                        return@withLock Fetch.Failed
                    }
                    val folder = file.parentFile ?: return@withLock Fetch.Failed
                    folder.mkdirs()
                    val temporary = File.createTempFile("background-", ".part", folder)
                    try {
                        val source = body.source()
                        temporary.sink().buffer().use { sink ->
                            var total = 0L
                            while (!source.exhausted()) {
                                coroutine.ensureActive()
                                total += source.read(sink.buffer, 8192L)
                                if (total > limit) return@withLock Fetch.Failed
                                sink.emitCompleteSegments()
                            }
                        }
                        if (!validate(temporary)) return@withLock Fetch.Failed
                        coroutine.ensureActive()
                        tag.delete()
                        if (!temporary.renameTo(file)) return@withLock Fetch.Failed
                        response.header("ETag")?.let { value -> runCatching { tag.writeText(value) } }
                        if (isImage) {
                            decoded.remove(file)
                            trimCache(folder.parentFile, file)
                        } else {
                            pruneUnlisted(file)
                        }
                        Fetch.Updated
                    } finally {
                        temporary.delete()
                    }
                }
            } catch (_: IOException) {
                Fetch.Failed
            }
        }

    private fun readCatalog(file: File): Map<String, List<String>>? = runCatching {
        if (!file.isFile || file.length() > MaxCatalogBytes) return null
        Json.decodeFromString<Map<String, List<String>>>(file.readText()).mapValues { (_, paths) ->
            paths.filter { path ->
                path.startsWith("backgrounds/") &&
                    path.split('/').all { segment ->
                        segment.isNotEmpty() && segment != "." && segment != ".." &&
                            segment.none { it == '\\' || it.isISOControl() }
                    } && path.substringAfterLast('.').lowercase() in supportedFormats
            }.distinct()
        }
    }.getOrNull()

    private fun imageFile(directory: File, path: String) =
        File(directory, UUID.nameUUIDFromBytes(path.toByteArray()).toString() + ".image")

    private fun pruneUnlisted(catalogFile: File) {
        val catalog = readCatalog(catalogFile) ?: return
        for (folder in catalogFile.parentFile?.listFiles().orEmpty()) {
            if (!folder.isDirectory) continue
            val allowed = catalog[folder.name].orEmpty().mapTo(HashSet()) { imageFile(folder, it) }
            for (file in folder.listFiles().orEmpty()) {
                val image = when {
                    file.extension == "image" -> file
                    file.name.endsWith(".image.etag") -> File(folder, file.name.removeSuffix(".etag"))
                    else -> continue
                }
                if (image !in allowed) evictImage(image)
            }
        }
    }

    private fun evictImage(file: File): Boolean {
        decoded.remove(file)
        file.parentFile?.name?.let { pkg ->
            if (lastShown.get(pkg) == file) lastShown.remove(pkg)
        }
        File(file.parentFile, file.name + ".etag").delete()
        return file.delete()
    }

    private fun decode(file: File, width: Int, height: Int): Bitmap? {
        if (!file.isFile) return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        var sample = 1
        while (options.outWidth / sample > width * 3 / 2 || options.outHeight / sample > height * 3 / 2) {
            sample *= 2
        }
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        return BitmapFactory.decodeFile(file.path, options)
    }

    private fun trimCache(root: File?, newest: File) {
        val files = root?.walkTopDown()?.filter { it.isFile && it.extension == "image" }?.toList().orEmpty()
        var size = files.sumOf { it.length() }
        if (size <= MaxCacheBytes) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (file == newest) continue
            val length = file.length()
            if (evictImage(file)) size -= length
            if (size <= MaxCacheBytes) break
        }
    }
}
