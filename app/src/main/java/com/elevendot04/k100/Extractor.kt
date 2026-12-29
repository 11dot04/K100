package com.elevendot04.k100

import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import kotlin.math.sqrt

class Candidate(val name: String, val mask: Bitmap)

/** Turns app icons into alpha masks. The first candidate is the automatic pick. */
object Extractor {
    private const val N = 432

    /** Alpha mask for an imported file. */
    fun mask(art: Bitmap): Bitmap {
        val transparent = pixels(art).count { it ushr 24 < 100 } > art.width * art.height / 50
        return crisp(if (transparent) art else keyed(art))
    }

    /** The icon's art as one flat square (or cropped rectangle), without the launcher's mask. */
    fun flat(icon: Drawable, crop: RectF?): Bitmap {
        val inset = if (icon is AdaptiveIconDrawable) 1f / 6 else 0f
        val v = crop ?: RectF(0f, 0f, 1f, 1f)
        fun m(x: Float) = inset + x * (1 - 2 * inset)
        val area = RectF(m(v.left), m(v.top), m(v.right), m(v.bottom))
        if (icon !is AdaptiveIconDrawable) return render(icon, area)
        val out = icon.background?.let { render(it, area) }
        val fg = icon.foreground?.let { render(it, area) }
        if (out == null) return fg ?: render(icon, area)
        fg?.let { Canvas(out).drawBitmap(it, 0f, 0f, null) }
        return out
    }

    /** [crop] is in fractions of the icon as the launcher shows it. */
    fun candidates(icon: Drawable, crop: RectF? = null): List<Candidate> {
        // an adaptive layer is larger than what is shown: only its middle two thirds are visible
        val inset = if (icon is AdaptiveIconDrawable) 1f / 6 else 0f
        val area = crop?.let { fun m(v: Float) = inset + v * (1 - 2 * inset)
            RectF(m(it.left), m(it.top), m(it.right), m(it.bottom)) } ?: RectF(0f, 0f, 1f, 1f)
        if (icon !is AdaptiveIconDrawable) {
            val m = trim(crisp(keyed(render(icon, area)))) ?: return emptyList()
            return listOf(Candidate("Flat icon", m))
        }
        val native = icon.monochrome?.let { trim(render(it, area)) }
        val fg = icon.foreground?.let { render(it, area) }
        val bg = icon.background?.let { render(it, area) }
        val fore = fg?.let { crisp(it) }
        val inside = fg?.let { crisp(keyed(it)) }
        val layers = if (fg != null && bg != null) crisp(subtract(fg, bg)) else null

        val f = mass(fore)
        val i = mass(inside)
        val foreBox = fore?.let { trim(it) }
        val inBox = inside?.let { trim(it) }
        // a foreground that fills most of its own box is a badge or a blob: the drawing is inside it
        val blob = foreBox != null && coverage(foreBox) > 0.6f
        // otherwise inner detail only counts if it keeps the outline's size, not just one corner of it
        val keepsShape = foreBox != null && inBox != null &&
            inBox.width >= 0.8f * foreBox.width && inBox.height >= 0.8f * foreBox.height
        val auto = when {
            f < 0.005f || (f > 0.6f && i < 0.02f) -> "Layers"
            blob && i > 0.08f * f -> "Inside badge"
            keepsShape && i in 0.35f * f..0.85f * f -> "Inside badge"
            else -> "Foreground"
        }

        val out = mutableListOf<Candidate>()
        native?.let { out += Candidate("Native", it) }
        foreBox?.let { out += Candidate("Foreground", it) }
        inBox?.let { out += Candidate("Inside badge", it) }
        layers?.let { trim(it) }?.let { out += Candidate("Layers", it) }
        if (native != null) return out
        // a near-solid rectangle is a leftover badge, never a glyph: it must not be the automatic pick
        fun solid(c: Candidate) = coverage(c.mask) > 0.88f
        return out.sortedBy { if (coverage(it.mask) > 0.985f) 3 else if (solid(it)) 2 else if (it.name == auto) 0 else 1 }
    }

