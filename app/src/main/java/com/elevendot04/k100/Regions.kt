package com.elevendot04.k100

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Splits art into areas bounded by sharp edges. Neighbours are compared with each other,
 * not with one reference colour, so a smooth gradient (glass icons) stays one area.
 */
class Regions(private val art: Bitmap, setting: Int) {
    // "extra detail" travels as +1000 on the saved tolerance, so earlier saved taps are read as before
    private val tolerance = setting % 1000
    private val speck = if (setting >= 1000) 12000 else 600
    private val w = art.width
    private val h = art.height
    private val px = IntArray(w * h).also { art.getPixels(it, 0, w, 0, 0, w, h) }
    private val label = IntArray(w * h) { -1 }
    private val seeds = mutableListOf<Int>()
    private val borders = mutableSetOf<Int>()

    init {
        fun near(a: Int, b: Int) = abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) +
            abs(Color.blue(a) - Color.blue(b)) <= tolerance
        fun opaque(i: Int) = px[i] ushr 24 > 100
        val queue = IntArray(w * h)
        val seen = BooleanArray(w * h)
        for (start in px.indices) {
            if (seen[start] || !opaque(start)) continue
            var head = 0
            var tail = 1
            queue[0] = start
            seen[start] = true
            while (head < tail) {
                val i = queue[head++]
                around(i) { n -> if (!seen[n] && opaque(n) && near(px[i], px[n])) { seen[n] = true; queue[tail++] = n } }
            }
            // specks are mostly anti-aliasing; they are left unlabelled and absorbed below
            if (tail < w * h / speck) continue
            val id = seeds.size
            seeds += queue[tail / 2]
            for (k in 0 until tail) {
                val i = queue[k]
                label[i] = id
                if (i % w == 0 || i % w == w - 1 || i < w || i >= w * (h - 1)) borders += id
            }
        }
        repeat(4) {
            val before = label.copyOf()
            for (i in px.indices) if (before[i] == -1 && opaque(i)) around(i) { n -> if (before[n] >= 0) label[i] = before[n] }
        }
    }

    private inline fun around(i: Int, visit: (Int) -> Unit) {
        if (i % w > 0) visit(i - 1)
        if (i % w < w - 1) visit(i + 1)
        if (i >= w) visit(i - w)
        if (i < w * (h - 1)) visit(i + w)
    }

    /** Areas that do not touch the edge: a sensible first guess, since the background does. */
    fun inner(): Set<Int> = seeds.indices.toSet() - borders

    fun at(x: Float, y: Float): Int = label[(y * h).toInt().coerceIn(0, h - 1) * w + (x * w).toInt().coerceIn(0, w - 1)]

    fun points(kept: Set<Int>) = kept.map { (seeds[it] % w + 0.5f) / w to (seeds[it] / w + 0.5f) / h }

    /** Kept areas as a glyph, with a thin gap where two of them touch so both stay readable. */
    fun mask(kept: Set<Int>): Bitmap? {
        val out = IntArray(w * h) { i ->
            val id = label[i]
            val touching = id in kept && listOf(3, -3, 3 * w, -3 * w).any { d ->
                val n = i + d
                n in label.indices && label[n] > id && label[n] in kept
            }
            if (id in kept && !touching) -1 else 0
        }
        return Extractor.trim(smooth(Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)))
    }

    /** Turns the pixel staircase into curves: upscale, blur, then tighten the edge back up with some anti-aliasing left. */
    private fun smooth(hard: Bitmap): Bitmap {
        val bw = w * 2
        val bh = h * 2
        val px = IntArray(bw * bh)
        Bitmap.createScaledBitmap(hard, bw, bh, true).getPixels(px, 0, bw, 0, 0, bw, bh)
        var alpha = IntArray(px.size) { px[it] ushr 24 }
        val r = 3
        // one box blur along rows, one along columns, done twice
        repeat(2) {
            for ((step, length, lines, stride) in listOf(intArrayOf(1, bw, bh, bw), intArrayOf(bw, bh, bw, 1))) {
                val out = IntArray(alpha.size)
                for (line in 0 until lines) {
                    val start = line * stride
                    var sum = 0
                    for (i in -r..r) sum += alpha[start + i.coerceIn(0, length - 1) * step]
                    for (i in 0 until length) {
                        out[start + i * step] = sum / (2 * r + 1)
                        sum += alpha[start + (i + r + 1).coerceAtMost(length - 1) * step] - alpha[start + (i - r).coerceAtLeast(0) * step]
                    }
                }
                alpha = out
            }
        }
        val smoothed = IntArray(px.size) { (((alpha[it] - 128) * 3 + 128).coerceIn(0, 255) shl 24) or 0xFFFFFF }
        return Bitmap.createBitmap(smoothed, bw, bh, Bitmap.Config.ARGB_8888)
    }

    fun preview(kept: Set<Int>): Bitmap {
        val out = IntArray(w * h) { i -> if (label[i] in kept) px[i] else (px[i] and 0xFFFFFF) or ((px[i] ushr 26) shl 24) }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }
}

@Composable
fun RegionPicker(art: Bitmap, start: Edits.Tapped?, preview: (Bitmap?) -> Unit, done: (Edits.Tapped) -> Unit) {
    var slider by remember { mutableFloatStateOf(((start?.tolerance ?: 24) % 1000).toFloat()) }
    var extra by remember { mutableStateOf((start?.tolerance ?: 0) >= 1000) }
    var picked by remember { mutableIntStateOf(slider.toInt()) }
    val tolerance = picked + if (extra) 1000 else 0
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val regions = remember(tolerance) { Regions(art, tolerance) }
    var kept by remember(regions) {
        mutableStateOf(start?.takeIf { it.tolerance == tolerance }?.points?.map { regions.at(it.first, it.second) }?.toSet() ?: regions.inner())
    }
    LaunchedEffect(regions, kept) { preview(regions.mask(kept)) }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Tap to keep or drop. Pinch to zoom.")
        // gestures sit on the unscaled box; taps sit inside the layer, so they arrive in image coordinates
        Box(Modifier.width(240.dp).aspectRatio(art.width.toFloat() / art.height).clipToBounds().pointerInput(Unit) {
            detectTransformGestures { _, move, scale, _ ->
                zoom = (zoom * scale).coerceIn(1f, 6f)
                val limit = Offset(size.width * (zoom - 1) / 2, size.height * (zoom - 1) / 2)
                pan = Offset((pan.x + move.x).coerceIn(-limit.x, limit.x), (pan.y + move.y).coerceIn(-limit.y, limit.y))
            }
        }) {
            Image(remember(regions, kept) { regions.preview(kept) }.asImageBitmap(), null,
                Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y }
                    .pointerInput(regions) {
                        detectTapGestures { p ->
                            val id = regions.at(p.x / size.width, p.y / size.height)
                            if (id >= 0) kept = if (id in kept) kept - id else kept + id
                        }
                    })
        }
        FilterChip(extra, { extra = !extra }, { Text("Extra detail") })
        Text("Fewer parts to more parts")
        Slider(70f - slider, { slider = 70f - it }, valueRange = 0f..62f, onValueChangeFinished = { picked = slider.toInt() })
        }
        Button({ done(Edits.Tapped(tolerance, regions.points(kept))) }, enabled = kept.isNotEmpty()) { Text("Use these parts") }
    }
}
