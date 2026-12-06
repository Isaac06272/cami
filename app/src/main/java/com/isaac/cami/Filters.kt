package com.isaac.cami

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

enum class Leak { NONE, WARM, RED, RAINBOW }
enum class DateStyle { FILM, DIGITAL, CAMCORDER }

/** Frames added around the finished photo. */
object Frames {
    const val NONE = 0
    const val CUTIES = 1
    const val POLAROID = 2
    const val FILM = 3
    val names = listOf("No frame", "Cuties", "Instant", "Film strip")
    val short = listOf("Frame", "Cuties", "Instant", "Film")
}

/**
 * One camera / film emulation. The colour part is a recipe that gets baked into a
 * 3D lookup table; the texture part (grain, halation, leaks...) is drawn on top.
 * Arrays are (r, g, b). Hue arrays are per colour sector: red, yellow, green, cyan, blue, magenta.
 */
class Look(
    val name: String,
    val kind: String,
    // colour
    val exposure: Float = 0f,
    val temp: Float = 0f,          // + warmer, - cooler
    val tint: Float = 0f,          // + magenta, - green
    val contrast: Float = 0f,      // -1..1, S-curve
    val sat: Float = 1f,
    val mono: FloatArray? = null,  // channel mix for black and white
    val gamma: FloatArray = floatArrayOf(1f, 1f, 1f),
    val black: FloatArray = floatArrayOf(0f, 0f, 0f),
    val white: FloatArray = floatArrayOf(1f, 1f, 1f),
    val shadows: FloatArray = floatArrayOf(0f, 0f, 0f),
    val highlights: FloatArray = floatArrayOf(0f, 0f, 0f),
    val hues: FloatArray = FloatArray(6),
    val sats: FloatArray = floatArrayOf(1f, 1f, 1f, 1f, 1f, 1f),
    // texture
    val grain: Float = 0f,
    val grainSize: Float = 1f,
    val colorNoise: Boolean = false,
    val vignette: Float = 0f,
    val halation: Float = 0f,
    val bloom: Float = 0f,
    val leak: Leak = Leak.NONE,
    val scanlines: Boolean = false,
    val dateStyle: DateStyle = DateStyle.FILM,
    val frame: Int = Frames.NONE,
) {
    private fun curve(x: Float): Float {
        val v = x.coerceIn(0f, 1f)
        return if (contrast >= 0f) {
            val s = v * v * (3f - 2f * v)
            v + (s - v) * contrast
        } else {
            0.5f + (v - 0.5f) * (1f + contrast)
        }
    }

    /** The colour recipe, on 0..1 RGB. */
    fun color(rIn: Float, gIn: Float, bIn: Float, out: FloatArray) {
        var r = rIn; var g = gIn; var b = bIn
        val m = mono
        if (m != null) {
            val l = r * m[0] + g * m[1] + b * m[2]
            r = l; g = l; b = l
        }
        if (exposure != 0f) {
            val e = 2f.pow(exposure)
            r *= e; g *= e; b *= e
        }
        r *= 1f + 0.12f * temp
        b *= 1f - 0.12f * temp
        g *= 1f - 0.08f * tint

        if (m == null) {
            // selective hue / saturation in HSV
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b)); val d = mx - mn
            if (mx > 0f && d > 1e-5f) {
                var h = when (mx) {
                    r -> 60f * (((g - b) / d) % 6f)
                    g -> 60f * ((b - r) / d + 2f)
                    else -> 60f * ((r - g) / d + 4f)
                }
                if (h < 0f) h += 360f
                var s = d / mx
                val v = mx
                var hueShift = 0f; var satMul = 0f
                for (i in 0 until 6) {
                    var dist = abs(h - i * 60f)
                    if (dist > 180f) dist = 360f - dist
                    val w = max(0f, 1f - dist / 60f)
                    hueShift += w * hues[i]; satMul += w * sats[i]
                }
                h = (h + hueShift + 360f) % 360f
                s = (s * satMul).coerceIn(0f, 1f)
                val c = v * s
                val x = c * (1f - abs((h / 60f) % 2f - 1f))
                val o = v - c
                when ((h / 60f).toInt()) {
                    0 -> { r = c; g = x; b = 0f }
                    1 -> { r = x; g = c; b = 0f }
                    2 -> { r = 0f; g = c; b = x }
                    3 -> { r = 0f; g = x; b = c }
                    4 -> { r = x; g = 0f; b = c }
                    else -> { r = c; g = 0f; b = x }
                }
                r += o; g += o; b += o
            }
            if (sat != 1f) {
                val l = 0.299f * r + 0.587f * g + 0.114f * b
                r = l + (r - l) * sat; g = l + (g - l) * sat; b = l + (b - l) * sat
            }
        }

        r = curve(r); g = curve(g); b = curve(b)
        if (gamma[0] != 1f) r = r.pow(gamma[0])
        if (gamma[1] != 1f) g = g.pow(gamma[1])
        if (gamma[2] != 1f) b = b.pow(gamma[2])

        val l = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f)
        val sh = (1f - l) * (1f - l)
        val hi = l * l
        r += shadows[0] * sh + highlights[0] * hi
        g += shadows[1] * sh + highlights[1] * hi
        b += shadows[2] * sh + highlights[2] * hi

        out[0] = (black[0] + r.coerceIn(0f, 1f) * (white[0] - black[0])).coerceIn(0f, 1f)
        out[1] = (black[1] + g.coerceIn(0f, 1f) * (white[1] - black[1])).coerceIn(0f, 1f)
        out[2] = (black[2] + b.coerceIn(0f, 1f) * (white[2] - black[2])).coerceIn(0f, 1f)
    }

    @Volatile private var lut64: IntArray? = null
    @Volatile private var lut33: IntArray? = null

    private fun build(n: Int, binCenter: Boolean): IntArray {
        val data = IntArray(n * n * n)
        val o = FloatArray(3)
        val step = if (binCenter) 256f / n else 255f / (n - 1)
        val off = if (binCenter) step / 2f else 0f
        for (ri in 0 until n) for (gi in 0 until n) for (bi in 0 until n) {
            color((ri * step + off) / 255f, (gi * step + off) / 255f, (bi * step + off) / 255f, o)
            data[(ri * n + gi) * n + bi] = (0xFF shl 24) or
                ((o[0] * 255f + 0.5f).toInt() shl 16) or
                ((o[1] * 255f + 0.5f).toInt() shl 8) or
                (o[2] * 255f + 0.5f).toInt()
        }
        return data
    }

    /** 64x64x64 table for the live preview (nearest lookup, fast). */
    fun preview(): IntArray = lut64 ?: build(64, true).also { lut64 = it }

    /** 33x33x33 table for photos and thumbnails (trilinear, smooth). */
    fun precise(): IntArray = lut33 ?: build(33, false).also { lut33 = it }
}