    private fun render(d: Drawable, area: RectF): Bitmap {
        val full = N / maxOf(area.width(), area.height())
        val b = Bitmap.createBitmap((area.width() * full).toInt(), (area.height() * full).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(b)
        canvas.translate(-area.left * full, -area.top * full)
        d.setBounds(0, 0, full.toInt(), full.toInt())
        d.draw(canvas)
        return b
    }

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    private fun bitmap(px: IntArray, like: Bitmap) = Bitmap.createBitmap(px, like.width, like.height, Bitmap.Config.ARGB_8888)

    /** White pixel whose alpha says how far [c] is from [bg]. */
    private fun apart(c: Int, bg: Int): Int {
        val r = Color.red(c) - Color.red(bg)
        val g = Color.green(c) - Color.green(bg)
        val b = Color.blue(c) - Color.blue(bg)
        val a = ((sqrt((r * r + g * g + b * b).toFloat()) - 28f) / 90f).coerceIn(0f, 1f) * Color.alpha(c)
        return (a.toInt() shl 24) or 0xFFFFFF
    }

    /** Removes the single background colour: the corners', or the dominant one for shaped art. */
    private fun keyed(src: Bitmap): Bitmap {
        val px = pixels(src)
        val w = src.width
        val corners = intArrayOf(px[0], px[w - 1], px[px.size - w], px[px.size - 1])
        val bg = if (corners.count { Color.alpha(it) > 200 } >= 3) corners.maxBy { c -> corners.count { it == c } }
        else px.filter { Color.alpha(it) > 200 }.groupBy { it and 0xF8F8F8 }.maxByOrNull { it.value.size }?.key ?: px[0]
        return bitmap(IntArray(px.size) { apart(px[it], bg) }, src)
    }

    /** Foreground compared with the background pixel under it, so gradients and grids drop out. */
    private fun subtract(fg: Bitmap, bg: Bitmap): Bitmap {
        val f = pixels(fg)
        val b = pixels(bg)
        return bitmap(IntArray(f.size) {
            val t = Color.alpha(f[it]) / 255f
            fun mix(a: Int, under: Int) = (a * t + under * (1 - t)).toInt()
            val seen = Color.rgb(mix(Color.red(f[it]), Color.red(b[it])), mix(Color.green(f[it]), Color.green(b[it])), mix(Color.blue(f[it]), Color.blue(b[it])))
            apart(seen, b[it])
        }, fg)
    }

    /** Drops soft shadows and halos, keeps anti-aliased edges. */
    private fun crisp(src: Bitmap): Bitmap {
        val px = pixels(src)
        return bitmap(IntArray(px.size) {
            val a = px[it] ushr 24
            val out = if (a < 100) 0 else if (a > 200) 255 else (a - 100) * 255 / 100
            (out shl 24) or 0xFFFFFF
        }, src)
    }

    private fun mass(b: Bitmap?): Float = b?.let { m -> pixels(m).sumOf { (it ushr 24).toLong() } / (255f * m.width * m.height) } ?: 0f

    /**
     * Crops to the artwork but ignores stray specks: edges are placed where 0.06% of the ink lies outside,
     * so one far-away pixel no longer shrinks the whole glyph.
     */
    fun trim(b: Bitmap): Bitmap? {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        val col = LongArray(w)
        val row = LongArray(h)
        var total = 0L
        for (y in 0 until h) for (x in 0 until w) {
            val a = (px[y * w + x] ushr 24).toLong()
            col[x] += a
            row[y] += a
            total += a
        }
        if (total == 0L) return null
        val cut = (total * 0.0006).toLong()      // was 0.4 %, which clipped the tips of diamonds (Brilliant)
        fun edge(sum: LongArray, fromStart: Boolean): Int {
            var acc = 0L
            if (fromStart) {
                for (i in sum.indices) { acc += sum[i]; if (acc > cut) return i }
                return 0
            }
            for (i in sum.indices.reversed()) { acc += sum[i]; if (acc > cut) return i }
            return sum.lastIndex
        }
        val l = edge(col, true)
        val r = edge(col, false)
        val t = edge(row, true)
        val bt = edge(row, false)
        if (r <= l || bt <= t) return null
        return Bitmap.createBitmap(b, l, t, r - l + 1, bt - t + 1)
    }

    private fun coverage(b: Bitmap) = mass(b)
}
