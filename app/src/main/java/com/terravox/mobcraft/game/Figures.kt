package com.terravox.mobcraft.game

/**
 * Composite box-figure system replacing the prototype's THREE.BoxGeometry mesh builders.
 * Every entity (hostiles, wildlife, settlers, player avatar, first-person viewmodel) is a
 * hierarchical set of shaded unit cubes: per-part pivot, rotation, offset and scale, all
 * transformed on the CPU into one model matrix per part.
 */
class BoxPart(
    /** Rotation pivot in figure space. */
    val px: Double,
    val py: Double,
    val pz: Double,
    /** Center offset from the pivot (in the part's rotated frame). */
    val ox: Double,
    val oy: Double,
    val oz: Double,
    val w: Double,
    val h: Double,
    val d: Double,
    /** 0xRRGGBB */
    val color: Int,
    var rotX: Double = 0.0,
    var rotY: Double = 0.0,
    var rotZ: Double = 0.0,
    var visible: Boolean = true,
)

class BoxFigure(val parts: ArrayList<BoxPart> = ArrayList()) {
    var rootX = 0.0
    var rootY = 0.0
    var rootZ = 0.0
    var rootRX = 0.0
    var rootRY = 0.0
    var rootRZ = 0.0
    var visible = true

    private val tags = HashMap<String, BoxPart>()

    fun addPart(part: BoxPart): BoxPart {
        parts.add(part)
        return part
    }

    fun addTag(name: String, part: BoxPart) {
        tags[name] = part
    }

    fun tag(name: String): BoxPart? = tags[name]

    private fun partMatrix(out: Mat4, entity: Mat4, part: BoxPart, scratch: Mat4) {
        // Rotate the offset by the part rotation: M = T(pivot) * R * T(offset) * S
        var ox = part.ox
        var oy = part.oy
        var oz = part.oz
        if (part.rotX != 0.0 || part.rotY != 0.0 || part.rotZ != 0.0) {
            val cxr = Math.cos(part.rotX); val sxr = Math.sin(part.rotX)
            val cyr = Math.cos(part.rotY); val syr = Math.sin(part.rotY)
            val czr = Math.cos(part.rotZ); val szr = Math.sin(part.rotZ)
            // R = Ry * Rx * Rz applied to (ox, oy, oz)
            val x1 = ox * cxr - oy * sxr
            val y1 = ox * sxr + oy * cxr
            val y2 = y1 * cyr + oz * syr
            val z2 = -y1 * syr + oz * cyr
            val x3 = x1 * czr - y2 * szr
            val y3 = x1 * szr + y2 * czr
            ox = x3; oy = y3; oz = z2
        }
        Mat4.composeEuler(
            scratch,
            part.px + ox,
            part.py + oy,
            part.pz + oz,
            part.rotX,
            part.rotY,
            part.rotZ,
            part.w,
            part.h,
            part.d,
        )
        Mat4.multiply(out, entity, scratch)
    }
}

class FigureWithLimbs(
    val figure: BoxFigure,
    val legs: List<BoxPart>,
    val arms: List<BoxPart>,
    val headParts: List<BoxPart>,
)

object Figures {
    // Convenience: uniform box color (face shading comes from the unit-cube vertex colors)
    private fun boxColor(rgb: Int): Int = rgb and 0xFFFFFF

