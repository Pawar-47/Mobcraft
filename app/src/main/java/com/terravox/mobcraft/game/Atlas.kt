package com.terravox.mobcraft.game

import android.graphics.Bitmap
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Procedural 256x256 (16x16 tiles of 16x16 px) texture atlas — a pixel-faithful port of
 * the prototype's canvas atlas (atlas.ts). Painted over black, fully opaque, so UI icons
 * and GL tiles both crop from the same bitmap.
 */
object Atlas {
    const val SIZE = 256
    const val TILE = 16
    const val GRID = SIZE / TILE

    /**
     * Bitmap row for atlas tile row [row], and column for tile pixel [py], given that the
     * prototype's THREE.js texture was uploaded with flipY = true while GLUtils.texImage2D
     * uploads Android bitmaps top-down with no flip. The mesher keeps the prototype's UV
     * convention (v = 1 - row/16), so the whole canvas is stored vertically mirrored —
     * both the tile row order and the pixels inside each tile. Storing tiles unmirrored made
     * every atlas lookup read an unpainted (black) tile row, so all atlas-drawn geometry
     * (terrain, plants, trees, water, sun, clouds) rendered black while untextured animals
     * were correct.
     */
    private fun bitmapRowFor(tileRow: Int): Int =
        com.terravox.mobcraft.engine.AtlasMapping.bitmapRowFor(tileRow)

    private fun bitmapYFor(tileRow: Int, py: Int): Int =
        com.terravox.mobcraft.engine.AtlasMapping.bitmapYFor(tileRow, py)

    /** Writes one tile pixel into the mirrored canvas. */
    private fun storePixel(tileIdx: Int, px: Int, py: Int, color: Int) {
        if (px < 0 || px >= TILE || py < 0 || py >= TILE) return
        val tx = (tileIdx % GRID) * TILE
        pixels[bitmapYFor(tileIdx / GRID, py) * SIZE + tx + px] = color
    }

    /** Deterministic per-pixel hash, same constants as the prototype. */
    private fun seededPixel(x: Int, y: Int, salt: Int): Double {
        var n = (x + 37) * 374761393 + (y + 91) * 668265263 + salt * 1442695041
        n = n xor (n ushr 13)
        n *= 1274126177
        n = n xor (n ushr 16)
        return ((n.toLong() and 0xFFFFFFFFL)) / 4294967295.0
    }

