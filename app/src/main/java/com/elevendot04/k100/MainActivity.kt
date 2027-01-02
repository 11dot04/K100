@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)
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
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class App(val pkg: String, val label: String, val original: Bitmap, val options: List<Candidate>, val art: Bitmap, val system: Boolean = false)

private val blank = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

/** What the list keeps per app: only the chosen glyph, at export size. Holding every candidate runs out of memory. */
private fun App.slim(pick: String?, system: Boolean): App {
    val chosen = options.find { it.name == pick } ?: options.firstOrNull()
    val small = chosen?.let {
        val scale = minOf(1f, 216f / maxOf(it.mask.width, it.mask.height))
        val mask = if (scale == 1f) it.mask else Bitmap.createScaledBitmap(it.mask,
            maxOf(1, (it.mask.width * scale).toInt()), maxOf(1, (it.mask.height * scale).toInt()), true)
        Candidate(it.name, mask)
    }
    return App(pkg, label, original, listOfNotNull(small), blank, system)
}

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
            val ink = Color(0xFF101010)
            val paper = Color(0xFFF4F1EA)
            val dark = isSystemInDarkTheme()
            val on = if (dark) paper else ink
            val back = if (dark) ink else paper
            val card = if (dark) Color(0xFF2C2C2C) else Color(0xFFE4E0D6)
            val base = if (dark) darkColorScheme() else lightColorScheme()
            MaterialExpressiveTheme(motionScheme = MotionScheme.expressive(), colorScheme = base.copy(primary = on, onPrimary = back, background = back, onBackground = on, surface = back,
                onSurface = on, surfaceContainerHighest = card, surfaceContainerLow = back,
                secondaryContainer = card, onSecondaryContainer = on, surfaceContainer = card, surfaceContainerHigh = card,
                surfaceContainerLowest = back, surfaceVariant = card, onSurfaceVariant = on, primaryContainer = card,
                onPrimaryContainer = on, outlineVariant = card)) {
                Surface(Modifier.fillMaxSize()) { Screen() }
            }
        }
    }
}

private val title = FontFamily(Font(R.font.redaction35))

@Composable
fun Label(text: String) = Text(text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium)

@Composable
private fun Tool(icon: Int, name: String, on: Boolean = false, click: () -> Unit) {
    FilledIconToggleButton(on, { click() }, Modifier.size(56.dp)) { Icon(painterResource(icon), name) }
}

@Composable
fun ScreenTitle(text: String, back: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tool(R.drawable.ic_arrow_back, "Back", click = back)
        Text(text, fontFamily = title, style = MaterialTheme.typography.headlineLarge, maxLines = 1)
    }
}

/** A glyph exactly as the pack will draw it. */
@Composable
private fun Glyph(mask: Bitmap?, style: Style, pkg: String, frame: Edits.Frame = Edits.Frame(), size: Int = 72) {
    val bg = style.background?.let { Color(it) } ?: MaterialTheme.colorScheme.let { if (isSystemInDarkTheme()) dynamicDarkColorScheme(LocalContext.current).primaryContainer else dynamicLightColorScheme(LocalContext.current).primaryContainer }
    val fg = style.foreground?.let { Color(it) } ?: (if (isSystemInDarkTheme()) dynamicDarkColorScheme(LocalContext.current) else dynamicLightColorScheme(LocalContext.current)).onPrimaryContainer
    val shape = shapeOf(shapeFor(style.shape, pkg))
    val box = if (style.background == 0) Modifier.size(size.dp) else Modifier.size(size.dp).clip(shape).background(bg)
    Box(box, Alignment.Center) {
        if (mask != null) Image(mask.asImageBitmap(), null,
            Modifier.size((size * 0.56f * frame.size).dp).offset((frame.x * size / 2).dp, (frame.y * size / 2).dp),
            colorFilter = ColorFilter.tint(fg))
        else Text("?", color = fg)
    }
}

