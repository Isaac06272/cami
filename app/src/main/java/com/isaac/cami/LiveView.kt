package com.isaac.cami

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer
import kotlin.math.max

/**
 * Shows camera frames after they have been run through the current look's lookup table,
 * with the same glow, grain, leaks and date stamp the saved photo gets.
 */
@SuppressLint("ViewConstructor")
class LiveView(context: Context) : View(context) {
    @Volatile var look: Look = Filters.all[1]
    @Volatile var dateStamp = true
    @Volatile var stickers = false
    @Volatile var mirror = false

    private class Frame(val image: Bitmap, val small: Bitmap, val rotation: Int)

    @Volatile private var current: Frame? = null
    private var tick = 0
    private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val m = Matrix()
    private val sm = Matrix()

    /** Called every ~second with a small, upright, unfiltered frame for the filter thumbnails. */
    var onThumbSource: ((Bitmap) -> Unit)? = null

    val analyzer = object : ImageAnalysis.Analyzer {
        private val pool = arrayOfNulls<Bitmap>(3)
        private var next = 0
        private var px = IntArray(0)
        private var yb = ByteArray(0)
        private var ub = ByteArray(0)
        private var vb = ByteArray(0)
        private var lastThumb = 0L

        private fun ByteBuffer.into(old: ByteArray): ByteArray {
            rewind()
            val n = remaining()
            val arr = if (old.size == n) old else ByteArray(n)
            get(arr, 0, n)
            return arr
        }

        override fun analyze(image: ImageProxy) {
            try {
                val w = image.width
                val h = image.height
                val planes = image.planes
                yb = planes[0].buffer.into(yb)
                ub = planes[1].buffer.into(ub)
                vb = planes[2].buffer.into(vb)
                val yRow = planes[0].rowStride
                val yPix = planes[0].pixelStride
                val uvRow = planes[1].rowStride
                val uvPix = planes[1].pixelStride
                val rotation = image.imageInfo.rotationDegrees

                if (pool[0]?.width != w || pool[0]?.height != h) {
                    for (i in pool.indices) pool[i] = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    px = IntArray(w * h)
                }

                // Unfiltered, upright thumbnail source about once a second
                val now = SystemClock.elapsedRealtime()
                val cb = onThumbSource
                if (cb != null && now - lastThumb > 900) {
                    lastThumb = now
                    val step = max(1, max(w, h) / 120)
                    val tw = w / step
                    val th = h / step
                    val tp = IntArray(tw * th)
                    for (ty in 0 until th) for (tx in 0 until tw) {
                        tp[ty * tw + tx] = yuv(tx * step, ty * step, yRow, yPix, uvRow, uvPix)
                    }
                    val raw = Bitmap.createBitmap(tp, tw, th, Bitmap.Config.ARGB_8888)
                    val tm = Matrix().apply { postRotate(rotation.toFloat()) }
                    cb(Bitmap.createBitmap(raw, 0, 0, tw, th, tm, false))
                }

                // YUV -> RGB and the film lookup table in one pass
                val lut = look.preview()
                var i = 0
                for (y in 0 until h) {
                    val yOff = y * yRow
                    val uvOff = (y shr 1) * uvRow
                    for (x in 0 until w) {
                        val yy = (yb[yOff + x * yPix].toInt() and 255) shl 10
                        val uvi = uvOff + (x shr 1) * uvPix
                        val u = (ub[uvi].toInt() and 255) - 128
                        val v = (vb[uvi].toInt() and 255) - 128
                        var r = (yy + 1436 * v) shr 10
                        var g = (yy - 352 * u - 731 * v) shr 10
                        var b = (yy + 1815 * u) shr 10
                        r = if (r < 0) 0 else if (r > 255) 255 else r
                        g = if (g < 0) 0 else if (g > 255) 255 else g
                        b = if (b < 0) 0 else if (b > 255) 255 else b
                        px[i++] = lut[((r shr 2) shl 12) or ((g shr 2) shl 6) or (b shr 2)]
                    }
                }
                val out = pool[next]!!
                next = (next + 1) % pool.size
                out.setPixels(px, 0, w, 0, 0, w, h)
                val small = Bitmap.createScaledBitmap(out, max(1, w / 12), max(1, h / 12), true)
                current = Frame(out, small, rotation)
                postInvalidateOnAnimation()
            } catch (e: Exception) {
                android.util.Log.e("Cami", "Frame failed", e)
            } finally {
                image.close()
            }
        }

        private fun yuv(x: Int, y: Int, yRow: Int, yPix: Int, uvRow: Int, uvPix: Int): Int {
            val yy = (yb[y * yRow + x * yPix].toInt() and 255) shl 10
            val uvi = (y shr 1) * uvRow + (x shr 1) * uvPix
            val u = (ub[uvi].toInt() and 255) - 128
            val v = (vb[uvi].toInt() and 255) - 128
            val r = ((yy + 1436 * v) shr 10).coerceIn(0, 255)
            val g = ((yy - 352 * u - 731 * v) shr 10).coerceIn(0, 255)
            val b = ((yy + 1815 * u) shr 10).coerceIn(0, 255)
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    fun clear() {
        current = null
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val f = current
        if (f == null) {
            canvas.drawColor(Color.rgb(59, 42, 74))
            return
        }
        val w = width.toFloat()
        val h = height.toFloat()
        val img = f.image
        val rotated = f.rotation % 180 != 0
        val bw = if (rotated) img.height else img.width
        val bh = if (rotated) img.width else img.height
        val scale = max(w / bw, h / bh)
        m.reset()
        m.postTranslate(-img.width / 2f, -img.height / 2f)
        m.postRotate(f.rotation.toFloat())
        if (mirror) m.postScale(-1f, 1f)
        m.postScale(scale, scale)
        m.postTranslate(w / 2f, h / 2f)
        canvas.drawBitmap(img, m, drawPaint)

        sm.set(m)
        sm.preScale(img.width / f.small.width.toFloat(), img.height / f.small.height.toFloat())
        Fx.drawGlow(canvas, f.small, sm, look)
        Fx.drawOverlays(canvas, w, h, look, dateStamp, stickers, tick++)
    }
}
