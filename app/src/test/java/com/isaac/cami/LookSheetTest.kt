package com.isaac.cami

import org.junit.Assert.assertEquals
import org.junit.Test
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Runs every look's colour recipe on real photos (if SAMPLES_DIR is set) and writes
 * one contact sheet per photo to LOOKS_OUT, so the colour work can be checked by eye.
 */
class LookSheetTest {

    @Test
    fun originalIsIdentity() {
        val o = FloatArray(3)
        val lut = Filters.all[0].precise()
        val px = intArrayOf(0xFF102030.toInt(), 0xFF808080.toInt(), 0xFFF0E0D0.toInt())
        val copy = px.copyOf()
        Luts.applySmooth(px, px.size, lut)
        for (i in px.indices) {
            for (s in intArrayOf(16, 8, 0)) {
                val a = (px[i] shr s) and 255
                val b = (copy[i] shr s) and 255
                assert(kotlin.math.abs(a - b) <= 1) { "Original changed a colour: $a vs $b" }
            }
        }
        Filters.all[0].color(0.5f, 0.5f, 0.5f, o)
        assertEquals(0.5f, o[0], 0.01f)
    }

    @Test
    fun everyLookStaysInRange() {
        val o = FloatArray(3)
        for (look in Filters.all) {
            for (v in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                look.color(v, v * 0.8f, 1f - v, o)
                for (c in o) assert(c in 0f..1f && !c.isNaN()) { "${look.name} produced $c" }
            }
        }
    }

    @Test
    fun contactSheets() {
        val dir = System.getenv("SAMPLES_DIR")?.takeIf { it.isNotEmpty() } ?: return
        val out = File(System.getenv("LOOKS_OUT")?.takeIf { it.isNotEmpty() } ?: "build/looks").apply { mkdirs() }
        val files = File(dir).listFiles { f -> f.name.endsWith(".jpg") }?.sorted() ?: return
        for (f in files) {
            val img = ImageIO.read(f) ?: continue
            val tw = 300
            val th = tw * img.height / img.width
            val small = BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB)
            small.createGraphics().apply {
                setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                drawImage(img, 0, 0, tw, th, null)
                dispose()
            }
            val base = small.getRGB(0, 0, tw, th, null, 0, tw)
            val cols = 6
            val rows = (Filters.all.size + cols - 1) / cols
            val label = 26
            val sheet = BufferedImage(cols * tw, rows * (th + label), BufferedImage.TYPE_INT_RGB)
            val g = sheet.createGraphics()
            g.color = Color.WHITE
            g.fillRect(0, 0, sheet.width, sheet.height)
            g.font = Font(Font.SANS_SERIF, Font.BOLD, 16)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            Filters.all.forEachIndexed { i, look ->
                val px = base.copyOf()
                Luts.applySmooth(px, px.size, look.precise())
                val tile = BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB)
                tile.setRGB(0, 0, tw, th, px, 0, tw)
                val x = (i % cols) * tw
                val y = (i / cols) * (th + label)
                g.drawImage(tile, x, y + label, null)
                g.color = Color.BLACK
                g.drawString(look.name, x + 6, y + 19)
            }
            g.dispose()
            ImageIO.write(sheet, "jpg", File(out, "looks_" + f.nameWithoutExtension + ".jpg"))
        }
    }
}
