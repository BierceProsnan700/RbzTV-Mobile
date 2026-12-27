package tv.own.owntv.mobile.ui.stage

/**
 * Makes title art readable on the page it is drawn on. TMDB has one picture per logo, made for one background:
 * white lettering vanishes on the light page and black lettering on the dark one. Works on ARGB pixels, so it
 * is tested without a device.
 */
internal object LogoInk {
    /** Redraws [px], rows of [width], in place in [ink]; false when the art is better left as it is. */
    fun redraw(px: IntArray, width: Int, ink: Int, lightPage: Boolean): Boolean {
        val clear = px.count { (it ushr 24) < 26 }
        // Under a quarter of it transparent: the art brings its own background.
        if (clear < px.size / 4) return false
        return if (lightPage) inkLight(px, ink) else inkDark(px, width, ink)
    }

    /** White and near-white pixels take the ink, their alpha kept, so anti-aliased edges stay smooth. */
    private fun inkLight(px: IntArray, ink: Int): Boolean {
        var changed = false
        for (i in px.indices) {
            val p = px[i]
            if ((p ushr 24) >= 8 && luma(p) >= 0.6 && chroma(p) < 0.25) {
                px[i] = (p and ALPHA) or (ink and RGB)
                changed = true
            }
        }
        return changed
    }

    /**
     * Shape by shape, because one logo often mixes black words with coloured ones. A shape is redrawn when all
     * of it is dark, or when a dark part of it hardly touches anything bright; an outline, a shadow or a black
     * field behind white letters touches it all along, and is left alone. In what is redrawn, greys are turned
     * over, black to [ink], and dark colours are lightened and keep their hue.
     */
    private fun inkDark(px: IntArray, width: Int, ink: Int): Boolean {
        val height = px.size / width
        val redraw = BooleanArray(px.size)
        val queue = IntArray(px.size)

        fun solid(i: Int) = (px[i] ushr 24) >= 128
        fun dark(i: Int) = maxOf(red(px[i]), green(px[i]), blue(px[i])) < DARK

        // Walks each connected shape of the pixels [part] accepts; [chosen] sees its pixels as queue[0 until size].
        fun shapes(part: (Int) -> Boolean, chosen: (Int) -> Boolean) {
            val seen = BooleanArray(px.size)
            for (start in px.indices) {
                if (seen[start] || !part(start)) continue
                var size = 0
                queue[size++] = start
                seen[start] = true
                var head = 0
                while (head < size) {
                    val i = queue[head++]
                    val x = i % width
                    val y = i / width
                    for (ny in maxOf(0, y - 1)..minOf(height - 1, y + 1)) for (nx in maxOf(0, x - 1)..minOf(width - 1, x + 1)) {
                        val n = ny * width + nx
                        if (!seen[n] && part(n)) {
                            seen[n] = true
                            queue[size++] = n
                        }
                    }
                }
                if (chosen(size)) for (k in 0 until size) redraw[queue[k]] = true
            }
        }

        shapes({ (px[it] ushr 24) >= 8 }) { size ->
            var all = 0
            var darks = 0
            for (k in 0 until size) if (solid(queue[k])) {
                all++
                if (dark(queue[k])) darks++
            }
            all > 0 && darks >= all * ALL_DARK
        }
        shapes({ solid(it) && dark(it) }) { size ->
            var edge = 0
            var touching = 0
            for (k in 0 until size) {
                val i = queue[k]
                val x = i % width
                var isEdge = false
                var touches = false
                fun look(inside: Boolean, n: Int) {
                    if (!inside || !solid(n)) isEdge = true
                    else if (!dark(n)) {
                        isEdge = true
                        touches = true
                    }
                }
                look(x > 0, i - 1)
                look(x < width - 1, i + 1)
                look(i >= width, i - width)
                look(i + width < px.size, i + width)
                if (isEdge) edge++
                if (touches) touching++
            }
            size >= MIN_SHAPE && touching <= edge * MAX_TOUCH
        }

        // The soft edge of a redrawn shape goes with it.
        val whole = redraw.copyOf()
        for (i in px.indices) {
            if (whole[i] || (px[i] ushr 24) !in 8 until 128 || !dark(i)) continue
            val x = i % width
            val y = i / width
            redraw[i] = (maxOf(0, y - 2)..minOf(height - 1, y + 2)).any { ny ->
                (maxOf(0, x - 2)..minOf(width - 1, x + 2)).any { nx -> whole[ny * width + nx] }
            }
        }

        var changed = false
        for (i in px.indices) {
            if (!redraw[i]) continue
            val p = px[i]
            if (chroma(p) < 0.15) px[i] = (p and ALPHA) or mix(ink, p.inv(), luma(p))
            else if (dark(i)) px[i] = (p and ALPHA) or mix(p, WHITE, 0.6)
            else continue
            changed = true
        }
        return changed
    }

    private fun red(p: Int) = (p shr 16) and 0xFF
    private fun green(p: Int) = (p shr 8) and 0xFF
    private fun blue(p: Int) = p and 0xFF

    private fun luma(p: Int) = (0.2126 * red(p) + 0.7152 * green(p) + 0.0722 * blue(p)) / 255.0
    private fun chroma(p: Int) = (maxOf(red(p), green(p), blue(p)) - minOf(red(p), green(p), blue(p))) / 255.0

    /** [from] with [share] (0..1) of [to] in it, without alpha. */
    private fun mix(from: Int, to: Int, share: Double): Int {
        fun part(a: Int, b: Int) = (a + (b - a) * share).toInt().coerceIn(0, 255)
        return (part(red(from), red(to)) shl 16) or (part(green(from), green(to)) shl 8) or part(blue(from), blue(to))
    }

    private const val ALPHA = 0xFF shl 24
    private const val RGB = 0xFFFFFF
    private const val WHITE = 0xFFFFFF

    /** The brightest channel of a dark pixel: a full red reads well on a dark page, a navy does not. */
    private const val DARK = 92
    private const val ALL_DARK = 0.85
    private const val MAX_TOUCH = 0.3
    private const val MIN_SHAPE = 12
}
