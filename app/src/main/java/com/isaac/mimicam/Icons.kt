package com.isaac.mimicam

import android.graphics.Bitmap
import android.graphics.Canvas as ACanvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke

enum class Glyph { FLASH, FLASH_OFF, TIMER, DATE, FRAME, FLIP, PHOTO, BACK, CLOSE, SHARE, TRASH }

/** Small line icons drawn on a 24-unit grid, so the app needs no icon fonts or emoji. */
@Composable
fun MimiIcon(glyph: Glyph, tint: Color, modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        val stroke = Stroke(width = 2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(block: Path.() -> Unit) = Path().apply(block)
        fun o(x: Float, y: Float) = Offset(x * u, y * u)
        when (glyph) {
            Glyph.FLASH, Glyph.FLASH_OFF -> {
                val bolt = p {
                    moveTo(13f * u, 2.5f * u); lineTo(5f * u, 13.5f * u); lineTo(11f * u, 13.5f * u)
                    lineTo(10f * u, 21.5f * u); lineTo(19f * u, 10f * u); lineTo(13f * u, 10f * u); close()
                }
                if (glyph == Glyph.FLASH) drawPath(bolt, tint) else {
                    drawPath(bolt, tint, style = stroke)
                    drawLine(tint, o(3f, 3f), o(21f, 21f), 2f * u, StrokeCap.Round)
                }
            }
            Glyph.TIMER -> {
                drawCircle(tint, 8.5f * u, o(12f, 13.5f), style = stroke)
                drawLine(tint, o(12f, 13.5f), o(12f, 9f), 2f * u, StrokeCap.Round)
                drawLine(tint, o(12f, 13.5f), o(15f, 15f), 2f * u, StrokeCap.Round)
                drawLine(tint, o(9.5f, 2.5f), o(14.5f, 2.5f), 2f * u, StrokeCap.Round)
            }
            Glyph.DATE -> {
                drawRoundRect(tint, o(3.5f, 5f), Size(17f * u, 15.5f * u), CornerRadius(3f * u), style = stroke)
                drawLine(tint, o(3.5f, 10f), o(20.5f, 10f), 2f * u)
                drawLine(tint, o(8f, 3f), o(8f, 7f), 2f * u, StrokeCap.Round)
                drawLine(tint, o(16f, 3f), o(16f, 7f), 2f * u, StrokeCap.Round)
                drawCircle(tint, 1.3f * u, o(12f, 15f))
            }
            Glyph.FRAME, Glyph.PHOTO -> {
                drawRoundRect(tint, o(3f, 4f), Size(18f * u, 16f * u), CornerRadius(3f * u), style = stroke)
                drawPath(p {
                    moveTo(5f * u, 17.5f * u); lineTo(10f * u, 11.5f * u); lineTo(13.5f * u, 15f * u)
                    lineTo(15.5f * u, 13f * u); lineTo(19f * u, 17.5f * u); close()
                }, tint)
                drawCircle(tint, 1.7f * u, o(16f, 8.5f))
            }
            Glyph.FLIP -> {
                drawPath(p {
                    moveTo(4f * u, 11f * u); cubicTo(4.5f * u, 6f * u, 9f * u, 4f * u, 12f * u, 4f * u)
                    cubicTo(15f * u, 4f * u, 18f * u, 5.5f * u, 19.5f * u, 8.5f * u)
                }, tint, style = stroke)
                drawPath(p { moveTo(20f * u, 3.5f * u); lineTo(20f * u, 9f * u); lineTo(14.5f * u, 9f * u) }, tint, style = stroke)
                drawPath(p {
                    moveTo(20f * u, 13f * u); cubicTo(19.5f * u, 18f * u, 15f * u, 20f * u, 12f * u, 20f * u)
                    cubicTo(9f * u, 20f * u, 6f * u, 18.5f * u, 4.5f * u, 15.5f * u)
                }, tint, style = stroke)
                drawPath(p { moveTo(4f * u, 20.5f * u); lineTo(4f * u, 15f * u); lineTo(9.5f * u, 15f * u) }, tint, style = stroke)
            }
            Glyph.BACK -> drawPath(p {
                moveTo(15f * u, 5f * u); lineTo(8f * u, 12f * u); lineTo(15f * u, 19f * u)
            }, tint, style = stroke)
            Glyph.CLOSE -> {
                drawLine(tint, o(6f, 6f), o(18f, 18f), 2.2f * u, StrokeCap.Round)
                drawLine(tint, o(18f, 6f), o(6f, 18f), 2.2f * u, StrokeCap.Round)
            }
            Glyph.SHARE -> {
                drawLine(tint, o(12f, 3.5f), o(12f, 14.5f), 2f * u, StrokeCap.Round)
                drawPath(p { moveTo(7.5f * u, 8f * u); lineTo(12f * u, 3.5f * u); lineTo(16.5f * u, 8f * u) }, tint, style = stroke)
                drawPath(p {
                    moveTo(8f * u, 11f * u); lineTo(5f * u, 11f * u); lineTo(5f * u, 20.5f * u)
                    lineTo(19f * u, 20.5f * u); lineTo(19f * u, 11f * u); lineTo(16f * u, 11f * u)
                }, tint, style = stroke)
            }
            Glyph.TRASH -> {
                drawLine(tint, o(4f, 6.5f), o(20f, 6.5f), 2f * u, StrokeCap.Round)
                drawPath(p { moveTo(9f * u, 6.5f * u); lineTo(9.5f * u, 3.5f * u); lineTo(14.5f * u, 3.5f * u); lineTo(15f * u, 6.5f * u) }, tint, style = stroke)
                drawPath(p {
                    moveTo(6f * u, 6.5f * u); lineTo(7f * u, 20.5f * u); lineTo(17f * u, 20.5f * u); lineTo(18f * u, 6.5f * u)
                }, tint, style = stroke)
            }
        }
    }
}

/** A tiny sunny scene with Mimi, rendered through each filter for the filter picker. */
object FilterPreviews {
    private fun scene(n: Int): Bitmap {
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val c = ACanvas(b)
        val f = n.toFloat()
        val sky = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, f * 0.7f, 0xFF7EC8F5.toInt(), 0xFFFFD9E8.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, f, f, sky)
        c.drawCircle(f * 0.8f, f * 0.2f, f * 0.11f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFD35A.toInt() })
        val hill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8ED16F.toInt() }
        c.drawCircle(f * 0.15f, f * 1.25f, f * 0.6f, hill)
        hill.color = 0xFF6BBF59.toInt()
        c.drawCircle(f * 0.9f, f * 1.3f, f * 0.62f, hill)
        Cuties.drawMimi(c, f * 0.5f, f * 0.72f, f * 0.44f)
        Cuties.drawHeart(c, f * 0.18f, f * 0.22f, f * 0.12f, 0xFFFF5FA2.toInt(), outline = false)
        return b
    }

    fun render(n: Int = 160): List<Bitmap> {
        val base = scene(n)
        return Filters.all.map { flt ->
            val out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
            val c = ACanvas(out)
            c.drawBitmap(base, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(flt.matrix) })
            Fx.drawOverlays(c, n.toFloat(), n.toFloat(), flt, dateStamp = false, stickers = false)
            out
        }
    }
}
