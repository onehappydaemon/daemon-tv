package com.onehappydaemon.tv.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.util.DisplayMetrics
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.onehappydaemon.tv.ui.tileColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * @Immutable lets Compose SKIP recomposing cards whose entry didn't change —
 * without it every focus move re-rendered (and re-uploaded) every visible
 * bitmap, which was the main source of jank on weak TV GPUs.
 */
@Immutable
data class AppEntry(
    val pkg: String,
    val label: String,
    /** 16:9 leanback banner if the app ships one, pre-rasterized (drawable released) */
    val banner: ImageBitmap?,
    val icon: ImageBitmap?,
    val iconPackage: String,
    val iconResource: Int,
    /** Tile color precomputed at scan time — never hashed during composition. */
    val tile: Color,
    /** lastUpdateTime of the package — used to reuse entries across rescans. */
    val stamp: Long,
    val description: String,
    val highlight: Color,
)

object AppRepository {

    // Redmi exposes firmware utilities as launcher tiles.
    private val firmwareShortcuts = setOf("com.mitv.tvhome", "com.xiaomi.voicecontrol", "com.xiaomi.mitv.tvmanager")

    private data class FeaturedIconKey(val pkg: String, val stamp: Long, val sizePx: Int)

    private val featuredIcons = object : LruCache<FeaturedIconKey, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: FeaturedIconKey, value: Bitmap) = value.allocationByteCount
    }

    /** Last successful scan — lets a relaunched activity render instantly. */
    @Volatile
    var memoryCache: List<AppEntry>? = null
        private set

    // Scanning decodes + lossless-WebP-compresses every banner; on the plain
    // 64-thread Dispatchers.IO that pins every core on a weak TV and starves the
    // render thread, so the breathing loading logo drops frames. Cap it to leave
    // a core free — still concurrent, just not scorched-earth.
    // ponytail: cores-1 (min 2); revisit only if scan wall-time regresses.
    private val scanDispatcher = Dispatchers.IO.limitedParallelism(
        (Runtime.getRuntime().availableProcessors() - 1).coerceAtLeast(2)
    )

    internal suspend fun loadFeaturedIcon(context: Context, app: AppEntry, sizePx: Int): ImageBitmap? =
        withContext(scanDispatcher) {
            if (app.iconResource == 0 || sizePx <= 0) return@withContext null
            val key = FeaturedIconKey(app.pkg, app.stamp, sizePx)
            featuredIcons.get(key)?.let { return@withContext it.asImageBitmap() }

            val bitmap = runCatching {
                val resources = context.packageManager.getResourcesForApplication(app.iconPackage)
                val density = maxOf(DisplayMetrics.DENSITY_XXXHIGH, context.resources.displayMetrics.densityDpi)
                val icon = resources.getDrawableForDensity(app.iconResource, density, null)
                    ?: return@withContext null
                val original = (icon as? BitmapDrawable)?.bitmap
                val width = original?.width ?: icon.intrinsicWidth.coerceAtLeast(1)
                val height = original?.height ?: icon.intrinsicHeight.coerceAtLeast(1)
                val scale = sizePx.toFloat() / maxOf(width, height)

                // Draw scalable resources at the display size and preserve smaller bitmaps as-is.
                if (original != null && scale >= 1f) original else icon.toBitmap(
                    (width * scale).roundToInt().coerceAtLeast(1),
                    (height * scale).roundToInt().coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                )
            }.getOrNull() ?: return@withContext null

            bitmap.prepareToDraw()
            featuredIcons.put(key, bitmap)
            bitmap.asImageBitmap()
        }

    suspend fun scan(context: Context): List<AppEntry> = coroutineScope {
        val pm = context.packageManager
        val cacheDir = File(context.filesDir, "iconcache").apply { mkdirs() }

        // Cap banner textures to fit low-memory TVs and high-density displays.
        val density = context.resources.displayMetrics.density
        val bannerW = (270 * density).toInt().coerceIn(320, 720)
        val bannerH = bannerW * 9 / 16
        val validCacheNames = java.util.Collections.synchronizedSet(HashSet<String>())

        // 1) Fast pass: collect unique launchable activities.
        val candidates = LinkedHashMap<String, android.content.pm.ResolveInfo>()
        val intents = listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
        )
        for (intent in intents) {
            for (ri in pm.queryIntentActivities(intent, 0)) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg != context.packageName && pkg !in firmwareShortcuts && pkg !in candidates) {
                    candidates[pkg] = ri
                }
            }
        }

        // 2) Heavy pass IN PARALLEL: labels + artwork, one coroutine per app.
        //    Entries whose package is unchanged since the previous scan are
        //    REUSED as-is — no disk read, no decode, no new bitmaps, and the
        //    same object identity so Compose skips their cards entirely.
        val previous = memoryCache?.associateBy { it.pkg }
        val entries = candidates.map { (pkg, ri) ->
            async(scanDispatcher) {
                val ai = ri.activityInfo
                val pkgInfo = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
                val stamp = pkgInfo?.lastUpdateTime ?: 0L
                // Size is baked into the name: a density change (or the earlier
                // fixed-size caches) regenerates instead of loading a stale size.
                val bannerName = "$pkg-$stamp-b$bannerW.webp"
                val iconName = "$pkg-$stamp-i128.webp"

                previous?.get(pkg)?.takeIf { it.stamp == stamp }?.let { cached ->
                    if (cached.banner != null) validCacheNames.add(bannerName)
                    if (cached.icon != null) validCacheNames.add(iconName)
                    return@async cached
                }

                // Show the banner whenever the app ships one (matches the
                // original behaviour — a size threshold wrongly demoted good
                // banners whose loaded bitmap is below 320px on this density).
                val bannerDrawable = runCatching { ai.loadBanner(pm) }.getOrNull()
                val banner = if (bannerDrawable == null) null else
                    cachedBitmap(cacheDir, bannerName, Bitmap.Config.ARGB_8888) {
                        // Full 8-bit, sized to the display (see bannerW above):
                        // crisp for vector/hi-res banners, lean on low-density TVs.
                        runCatching {
                            bannerDrawable.toBitmap(bannerW, bannerH, Bitmap.Config.ARGB_8888)
                        }.getOrNull()
                    }
                val icon = cachedBitmap(cacheDir, iconName, Bitmap.Config.ARGB_8888) {
                    runCatching { ri.loadIcon(pm)?.toBitmap(128, 128) }.getOrNull()
                }
                if (banner != null) validCacheNames.add(bannerName)
                if (icon != null) validCacheNames.add(iconName)
                // Upload textures ahead of first draw so the GPU never stalls
                // mid-frame on a fresh bitmap.
                banner?.prepareToDraw()
                icon?.prepareToDraw()

                val tile = tileColor(pkg)
                AppEntry(
                    pkg = pkg,
                    label = runCatching { ri.loadLabel(pm)?.toString() }.getOrNull() ?: pkg,
                    banner = banner?.asImageBitmap(),
                    icon = icon?.asImageBitmap(),
                    iconPackage = ri.resolvePackageName ?: pkg,
                    iconResource = ri.iconResource,
                    tile = tile,
                    stamp = stamp,
                    description = runCatching { ai.applicationInfo.loadDescription(pm)?.toString() }
                        .getOrNull().orEmpty(),
                    highlight = runCatching { (icon ?: banner)?.highlightColor() }.getOrNull() ?: tile,
                )
            }
        }.awaitAll()

        // Drop cache entries for uninstalled or updated apps (this also
        // sweeps away the old .png files after the WebP migration).
        cacheDir.listFiles()?.forEach { f ->
            if (f.name !in validCacheNames) runCatching { f.delete() }
        }
        val result = entries.sortedBy { it.label.lowercase() }
        // Same content as before → return the SAME instance, so downstream
        // remember{}/State comparisons skip and nothing recomposes.
        if (result == memoryCache) return@coroutineScope memoryCache!!
        memoryCache = result
        result
    }

    /** Samples the packaged artwork once, off the Compose rendering thread. */
    private fun Bitmap.highlightColor(): Color? {
        var bestColor: Color? = null
        var bestWeight = 0f
        val hsv = FloatArray(3)
        for (y in 1..9) {
            for (x in 1..9) {
                val pixel = getPixel(x * width / 10, y * height / 10)
                if (android.graphics.Color.alpha(pixel) < 192) continue
                android.graphics.Color.colorToHSV(pixel, hsv)
                val weight = hsv[1] * hsv[1] * hsv[2]
                if (weight > bestWeight) {
                    bestWeight = weight
                    bestColor = Color(pixel).copy(alpha = 1f)
                }
            }
        }
        return bestColor
    }

    /**
     * Reads a bitmap from [dir]/[name]; on miss, runs [create] and persists it
     * as LOSSLESS WebP — smaller than PNG on disk, faster to decode, and (unlike
     * the old lossy q90) never adds gradient banding to icons/banners.
     * RAM/GPU cost is unchanged either way: it's set by the decoded size.
     */
    private fun cachedBitmap(
        dir: File,
        name: String,
        config: Bitmap.Config,
        create: () -> Bitmap?,
    ): Bitmap? {
        val f = File(dir, name)
        if (f.exists()) {
            val opts = BitmapFactory.Options().apply { inPreferredConfig = config }
            BitmapFactory.decodeFile(f.absolutePath, opts)?.let { return it }
        }
        val bmp = create() ?: return null
        runCatching {
            f.outputStream().use { out ->
                if (Build.VERSION.SDK_INT >= 30) {
                    bmp.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out)
                } else {
                    @Suppress("DEPRECATION")
                    bmp.compress(Bitmap.CompressFormat.WEBP, 100, out)
                }
            }
        }
        return bmp
    }
}
