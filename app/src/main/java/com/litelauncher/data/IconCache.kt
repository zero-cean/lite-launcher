package com.litelauncher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import com.litelauncher.model.AppEntry
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

class IconCache(private val context: Context) {

    data class CachedIcon(val bitmap: Bitmap, val accentColor: Int)

    private val maxBytes = min(
        16 * 1024 * 1024,
        (Runtime.getRuntime().maxMemory() / 16L).toInt().coerceAtLeast(4 * 1024 * 1024)
    )

    private val cache = object : LruCache<String, CachedIcon>(maxBytes) {
        override fun sizeOf(key: String, value: CachedIcon): Int = value.bitmap.allocationByteCount
    }

    private val inFlight = ConcurrentHashMap<String, MutableList<(CachedIcon) -> Unit>>()
    private val executor: ExecutorService = Executors.newFixedThreadPool(2)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun getCached(packageName: String, sizePx: Int): CachedIcon? = cache.get("$packageName@$sizePx")

    fun loadAsync(packageName: String, sizePx: Int, onReady: (CachedIcon) -> Unit) {
        val safeSize = sizePx.coerceIn(64, 256)
        val key = "$packageName@$safeSize"
        cache.get(key)?.let {
            onReady(it)
            return
        }
        val callbacks = inFlight.computeIfAbsent(key) { mutableListOf() }
        synchronized(callbacks) {
            val shouldSubmit = callbacks.isEmpty()
            callbacks.add(onReady)
            if (!shouldSubmit) return
        }
        executor.execute {
            val rendered = renderSquircleIcon(packageName, safeSize)
            if (rendered != null) {
                cache.put(key, rendered)
            }
            val pending = inFlight.remove(key) ?: return@execute
            if (rendered != null) {
                mainHandler.post {
                    synchronized(pending) {
                        pending.forEach { it(rendered) }
                    }
                }
            }
        }
    }

    fun evictAll() {
        cache.evictAll()
    }

    fun shutdown() {
        executor.shutdownNow()
        cache.evictAll()
    }

    private fun renderSquircleIcon(packageName: String, sizePx: Int): CachedIcon? {
        val drawable: Drawable = try {
            context.packageManager.getApplicationIcon(packageName)
        } catch (_: Exception) {
            return null
        }

        val rawAccent = extractAccentColor(drawable)
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val radius = sizePx * 0.22f
        val rect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
        val clipPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }

        canvas.save()
        canvas.clipPath(clipPath)

        if (drawable is AdaptiveIconDrawable) {
            // Draw background & foreground layers directly so the ROM's circle/octagon mask is bypassed,
            // letting our smooth 22% squircle clipPath be the sole mask (108dp layer / 72dp safe zone = 25% bleed).
            val extra = (sizePx * 0.25f).toInt()
            drawable.background?.let { bg ->
                bg.setBounds(-extra, -extra, sizePx + extra, sizePx + extra)
                bg.draw(canvas)
            }
            drawable.foreground?.let { fg ->
                fg.setBounds(-extra, -extra, sizePx + extra, sizePx + extra)
                fg.draw(canvas)
            }
        } else {
            // Legacy/transparent icon: subtle accent-tinted dark frosted-glass squircle backdrop
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = blendBackdropColor(rawAccent)
            }
            canvas.drawRect(rect, bgPaint)

            val pad = (sizePx * 0.16f).toInt()
            drawable.setBounds(pad, pad, sizePx - pad, sizePx - pad)
            drawable.draw(canvas)
        }

        // Subtle glass specular hairline border inside the squircle
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1.5f, sizePx * 0.012f)
            color = 0x2AFFFFFF
        }
        canvas.drawRoundRect(rect, radius, radius, borderPaint)
        canvas.restore()

        return CachedIcon(out, rawAccent)
    }

    private fun blendBackdropColor(accent: Int): Int {
        val baseR = 0x16
        val baseG = 0x1B
        val baseB = 0x24
        val r = (baseR * 0.78f + Color.red(accent) * 0.22f).toInt().coerceIn(0, 255)
        val g = (baseG * 0.78f + Color.green(accent) * 0.22f).toInt().coerceIn(0, 255)
        val b = (baseB * 0.78f + Color.blue(accent) * 0.22f).toInt().coerceIn(0, 255)
        return Color.argb(235, r, g, b)
    }

    private fun extractAccentColor(drawable: Drawable): Int {
        val sampleSize = 16
        val bmp = Bitmap.createBitmap(sampleSize, sampleSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, sampleSize, sampleSize)
        drawable.draw(canvas)

        var bestColor = AppEntry.DEFAULT_ACCENT_COLOR
        var bestScore = -1f
        val hsv = FloatArray(3)
        for (y in 0 until sampleSize) {
            for (x in 0 until sampleSize) {
                val px = bmp.getPixel(x, y)
                if (Color.alpha(px) < 180) continue
                Color.colorToHSV(px, hsv)
                val sat = hsv[1]
                val value = hsv[2]
                if (value < 0.18f || (sat < 0.15f && value > 0.85f)) continue
                val score = sat * 0.75f + value * 0.25f
                if (score > bestScore) {
                    bestScore = score
                    bestColor = px
                }
            }
        }
        bmp.recycle()
        return bestColor
    }
}
