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
        private var src: Bitmap? = null
        private var px = IntArray(0)
        private var tight: ByteBuffer? = null
        private var lastThumb = 0L

        override fun analyze(image: ImageProxy) {
            try {
                val w = image.width
                val h = image.height
                val plane = image.planes[0]
                val buf = plane.buffer
                buf.rewind()
                var s = src
                if (s == null || s.width != w || s.height != h) {
                    s = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    src = s
                    for (i in pool.indices) pool[i] = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    px = IntArray(w * h)
                }
                if (plane.rowStride == w * 4) {
                    s.copyPixelsFromBuffer(buf)
                } else {
                    var t = tight
                    if (t == null || t.capacity() != w * h * 4) {
                        t = ByteBuffer.allocateDirect(w * h * 4)
                        tight = t
                    }
                    t!!.clear()
                    val row = ByteArray(w * 4)
                    for (y in 0 until h) {
                        buf.position(y * plane.rowStride)
                        buf.get(row, 0, w * 4)
                        t.put(row)
                    }
                    t.rewind()
                    s.copyPixelsFromBuffer(t)
                }
                val rotation = image.imageInfo.rotationDegrees

                val now = SystemClock.elapsedRealtime()
                val cb = onThumbSource
                if (cb != null && now - lastThumb > 900) {
                    lastThumb = now
                    val k = 120f / max(w, h)
                    val tm = Matrix().apply { postScale(k, k); postRotate(rotation.toFloat()) }
                    cb(Bitmap.createBitmap(s, 0, 0, w, h, tm, true))
                }

                s.getPixels(px, 0, w, 0, 0, w, h)
                Luts.applyFast(px, w * h, look.preview())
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
