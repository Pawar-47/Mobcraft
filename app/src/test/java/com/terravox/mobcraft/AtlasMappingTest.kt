package com.terravox.mobcraft

import com.terravox.mobcraft.engine.AtlasMapping
import com.terravox.mobcraft.game.Atlas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression test for the black-world fault: the mesher samples tiles with the prototype's
 * UV convention (v = 1 - row/16, written for a flipY texture), while GLUtils.texImage2D
 * uploads Android bitmaps unflipped. The atlas therefore has to be painted vertically
 * mirrored (row order and pixels inside each tile). Before that, every atlas lookup read an
 * unpainted black tile row, so terrain, plants, trees, water, sun and clouds were black.
 */
class AtlasMappingTest {
    @Test
    fun tileUvSamplesTheMirroredBitmapRowsTheAtlasPaints() {
        val tiles = AtlasMapping.GRID * AtlasMapping.GRID
        for (tile in 0 until tiles) {
            val row = tile / AtlasMapping.GRID
            val uv = AtlasMapping.tileUv(tile)

            // GL maps texture coordinate v to bitmap row ~ v * SIZE (no flip on upload)
            val sampledLowestRow = Math.round(uv[1] * AtlasMapping.SIZE).toInt()
            val sampledHighestRow = minOf(
                AtlasMapping.SIZE - 1,
                Math.round(uv[3] * AtlasMapping.SIZE).toInt() - 1,
            )

            // The atlas paints each tile mirrored: tile top (py = 0) is the highest bitmap
            // row, tile bottom (py = TILE - 1) the lowest.
            val storedTop = AtlasMapping.bitmapYFor(row, 0)
            val storedBottom = AtlasMapping.bitmapYFor(row, AtlasMapping.TILE - 1)

            assertEquals("tile $tile: v span must reach the stored bottom row", storedBottom, sampledLowestRow)
            assertEquals("tile $tile: v span must reach the stored top row", storedTop, sampledHighestRow)
        }
    }

    @Test
    fun tileUvStaysInsideItsOwnTile() {
        for (tile in 0 until 48) {
            val uv = AtlasMapping.tileUv(tile)
            val col = tile % AtlasMapping.GRID
            val u0 = col / AtlasMapping.GRID.toDouble()
            val u1 = (col + 1) / AtlasMapping.GRID.toDouble()
            assertTrue("tile $tile u span escapes its column", uv[0] > u0 && uv[2] < u1)
            assertTrue("tile $tile has an inverted v span", uv[1] < uv[3])
        }
    }

    @Test
    fun mirroredStorageKeepsTilesInTheirOwnRowBand() {
        for (row in 0 until AtlasMapping.GRID) {
            val top = AtlasMapping.bitmapYFor(row, 0)
            val bottom = AtlasMapping.bitmapYFor(row, AtlasMapping.TILE - 1)
            assertEquals("tile row $row must live inside one 16px band", top - bottom, AtlasMapping.TILE - 1)
            assertTrue("tile row $row escapes the canvas", bottom >= 0 && top < AtlasMapping.SIZE)
        }
    }

    /** Averages the visible texels of one tile (block tiles are fully opaque). */
    private fun tileAverage(canvas: IntArray, tile: Int): IntArray {
        val row = tile / AtlasMapping.GRID
        val tx = (tile % AtlasMapping.GRID) * AtlasMapping.TILE
        val yLow = AtlasMapping.bitmapYFor(row, AtlasMapping.TILE - 1)
        val yHigh = AtlasMapping.bitmapYFor(row, 0)
        var r = 0L
        var g = 0L
        var b = 0L
        var n = 0
        for (y in yLow..yHigh) {
            for (x in 0 until AtlasMapping.TILE) {
                val p = canvas[y * AtlasMapping.SIZE + tx + x]
                if ((p ushr 24) == 0) continue
                r += (p shr 16) and 0xFF
                g += (p shr 8) and 0xFF
                b += p and 0xFF
                n++
            }
        }
        if (n == 0) return intArrayOf(0, 0, 0)
        return intArrayOf((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }

    /**
     * Every tile the mesher samples must actually be painted. This is the exact failure the
     * device showed: lookups landed on unpainted (black) rows, so terrain, plants, trees and
     * water rendered black while untextured animals were correct.
     */
    @Test
    fun everySampledBlockTileIsPainted() {
        val canvas = IntArray(Atlas.SIZE * Atlas.SIZE)
        Atlas.paintCanvas(canvas)
        // 1..47 = terrain/vegetation/water tiles, 55 = village light, 57 = grass side overlay
        for (tile in (1..47) + 55 + 57) {
            val avg = tileAverage(canvas, tile)
            val brightness = avg[0] + avg[1] + avg[2]
            assertTrue("tile $tile samples an unpainted (black) atlas region", brightness > 30)
        }
    }

    @Test
    fun skyTilesArePaintedAndTranslucent() {
        val canvas = IntArray(Atlas.SIZE * Atlas.SIZE)
        Atlas.paintCanvas(canvas)
        for (tile in 52..54) {
            val row = tile / AtlasMapping.GRID
            val tx = (tile % AtlasMapping.GRID) * AtlasMapping.TILE
            val yLow = AtlasMapping.bitmapYFor(row, AtlasMapping.TILE - 1)
            val yHigh = AtlasMapping.bitmapYFor(row, 0)
            var visible = 0
            for (y in yLow..yHigh) {
                for (x in 0 until AtlasMapping.TILE) {
                    val p = canvas[y * AtlasMapping.SIZE + tx + x]
                    if ((p ushr 24) > 0 && (p and 0xFFFFFF) != 0) visible++
                }
            }
            assertTrue("sky tile $tile has no visible pixels", visible > 20)
        }
    }

    /** Natural colours: water blue, turf green, sand warm, timber brown, stone neutral. */
    @Test
    fun keyTilesCarryTheirExpectedHues() {
        val canvas = IntArray(Atlas.SIZE * Atlas.SIZE)
        Atlas.paintCanvas(canvas)

        val water = tileAverage(canvas, 15)
        assertTrue("water tile must be blue", water[2] > water[0] + 20)

        val turf = tileAverage(canvas, 5)
        assertTrue("turf tile must be green", turf[1] > turf[0])

        val sand = tileAverage(canvas, 7)
        assertTrue("sand tile must be warm and light", sand[0] > 120 && sand[0] >= sand[2])

        val timber = tileAverage(canvas, 16)
        assertTrue("timber tile must be brown", timber[0] > timber[2] + 20)

        val stone = tileAverage(canvas, 2)
        assertTrue("stone tile must be a light neutral grey", stone[0] > 60 && Math.abs(stone[0] - stone[2]) < 40)
    }
}