    /** Scale each RGB channel by factor (clamped), keeping full opacity. */
    private fun shade(rgb: Int, factor: Double): Int {
        val r = min(255.0, ((rgb shr 16) and 255) * factor).toInt()
        val g = min(255.0, ((rgb shr 8) and 255) * factor).toInt()
        val b = min(255.0, (rgb and 255) * factor).toInt()
        return (255 shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun flat(rgb: Int): Int = (255 shl 24) or rgb

    private const val transparent = 0x00000000

    /** Random-walk crack lines painted over a fully transparent tile (stages 1..4). */
    private fun paintCracks(tileIdx: Int, stage: Int) {
        val rng = com.terravox.mobcraft.noise.SeededRandom(9000 + tileIdx * 77)
        val crackColor = (0xD9 shl 24) or 0x1c1210
        for (c in 0 until 2 + stage) {
            var cx = 7 + rng.int(0, 2)
            var cy = 7 + rng.int(0, 2)
            val steps = 6 + stage * 4
            for (s in 0 until steps) {
                storePixel(tileIdx, cx, cy, crackColor)
                if (stage >= 3) storePixel(tileIdx, cx + 1, cy, crackColor)
                when (rng.int(0, 3)) {
                    0 -> cx++
                    1 -> cx--
                    2 -> cy++
                    else -> cy--
                }
            }
        }
    }

    /** Color blended over the black canvas with the given 0..1 alpha (canvas source-over). */
    private fun blendOverBlack(rgb: Int, alpha: Double): Int {
        val r = (((rgb shr 16) and 255) * alpha).toInt()
        val g = (((rgb shr 8) and 255) * alpha).toInt()
        val b = ((rgb and 255) * alpha).toInt()
        return (255 shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** Translucent ARGB used by sky billboards (sun, moon, cloud). */
    private fun alphaColor(rgb: Int, alpha: Double): Int {
        val a = (Math.max(0.0, Math.min(1.0, alpha)) * 255).toInt()
        return (a shl 24) or (rgb and 0xFFFFFF)
    }

    private val pixels = IntArray(SIZE * SIZE)

    private fun drawTile(tileIdx: Int, painter: (px: Int, py: Int, rand: Double) -> Int) {
        for (py in 0 until TILE) {
            for (px in 0 until TILE) {
                storePixel(tileIdx, px, py, painter(px, py, seededPixel(px, py, tileIdx + 11)))
            }
        }
    }

    private fun drawOre(idx: Int, base: Int, speck: Int, glint: Int) {
        drawTile(idx) { x, y, r ->
            val cluster = (x > 2 && x < 13 && y > 2 && y < 13) &&
                ((x + y * 3) % 5 == 0 || (x * 2 - y) % 7 == 0) && r > 0.38
            if (cluster) {
                if (r > 0.78) flat(glint) else flat(speck)
            } else {
                shade(base, 0.86 + r * 0.22)
            }
        }
    }

    /** Bark sides plus a ringed cross-section, so a log reads correctly from above and below. */
    private fun paintLog(sideTile: Int, topTile: Int, bark: Int, ring: Int) {
        drawTile(sideTile) { x, y, r ->
            val streak = (x * 5 + (y / 3) * 3) % 11 == 0
            shade(if (streak) ring else bark, 0.86 + r * 0.24)
        }
        drawTile(topTile) { x, y, r ->
            val d = sqrt((x - 7.5) * (x - 7.5) + (y - 7.5) * (y - 7.5))
            when {
                d > 6.6 -> flat(ring)
                d % 2.6 < 1.0 -> shade(bark, 0.94 + r * 0.12)
                else -> shade(bark, 0.78 + r * 0.18)
            }
        }
    }

    /** Neutral canopy pixels; the mesher multiplies the biome foliage tint over them. */
    private fun paintLeaves(tile: Int, base: Int) {
        drawTile(tile) { x, y, r ->
            val gap = (x * 3 + y * 5) % 7 == 0 && r > 0.72
            if (gap) shade(base, 0.68 + r * 0.2) else shade(base, 0.86 + r * 0.26)
        }
    }

    /** Pressed-shard block: a beveled plate with embedded glints. */
    private fun paintMineralBlock(tile: Int, base: Int, glint: Int) {
        drawTile(tile) { x, y, r ->
            val edge = x == 0 || x == 15 || y == 0 || y == 15
            val glintPixel = (x * 7 + y * 5) % 13 == 0
            when {
                edge -> shade(base, 0.7 + r * 0.2)
                glintPixel -> flat(glint)
                else -> shade(base, 0.92 + r * 0.16)
            }
        }
    }

    /** Metal plate: four quadrants split by seams, with a bright bevel. */
    private fun paintMetalBlock(tile: Int, base: Int) {
        drawTile(tile) { x, y, r ->
            val seam = x == 7 || x == 8 || y == 7 || y == 8
            val bevel = x == 0 || y == 0 || x == 15 || y == 15
            when {
                bevel -> shade(base, 1.12)
                seam -> shade(base, 0.72)
                else -> shade(base, 0.9 + r * 0.2 + if (x < 7 && y < 7) 0.06 else 0.0)
            }
        }
    }

    /** Soft woven fibre: two interleaved shades of the dye, no hard pixels. */
    private fun paintWool(tile: Int, rgb: Int) {
        drawTile(tile) { x, y, r ->
            val weave = (x + y) % 4 == 0 || (x - y + 16) % 4 == 0
            shade(rgb, (if (weave) 0.90 else 1.02) * (0.94 + r * 0.12))
        }
    }

    /** Cast concrete: almost flat, with a few pinhole pores. */
    private fun paintConcrete(tile: Int, rgb: Int) {
        drawTile(tile) { x, y, r ->
            val pore = (x * 5 + y * 7) % 23 == 0
            shade(rgb, (if (pore) 0.86 else 1.0) * (0.97 + r * 0.06))
        }
    }

    /** Stained glass: a dark frame around a translucent pane of the dye colour. */
    private fun paintTintedGlass(tile: Int, rgb: Int) {
        drawTile(tile) { x, y, _ ->
            when {
                x == 0 || x == 15 || y == 0 || y == 15 -> flat(0x5c6672)
                (x == 3 && y == 5) || (x == 12 && y == 9) -> blendOverBlack(rgb, 0.85)
                else -> blendOverBlack(rgb, 0.34)
            }
        }
    }

    /**
     * Java moon phase: a pale disc whose lit part faces east or west. The shadow is a second disc
     * of the same size shifted sideways, so the terminator curves like a real phase instead of
     * being a straight half.
     */
    private fun paintMoonPhase(tile: Int, phase: Int) {
        val lit = Math.cos(2.0 * Math.PI * (phase / 8.0)) * 0.5 + 0.5
        val waxing = phase > 4
        val shift = (if (waxing) -1.0 else 1.0) * 2.0 * 6.2 * lit
        drawTile(tile) { x, y, r ->
            val dx = x - 7.5
            val dy = y - 7.5
            val d = sqrt(dx * dx + dy * dy)
            if (d > 6.6) {
                alphaColor(0xd8e2ee, 0.0)
            } else {
                val shadowX = dx - shift
                val inShadow = sqrt(shadowX * shadowX + dy * dy) <= 6.6
                if (inShadow) {
                    alphaColor(0x10161f, 0.35)
                } else {
                    val crater = (x * 5 + y * 3) % 11 == 0 && r > 0.55
                    alphaColor(if (crater) 0xc6d2e2 else 0xf2f6fc, 0.55 + r * 0.45)
                }
            }
        }
    }

    /** Builds the atlas lazily and returns the shared bitmap. */
    @Volatile
    private var bitmap: Bitmap? = null
    private var painted = false

    /** Paints the whole canvas once (pure pixel work — also used by the regression test). */
    private fun ensurePainted() {
        if (painted) return
        // Black base like the prototype canvas fill
        val black = (255 shl 24)
        for (i in pixels.indices) pixels[i] = black

            drawTile(1) { x, y, r -> shade(0x23262b, 0.72 + r * 0.45 + ((x xor y) and 1) * 0.08) }
            drawTile(2) { _, y, r ->
                val strata = if (y % 4 == 0 && r > 0.55) 0.88 else 1.0
                shade(0x8c929a, (0.86 + r * 0.22) * strata)
            }
            drawTile(3) { x, y, r ->
                val band = if ((x + y) % 5 == 0) 0.86 else 1.0
                shade(0x434954, (0.84 + r * 0.24) * band)
            }
            drawTile(4) { _, _, r -> if (r > 0.86) flat(0x5e4028) else shade(0x7d5638, 0.85 + r * 0.28) }
            drawTile(5) { _, _, r -> shade(0xc8d4c2, 0.85 + r * 0.22) }
            drawTile(6) { _, y, r ->
                val edge = 3 + (if (r > 0.65) 1 else 0)
                if (y < edge) shade(0x68a34f, 0.88 + r * 0.2)
                else shade(0x7d5638, 0.84 + r * 0.28)
            }
            drawTile(7) { x, y, r ->
                val ripple = sin((x + y * 0.5) * 0.65) * 0.04
                shade(0xe5cf8e, 0.9 + r * 0.14 + ripple)
            }
            drawTile(8) { _, _, r -> shade(0xd4b172, 0.88 + r * 0.18) }
            drawTile(9) { _, y, r ->
                val layer = when {
                    y % 5 == 0 -> 0.85
                    y % 3 == 0 -> 1.05
                    else -> 0.96
                }
                shade(0xcfab6d, layer * (0.9 + r * 0.14))
            }
            drawTile(10) { _, _, r -> shade(0xf0f6fc, 0.92 + r * 0.08) }
            drawTile(11) { _, y, r ->
                if (y < 4 + (if (r > 0.5) 1 else 0)) flat(0xeef5fc)
                else shade(0x7d5638, 0.84 + r * 0.25)
            }
            drawTile(12) { x, y, r ->
                val glint = if (x + y == 15 || x + y == 10) 1.15 else 1.0
                shade(0x8ccbf2, min(1.12, (0.88 + r * 0.18) * glint))
            }
            drawTile(13) { _, _, r -> shade(0x9ba5b4, 0.88 + r * 0.18) }
            drawTile(14) { x, y, r ->
                val pebble = if ((x * 3 + y * 5) % 7 == 0) 1.18 else 0.85
                shade(0x7d7873, pebble * (0.85 + r * 0.22))
            }
            drawTile(15) { x, y, r ->
                val wave = sin(x * 0.7 + y * 0.5) * 0.08
                shade(0x60b4f0, 0.9 + r * 0.12 + wave)
            }

            drawTile(16) { x, _, r -> shade(0x6b482b, (if (x % 3 == 0) 0.82 else 1.0) * (0.88 + r * 0.22)) }
            drawTile(17) { x, y, r ->
                val d = sqrt((x - 7.5) * (x - 7.5) + (y - 7.5) * (y - 7.5))
                if (d > 6.5) flat(0x5c3c22)
                else shade(0xb88e5e, if (d % 2.4 < 1.1) 0.88 else 1.02 + r * 0.08)
            }
            drawTile(18) { x, y, r ->
                if ((x + y * 2) % 7 == 0 && r > 0.65) flat(0x56684f)
                else shade(0xcbd9c2, 0.78 + r * 0.34)
            }
            drawTile(19) { x, _, r -> shade(0x4f3522, (if (x % 4 == 0) 0.8 else 1.0) * (0.86 + r * 0.24)) }
            drawTile(20) { x, y, r ->
                if (sqrt((x - 7.5) * (x - 7.5) + (y - 7.5) * (y - 7.5)) > 6.5) flat(0x422c1b)
                else shade(0x9e744b, 0.9 + r * 0.14)
            }
            drawTile(21) { x, y, r -> shade(0xa8c4b0, (if ((x xor y) and 1 == 1) 0.82 else 1.0) * (0.82 + r * 0.28)) }
            drawTile(22) { x, _, r -> shade(0x6d5d4f, (if (x % 3 == 1) 0.85 else 1.02) * (0.88 + r * 0.18)) }
            drawTile(23) { x, y, r ->
                if (sqrt((x - 7.5) * (x - 7.5) + (y - 7.5) * (y - 7.5)) > 6.5) flat(0x594b3f)
                else shade(0xc46d45, 0.9 + r * 0.14)
            }

            drawOre(24, 0x8c929a, 0x222428, 0x3c4048) // Coal
            drawOre(25, 0x8c929a, 0xcf6e42, 0x52b89b) // Copper
            drawOre(26, 0x8c929a, 0xc9a48d, 0xebd2c1) // Iron
            drawOre(27, 0x8c929a, 0xe8b62c, 0xffe878) // Gold
            drawOre(28, 0x434954, 0x22d3ee, 0xa5f3fc) // Aetherite Crystal
            drawOre(29, 0x434954, 0x38bdf8, 0xe0f2fe) // Diamond

            drawTile(30) { x, y, r ->
                val seam = y % 4 == 0 || (x == 8 && (y / 4) % 2 == 0)
                if (seam) flat(0x7a522d) else shade(0xb88752, 0.9 + r * 0.15)
            }
            drawTile(31) { x, y, r ->
                val mortar = (x % 5 == 0 && y % 4 < 3) || y % 4 == 0
                if (mortar) flat(0x575c63) else shade(0x828891, 0.84 + r * 0.25)
            }
            drawTile(32) { x, y, r ->
                if (x == 0 || x == 15 || y == 0 || y == 15) flat(0x6b4523)
                else if (x % 5 == 0 || y % 5 == 0) flat(0x784e29)
                else shade(0xc49058, 0.92 + r * 0.12)
            }
            drawTile(33) { x, y, r ->
                if (y < 3) flat(0x6b4523)
                else if ((x == 3 || x == 12) && y > 4) flat(0x59391c)
                else shade(0xa87643, 0.88 + r * 0.18)
            }
            drawTile(34) { x, y, r ->
                val frame = x <= 1 || x >= 14 || y <= 1 || y >= 14 || (x == 7 && (y <= 3 || y >= 12))
                if (frame) flat(0x39424e)
                else {
                    val dist = sqrt((x - 7.5) * (x - 7.5) + (y - 7.5) * (y - 7.5))
                    if (dist < 3.5) flat(0xc8fff8) else shade(0x2dd4bf, 0.9 + r * 0.18)
                }
            }
            drawTile(35) { x, y, r ->
                val mortar = y % 4 == 0 || (x + (y / 4) * 4) % 8 == 0
                if (mortar) flat(0x4b524b)
                else {
                    val moss = if (r > 0.84) 0x5c7a4e else 0x737b73
                    shade(moss, 0.86 + r * 0.2)
                }
            }
            drawOre(36, 0x8c929a, 0x16a34a, 0x86efac) // Highland Emerald
            drawTile(37) { _, y, r -> shade(0xc46f4e, (if (y % 4 == 0) 0.92 else 1.0) * (0.88 + r * 0.16)) }
            drawTile(38) { _, y, r -> shade(0xa84f34, (if (y % 3 == 0) 0.88 else 1.04) * (0.88 + r * 0.16)) }
            drawTile(39) { x, y, r -> shade(0x584930, (if ((x + y) % 5 == 0) 0.85 else 1.0) * (0.85 + r * 0.25)) }
            drawTile(40) { x, y, r ->
                if (sqrt((x - 7.5) * (x - 7.5) + (y - 7.5) * (y - 7.5)) > 6.5) flat(0x453824)
                else shade(0xa8875a, 0.9 + r * 0.14)
            }
            drawTile(41) { x, y, r ->
                if ((x + y * 2) % 8 == 0 && r > 0.7) flat(0x3d6e35)
                else shade(0xbad6a7, 0.8 + r * 0.3)
            }
            drawTile(42) { x, y, _ ->
                if (x == 0 || x == 15 || y == 0 || y == 15) flat(0x5c6672)
                else if ((x == 3 && y == 4) || (x == 4 && y == 3) || (x == 11 && y == 12)) blendOverBlack(0xe0f4ff, 0.92)
                else blendOverBlack(0xb4e1f5, 0.18)
            }
            drawTile(43) { x, y, r ->
                if (x > 3 && x < 12 && y > 3 && y < 12) flat(0x343840)
                else shade(0x737982, 0.88 + r * 0.18)
            }
            drawTile(44) { x, y, r ->
                if (x in 4..11 && y in 7..13) {
                    if (y >= 10) flat(0xff7b29) else flat(0x262930)
                } else {
                    shade(0x6f7680, 0.86 + r * 0.2)
                }
            }
            drawTile(45) { x, y, r ->
                val seam = (x % 6 == 0 && y % 5 < 4) || y % 5 == 0
                if (seam) flat(0x6b604f) else shade(0xa8977c, 0.86 + r * 0.22)
            }
            drawTile(46) { x, y, r ->
                val edge = y % 4 == 3
                if (edge) flat(0x8f6228)
                else shade(0xc99448, (if (x % 3 == 0) 0.9 else 1.0) * (0.88 + r * 0.18))
            }
            drawTile(47) { x, y, r ->
                // Grain gaps paint nothing over the black canvas (source-over alpha 0)
                if (x % 3 == 0) black
                else if (y < 5) shade(0xf2cc5a, 0.9 + r * 0.18)
                else if (y < 12) shade(0xd4a842, 0.85 + r * 0.2)
                else shade(0x6d993d, 0.85 + r * 0.2)
            }

            // 48..51: block-breaking crack stages (dark cracks, transparent elsewhere)
            for (stage in 1..4) {
                drawTile(47 + stage) { _, _, _ ->
                    transparent
                }
            }
            paintCracks(48, 1)
            paintCracks(49, 2)
            paintCracks(50, 3)
            paintCracks(51, 4)

            // 52: Sun — a white-hot core with a soft warm falloff. No ring, no spokes: the old
            // concentric ring read as the spokes of a spinning wheel.
            drawTile(52) { x, y, r ->
                val dx = x - 7.5
                val dy = y - 7.5
                val d = sqrt(dx * dx + dy * dy) / 7.6
                when {
                    d > 1.0 -> alphaColor(0xfff2c0, 0.0)
                    d > 0.42 -> {
                        val t = (d - 0.42) / 0.58
                        alphaColor(0xffd977, (1.0 - t) * (1.0 - t) * 0.85)
                    }
                    else -> alphaColor(0xfffbe8, 1.0)
                }
            }
            // 146: Soft halo behind the sun disc (a radial glow, nothing else)
            drawTile(146) { x, y, r ->
                val dx = x - 7.5
                val dy = y - 7.5
                val d = sqrt(dx * dx + dy * dy) / 8.0
                if (d >= 1.0) alphaColor(0xffe7b0, 0.0)
                else alphaColor(0xffe7b0, (1.0 - d) * (1.0 - d) * (0.5 + r * 0.06))
            }
            drawTile(53) { x, y, r ->
                val d = sqrt((x - 7.5) * (x - 7.5) + (y - 7.5) * (y - 7.5))
                if (d > 6.6) alphaColor(0xd8e2ee, 0.0)
                else if (d > 5.4) alphaColor(0xd8e2ee, 0.4)
                else {
                    val crater = ((x * 5 + y * 3) % 11 == 0 && r > 0.55)
                    alphaColor(if (crater) 0xaebccb else 0xe8eef6, min(1.0, 0.7 + r * 0.3))
                }
            }
            drawTile(54) { x, y, r ->
                val d = sqrt((x - 8.0) * (x - 8.0) + (y - 8.0) * (y - 8.0)) / 8.0
                if (d > 1.0) alphaColor(0xffffff, 0.0)
                else alphaColor(0xffffff, min(0.9, (1.0 - d) * (0.85 + r * 0.3)))
            }

            // 55: Village Light — vanilla-style lantern: dark iron frame, warm glowing core
            drawTile(55) { x, y, r ->
                val frame = x <= 1 || x >= 14 || y <= 2 || y >= 14 || (y <= 4 && (x in 3..5 || x in 10..12))
                when {
                    frame -> shade(0x3c3f45, 0.92 + r * 0.16)
                    y in 5..13 && x in 3..12 -> {
                        // Warm flame gradient, brightest in the middle
                        val dx = (x - 7.5) / 5.0
                        val dy = (y - 9.0) / 5.0
                        val glow = (1.0 - sqrt(dx * dx + dy * dy)).coerceIn(0.0, 1.0)
                        shade(0xffd27a, 0.95 + glow * 0.55 + r * 0.06)
                    }
                    else -> shade(0x6b5a3c, 0.9 + r * 0.15)
                }
            }

            // 56: flat white — vanilla cloud blocks are hard-edged white squares
            drawTile(56) { x, y, r ->
                val dither = if ((x + y) % 7 == 0) 0.97 else 1.0
                flat(shade(0xffffff, (0.96 + r * 0.04) * dither) and 0xFFFFFF)
            }

            // 57: grass side overlay strip. Neutral grey like the turf tile so both take the
            // biome tint identically — a baked green strip could never match the tinted top.
            drawTile(57) { x, y, r ->
                shade(0xc8d4c2, 0.85 + r * 0.22 + ((x xor y) and 1) * 0.06)
            }

            // 58..66: the other timber species — bark with a ringed cross-section
            paintLog(58, 59, 0xdcd8cc, 0x8f8a7b) // birch: pale bark
            paintLog(61, 62, 0x5a3d24, 0x33200f) // spruce: dark bark
            paintLog(64, 65, 0x3a281a, 0x1d1409) // umbra: nearly black bark
            // Canopies stay neutral so the biome foliage tint decides their green
            paintLeaves(60, 0xc8d6c4)
            paintLeaves(63, 0xb9cabb)
            paintLeaves(66, 0xb2c4b4)

            // 67..74: cut stone, brick and polished blocks
            drawTile(67) { x, y, r ->
                val mortar = y % 8 == 0 || (x + (y / 8) * 8) % 16 == 0
                if (mortar) flat(0x6d7178) else shade(0x8b8f96, 0.88 + r * 0.16)
            }
            drawTile(68) { x, y, r ->
                val mortar = y % 8 == 0 || (x + (y / 8) * 8) % 16 == 0
                when {
                    mortar -> flat(0x5b6357)
                    (x * 3 + y * 5) % 11 == 0 && r > 0.6 -> shade(0x6f8a5c, 0.9 + r * 0.2)
                    else -> shade(0x84887f, 0.88 + r * 0.16)
                }
            }
            drawTile(69) { x, y, r ->
                val mortar = y % 4 == 0 || (x + (y / 4) * 8) % 16 == 0
                if (mortar) flat(0x8b7a68) else shade(0xa5664a, 0.88 + r * 0.18)
            }
            drawTile(70) { _, _, r -> shade(0x8d9198, 0.95 + r * 0.08) }
            drawTile(71) { x, y, r ->
                val speck = (x * 5 + y * 3) % 13 == 0
                shade(if (speck) 0xb08a78 else 0x9a7a6a, 0.9 + r * 0.14)
            }
            drawTile(72) { x, y, r ->
                val speck = (x * 3 + y * 7) % 11 == 0
                shade(if (speck) 0x9aa0a6 else 0x7f858c, 0.9 + r * 0.14)
            }
            drawTile(73) { x, y, r ->
                val speck = (x * 7 + y * 3) % 12 == 0
                shade(if (speck) 0x8e949a else 0xd0d4d8, 0.93 + r * 0.1)
            }
            drawTile(74) { x, y, r ->
                val mortar = (x % 5 == 0 && y % 4 < 3) || y % 4 == 0
                when {
                    mortar -> flat(0x4f5a4c)
                    (x * 3 + y) % 9 == 0 && r > 0.55 -> shade(0x5c7d4e, 0.88 + r * 0.2)
                    else -> shade(0x76807a, 0.86 + r * 0.2)
                }
            }

            // 75..84: mineral blocks — pressed shards, metal plates and prismarine scales
            paintMineralBlock(75, 0x2f5fc4, 0x8fb8ff) // azurite
            paintMineralBlock(76, 0xb42a1e, 0xff7a63) // emberdust
            paintMetalBlock(77, 0xc0703f) // copper
            paintMetalBlock(78, 0xd3dae2) // iron
            paintMetalBlock(79, 0xf7c948) // gold
            paintMineralBlock(80, 0x5fd8ea, 0xe0f7ff) // prism diamond
            paintMineralBlock(81, 0x2fbf60, 0x9bf7b4) // emerald
            drawTile(82) { x, y, r ->
                val vein = (x * 2 + y * 3) % 17 == 0
                shade(if (vein) 0xd6d2c6 else 0xeeeae0, 0.96 + r * 0.06)
            }
            drawTile(83) { x, y, r ->
                val scale = (x / 4 + y / 4) % 2 == 0
                shade(if (scale) 0x5aa89b else 0x468b80, 0.9 + r * 0.16)
            }
            drawTile(84) { x, y, r ->
                val scale = (x / 4 + y / 4) % 2 == 0
                shade(if (scale) 0x35665e else 0x274f49, 0.9 + r * 0.16)
            }

            // 85..87: the new seams, same ore painter as the original minerals
            drawOre(85, 0x8c929a, 0x2f5fc4, 0x8fb8ff) // azurite
            drawOre(86, 0x8c929a, 0x9c1b12, 0xff6a4a) // emberdust
            drawOre(87, 0x8c929a, 0xd8d3c6, 0xfffdf5) // quartz

            // 88..135: the three dyed families — wool, concrete and tinted glass
            for (i in com.terravox.mobcraft.engine.DYE_COLORS.indices) {
                val hue = com.terravox.mobcraft.engine.DYE_COLORS[i]
                paintWool(88 + i, hue)
                paintConcrete(104 + i, hue)
                paintTintedGlass(120 + i, hue)
            }

            // 136: bedroll — striped cloth with a pale pillow band at one edge
            drawTile(136) { x, y, r ->
                when {
                    y < 4 -> shade(0xf2efe6, 0.96 + r * 0.06)
                    (x + y) % 6 == 0 -> shade(0xa8503f, 0.9 + r * 0.12)
                    else -> shade(0xd8c4a8, 0.9 + r * 0.14)
                }
            }

            // 137: blasting charge — red casing, pale band, dark seams
            drawTile(137) { x, y, r ->
                when {
                    y in 6..9 -> shade(0xf2efe6, 0.94 + r * 0.08)
                    x % 8 == 0 || y % 8 == 0 -> flat(0x8f2c20)
                    else -> shade(0xc8402f, 0.9 + r * 0.16)
                }
            }

            // 138..145: the eight Java moon phases (full, gibbous, quarter, crescent, new, ...)
            for (phase in 0 until 8) paintMoonPhase(138 + phase, phase)

        painted = true
    }

    /**
     * Copies the painted atlas canvas (SIZE*SIZE ARGB, bitmap row order) into [out].
     * Pure JVM path: no Android bitmap involved, so the tile/UV mapping is unit-testable.
     */
    fun paintCanvas(out: IntArray) {
        synchronized(this) {
            ensurePainted()
            System.arraycopy(pixels, 0, out, 0, minOf(out.size, pixels.size))
        }
    }

    fun getBitmap(): Bitmap {
        bitmap?.let { return it }
        synchronized(this) {
            bitmap?.let { return it }
            ensurePainted()
            val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
            bmp.setPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
            bitmap = bmp
            return bmp
        }
    }

    private val tileCache = HashMap<Int, Bitmap>()

    /** Crops one atlas tile as an independent bitmap for HUD icons (cached, un-mirrored). */
    fun tileBitmap(atlasTile: Int): Bitmap {
        tileCache[atlasTile]?.let { return it }
        val bmp = getBitmap()
        val tx = (atlasTile % GRID) * TILE
        val tyTop = bitmapRowFor(atlasTile / GRID) * TILE
        val cropped = Bitmap.createBitmap(bmp, tx, tyTop, TILE, TILE)
        // The canvas is stored mirrored for GL; icons must be drawn right side up
        val flip = android.graphics.Matrix()
        flip.setScale(1f, -1f)
        val upright = Bitmap.createBitmap(cropped, 0, 0, TILE, TILE, flip, false)
        tileCache[atlasTile] = upright
        return upright
    }
}