    /** Port of buildStalkerMesh (hostiles.ts). */
    fun buildStalkerFigure(): FigureWithLimbs {
        val figure = BoxFigure()
        val body = boxColor(0x262933)
        val crest = boxColor(0x454c5e)
        val eye = boxColor(0xff6b2c)

        val legL = figure.addPart(BoxPart(-0.14, 0.36, 0.0, 0.0, 0.0, 0.0, 0.18, 0.72, 0.18, body))
        val legR = figure.addPart(BoxPart(0.14, 0.36, 0.0, 0.0, 0.0, 0.0, 0.18, 0.72, 0.18, body))
        figure.addPart(BoxPart(0.0, 1.08, 0.0, 0.0, 0.0, 0.0, 0.52, 0.74, 0.30, body))
        val armL = figure.addPart(BoxPart(-0.36, 1.08, 0.12, 0.0, 0.0, 0.0, 0.16, 0.68, 0.16, crest, rotX = -0.7))
        val armR = figure.addPart(BoxPart(0.36, 1.08, 0.12, 0.0, 0.0, 0.0, 0.16, 0.68, 0.16, crest, rotX = -0.7))
        figure.addPart(BoxPart(0.0, 1.66, 0.0, 0.0, 0.0, 0.0, 0.42, 0.40, 0.42, body))
        figure.addPart(BoxPart(0.0, 1.68, 0.21, 0.0, 0.0, 0.0, 0.08, 0.06, 0.05, eye))
        figure.addPart(BoxPart(0.0, 1.68, 0.21, 0.20, 0.0, 0.0, 0.08, 0.06, 0.05, eye))
        return FigureWithLimbs(figure, listOf(legL, legR), listOf(armL, armR), emptyList())
    }

    /** Port of buildCreatureMesh (wildlife.ts). */
    fun buildCreatureFigure(species: String): FigureWithLimbs {
        val figure = BoxFigure()
        val coatHex = when (species) {
            "sheep" -> 0xf2efe6
            "stag" -> 0x9c6840
            else -> 0x5c4438
        }
        val accentHex = when (species) {
            "sheep" -> 0x3b3530
            "stag" -> 0xd9c2a3
            else -> 0x2f2521
        }
        val coat = boxColor(coatHex)
        val accent = boxColor(accentHex)
        val eye = boxColor(0x16181c)

        val torsoW = if (species == "sheep") 0.62 else 0.52
        figure.addPart(BoxPart(0.0, 0.62, 0.0, 0.0, 0.0, 0.0, torsoW, 0.48, 0.92, coat))
        figure.addPart(BoxPart(0.0, 0.72, -0.5, 0.0, 0.0, 0.0, 0.16, 0.16, 0.16, accent))

        val legGeoW = 0.15; val legGeoH = 0.42; val legGeoD = 0.15
        val legL1 = figure.addPart(BoxPart(-0.18, 0.21, 0.3, 0.0, 0.0, 0.0, legGeoW, legGeoH, legGeoD, accent))
        val legL2 = figure.addPart(BoxPart(0.18, 0.21, 0.3, 0.0, 0.0, 0.0, legGeoW, legGeoH, legGeoD, accent))
        val legL3 = figure.addPart(BoxPart(-0.18, 0.21, -0.3, 0.0, 0.0, 0.0, legGeoW, legGeoH, legGeoD, accent))
        val legL4 = figure.addPart(BoxPart(0.18, 0.21, -0.3, 0.0, 0.0, 0.0, legGeoW, legGeoH, legGeoD, accent))

        // Head group pivot
        val headPivotY = if (species == "stag") 0.94 else 0.72
        val headPivotX = 0.0; val headPivotZ = 0.5
        val headParts = ArrayList<BoxPart>()
        headParts.add(figure.addPart(BoxPart(headPivotX, headPivotY, headPivotZ, 0.0, 0.0, 0.0, 0.34, 0.32, 0.38, if (species == "sheep") accent else coat)))
        headParts.add(figure.addPart(BoxPart(headPivotX, headPivotY, headPivotZ, 0.0, -0.05, 0.22, 0.22, 0.16, 0.14, accent)))
        headParts.add(figure.addPart(BoxPart(headPivotX, headPivotY, headPivotZ, -0.16, 0.05, 0.11, 0.06, 0.06, 0.06, eye)))
        headParts.add(figure.addPart(BoxPart(headPivotX, headPivotY, headPivotZ, 0.16, 0.05, 0.11, 0.06, 0.06, 0.06, eye)))

        if (species == "stag") {
            val antler = boxColor(0xe4d5b7)
            val leftAntler = figure.addPart(BoxPart(headPivotX, headPivotY, headPivotZ, -0.12, 0.32, -0.02, 0.06, 0.38, 0.06, antler, rotZ = 0.25))
            val rightAntler = figure.addPart(BoxPart(headPivotX, headPivotY, headPivotZ, 0.12, 0.32, -0.02, 0.06, 0.38, 0.06, antler, rotZ = -0.25))
            headParts.add(leftAntler)
            headParts.add(rightAntler)
        }

        return FigureWithLimbs(figure, listOf(legL1, legL2, legL3, legL4), emptyList(), headParts)
    }

