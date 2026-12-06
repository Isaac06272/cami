package com.isaac.cami.check

import com.isaac.cami.Filters
import com.isaac.cami.Luts
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    // Sanity checks on the colour engine
    val o = FloatArray(3)
    for (look in Filters.all) {
        for (v in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            look.color(v, v * 0.8f, 1f - v, o)
            for (c in o) if (c.isNaN() || c < 0f || c > 1f) {
                println("FAIL ${look.name} produced $c"); exitProcess(1)
            }
        }
    }
    val probe = intArrayOf(0xFF102030.toInt(), 0xFF808080.toInt(), 0xFFF0E0D0.toInt())
    val copy = probe.copyOf()
    Luts.applySmooth(probe, probe.size, Filters.all[0].precise())
    for (i in probe.indices) for (s in intArrayOf(16, 8, 0)) {
        if (abs(((probe[i] shr s) and 255) - ((copy[i] shr s) and 255)) > 1) {
            println("FAIL Original is not neutral"); exitProcess(1)
        }
    }
    println("Colour engine checks passed for ${Filters.all.size} looks")

    if (args.size < 2) return
    val out = File(args[1]).apply { mkdirs() }
    val files = File(args[0]).listFiles { f -> f.name.endsWith(".jpg") && f.length() > 0 }?.sorted() ?: return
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
        println("Wrote sheet for ${f.name}")
    }
}