object Luts {
    /** Live preview: one lookup per pixel. */
    fun applyFast(px: IntArray, count: Int, lut: IntArray) {
        for (i in 0 until count) {
            val c = px[i]
            px[i] = lut[(((c shr 18) and 63) shl 12) or (((c shr 10) and 63) shl 6) or ((c shr 2) and 63)]
        }
    }

    /** Photos: trilinear interpolation in a 33^3 table, no banding. */
    fun applySmooth(px: IntArray, count: Int, lut: IntArray) {
        val n = 33
        val k = 32f / 255f
        for (i in 0 until count) {
            val c = px[i]
            val rf = ((c shr 16) and 255) * k
            val gf = ((c shr 8) and 255) * k
            val bf = (c and 255) * k
            val r0 = min(floor(rf).toInt(), 31); val g0 = min(floor(gf).toInt(), 31); val b0 = min(floor(bf).toInt(), 31)
            val fr = rf - r0; val fg = gf - g0; val fb = bf - b0
            val i000 = (r0 * n + g0) * n + b0
            val i001 = i000 + 1
            val i010 = i000 + n
            val i011 = i010 + 1
            val i100 = i000 + n * n
            val i101 = i100 + 1
            val i110 = i100 + n
            val i111 = i110 + 1
            var out = 0xFF shl 24
            var shift = 16
            while (shift >= 0) {
                val c000 = (lut[i000] shr shift) and 255; val c001 = (lut[i001] shr shift) and 255
                val c010 = (lut[i010] shr shift) and 255; val c011 = (lut[i011] shr shift) and 255
                val c100 = (lut[i100] shr shift) and 255; val c101 = (lut[i101] shr shift) and 255
                val c110 = (lut[i110] shr shift) and 255; val c111 = (lut[i111] shr shift) and 255
                val c00 = c000 + (c001 - c000) * fb; val c01 = c010 + (c011 - c010) * fb
                val c10 = c100 + (c101 - c100) * fb; val c11 = c110 + (c111 - c110) * fb
                val c0 = c00 + (c01 - c00) * fg; val c1 = c10 + (c11 - c10) * fg
                val v = (c0 + (c1 - c0) * fr + 0.5f).toInt().coerceIn(0, 255)
                out = out or (v shl shift)
                shift -= 8
            }
            px[i] = out
        }
    }
}

private fun f3(r: Float, g: Float, b: Float) = floatArrayOf(r, g, b)

