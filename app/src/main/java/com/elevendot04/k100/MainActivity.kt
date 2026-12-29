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

class App(val pkg: String, val label: String, val original: Bitmap, val options: List<Candidate>, val art: Bitmap)

private fun load(c: Context, pkg: String, label: String): App? = runCatching {
    val icon = c.packageManager.getApplicationIcon(pkg)
    val original = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
    icon.setBounds(0, 0, 144, 144)
    icon.draw(Canvas(original))
    val hand = if (pkg == "com.duolingo") c.getDrawable(R.drawable.ic_streak_duo)?.let { d ->
        val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, 256, 256)
        d.draw(Canvas(b))
        listOfNotNull(Extractor.trim(b)?.let { Candidate("Hand-made", it) })
    }.orEmpty() else emptyList()
    val own = Edits.imported(c, pkg)?.let { listOf(Candidate("Imported", it)) }.orEmpty()
    val crop = Edits.crop(c, pkg)
    val art = Extractor.flat(icon, crop)
    val tapped = Edits.tapped(c, pkg)?.let { t ->
        val regions = Regions(art, t.tolerance)
        regions.mask(t.points.map { regions.at(it.first, it.second) }.filter { it >= 0 }.toSet())
    }?.let { listOf(Candidate("Tapped", it)) }.orEmpty()
    App(pkg, label, original, tapped + own + hand + Extractor.candidates(icon, crop), art)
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
                    withContext(Dispatchers.Default) { Export.run(c, masks, style) }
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
        var cropping by remember(a.pkg) { mutableStateOf(false) }
        var tapping by remember(a.pkg) { mutableStateOf(false) }
        fun rebuild(change: () -> Unit) {
            scope.launch {
                try {
                    val fresh = withContext(Dispatchers.Default) { change(); load(c, a.pkg, a.label) } ?: return@launch
                    picks.remove(a.pkg)
                    saved.edit().remove(a.pkg).apply()
                    val at = apps.indexOfFirst { it.pkg == a.pkg }
                    if (at >= 0) apps[at] = fresh
                    open = fresh
                    cropping = false
                    tapping = false
                } catch (e: Exception) {
                    android.widget.Toast.makeText(c, "Could not use that: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
        ModalBottomSheet(onDismissRequest = { open = null }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(a.label, style = MaterialTheme.typography.headlineSmall)
                if (cropping) Cropper(a.original, Edits.crop(c, a.pkg)) { r -> rebuild { Edits.setCrop(c, a.pkg, r); Edits.clearTapped(c, a.pkg) } }
                else if (tapping) RegionPicker(a.art, Edits.tapped(c, a.pkg), style, { m, s -> Glyph(m, s) }) { t ->
                    rebuild { Edits.setTapped(c, a.pkg, t) }
                } else {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        a.options.forEachIndexed { i, o ->
                            Column(Modifier.clickable { picks[a.pkg] = o.name; saved.edit().putString(a.pkg, o.name).apply(); open = null },
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Glyph(o.mask, style)
                                val auto = i == 0 && o.name != "Tapped" && o.name != "Imported" && o.name != "Hand-made"
                                Text(if (auto) "Auto" else o.name, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ cropping = true }) { Text("Crop") }
                        OutlinedButton({ tapping = true }) { Text("Parts") }
                        ImportButton { uri -> rebuild { Edits.import(c, a.pkg, uri) } }
                        TextButton({ rebuild { Edits.reset(c, a.pkg) } }) { Text("Reset") }
                    }
                }
            }
        }
    }
}
