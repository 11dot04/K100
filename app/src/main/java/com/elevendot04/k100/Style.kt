@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.elevendot04.k100

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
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

val shapes = listOf("Circle", "Squircle", "Rounded", "Square", "Cookie", "Clover", "Sunny", "Flower", "Gem")
const val RANDOM = -1

/** Random is derived from the package name, so an app keeps its shape from one export to the next. */
fun shapeFor(choice: Int, pkg: String) =
    if (choice == RANDOM) 4 + Math.floorMod(pkg.hashCode(), shapes.size - 4) else choice.coerceAtMost(shapes.lastIndex)

/** One outline for both the preview and the exported pixels. */
fun shapePath(shape: Int, size: Float): android.graphics.Path {
    val polygon = when (shape) {
        4 -> MaterialShapes.Cookie9Sided
        5 -> MaterialShapes.Clover4Leaf
        6 -> MaterialShapes.Sunny
        7 -> MaterialShapes.Flower
        8 -> MaterialShapes.Gem
        else -> null
    }
    if (polygon == null) {
        val radius = size * listOf(50, 34, 18, 0)[shape] / 100f
        return android.graphics.Path().apply { addRoundRect(0f, 0f, size, size, radius, radius, android.graphics.Path.Direction.CW) }
    }
    return polygon.toPath().apply { transform(android.graphics.Matrix().apply { setScale(size, size) }) }
}

fun shapeOf(shape: Int): Shape = GenericShape { box, _ -> addPath(shapePath(shape, box.minDimension).asComposePath()) }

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
                        Box(Modifier.size(64.dp).background(tone, shapeOf(if (i == RANDOM) 4 else i)), Alignment.Center) {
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
        Label("YOUR EDITS")
        BackupRow()
    }
}

/** Dynamic, none and fixed as one connected group; fixed opens the full picker. */
@Composable
private fun Colours(chosen: Int?, none: Boolean, pick: (Int?) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val options = if (none) listOf("Dynamic", "None", "Fixed") else listOf("Dynamic", "Fixed")
    val selected = when { chosen == null -> "Dynamic"; none && chosen == 0 -> "None"; else -> "Fixed" }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { i, name ->
            ToggleButton(selected == name, {
                when (name) { "Dynamic" -> pick(null); "None" -> pick(0); else -> picking = true }
            }, Modifier.weight(1f), shapes = when (i) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }) {
                if (name == "Fixed" && selected == "Fixed") {
                    Box(Modifier.size(16.dp).background(Color(chosen!!), CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                    Spacer(Modifier.width(8.dp))
                }
                Text(name)
            }
        }
    }
    if (picking) ColourSheet(chosen?.takeIf { it != 0 } ?: -1, { picking = false }) { pick(it); picking = false }
}

private val presets = listOf(0xFF000000, 0xFF1C1B1F, 0xFFFFFFFF, 0xFFF4EBD9, 0xFFD32F2F, 0xFF1565C0, 0xFF2E7D32, 0xFFF9A825)

@Composable
private fun ColourSheet(start: Int, close: () -> Unit, done: (Int) -> Unit) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(start, it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    fun current() = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))
    var hex by remember { mutableStateOf("%06X".format(current() and 0xFFFFFF)) }
    fun sync() { hex = "%06X".format(current() and 0xFFFFFF) }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { preset ->
                    Box(Modifier.size(40.dp).background(Color(preset), CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape).clickable {
                        android.graphics.Color.colorToHSV(preset.toInt(), hsv)
                        hue = hsv[0]; sat = hsv[1]; value = hsv[2]
                        hex = "%06X".format(preset and 0xFFFFFF)
                    })
                }
            }
            fun Modifier.field() = pointerInput(Unit) {
                awaitEachGesture {
                    var change = awaitFirstDown()
                    change.consume()
                    while (change.pressed) {
                        sat = (change.position.x / size.width).coerceIn(0f, 1f)
                        value = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                        sync()
                        change.consume()
                        change = awaitPointerEvent().changes.first()
                    }
                }
            }
            val pure = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f)))
            Canvas(Modifier.fillMaxWidth().height(220.dp).field()) {
                drawRect(Brush.horizontalGradient(listOf(Color.White, pure)))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val at = Offset(sat * size.width, (1f - value) * size.height)
                drawCircle(Color.Black, 12.dp.toPx(), at, style = Stroke(4.dp.toPx()))
                drawCircle(Color.White, 12.dp.toPx(), at, style = Stroke(2.dp.toPx()))
            }
            Canvas(Modifier.fillMaxWidth().height(20.dp)) {
                drawRect(Brush.horizontalGradient(List(7) { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }))
            }
            Slider(hue, { hue = it; sync() }, valueRange = 0f..360f)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(56.dp).background(Color(current()), CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                OutlinedTextField(hex, { typed ->
                    hex = typed.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                    if (hex.length == 6) {
                        android.graphics.Color.colorToHSV((0xFF000000 or hex.toLong(16)).toInt(), hsv)
                        hue = hsv[0]; sat = hsv[1]; value = hsv[2]
                    }
                }, Modifier.weight(1f), label = { Text("Hex") }, singleLine = true)
                Button({ done(if (hex.length == 6) (0xFF000000 or hex.toLong(16)).toInt() else current()) }) { Text("Use") }
            }
        }
    }
}
