package com.terravox.mobcraft.controls

/**
 * A whole set of control profiles plus the one that is active, and the text format it is stored in.
 *
 * The format is plain text, one record per line, so it can be written to the device, exported as a
 * string and imported back, and checked on the JVM without Android. Fields are separated by `|`,
 * a `|` or line break inside a label is escaped with a backslash.
 *
 * ```
 * mobcraft-controls 1
 * active|0
 * layout|Split Controls
 * spacing|4.0
 * button|attack|ATK|Attack||0.86|0.44|54.0|0.72|CIRCLE|1
 * ```
 */
class ControlProfileSet(
    val layouts: MutableList<ControlLayout> = ArrayList(),
    var activeIndex: Int = 0,
) {
    /** The profile being played; always one of [layouts]. */
    val active: ControlLayout
        get() {
            if (layouts.isEmpty()) layouts.add(ControlLayout.defaultLayout())
            activeIndex = activeIndex.coerceIn(0, layouts.size - 1)
            return layouts[activeIndex]
        }

    fun byName(name: String): ControlLayout? = layouts.firstOrNull { it.name == name }

    /** Adds a profile under a free name, and makes it active. */
    fun add(layout: ControlLayout): ControlLayout {
        var name = layout.name
        var n = 2
        while (layouts.any { it.name == name }) name = "${layout.name} $n++"
        layout.name = name
        layouts.add(layout)
        activeIndex = layouts.size - 1
        return layout
    }

    /** Removes a profile; the first one is never removed and never the last one standing. */
    fun removeAt(index: Int): Boolean {
        if (layouts.size <= 1) return false
        if (index !in layouts.indices) return false
        layouts.removeAt(index)
        activeIndex = activeIndex.coerceIn(0, layouts.size - 1)
        return true
    }

    companion object {
        const val HEADER = "mobcraft-controls 1"

        /** A fresh set holding the Split Controls default. */
        fun defaults(): ControlProfileSet =
            ControlProfileSet(mutableListOf(ControlLayout.defaultLayout()), 0)

        fun encode(set: ControlProfileSet): String {
            val sb = StringBuilder()
            sb.append(HEADER).append('\n')
            sb.append("active|").append(set.activeIndex.coerceAtLeast(0)).append('\n')
            for (layout in set.layouts) {
                sb.append("layout|").append(escape(layout.name)).append('\n')
                sb.append("spacing|").append(layout.spacing).append('\n')
                for (b in layout.buttons) {
                    sb.append("button|")
                    sb.append(escape(b.id)).append('|')
                    sb.append(escape(b.label)).append('|')
                    sb.append(b.action.name).append('|')
                    sb.append(escape(b.glyph)).append('|')
                    sb.append(b.x).append('|')
                    sb.append(b.y).append('|')
                    sb.append(b.size).append('|')
                    sb.append(b.alpha).append('|')
                    sb.append(b.shape.name).append('|')
                    sb.append(if (b.visible) '1' else '0')
                    sb.append('\n')
                }
            }
            return sb.toString()
        }

        /** Decodes stored text, or null when it is not a control profile document. */
        fun decode(text: String): ControlProfileSet? {
            val lines = text.split('\n')
            if (lines.isEmpty() || lines[0].trim() != HEADER) return null
            val set = ControlProfileSet()
            var current: ControlLayout? = null
            for (raw in lines.drop(1)) {
                val line = raw.trim()
                if (line.isEmpty()) continue
                val f = fields(line)
                when (f[0]) {
                    "active" -> set.activeIndex = f.getOrNull(1)?.toIntOrNull() ?: 0
                    "layout" -> {
                        current = ControlLayout(unescape(f.getOrNull(1) ?: "Layout"))
                        set.layouts.add(current)
                    }
                    "spacing" -> current?.spacing =
                        f.getOrNull(1)?.toFloatOrNull() ?: current?.spacing ?: 4f
                    "button" -> {
                        val layout = current ?: continue
                        if (f.size < 11) continue
                        val button = ControlButton(
                            id = unescape(f[1]),
                            label = unescape(f[2]),
                            action = GameAction.byName(f[3]),
                            glyph = unescape(f[4]),
                            x = f[5].toFloatOrNull() ?: 0.5f,
                            y = f[6].toFloatOrNull() ?: 0.5f,
                            size = f[7].toFloatOrNull() ?: 52f,
                            alpha = f[8].toFloatOrNull() ?: 0.72f,
                            shape = ButtonShape.values().firstOrNull { it.name == f[9] }
                                ?: ButtonShape.CIRCLE,
                            visible = f[10] != "0",
                        )
                        layout.put(button)
                    }
                }
            }
            if (set.layouts.isEmpty()) return null
            set.activeIndex = set.activeIndex.coerceIn(0, set.layouts.size - 1)
            return set
        }

        private fun escape(text: String): String {
            val sb = StringBuilder(text.length)
            for (ch in text) {
                when (ch) {
                    '\\' -> sb.append("\\\\")
                    '|' -> sb.append("\\p")
                    '\n' -> sb.append("\\n")
                    else -> sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun unescape(text: String): String {
            val sb = StringBuilder(text.length)
            var i = 0
            while (i < text.length) {
                val ch = text[i]
                if (ch == '\\' && i + 1 < text.length) {
                    i++
                    when (text[i]) {
                        'p' -> sb.append('|')
                        'n' -> sb.append('\n')
                        else -> sb.append(text[i])
                    }
                } else {
                    sb.append(ch)
                }
                i++
            }
            return sb.toString()
        }

        /** Splits a line on `|`, keeping escaped separators and escapes inside a field. */
        private fun fields(line: String): List<String> {
            val out = ArrayList<String>(12)
            val sb = StringBuilder()
            var i = 0
            while (i < line.length) {
                val ch = line[i]
                if (ch == '\\' && i + 1 < line.length) {
                    sb.append(ch).append(line[i + 1])
                    i += 2
                    continue
                }
                if (ch == '|') {
                    out.add(sb.toString())
                    sb.setLength(0)
                } else {
                    sb.append(ch)
                }
                i++
            }
            out.add(sb.toString())
            return out
        }
    }
}