@Composable
private fun Screen() {
    val c = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val apps = remember { mutableStateListOf<App>() }
    val saved = remember { c.getSharedPreferences("picks", Context.MODE_PRIVATE) }
    val picks = remember { mutableStateMapOf<String, String>().apply { saved.all.forEach { (k, v) -> put(k, v as String) } } }
    val frames = remember { mutableStateMapOf<String, Edits.Frame>().apply { putAll(Edits.frames(c)) } }
    var style by remember { mutableStateOf(Style.load(c)) }
    var styling by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf<String?>(null) }
    var total by remember { mutableIntStateOf(0) }
    var launchers by remember { mutableIntStateOf(0) }
    var showSystem by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val grid = rememberLazyGridState()
    fun picked(a: App) = a.options.find { it.name == picks[a.pkg] } ?: a.options.firstOrNull()
    fun toast(text: String) = android.widget.Toast.makeText(c, text, android.widget.Toast.LENGTH_LONG).show()

    LaunchedEffect(Unit) {
        apps.clear()
        val pm = c.packageManager
        val found = withContext(Dispatchers.Default) {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.ResolveInfoFlags.of(0))
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .filter { it.first != PackWriter.PACKAGE }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
        }
        // then everything else that has its own icon: hidden in the grid, always in the pack
        val hidden = withContext(Dispatchers.Default) {
            val launchable = found.map { it.first }.toSet() + PackWriter.PACKAGE
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
                .filter { it.icon != 0 && it.packageName !in launchable }
                .filter { runCatching { !pm.getPackageInfo(it.packageName, PackageManager.GET_ACTIVITIES).activities.isNullOrEmpty() }.getOrDefault(false) }
                .map { it.packageName to it.loadLabel(pm).toString() }
        }
        launchers = found.size
        total = found.size + hidden.size
        for ((index, entry) in (found + hidden).withIndex()) {
            val (pkg, label) = entry
            val app = withContext(Dispatchers.Default) { load(c, pkg, label)?.slim(picks[pkg], index >= found.size) }
            if (app != null) apps += app else {
                total--
                if (index < found.size) launchers--
            }
        }
    }

    val current = apps.find { it.pkg == open }
    BackHandler(current != null || styling || query != null) {
        if (current != null) open = null else if (styling) styling = false else query = null
    }
    SharedTransitionLayout {
    AnimatedContent(open ?: if (styling) "style" else "", label = "screen") { screen ->
    @Composable
    fun shared(key: String) = Modifier.sharedBounds(rememberSharedContentState(key), this@AnimatedContent)
    val shownApp = apps.find { it.pkg == screen }
    if (shownApp != null) {
        val current = shownApp
        var full by remember(current.pkg) { mutableStateOf<App?>(null) }
        LaunchedEffect(current.pkg) { full = withContext(Dispatchers.Default) { load(c, current.pkg, current.label) } }
        fun keep(app: App, pick: String?) {
            val at = apps.indexOfFirst { it.pkg == app.pkg }
            if (at >= 0) apps[at] = app.slim(pick, current.system)
        }
        EditorScreen(full ?: current, shared("glyph-" + current.pkg), style, picks[current.pkg], frames[current.pkg] ?: Edits.Frame(), close = { open = null },
            pick = { picks[current.pkg] = it; saved.edit().putString(current.pkg, it).apply(); full?.let { app -> keep(app, it) } },
            frame = { frames[current.pkg] = it; Edits.setFrame(c, current.pkg, it) },
            rebuild = { reset, change ->
                scope.launch {
                    try {
                        val fresh = withContext(Dispatchers.Default) { change(); load(c, current.pkg, current.label) } ?: return@launch
                        picks.remove(current.pkg)
                        saved.edit().remove(current.pkg).apply()
                        if (reset) frames.remove(current.pkg)
                        full = fresh
                        keep(fresh, null)
                    } catch (e: Exception) {
                        toast("Could not use that: ${e.message}")
                    }
                }
            })
    } else if (screen == "style") {
        StyleScreen(style, { style = it; it.save(c) }, { styling = false })
    } else Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("K100", fontFamily = title, style = MaterialTheme.typography.displayLarge)
            Label(if (apps.size < total) "${apps.size}/$total" else "${if (showSystem) total else launchers} GLYPHS")
        }
        HorizontalDivider()
        val shown = apps.filter { (showSystem || !it.system) && it.label.contains(query.orEmpty(), ignoreCase = true) }
            .sortedBy { it.label.lowercase() }
        Box(Modifier.weight(1f)) {
            LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize(), state = grid,
                contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 104.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                items(shown, key = { it.pkg }) { a ->
                    var peek by remember { mutableStateOf(false) }
                    Column(Modifier.animateItem().combinedClickable(onClick = { if (peek) peek = false else open = a.pkg }, onLongClick = { peek = !peek }),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(shared("glyph-" + a.pkg)) {
                            if (peek) Image(a.original.asImageBitmap(), "Original icon", Modifier.size(72.dp))
                            else Glyph(picked(a)?.mask, style, a.pkg, frames[a.pkg] ?: Edits.Frame())
                        }
                        Text(a.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if (total == 0 || apps.size < launchers) LoadingIndicator(Modifier.align(Alignment.Center).size(64.dp))
            // icons fade out under the floating bar instead of being sliced off above it
            val back = MaterialTheme.colorScheme.background
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, back.copy(alpha = 0.9f), back))).padding(16.dp)) {
                SearchBar(query, { query = it }, { styling = true }, showSystem, { showSystem = it }, busy, !busy && total > 0 && apps.size == total) {
                    busy = true
                    val masks = apps.mapNotNull { a -> picked(a)?.let { a.pkg to it.mask } }
                    val framing = frames.toMap()
                    scope.launch {
                        try {
                            withContext(Dispatchers.Default) { Export.run(c, masks, style, framing) }
                        } catch (e: Exception) {
                            android.util.Log.e("K100", "export", e)
                            toast("Export failed: $e")
                        }
                        busy = false
                    }
                }
            }
        }
    }
    }
    }
}

