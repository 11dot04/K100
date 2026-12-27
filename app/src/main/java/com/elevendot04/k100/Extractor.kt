package com.elevendot04.k100

import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import kotlin.math.sqrt

class Candidate(val name: String, val mask: Bitmap)

/** Glyph extraction ported from WDGTS (Streaks). The first candidate is the automatic pick. */
object Extractor {
    private const val N = 432

    fun candidates(icon: Drawable): List<Candidate> {
        val out = mutableListOf<Candidate>()
        fun add(name: String, b: Bitmap?) { b?.let { trim(it) }?.let { out += Candidate(name, it) } }
        if (icon is AdaptiveIconDrawable) {
            add(if (icon.monochrome != null) "Native" else "Auto", adaptiveGlyph(icon))
            val fg = icon.foreground?.let { render(it, N) }
            add("Foreground", fg)
            add("Inside badge", fg?.let { extractGlyph(it) })
        } else add("Auto", extractGlyph(render(icon, N)))
        return out
    }

        /** Draws [d] into an N x N bitmap. */
        private fun render(d: Drawable, n: Int): Bitmap {
            val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, n, n)
            d.draw(Canvas(b))
            return b
        }

        /** The most common opaque colour (5 bits per channel). */
        private fun dominantOpaque(px: IntArray): Int? {
            val counts = HashMap<Int, Int>()
            for (c in px) if (Color.alpha(c) > 200) counts.merge(((Color.red(c) shr 3) shl 10) or ((Color.green(c) shr 3) shl 5) or (Color.blue(c) shr 3), 1, Int::plus)
            val top = counts.maxByOrNull { it.value }?.key ?: return null
            return Color.rgb(((top shr 10) and 31) shl 3, ((top shr 5) and 31) shl 3, (top and 31) shl 3)
        }

        private fun inkCoverage(b: Bitmap?): Float = b?.let { trim(it) }?.let { coverage(it) } ?: 0f
        /** Plain (non-adaptive) icon: keep what differs from the background colour, as alpha. */
        private fun extractGlyph(src: Bitmap): Bitmap {
            val n = src.width
            val px = IntArray(n * n)
            src.getPixels(px, 0, n, 0, 0, n, n)
            val corners = intArrayOf(px[0], px[n - 1], px[(n - 1) * n], px[n * n - 1])
            // a shaped icon (an octagon badge) has transparent corners: its own dominant colour is then the background
            val bg = if (corners.count { Color.alpha(it) > 200 } >= 3) corners.maxByOrNull { c -> corners.count { it == c } } ?: px[0]
                     else dominantOpaque(px) ?: px[0]
            val br = Color.red(bg); val bgG = Color.green(bg); val bb = Color.blue(bg)
            for (i in px.indices) {
                val c = px[i]
                val dist = sqrt(((Color.red(c) - br).let { it * it } + (Color.green(c) - bgG).let { it * it } + (Color.blue(c) - bb).let { it * it }).toFloat())
                val a = ((dist - 28f) / 90f).coerceIn(0f, 1f) * (Color.alpha(c) / 255f)
                px[i] = (((a * 255).toInt()) shl 24) or 0x00FFFFFF
            }
            return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
        }


        /**
         * An adaptive icon as a glyph. The themed (monochrome) layer when the app has one. Otherwise the background and
         * foreground layers drawn full-bleed on top of each other, keeping whatever differs from the background colour, like an
         * auto-themed icon: a white owl on green leaves the green owl, a white head on a dark badge leaves the head. (The
         * foreground's own alpha would give a solid blob for icons whose foreground is a filled shape.)
         */
        private fun adaptiveGlyph(ic: AdaptiveIconDrawable): Bitmap? {
            ic.monochrome?.let { return render(it, 432) }
            val n = 432
            val fg = ic.foreground?.let { render(it, n) }
            val fgCov = inkCoverage(fg)
            // a foreground that is one solid shape (a badge): the drawing inside the badge is the glyph
            if (fg != null && fgCov > 0.6f) {
                val inner = extractGlyph(fg)
                if (inkCoverage(inner) in 0.03f..0.55f) return inner
            }
            val comp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
            val cv = Canvas(comp)
            ic.background?.let { it.setBounds(0, 0, n, n); it.draw(cv) }
            ic.foreground?.let { it.setBounds(0, 0, n, n); it.draw(cv) }
            val diff = if (Color.alpha(comp.getPixel(2, 2)) > 200) extractGlyph(comp) else null
            // when the foreground's body is the background colour (a green owl on green) the difference leaves only its eyes:
            // then the foreground's own shape is the better glyph
            if (diff != null && (fg == null || inkCoverage(diff) >= 0.3f * fgCov)) return diff
            return fg ?: diff
        }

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

    /** Fraction of the trimmed bitmap that is ink (0..1). */
    fun coverage(b: Bitmap): Float {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        var s = 0L
        for (p in px) s += (p ushr 24)
        return s / (255f * px.size)
    }

    /**
     * Optical size: dense, square artwork is drawn smaller and thin artwork larger so every icon looks the same size.
     * Returns the factor to apply to the nominal size.
     */
    fun optical(coverage: Float): Float = sqrt(0.55f / coverage.coerceAtLeast(0.08f)).coerceIn(0.82f, 1.22f)
}