    /** Port of buildSettlerMesh (settlers.ts). */
    fun buildSettlerFigure(profession: String): FigureWithLimbs {
        val figure = BoxFigure()
        val robeHex = when (profession) {
            "Farmer" -> 0x4f7a3e
            "Stonewright" -> 0x6b5142
            "Aether Tinker" -> 0x1e6f78
            else -> 0x514773
        }
        val trimHex = when (profession) {
            "Farmer" -> 0xd9b86c
            "Stonewright" -> 0x8b9198
            "Aether Tinker" -> 0x38e8d6
            else -> 0xc99c52
        }
        val skin = boxColor(0xdfb18c)
        val robe = boxColor(robeHex)
        val trim = boxColor(trimHex)
        val boot = boxColor(0x362a23)
        val eye = boxColor(0x161b22)

        val legL = figure.addPart(BoxPart(-0.11, 0.33, 0.0, 0.0, 0.0, 0.0, 0.18, 0.66, 0.18, boot))
        val legR = figure.addPart(BoxPart(0.11, 0.33, 0.0, 0.0, 0.0, 0.0, 0.18, 0.66, 0.18, boot))
        figure.addPart(BoxPart(0.0, 0.98, 0.0, 0.0, 0.0, 0.0, 0.46, 0.64, 0.26, robe))
        figure.addPart(BoxPart(0.0, 0.82, 0.0, 0.0, 0.0, 0.0, 0.48, 0.14, 0.28, trim))
        val armL = figure.addPart(BoxPart(-0.31, 0.98, 0.0, 0.0, 0.0, 0.0, 0.15, 0.56, 0.15, robe))
        val armR = figure.addPart(BoxPart(0.31, 0.98, 0.0, 0.0, 0.0, 0.0, 0.15, 0.56, 0.15, robe))

        // Head group at (0, 1.5, 0)
        val hx = 0.0; val hy = 1.5; val hz = 0.0
        val headParts = ArrayList<BoxPart>()
        headParts.add(figure.addPart(BoxPart(hx, hy, hz, 0.0, 0.0, 0.0, 0.38, 0.38, 0.38, skin)))
        headParts.add(figure.addPart(BoxPart(hx, hy, hz, -0.09, 0.03, 0.19, 0.06, 0.06, 0.04, eye)))
        headParts.add(figure.addPart(BoxPart(hx, hy, hz, 0.09, 0.03, 0.19, 0.06, 0.06, 0.04, eye)))
        when (profession) {
            "Farmer" -> {
                headParts.add(figure.addPart(BoxPart(hx, hy, hz, 0.0, 0.18, 0.0, 0.58, 0.06, 0.58, trim)))
                headParts.add(figure.addPart(BoxPart(hx, hy, hz, 0.0, 0.26, 0.0, 0.36, 0.14, 0.36, trim)))
            }
            "Aether Tinker" -> {
                headParts.add(figure.addPart(BoxPart(hx, hy, hz, 0.0, 0.14, 0.0, 0.40, 0.10, 0.42, trim)))
            }
            else -> {
                headParts.add(figure.addPart(BoxPart(hx, hy, hz, 0.0, 0.16, -0.02, 0.42, 0.14, 0.42, robe)))
            }
        }

        return FigureWithLimbs(figure, listOf(legL, legR), listOf(armL, armR), headParts)
    }