/** One container that springs from the search button into the bar, pushing its neighbours out. */
@Composable
private fun SearchBar(query: String?, change: (String?) -> Unit, style: () -> Unit, system: Boolean, showSystem: (Boolean) -> Unit, busy: Boolean, ready: Boolean, export: () -> Unit) {
    val searching = query != null
    val focus = remember { FocusRequester() }
    BoxWithConstraints(Modifier.fillMaxWidth().height(56.dp)) {
        val full = maxWidth
        val width by animateDpAsState(if (searching) full else 60.dp, spring(dampingRatio = 0.75f, stiffness = 300f), label = "width")
        val away by animateFloatAsState(if (searching) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = 300f), label = "away")
        // drawn first, so the growing container slides over them
        Row(Modifier.fillMaxSize().graphicsLayer { translationX = away * size.width / 2; alpha = (1f - away).coerceIn(0f, 1f) },
            verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(64.dp))
            FilledTonalButton(style, Modifier.size(60.dp, 56.dp), enabled = !searching, contentPadding = PaddingValues(0.dp)) {
                Icon(painterResource(R.drawable.ic_contrast), "Style")
            }
            Spacer(Modifier.width(4.dp))
            FilledIconToggleButton(system, showSystem, Modifier.size(60.dp, 56.dp), enabled = !searching) {
                Icon(painterResource(R.drawable.ic_android), "System apps")
            }
            Spacer(Modifier.weight(1f))
            Button(export, Modifier.height(56.dp), enabled = ready && !searching) {
                if (busy) LoadingIndicator(Modifier.size(32.dp))
                else Icon(painterResource(R.drawable.ic_ios_share), null)
                Spacer(Modifier.width(8.dp))
                Label(if (busy) "BUILDING" else "EXPORT")
            }
        }
        Surface(Modifier.width(width.coerceIn(60.dp, full)).fillMaxHeight().clip(CircleShape).clickable(enabled = !searching) { change("") },
            shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
            Row(Modifier.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_search), "Search")
                if (searching) {
                    Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        if (query.isNullOrEmpty()) Text("Search glyphs", maxLines = 1)
                        BasicTextField(query.orEmpty(), { change(it) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface))
                    }
                    IconButton({ change(null) }) { Icon(painterResource(R.drawable.ic_close), "Close search") }
                    LaunchedEffect(Unit) { focus.requestFocus() }
                }
            }
        }
    }
}

