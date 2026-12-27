@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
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
import androidx.compose.ui.unit.dp

val shapes: List<Pair<String, Shape>> = listOf(
    "Circle" to CircleShape,
    "Squircle" to RoundedCornerShape(34),
    "Rounded" to RoundedCornerShape(18),
    "Square" to RoundedCornerShape(0),
)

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
fun StyleSheet(style: Style, change: (Style) -> Unit, close: () -> Unit) {
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Shape", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                shapes.forEachIndexed { i, s -> FilterChip(style.shape == i, { change(style.copy(shape = i)) }, { Text(s.first) }) }
            }
            Colours("Background", style.background) { change(style.copy(background = it)) }
            Colours("Foreground", style.foreground) { change(style.copy(foreground = it)) }
        }
    }
}

@Composable
private fun Colours(title: String, chosen: Int?, pick: (Int?) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(chosen == null, { pick(null) }, { Text("Dynamic") })
        swatches.forEach { colour ->
            val ring = if (chosen == colour) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            Box(Modifier.size(40.dp).background(Color(colour), CircleShape)
                .border(if (chosen == colour) 3.dp else 1.dp, ring, CircleShape).clickable { pick(colour) })
        }
    }
}
