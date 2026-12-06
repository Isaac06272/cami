package com.isaac.cami

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Random
import kotlin.math.hypot
import kotlin.math.max

/** Optical and print effects shared by the live preview and the saved photo. */
object Fx {

    private fun noiseTile(color: Boolean, seed: Long): Bitmap {
        val n = 192
        val rnd = Random(seed)
        val px = IntArray(n * n) {
            if (color) {
                val r = (128 + rnd.nextGaussian() * 40).toInt().coerceIn(0, 255)
                val g = (128 + rnd.nextGaussian() * 40).toInt().coerceIn(0, 255)
                val b = (128 + rnd.nextGaussian() * 40).toInt().coerceIn(0, 255)
                Color.argb(255, r, g, b)
            } else {
                val v = (128 + rnd.nextGaussian() * 44).toInt().coerceIn(0, 255)
                Color.argb(255, v, v, v)
            }
        }
        return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
    }

    private val monoGrain by lazy { noiseTile(false, 7) }
    private val colorGrain by lazy { noiseTile(true, 11) }

    /** Highlights above a threshold, tinted: used for halation (red) and bloom (white). */
    private fun glowFilter(r: Float, g: Float, b: Float, threshold: Float): ColorMatrixColorFilter {
        val k = 3.2f
        val t = -threshold * k * 255f
        fun row(m: Float) = floatArrayOf(0.299f * k * m, 0.587f * k * m, 0.114f * k * m, 0f, t * m)
        return ColorMatrixColorFilter(ColorMatrix(row(r) + row(g) + row(b) + floatArrayOf(0f, 0f, 0f, 0f, 255f)))
    }

    private val halationFilter = glowFilter(1f, 0.32f, 0.12f, 0.62f)
    private val bloomFilter = glowFilter(1f, 0.97f, 0.92f, 0.55f)

