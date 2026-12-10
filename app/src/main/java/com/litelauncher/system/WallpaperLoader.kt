package com.litelauncher.system

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import com.litelauncher.model.WallpaperConfig
import com.litelauncher.model.WallpaperType
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class WallpaperLoader(private val context: Context) {

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val requestSeq = AtomicInteger(0)
    private var activeAnimated: AnimatedImageDrawable? = null

    fun apply(
        config: WallpaperConfig,
        targetView: ImageView,
        maxWidthPx: Int,
        maxHeightPx: Int,
        onErrorFallback: () -> Unit
    ) {
        val reqId = requestSeq.incrementAndGet()
        pause()

        if (config.type == WallpaperType.DEFAULT_DARK || config.uri.isNullOrBlank()) {
            activeAnimated = null
            targetView.setImageDrawable(null)
            return
        }

        val uri = runCatching { Uri.parse(config.uri) }.getOrNull()
        if (uri == null) {
            activeAnimated = null
            targetView.setImageDrawable(null)
            onErrorFallback()
            return
        }

        val safeW = maxWidthPx.coerceIn(320, 1920)
        val safeH = maxHeightPx.coerceIn(320, 1920)

        executor.execute {
            val decoded: Drawable? = try {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                    decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
                    val srcW = info.size.width.coerceAtLeast(1)
                    val srcH = info.size.height.coerceAtLeast(1)
                    val scale = minOf(safeW.toFloat() / srcW, safeH.toFloat() / srcH, 1.0f)
                    val targetW = (srcW * scale).toInt().coerceAtLeast(1)
                    val targetH = (srcH * scale).toInt().coerceAtLeast(1)
                    decoder.setTargetSize(targetW, targetH)
                }
            } catch (_: Throwable) {
                null
            }

            mainHandler.post {
                if (reqId != requestSeq.get()) return@post
                if (decoded == null) {
                    activeAnimated = null
                    targetView.setImageDrawable(null)
                    onErrorFallback()
                    return@post
                }
                targetView.setImageDrawable(decoded)
                if (decoded is AnimatedImageDrawable) {
                    decoded.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    activeAnimated = decoded
                    decoded.start()
                } else {
                    activeAnimated = null
                }
            }
        }
    }

    fun resume() {
        activeAnimated?.let { if (!it.isRunning) it.start() }
    }

    fun pause() {
        activeAnimated?.let { if (it.isRunning) it.stop() }
    }

    fun shutdown() {
        pause()
        activeAnimated = null
        executor.shutdownNow()
    }
}
