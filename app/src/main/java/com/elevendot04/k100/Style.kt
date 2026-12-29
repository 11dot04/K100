@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.elevendot04.k100

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.foundation.shape.GenericShape
import androidx.graphics.shapes.toPath
import androidx.compose.ui.unit.dp

val shapes = listOf("Circle", "Squircle", "Rounded", "Square", "Cookie", "Clover", "Sunny", "Flower", "Puffy", "Gem")
const val RANDOM = -1

/** Random is derived from the package name, so an app keeps its shape from one export to the next. */
fun shapeFor(choice: Int, pkg: String) = if (choice == RANDOM) Math.floorMod(pkg.hashCode(), shapes.size) else choice

/** One outline for both the preview and the exported pixels. */
fun shapePath(shape: Int, size: Float): android.graphics.Path {
    val polygon = when (shape) {
        4 -> MaterialShapes.Cookie9Sided
        5 -> MaterialShapes.Clover4Leaf
        6 -> MaterialShapes.Sunny
        7 -> MaterialShapes.Flower
        8 -> MaterialShapes.Puffy
        9 -> MaterialShapes.Gem
        else -> null
    }
    if (polygon == null) {
        val radius = size * listOf(50, 34, 18, 0)[shape] / 100f
        return android.graphics.Path().apply { addRoundRect(0f, 0f, size, size, radius, radius, android.graphics.Path.Direction.CW) }
    }
    return polygon.toPath().apply { transform(android.graphics.Matrix().apply { setScale(size, size) }) }
}

fun shapeOf(shape: Int): Shape = GenericShape { box, _ -> addPath(shapePath(shape, box.minDimension).asComposePath()) }

private val swatches = listOf(0xFF000000, 0xFF1C1B1F, 0xFFFFFFFF, 0xFFF4EBD9, 0xFFD32F2F, 0xFF1565C0, 0xFF2E7D32, 0xFFF9A825)
    .map { it.toInt() }

/** A null colour means dynamic: it follows the wallpaper. */
data class Style(val shape: Int = 0, val background: Int? = null, val foreground: Int? = null) {
    fun save(c: Context) {
        c.getSharedPreferences("style", Context.MODE_PRIVATE).edit().clear().apply {
            putInt("shape", shape)
            background?.let { putInt("bg", it) }
            foreground?.let { putInt("fg", it) }
        }.apply()
    }

    companion object {
        fun load(c: Context): Style {
            val p = c.getSharedPreferences("style", Context.MODE_PRIVATE)
            fun colour(k: String) = if (p.contains(k)) p.getInt(k, 0) else null
            return Style(p.getInt("shape", 0), colour("bg"), colour("fg"))
        }
    }
}

@Composable
fun StyleScreen(style: Style, change: (Style) -> Unit, close: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ScreenTitle("Style", close)
        Label("SHAPE")
        (shapes.indices.toList() + RANDOM).chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                row.forEach { i ->
                    Column(Modifier.weight(1f).clickable { change(style.copy(shape = i)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        val tone = if (style.shape == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest
                        Box(Modifier.size(64.dp).background(tone, shapeOf(if (i == RANDOM) 2 else i)), Alignment.Center) {
                            if (i == RANDOM) Text("?")
                        }
                        Text(if (i == RANDOM) "Random" else shapes[i], style = MaterialTheme.typography.labelSmall)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Label("BACKGROUND")
        Colours(style.background, true) { change(style.copy(background = it)) }
        Label("GLYPH")
        Colours(style.foreground, false) { change(style.copy(foreground = it)) }
    }
}

@Composable
private fun Colours(chosen: Int?, none: Boolean, pick: (Int?) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(chosen == null, { pick(null) }, { Text("Dynamic") })
        if (none) FilterChip(chosen == 0, { pick(0) }, { Text("None") })
        swatches.forEach { colour ->
            val ring = if (chosen == colour) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            Box(Modifier.size(40.dp).background(Color(colour), CircleShape)
                .border(if (chosen == colour) 3.dp else 1.dp, ring, CircleShape).clickable { pick(colour) })
        }
    }
}
