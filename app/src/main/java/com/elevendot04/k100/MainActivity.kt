@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.elevendot04.k100

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.toArgb

class App(val pkg: String, val label: String, val original: Bitmap, val options: List<Candidate>)

private fun load(c: Context, pkg: String, label: String): App? = runCatching {
    val icon = c.packageManager.getApplicationIcon(pkg)
    val original = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
    icon.setBounds(0, 0, 144, 144)
    icon.draw(Canvas(original))
    val hand = if (pkg == "com.duolingo") c.getDrawable(R.drawable.ic_streak_duo)?.let { d ->
        val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, 256, 256)
        d.draw(Canvas(b))
        listOf(Candidate("Hand-made", b))
    }.orEmpty() else emptyList()
    App(pkg, label, original, hand + Extractor.candidates(icon))
}.getOrNull()

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val c = LocalContext.current
            MaterialTheme(if (isSystemInDarkTheme()) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c)) { Screen() }
        }
    }
}

@Composable
private fun Glyph(mask: Bitmap?, style: Style, size: Int = 72) {
    val bg = style.background?.let { Color(it) } ?: MaterialTheme.colorScheme.primaryContainer
    val fg = style.foreground?.let { Color(it) } ?: MaterialTheme.colorScheme.onPrimaryContainer
    Box(Modifier.size(size.dp).background(bg, shapes[style.shape].second), Alignment.Center) {
        if (mask != null) Image(mask.asImageBitmap(), null, Modifier.size((size * 0.56f).dp),
            colorFilter = ColorFilter.tint(fg))
        else Text("?", color = fg)
    }
}

@Composable
private fun Screen() {
    val c = LocalContext.current.applicationContext
    val apps = remember { mutableStateListOf<App>() }
    val saved = remember { c.getSharedPreferences("picks", Context.MODE_PRIVATE) }
    val picks = remember { mutableStateMapOf<String, String>().apply { saved.all.forEach { (k, v) -> put(k, v as String) } } }
    fun picked(a: App) = a.options.find { it.name == picks[a.pkg] } ?: a.options.firstOrNull()
    var filter by remember { mutableStateOf("All") }
    var open by remember { mutableStateOf<App?>(null) }
    var total by remember { mutableIntStateOf(0) }
    var style by remember { mutableStateOf(Style.load(c)) }
    var styling by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val background = style.background ?: MaterialTheme.colorScheme.primaryContainer.toArgb()
    val foreground = style.foreground ?: MaterialTheme.colorScheme.onPrimaryContainer.toArgb()
    LaunchedEffect(Unit) {
        apps.clear()
        val pm = c.packageManager
        val found = withContext(Dispatchers.Default) {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.ResolveInfoFlags.of(0))
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .filter { it.first != PackWriter.PACKAGE }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
        }
        total = found.size
        for ((pkg, label) in found) withContext(Dispatchers.Default) { load(c, pkg, label) }?.let { apps += it }
    }
    fun native(a: App) = a.options.firstOrNull()?.name == "Native"
    val shown = apps.filter { filter == "All" || native(it) == (filter == "Native") }
    Scaffold(topBar = { TopAppBar(title = { Text("K100  ${apps.size}/$total") }, actions = {
        TextButton({ styling = true }) { Text("Style") }
        Button(enabled = !busy && total > 0 && apps.size == total, onClick = {
            busy = true
            val masks = apps.mapNotNull { a -> picked(a)?.let { a.pkg to it.mask } }
            scope.launch {
                try {
                    withContext(Dispatchers.Default) { Export.run(c, masks, style, background, foreground) }
                } catch (e: Exception) {
                    android.util.Log.e("K100", "export", e)
                    android.widget.Toast.makeText(c, "Export failed: $e", android.widget.Toast.LENGTH_LONG).show()
                }
                busy = false
            }
        }) { Text(if (busy) "Building" else "Export") }
    }) }) { pad ->
        LazyVerticalGrid(GridCells.Adaptive(168.dp), Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("All", "Native", "Generated").forEach { f -> FilterChip(filter == f, { filter = f }, { Text(f) }) }
                }
            }
            items(shown, key = { it.pkg }) { a ->
                ElevatedCard(onClick = { open = a }) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Image(a.original.asImageBitmap(), null, Modifier.size(64.dp))
                            Glyph(picked(a)?.mask, style, 64)
                        }
                        Text(a.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
    if (styling) StyleSheet(style, { style = it; it.save(c) }, { styling = false })
    open?.let { a ->
        ModalBottomSheet(onDismissRequest = { open = null }) {
            Text(a.label, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.headlineSmall)
            Row(Modifier.fillMaxWidth().padding(24.dp), Arrangement.SpaceEvenly) {
                a.options.forEachIndexed { i, o ->
                    Column(Modifier.clickable {
                        if (i == 0) { picks.remove(a.pkg); saved.edit().remove(a.pkg).apply() }
                        else { picks[a.pkg] = o.name; saved.edit().putString(a.pkg, o.name).apply() }
                        open = null
                    }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Glyph(o.mask, style)
                        Text(if (i == 0) "Auto" else o.name, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
