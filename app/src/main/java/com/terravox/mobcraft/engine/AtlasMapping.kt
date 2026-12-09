package com.terravox.mobcraft.engine

/**
 * Single source of truth for atlas tile <-> bitmap <-> texture-coordinate mapping.
 *
 * The prototype uploaded its canvas atlas to a THREE.js texture with `flipY = true`, so texture
 * coordinate `v = 1 - row/16` addressed tile row `row`. `GLUtils.texImage2D` uploads Android
 * bitmaps top-down with **no** flip, so the atlas canvas is stored vertically mirrored (tile row
 * order *and* the pixels inside each tile) and the same UV math addresses the same tile content.
 *
 * Storing tiles unmirrored made every atlas lookup read an unpainted (black) tile row, so all
 * atlas-drawn geometry — terrain, plants, trees, water, sun, clouds — rendered black while the
 * untextured box-figure animals were correct.
 */
object AtlasMapping {
    const val GRID = 16
    const val SIZE = 256
    const val TILE = 16
    const val UV_PAD = 0.0018

    /** Bitmap row that stores logical tile row [tileRow] (row 0 = top of the atlas). */
    fun bitmapRowFor(tileRow: Int): Int = GRID - 1 - tileRow

    /** Bitmap row storing tile pixel (py = 0 is the tile's top row). */
    fun bitmapYFor(tileRow: Int, py: Int): Int = bitmapRowFor(tileRow) * TILE + (TILE - 1 - py)

    /** Atlas tile index -> (u0, v0, u1, v1) texture coordinates, prototype-parity. */
    fun tileUv(tile: Int): DoubleArray {
        val tileUvSize = 1.0 / GRID
        val colIdx = tile % GRID
        val rowIdx = tile / GRID
        return doubleArrayOf(
            colIdx * tileUvSize + UV_PAD,
            1.0 - (rowIdx + 1) * tileUvSize + UV_PAD,
            (colIdx + 1) * tileUvSize - UV_PAD,
            1.0 - rowIdx * tileUvSize - UV_PAD,
        )
    }
}