    /**
     * Draws halation and bloom from a small copy of the frame. [toCanvas] maps the
     * small bitmap onto the canvas; bilinear upscaling does the blurring.
     */
    fun drawGlow(c: Canvas, small: Bitmap?, toCanvas: Matrix, look: Look) {
        if (small == null || (look.halation <= 0f && look.bloom <= 0f)) return
        val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) }
        if (look.halation > 0f) {
            p.colorFilter = halationFilter
            p.alpha = (look.halation * 255).toInt().coerceIn(0, 255)
            c.drawBitmap(small, toCanvas, p)
        }
        if (look.bloom > 0f) {
            p.colorFilter = bloomFilter
            p.alpha = (look.bloom * 200).toInt().coerceIn(0, 255)
            c.drawBitmap(small, toCanvas, p)
        }
    }

    fun drawOverlays(c: Canvas, w: Float, h: Float, look: Look, dateStamp: Boolean, stickers: Boolean, seed: Int) {
        val big = max(w, h)
        when (look.leak) {
            Leak.NONE -> Unit
            Leak.WARM -> leak(c, w, h, w * 0.02f, h * 0.15f, big * 0.7f, 0xB0FF7A2A.toInt(), 0x50FF3D2A)
            Leak.RED -> leak(c, w, h, w * 1.0f, h * 0.85f, big * 0.55f, 0xA0FF4A1A.toInt(), 0x40FFB03A)
            Leak.RAINBOW -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(0f, 0f, w, h, intArrayOf(0x50FF9AC8, 0x40FFE38A, 0x308AF0D0, 0x40A8B8FF), null, Shader.TileMode.CLAMP)
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                }
                c.drawRect(0f, 0f, w, h, p)
            }
        }

        if (look.vignette > 0f) {
            val a = (look.vignette * 220).toInt().coerceIn(0, 255)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w / 2f, h / 2f, hypot(w, h) / 2f,
                    intArrayOf(0, 0, Color.argb(a / 3, 0, 0, 0), Color.argb(a, 0, 0, 0)),
                    floatArrayOf(0f, 0.5f, 0.8f, 1f), Shader.TileMode.CLAMP,
                )
            }
            c.drawRect(0f, 0f, w, h, p)
        }

        if (look.scanlines) {
            val p = Paint().apply { color = 0x26000000 }
            val step = max(2f, h / 260f)
            var y = 0f
            while (y < h) {
                c.drawRect(0f, y, w, y + step * 0.45f, p)
                y += step
            }
        }

        if (look.grain > 0f) {
            val rnd = Random(seed.toLong())
            val p = Paint().apply {
                shader = BitmapShader(if (look.colorNoise) colorGrain else monoGrain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
                    setLocalMatrix(Matrix().apply {
                        val k = w / 900f * look.grainSize
                        setScale(k, k)
                        postTranslate(rnd.nextFloat() * 192f * k, rnd.nextFloat() * 192f * k)
                    })
                }
                alpha = (look.grain * 200).toInt().coerceIn(0, 255)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
            }
            c.drawRect(0f, 0f, w, h, p)
        }

        if (stickers) drawStickers(c, w, h)
        if (dateStamp) drawDate(c, w, h, look.dateStyle)
    }

    private fun drawDate(c: Canvas, w: Float, h: Float, style: DateStyle) {
        val now = Date()
        when (style) {
            DateStyle.FILM -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFFF8A2A.toInt()
                    textSize = w * 0.05f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    textAlign = Paint.Align.RIGHT
                    setShadowLayer(w * 0.012f, 0f, 0f, 0xCCFF5A1A.toInt())
                }
                c.drawText(SimpleDateFormat("''yy MM dd", Locale.US).format(now), w * 0.94f, h - w * 0.06f, p)
            }
            DateStyle.DIGITAL -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFFFC23D.toInt()
                    textSize = w * 0.042f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textAlign = Paint.Align.RIGHT
                    setShadowLayer(w * 0.004f, w * 0.003f, w * 0.003f, 0xFF3A2000.toInt())
                }
                c.drawText(SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale.US).format(now), w * 0.95f, h - w * 0.05f, p)
            }
            DateStyle.CAMCORDER -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = w * 0.05f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    setShadowLayer(w * 0.004f, w * 0.004f, w * 0.004f, Color.BLACK)
                }
                p.textAlign = Paint.Align.RIGHT
                c.drawText("PLAY ▶", w * 0.94f, w * 0.12f, p)
                p.textAlign = Paint.Align.LEFT
                c.drawText(SimpleDateFormat("h:mm a", Locale.US).format(now).uppercase(Locale.US), w * 0.06f, h - w * 0.12f, p)
                c.drawText(SimpleDateFormat("MMM. dd yyyy", Locale.US).format(now).uppercase(Locale.US), w * 0.06f, h - w * 0.055f, p)
            }
        }
    }

    private fun leak(c: Canvas, w: Float, h: Float, x: Float, y: Float, r: Float, c1: Int, c2: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(x, y, r, intArrayOf(c1, c2, 0), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
        c.drawRect(0f, 0f, w, h, p)
    }

    private fun drawStickers(c: Canvas, w: Float, h: Float) {
        Cuties.drawMimi(c, w * 0.17f, h - w * 0.13f, w * 0.22f)
        Cuties.drawNyx(c, w * 0.8f, w * 0.2f, w * 0.18f)
        Cuties.drawHeart(c, w * 0.1f, w * 0.1f, w * 0.07f)
        Cuties.drawHeart(c, w * 0.93f, h * 0.55f, w * 0.05f, 0xFFFF7EB6.toInt())
        Cuties.drawSparkle(c, w * 0.22f, w * 0.08f, w * 0.03f)
        Cuties.drawSparkle(c, w * 0.92f, h * 0.45f, w * 0.025f)
    }

    /** Renders the final photo with exactly the preview's recipe, at full quality. */
    fun render(src: Bitmap, look: Look, dateStamp: Boolean, frame: Int, mirror: Boolean): Bitmap {
        val scale = minOf(1f, 2400f / max(src.width, src.height))
        val w = (src.width * scale).toInt()
        val h = (src.height * scale).toInt()
        val photo = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(photo)
        val m = Matrix().apply {
            setScale(scale, scale)
            if (mirror) {
                postScale(-1f, 1f)
                postTranslate(w.toFloat(), 0f)
            }
        }
        c.drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))

        // colour, in strips to keep memory low
        val lut = look.precise()
        val rows = max(1, 400_000 / w)
        val px = IntArray(w * rows)
        var y = 0
        while (y < h) {
            val n = minOf(rows, h - y)
            photo.getPixels(px, 0, w, 0, y, w, n)
            Luts.applySmooth(px, w * n, lut)
            photo.setPixels(px, 0, w, 0, y, w, n)
            y += n
        }

        val small = Bitmap.createScaledBitmap(photo, max(1, w / 12), max(1, h / 12), true)
        drawGlow(c, small, Matrix().apply { setScale(w / small.width.toFloat(), h / small.height.toFloat()) }, look)
        small.recycle()
        drawOverlays(c, w.toFloat(), h.toFloat(), look, dateStamp, frame == Frames.CUTIES, Random().nextInt())

        return when (frame) {
            Frames.POLAROID -> instant(photo).also { photo.recycle() }
            Frames.FILM -> film(photo).also { photo.recycle() }
            else -> photo
        }
    }

    private fun instant(photo: Bitmap): Bitmap {
        val w = photo.width.toFloat()
        val h = photo.height.toFloat()
        val b = w * 0.055f
        val bottom = w * 0.26f
        val out = Bitmap.createBitmap((w + 2 * b).toInt(), (h + b + bottom).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(0xFFFBFAF6.toInt())
        c.drawBitmap(photo, b, b, null)
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFF5FA2.toInt()
            textSize = w * 0.06f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)
        }
        c.drawText("Cami ♡", b * 1.4f, h + b + bottom * 0.5f, title)
        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF9A7A8C.toInt()
            textSize = w * 0.036f
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        }
        c.drawText(SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date()), b * 1.45f, h + b + bottom * 0.75f, sub)
        Cuties.drawMimi(c, out.width - b - bottom * 0.4f, h + b + bottom * 0.62f, bottom * 0.5f)
        return out
    }

    private fun film(photo: Bitmap): Bitmap {
        val w = photo.width.toFloat()
        val h = photo.height.toFloat()
        val side = w * 0.1f
        val tb = w * 0.035f
        val out = Bitmap.createBitmap((w + 2 * side).toInt(), (h + 2 * tb).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(0xFF1C1418.toInt())
        c.drawBitmap(photo, side, tb, null)
        val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF3E9EE.toInt() }
        val hw = side * 0.42f
        val hh = side * 0.3f
        val step = side * 0.62f
        var y = tb + step * 0.3f
        while (y + hh < out.height - tb * 0.5f) {
            for (x in floatArrayOf(side / 2f, out.width - side / 2f)) {
                c.drawRoundRect(RectF(x - hw / 2, y, x + hw / 2, y + hh), hh * 0.3f, hh * 0.3f, hole)
            }
            y += step
        }
        return out
    }
}