@Composable
private fun EditorScreen(a: App, shared: Modifier, style: Style, picked: String?, framing: Edits.Frame, close: () -> Unit,
    pick: (String) -> Unit, frame: (Edits.Frame) -> Unit, rebuild: (Boolean, () -> Unit) -> Unit) {
    val c = LocalContext.current.applicationContext
    var tool by remember(a.pkg) { mutableIntStateOf(0) }
    var draft by remember(a.pkg, tool) { mutableStateOf<Bitmap?>(null) }
    val chosen = a.options.find { it.name == picked } ?: a.options.firstOrNull()
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { ScreenTitle(a.label, close) }
            Tool(R.drawable.ic_restart_alt, "Reset") { rebuild(true) { Edits.reset(c, a.pkg) } }
        }
        Box(shared.padding(vertical = 12.dp)) { Glyph(draft ?: chosen?.mask, style, a.pkg, framing, if (tool == 0) 200 else 136) }
        Column(Modifier.weight(1f).fillMaxWidth().then(if (tool == 1 || tool == 2) Modifier else Modifier.verticalScroll(rememberScrollState())),
            verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            when (tool) {
                0 -> a.options.withIndex().chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { (i, o) ->
                            Column(Modifier.weight(1f).clickable { pick(o.name) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                // the chosen one is already the big preview, so it springs into a tick
                                AnimatedContent(o.name == chosen?.name, transitionSpec = {
                                    (scaleIn(spring(dampingRatio = 0.55f, stiffness = 500f)) + fadeIn()) togetherWith (scaleOut() + fadeOut())
                                }, label = "method") { on ->
                                    if (on) Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center) {
                                        Icon(painterResource(R.drawable.ic_check), "Selected", Modifier.size(36.dp), MaterialTheme.colorScheme.onPrimary)
                                    } else Glyph(o.mask, style, a.pkg)
                                }
                                Label(if (i == 0 && o.name !in listOf("Tapped", "Imported", "Hand-made")) "Auto" else o.name)
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                1 -> Cropper(a.original, Edits.crop(c, a.pkg)) { r -> rebuild(false) { Edits.setCrop(c, a.pkg, r); Edits.clearTapped(c, a.pkg) } }
                2 -> RegionPicker(a.art, Edits.tapped(c, a.pkg), { draft = it }) { t ->
                    rebuild(false) { Edits.setTapped(c, a.pkg, t) }
                }
                else -> {
                    Label("SIZE")
                    Slider(framing.size, { frame(framing.copy(size = it)) }, valueRange = 0.6f..2f)
                    Label("LEFT AND RIGHT")
                    Slider(framing.x, { frame(framing.copy(x = it)) }, valueRange = -0.8f..0.8f)
                    Label("UP AND DOWN")
                    Slider(framing.y, { frame(framing.copy(y = it)) }, valueRange = -0.8f..0.8f)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                Row(Modifier.padding(8.dp), Arrangement.spacedBy(4.dp)) {
                    // tool numbers are fixed, so 3 stays unused now that import has its own button
                    listOf(Triple(0, R.drawable.ic_auto_awesome, "Method"), Triple(1, R.drawable.ic_crop, "Crop"),
                        Triple(2, R.drawable.ic_category, "Parts"), Triple(4, R.drawable.ic_fit_screen, "Frame"))
                        .forEach { (i, icon, name) -> Tool(icon, name, tool == i) { tool = i } }
                }
            }
            ImportButton { uri -> rebuild(false) { Edits.import(c, a.pkg, uri) } }
        }
    }
}