    /** Port of the third-person Explorer avatar (playerAvatar.ts). */
    fun buildPlayerAvatarFigure(): FigureWithLimbs {
        val figure = BoxFigure()
        val tunic = boxColor(0x295f6b)
        val trouser = boxColor(0x3b4454)
        val pack = boxColor(0x875c36)
        val visor = boxColor(0x38e8d6)
        val skin = boxColor(0xd9a882)

        val legL = figure.addPart(BoxPart(-0.11, 0.34, 0.0, 0.0, 0.0, 0.0, 0.20, 0.68, 0.20, trouser))
        val legR = figure.addPart(BoxPart(0.11, 0.34, 0.0, 0.0, 0.0, 0.0, 0.20, 0.68, 0.20, trouser))
        figure.addPart(BoxPart(0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 0.46, 0.64, 0.26, tunic))
        figure.addPart(BoxPart(0.0, 1.02, 0.2, 0.0, 0.0, 0.0, 0.36, 0.44, 0.16, pack))
        val armL = figure.addPart(BoxPart(-0.32, 1.0, 0.0, 0.0, 0.0, 0.0, 0.16, 0.60, 0.16, tunic))
        val armR = figure.addPart(BoxPart(0.32, 1.0, 0.0, 0.0, 0.0, 0.0, 0.16, 0.60, 0.16, tunic))

        val hx = 0.0; val hy = 1.52; val hz = 0.0
        val headParts = listOf(
            figure.addPart(BoxPart(hx, hy, hz, 0.0, 0.0, 0.0, 0.40, 0.40, 0.40, skin)),
            figure.addPart(BoxPart(hx, hy, hz, 0.0, 0.16, 0.0, 0.42, 0.14, 0.42, pack)),
            figure.addPart(BoxPart(hx, hy, hz, 0.0, 0.05, -0.2, 0.36, 0.10, 0.06, visor)),
        )
        return FigureWithLimbs(figure, listOf(legL, legR), listOf(armL, armR), headParts)
    }

    /** Port of the first-person viewmodel (playerAvatar.ts viewModelGroup). */
    fun buildViewModelFigure(): FigureWithLimbs {
        val figure = BoxFigure()
        val sleeve = boxColor(0x295f6b)
        val skin = boxColor(0xd9a882)
        val handleColor = boxColor(0x7a5230)
        val toolHead = boxColor(0x9ba4ad)

        // Arm with cuff (cuff is a rigid child of the arm)
        val arm = figure.addPart(
            BoxPart(0.08, -0.05, 0.08, 0.0, 0.0, 0.0, 0.14, 0.42, 0.14, skin, rotX = -0.55, rotY = -0.25, rotZ = 0.2),
        )
        val cuff = figure.addPart(
            BoxPart(0.08, -0.05, 0.08, 0.0, -0.14, 0.0, 0.16, 0.16, 0.16, sleeve, rotX = -0.55, rotY = -0.25, rotZ = 0.2),
        )

        // Held tool: handle + head (head rescaled/recolored per held item)
        val toolHandle = figure.addPart(
            BoxPart(0.02, 0.06, -0.12, 0.0, 0.0, 0.0, 0.045, 0.36, 0.045, handleColor, rotX = -0.35, rotY = 0.15, rotZ = 0.15),
        )
        val toolHeadPart = figure.addPart(
            BoxPart(0.02, 0.06, -0.12, 0.0, 0.16, 0.0, 0.24, 0.07, 0.06, toolHead, rotX = -0.35, rotY = 0.15, rotZ = 0.15),
        )

        // Held block
        val heldBlock = figure.addPart(
            BoxPart(0.0, 0.04, -0.08, 0.0, 0.0, 0.0, 0.24, 0.24, 0.24, 0x8b9198, rotX = 0.15, rotY = 0.55),
        )

        val limbs = FigureWithLimbs(figure, emptyList(), emptyList(), emptyList())
        limbs.figure.addTag("arm", arm)
        limbs.figure.addTag("cuff", cuff)
        limbs.figure.addTag("toolHandle", toolHandle)
        limbs.figure.addTag("toolHead", toolHeadPart)
        limbs.figure.addTag("heldBlock", heldBlock)
        return limbs
    }

    fun computePartMatrix(out: Mat4, entity: Mat4, figure: BoxFigure, part: BoxPart, scratch: Mat4) {
        figure.partMatrix(out, entity, part, scratch)
    }
}