/** Every camera is free. Names describe the look; no brand film stocks are claimed. */
object Filters {
    val all: List<Look> = listOf(
        Look("Original", "No filter"),
        Look("Gold 200", "Color negative",
            temp = 0.35f, contrast = 0.25f, sat = 1.1f,
            hues = floatArrayOf(6f, -4f, 0f, 0f, 0f, 0f), sats = floatArrayOf(1.1f, 1.2f, 0.95f, 0.9f, 0.9f, 1f),
            black = f3(0.035f, 0.03f, 0.02f), white = f3(1f, 0.98f, 0.92f),
            highlights = f3(0.03f, 0.015f, -0.03f),
            grain = 0.35f, vignette = 0.25f),
        Look("Portrait 400", "Color negative",
            exposure = 0.1f, temp = 0.18f, contrast = 0.08f, sat = 0.88f,
            hues = floatArrayOf(4f, -2f, 6f, 0f, -4f, 0f), sats = floatArrayOf(0.95f, 1f, 0.85f, 0.9f, 0.85f, 0.9f),
            black = f3(0.05f, 0.045f, 0.045f), white = f3(0.98f, 0.96f, 0.93f),
            shadows = f3(0f, 0.01f, 0.02f),
            grain = 0.25f, vignette = 0.15f),
        Look("Super 400", "Color negative",
            temp = -0.1f, tint = -0.45f, contrast = 0.3f, sat = 1.08f,
            hues = floatArrayOf(0f, 0f, 16f, 4f, 0f, -6f), sats = floatArrayOf(1.05f, 1f, 1.15f, 1.15f, 1f, 0.9f),
            black = f3(0.03f, 0.05f, 0.04f), white = f3(0.97f, 1f, 0.97f),
            shadows = f3(-0.03f, 0.04f, 0.015f), highlights = f3(0.015f, 0.01f, -0.02f),
            grain = 0.4f, vignette = 0.2f),
        Look("Daylight 200", "Color negative",
            temp = -0.45f, tint = -0.1f, contrast = 0.2f, sat = 1.0f,
            hues = floatArrayOf(-3f, 0f, 10f, 0f, -6f, 0f), sats = floatArrayOf(1f, 0.95f, 1.05f, 1.15f, 1.1f, 1f),
            black = f3(0.03f, 0.035f, 0.045f),
            shadows = f3(-0.01f, 0.01f, 0.03f),
            grain = 0.3f, vignette = 0.15f),
        Look("Vivid 100", "Color negative",
            temp = 0.08f, contrast = 0.38f, sat = 1.3f,
            hues = floatArrayOf(-4f, 0f, 0f, 0f, 4f, 0f), sats = floatArrayOf(1.2f, 1.1f, 1.05f, 1.1f, 1.2f, 1.05f),
            black = f3(0.01f, 0.01f, 0.015f),
            grain = 0.15f, vignette = 0.2f),
        Look("Tungsten 800T", "Cinema film",
            temp = -1.15f, tint = 0.1f, contrast = 0.28f, sat = 1.05f,
            hues = floatArrayOf(-6f, -8f, 10f, -6f, 0f, 0f),
            black = f3(0.02f, 0.05f, 0.07f), white = f3(1f, 0.98f, 0.97f),
            shadows = f3(-0.05f, 0.03f, 0.08f), highlights = f3(0.05f, 0.015f, -0.02f),
            grain = 0.45f, halation = 0.75f, bloom = 0.25f, vignette = 0.25f),
        Look("Pastel 400H", "Color negative",
            exposure = 0.25f, temp = -0.05f, tint = -0.05f, contrast = -0.12f, sat = 0.85f,
            hues = floatArrayOf(0f, 0f, 16f, 0f, -4f, 0f), sats = floatArrayOf(0.9f, 0.85f, 0.9f, 1f, 0.9f, 0.9f),
            black = f3(0.08f, 0.09f, 0.1f), white = f3(0.98f, 0.99f, 0.98f),
            shadows = f3(-0.01f, 0.02f, 0.03f),
            grain = 0.25f, vignette = 0.1f),
        Look("Slide 100", "Slide film",
            temp = 0.0f, tint = 0.08f, contrast = 0.55f, sat = 1.35f,
            hues = floatArrayOf(-4f, 0f, -6f, 0f, 6f, 0f), sats = floatArrayOf(1.15f, 1.1f, 1.2f, 1.2f, 1.25f, 1.1f),
            gamma = f3(1.05f, 1.05f, 1.08f), shadows = f3(0.01f, -0.01f, 0.03f),
            grain = 0.15f, vignette = 0.35f),
        Look("Expired 1998", "Old film",
            temp = 0.2f, tint = 0.25f, contrast = -0.05f, sat = 0.8f,
            hues = floatArrayOf(8f, -6f, 12f, 0f, 0f, 0f),
            black = f3(0.09f, 0.06f, 0.1f), white = f3(0.96f, 0.93f, 0.85f),
            shadows = f3(0.03f, -0.02f, 0.04f), highlights = f3(0.04f, 0.02f, -0.04f),
            grain = 0.6f, grainSize = 1.4f, vignette = 0.4f, leak = Leak.WARM),
        Look("X-Pro", "Cross-processed",
            contrast = 0.45f, sat = 1.25f,
            gamma = f3(0.85f, 0.9f, 1.35f),
            black = f3(0.02f, 0.03f, 0.12f), white = f3(1f, 1f, 0.82f),
            highlights = f3(0.04f, 0.04f, -0.05f),
            grain = 0.3f, vignette = 0.5f),
        Look("Bleach", "Bleach bypass",
            temp = -0.05f, contrast = 0.55f, sat = 0.45f,
            black = f3(0.02f, 0.02f, 0.025f),
            grain = 0.35f, vignette = 0.3f),
        Look("Instant 600", "Instant film",
            exposure = 0.05f, temp = 0.15f, tint = -0.08f, contrast = -0.1f, sat = 0.85f,
            hues = floatArrayOf(6f, -6f, 10f, 0f, -8f, 0f),
            black = f3(0.08f, 0.1f, 0.1f), white = f3(0.97f, 0.95f, 0.85f),
            shadows = f3(-0.02f, 0.03f, 0.04f), highlights = f3(0.03f, 0.02f, -0.03f),
            grain = 0.2f, vignette = 0.35f, bloom = 0.2f, frame = Frames.POLAROID),
        Look("Instant Mini", "Instant film",
            exposure = 0.2f, temp = -0.1f, contrast = 0.15f, sat = 1.05f,
            hues = floatArrayOf(0f, 0f, 6f, 0f, 0f, 0f),
            black = f3(0.04f, 0.045f, 0.06f),
            shadows = f3(0f, 0.01f, 0.03f),
            grain = 0.15f, vignette = 0.2f, bloom = 0.15f, frame = Frames.POLAROID),
        Look("Disposable", "Point and shoot",
            temp = 0.18f, tint = -0.06f, contrast = 0.32f, sat = 1.15f,
            hues = floatArrayOf(4f, 0f, 8f, 0f, 0f, 0f),
            black = f3(0.03f, 0.045f, 0.035f),
            shadows = f3(-0.01f, 0.025f, 0.01f),
            grain = 0.55f, grainSize = 1.2f, vignette = 0.55f, leak = Leak.RED),
        Look("Lomo", "Toy camera",
            contrast = 0.5f, sat = 1.4f,
            gamma = f3(0.95f, 1f, 1.12f),
            black = f3(0.015f, 0.01f, 0.04f),
            grain = 0.35f, vignette = 0.85f),
        Look("CCD 2005", "Digital camera",
            exposure = 0.2f, temp = -0.18f, tint = 0.06f, contrast = 0.22f, sat = 1.12f,
            hues = floatArrayOf(-4f, 0f, 0f, 0f, 4f, 0f), sats = floatArrayOf(1.1f, 1f, 1f, 1.1f, 1.15f, 1.1f),
            white = f3(1f, 1f, 1f), shadows = f3(0f, 0f, 0.02f),
            grain = 0.3f, grainSize = 0.8f, colorNoise = true, bloom = 0.3f, vignette = 0.1f,
            dateStyle = DateStyle.DIGITAL),
        Look("Camcorder 98", "Video tape",
            temp = 0.05f, contrast = -0.05f, sat = 0.8f,
            hues = floatArrayOf(6f, 0f, -6f, 0f, 0f, 0f),
            black = f3(0.05f, 0.05f, 0.07f), white = f3(0.95f, 0.96f, 0.95f),
            grain = 0.35f, grainSize = 1.6f, colorNoise = true, bloom = 0.35f, vignette = 0.15f,
            scanlines = true, dateStyle = DateStyle.CAMCORDER),
        Look("Mono 400", "Black and white",
            mono = f3(0.3f, 0.6f, 0.1f), contrast = 0.35f,
            black = f3(0.03f, 0.03f, 0.03f),
            grain = 0.6f, grainSize = 1.3f, vignette = 0.3f),
        Look("Mono Fine", "Black and white",
            mono = f3(0.25f, 0.6f, 0.15f), contrast = 0.12f, exposure = 0.05f,
            black = f3(0.05f, 0.05f, 0.05f), white = f3(0.97f, 0.97f, 0.97f),
            grain = 0.2f, grainSize = 0.8f, vignette = 0.15f),
        Look("Red Filter", "Black and white",
            mono = f3(0.85f, 0.2f, -0.05f), contrast = 0.5f,
            grain = 0.45f, vignette = 0.45f),
        Look("Sepia Print", "Toned print",
            mono = f3(0.3f, 0.59f, 0.11f), contrast = 0.15f,
            black = f3(0.1f, 0.07f, 0.04f), white = f3(0.98f, 0.92f, 0.8f),
            shadows = f3(0.02f, 0f, -0.02f),
            grain = 0.35f, vignette = 0.4f),
    )
}
