@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.elevendot04.k100

import android.content.Context
import android.graphics.*
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.painterResource
import com.caverock.androidsvg.SVG
import java.io.File
import kotlin.math.max

/** Per-app edits are stored as inputs (a crop, an imported file), so they survive an app changing its icon. */
object Edits {
    private fun crops(c: Context) = c.getSharedPreferences("crops", Context.MODE_PRIVATE)
    private fun file(c: Context, pkg: String) = File(c.filesDir, "import-$pkg.png")

    fun crop(c: Context, pkg: String): RectF? = crops(c).getString(pkg, null)
        ?.split(",")?.map { it.toFloat() }?.let { RectF(it[0], it[1], it[2], it[3]) }

    fun setCrop(c: Context, pkg: String, r: RectF) =
        crops(c).edit().putString(pkg, "${r.left},${r.top},${r.right},${r.bottom}").apply()

    fun imported(c: Context, pkg: String): Bitmap? = BitmapFactory.decodeFile(file(c, pkg).path)

    class Tapped(val tolerance: Int, val points: List<Pair<Float, Float>>)

    private fun tapPrefs(c: Context) = c.getSharedPreferences("regions", Context.MODE_PRIVATE)

    fun tapped(c: Context, pkg: String): Tapped? = tapPrefs(c).getString(pkg, null)?.split(";")?.let { parts ->
        Tapped(parts[0].toInt(), parts.drop(1).map { p -> p.substringBefore(",").toFloat() to p.substringAfter(",").toFloat() })
    }

    fun setTapped(c: Context, pkg: String, t: Tapped) = tapPrefs(c).edit()
        .putString(pkg, "${t.tolerance};" + t.points.joinToString(";") { "${it.first},${it.second}" }).apply()

    fun clearTapped(c: Context, pkg: String) = tapPrefs(c).edit().remove(pkg).apply()

    /** Size relative to the standard fit, and offsets in half-icons from the centre. */
    data class Frame(val size: Float = 1f, val x: Float = 0f, val y: Float = 0f)

    private fun framePrefs(c: Context) = c.getSharedPreferences("frames", Context.MODE_PRIVATE)

    fun frames(c: Context): Map<String, Frame> = framePrefs(c).all.mapValues { (_, v) ->
        val p = (v as String).split(",").map { it.toFloat() }
        Frame(p[0], p[1], p[2])
    }

    fun setFrame(c: Context, pkg: String, f: Frame) = framePrefs(c).edit().putString(pkg, "${f.size},${f.x},${f.y}").apply()

    fun reset(c: Context, pkg: String) {
        framePrefs(c).edit().remove(pkg).apply()
        clearTapped(c, pkg)
        crops(c).edit().remove(pkg).apply()
        file(c, pkg).delete()
    }

    /** Stores a PNG or SVG as a glyph. Transparent art is used as is; a flat background is keyed out. */
    fun import(c: Context, pkg: String, uri: Uri) {
        val bytes = c.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        val art = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: svg(bytes)
        val mask = Extractor.trim(Extractor.mask(art)) ?: error("Nothing visible in that file")
        file(c, pkg).outputStream().use { mask.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun svg(bytes: ByteArray): Bitmap {
        val svg = SVG.getFromInputStream(bytes.inputStream())
        if (svg.documentViewBox == null) svg.setDocumentViewBox(0f, 0f, svg.documentWidth, svg.documentHeight)
        val box = svg.documentViewBox
        val scale = 512f / max(box.width(), box.height())
        val out = Bitmap.createBitmap((box.width() * scale).toInt(), (box.height() * scale).toInt(), Bitmap.Config.ARGB_8888)
        svg.setDocumentWidth(out.width.toFloat())
        svg.setDocumentHeight(out.height.toFloat())
        svg.renderToCanvas(android.graphics.Canvas(out))
        return out
    }
}

/** Two range sliders over the icon: precise enough with a thumb, unlike dragging tiny corners. */
@Composable
fun Cropper(icon: Bitmap, start: RectF?, done: (RectF) -> Unit) {
    var x by remember { mutableStateOf((start?.left ?: 0f)..(start?.right ?: 1f)) }
    var y by remember { mutableStateOf((start?.top ?: 0f)..(start?.bottom ?: 1f)) }
    val line = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.padding(vertical = 12.dp).size(180.dp)) {
            Image(icon.asImageBitmap(), null, Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                drawRect(line, Offset(x.start * size.width, y.start * size.height),
                    Size((x.endInclusive - x.start) * size.width, (y.endInclusive - y.start) * size.height), style = Stroke(3.dp.toPx()))
            }
        }
        Text("Left and right")
        RangeSlider(x, { if (it.endInclusive - it.start >= 0.15f) x = it })
        Spacer(Modifier.height(8.dp))
        Text("Top and bottom")
        RangeSlider(y, { if (it.endInclusive - it.start >= 0.15f) y = it })
        }
        Button({ done(RectF(x.start, y.start, x.endInclusive, y.endInclusive)) }) { Text("Use this crop") }
    }
}

@Composable
fun ImportButton(picked: (Uri) -> Unit) {
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(picked) }
    FilledIconButton({ open.launch(arrayOf("image/png", "image/svg+xml")) }, Modifier.size(72.dp), shape = RoundedCornerShape(22.dp)) {
        Icon(painterResource(R.drawable.ic_upload_file), "Import SVG or PNG")
    }
}
