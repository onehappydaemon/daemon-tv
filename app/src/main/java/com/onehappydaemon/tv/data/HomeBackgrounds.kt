package com.onehappydaemon.tv.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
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
    private const val RefreshMs = 5 * 60_000L
    private const val RetryMs = 30_000L
    private const val MaxCatalogBytes = 256L * 1024
    private const val MaxImageBytes = 12L * 1024 * 1024
    private const val MaxCacheBytes = 96L * 1024 * 1024
    private val supportedFormats = setOf("jpg", "jpeg", "png", "webp")

    fun observe(context: Context, pkg: String, online: Boolean, seed: Int) = flow<ImageBitmap?> {
        val root = File(context.cacheDir, "home-backgrounds")
        val catalogFile = File(root, "backgrounds.json")
        val appDir = File(root, pkg)
        val random = Random(seed)
        val metrics = context.resources.displayMetrics
        val width = metrics.widthPixels.coerceIn(1, 2560)
        val height = metrics.heightPixels.coerceIn(1, 1440)
        val savedCatalog = readCatalog(catalogFile)
        var paths = savedCatalog?.get(pkg).orEmpty()
        var selected = paths.randomOrNull(random)
        var visible: File? = null

        suspend fun show(file: File): Boolean {
            val bitmap = decode(file, width, height) ?: return false
            bitmap.prepareToDraw()
            visible = file
            emit(bitmap.asImageBitmap())
            return true
        }

        if (savedCatalog == null || paths.isNotEmpty()) {
            val cached = (listOfNotNull(selected) + paths).map { imageFile(appDir, it) }
            val previous = appDir.listFiles { file -> file.extension == "image" }
                .orEmpty().sortedByDescending { it.lastModified() }
            for (file in (cached + previous).distinct()) if (show(file)) break
        }
        if (visible == null) emit(null)
        if (!online) return@flow

        // Skip downloads for cards passed over while the remote key is held.
        delay(200)
        while (true) {
            val catalogResult = refresh(catalogFile, "backgrounds.json", MaxCatalogBytes) {
                readCatalog(it) != null
            }
            var retry = catalogResult == Fetch.Failed
            val catalog = readCatalog(catalogFile)
            if (catalog != null) {
                val updated = catalog[pkg].orEmpty()
                if (updated != paths) {
                    val added = updated - paths.toSet()
                    selected = added.randomOrNull(random) ?: selected?.takeIf { it in updated }
                        ?: updated.randomOrNull(random)
                    paths = updated
                }
                if (paths.isEmpty() && visible != null) {
                    visible = null
                    emit(null)
                }
            }

            // Load the chosen image first, then cache the others for later selections.
            for (path in (listOfNotNull(selected) + paths).distinct()) {
                val file = imageFile(appDir, path)
                val result = refresh(file, path, MaxImageBytes) { temporary ->
                    val bitmap = decode(temporary, 256, 144) ?: return@refresh false
                    bitmap.recycle()
                    true
                }
                if (result == Fetch.Failed) retry = true
                if (visible == null || (path == selected && (visible != file || result == Fetch.Updated))) {
                    show(file)
                }
            }
            delay(if (retry) RetryMs else RefreshMs)
        }
    }.flowOn(Dispatchers.IO)

    private enum class Fetch { Current, Updated, Failed }

    private suspend fun refresh(file: File, path: String, limit: Long, validate: (File) -> Boolean): Fetch =
        downloads.withLock {
            val age = System.currentTimeMillis() - file.lastModified()
            if (file.isFile && age in 0 until RefreshMs) return@withLock Fetch.Current

            val url = base.newBuilder().addPathSegments(path).build()
            val tag = File(file.parentFile, file.name + ".etag")
            val request = Request.Builder().url(url)
            val coroutine = currentCoroutineContext()
            try {
                if (file.isFile && tag.isFile) request.header("If-None-Match", tag.readText())
                client.newCall(request.build()).execute().use { response ->
                    if (response.code == 304 && file.isFile) {
                        file.setLastModified(System.currentTimeMillis())
                        return@withLock Fetch.Current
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
                        if (file.extension == "image") trimCache(folder.parentFile, file)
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
            if (file.delete()) {
                size -= length
                File(file.parentFile, file.name + ".etag").delete()
            }
            if (size <= MaxCacheBytes) break
        }
    }
}
