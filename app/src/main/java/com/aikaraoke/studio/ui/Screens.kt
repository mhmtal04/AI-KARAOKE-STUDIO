package com.aikaraoke.studio.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aikaraoke.studio.AppViewModel
import com.aikaraoke.studio.ExportState
import com.aikaraoke.studio.core.*
import kotlin.math.abs
import kotlin.math.sin

// ---------- ortak bileşenler ----------

@Composable
fun GradientButton(text: String, icon: ImageVector?, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val brush = if (enabled) Brand else Brush.horizontalGradient(listOf(Color(0xFF2A2640), Color(0xFF2A2640)))
    Box(
        modifier.height(56.dp).clip(RoundedCornerShape(18.dp)).background(brush).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) Icon(icon, null, tint = Color.White)
            Text(text, color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun Choice(options: List<String>, selected: Int, enabledIdx: (Int) -> Boolean = { true }, onSelect: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, o ->
            FilterChip(selected = selected == i, onClick = { onSelect(i) }, enabled = enabledIdx(i), label = { Text(o) })
        }
    }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") }
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1)
        trailing()
    }
}

// ---------- Ana sayfa ----------

@Composable
fun WaveHeader() {
    val ph by rememberInfiniteTransition(label = "w").animateFloat(
        0f, 6.2832f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "p"
    )
    Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        val n = 40
        val bw = size.width / n
        for (i in 0 until n) {
            val hh = (0.15f + 0.85f * abs(sin(ph + i * 0.45f))) * size.height
            val col = Color(0xFF2D9CFF).copy(alpha = 1f - i / (n * 1.4f))
            val c2 = if (i % 3 == 0) Color(0xFF9B30FF) else col
            drawRect(c2, Offset(i * bw + bw * 0.2f, (size.height - hh) / 2), Size(bw * 0.6f, hh))
        }
    }
}

@Composable
fun HomeTab(vm: AppViewModel, onOpen: (String) -> Unit, goTab: (Int) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importAudio(uri, onOpen)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.foundation.Image(
            painterResource(com.aikaraoke.studio.R.drawable.logo), "AI Karaoke Studio",
            Modifier.size(240.dp).clip(RoundedCornerShape(28.dp))
        )
        Spacer(Modifier.height(8.dp))
        Text("Şarkılarınıza hayat verin", color = Dim)
        Spacer(Modifier.height(28.dp))
        GradientButton("Yeni Karaoke Oluştur", Icons.Filled.Add, Modifier.fillMaxWidth().height(64.dp)) {
            picker.launch(arrayOf("audio/*", "application/octet-stream"))
        }
        if (vm.busy) { Spacer(Modifier.height(12.dp)); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        vm.message?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Color(0xFFFF6B6B)) }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HomeCard("Projelerim", Icons.Filled.Folder, Modifier.weight(1f)) { goTab(1) }
            HomeCard("Şablonlar", Icons.Filled.Star, Modifier.weight(1f)) { goTab(2) }
            HomeCard("Arşiv", Icons.Filled.Archive, Modifier.weight(1f)) { goTab(3) }
        }
        Spacer(Modifier.height(20.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Desteklenen sesler: MP3, WAV, FLAC, M4A, AAC", fontWeight = FontWeight.SemiBold)
                Text("Şarkıyı yükleyin; vokal cihazda ayrılır, sözler Whisper ile çıkarılır, harf zamanları hesaplanır. İlk analizde modeller bir kez indirilir (internet gerekir), sonrası cihaz üzerinde çalışır.", color = Dim, fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun HomeCard(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = modifier, colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Purple.copy(alpha = 0.4f))) {
        Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = Purple)
            Spacer(Modifier.height(6.dp))
            Text(label, fontSize = 13.sp)
        }
    }
}

// ---------- Projeler / Arşiv ----------

@Composable
fun ProjectsTab(vm: AppViewModel, archived: Boolean, onOpen: (String) -> Unit, onPlay: (String) -> Unit, onExport: (String) -> Unit) {
    val list = vm.projects.filter { it.archived == archived }
    var del by remember { mutableStateOf<Project?>(null) }
    Column(Modifier.fillMaxSize()) {
        Text(if (archived) "Arşiv" else "Projelerim", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
        if (list.isEmpty()) {
            Text("Burada henüz proje yok.", color = Dim, modifier = Modifier.padding(16.dp))
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.id }) { p ->
                Card(onClick = { onOpen(p.id) }, colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(p.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text("${Media.fmt(p.durationMs)} · ${p.words.size} kelime", color = Dim, fontSize = 13.sp)
                        Row {
                            IconButton(onClick = { onPlay(p.id) }) { Icon(Icons.Filled.PlayArrow, "Oynat") }
                            IconButton(onClick = { onExport(p.id) }) { Icon(Icons.Filled.Movie, "Video") }
                            IconButton(onClick = { vm.update(p.copy(archived = !archived)) }) {
                                Icon(if (archived) Icons.Filled.Unarchive else Icons.Filled.Archive, "Arşiv")
                            }
                            IconButton(onClick = { del = p }) { Icon(Icons.Filled.Delete, "Sil") }
                        }
                    }
                }
            }
        }
    }
    del?.let { p ->
        AlertDialog(
            onDismissRequest = { del = null },
            title = { Text("Proje silinsin mi?") },
            text = { Text(p.title) },
            confirmButton = { TextButton(onClick = { vm.delete(p); del = null }) { Text("Sil") } },
            dismissButton = { TextButton(onClick = { del = null }) { Text("Vazgeç") } }
        )
    }
}

// ---------- Şablonlar ----------

@Composable
fun BgThumb(index: Int, modifier: Modifier) {
    val painter = remember { BackgroundPainter() }
    Canvas(modifier) {
        drawIntoCanvas { painter.draw(it.nativeCanvas, size.width.toInt(), size.height.toInt(), index, null, 1000, 0f) }
    }
}

@Composable
fun TemplatesTab(vm: AppViewModel) {
    Column(Modifier.fillMaxSize()) {
        Text("Şablonlar", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
        Text("Seçtiğiniz arka plan yeni projelerde varsayılan olur.", color = Dim, modifier = Modifier.padding(horizontal = 16.dp))
        LazyVerticalGrid(GridCells.Fixed(2), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(BackgroundPainter.names.take(6)) { i, name ->
                val sel = vm.defaultBg == i
                Column(Modifier.clickable { vm.defaultBg = i }) {
                    BgThumb(i, Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(RoundedCornerShape(14.dp))
                        .border(if (sel) 2.dp else 0.dp, Purple, RoundedCornerShape(14.dp)))
                    Text(name + if (sel) " ✓" else "", Modifier.padding(top = 4.dp), fontSize = 13.sp)
                }
            }
        }
    }
}

// ---------- Düzenleyici ----------

private fun retime(w: Word, ns: Long, ne: Long): Word {
    val e = if (ne < ns + 50) ns + 50 else ne
    val old = (w.endMs - w.startMs).coerceAtLeast(1)
    val cs = w.charStarts?.map { ns + (it - w.startMs) * (e - ns) / old }
    return w.copy(startMs = ns, endMs = e, charStarts = cs)
}

private fun shiftAll(words: List<Word>, d: Long) = words.map { w ->
    w.copy(startMs = (w.startMs + d).coerceAtLeast(0), endMs = (w.endMs + d).coerceAtLeast(50), charStarts = w.charStarts?.map { (it + d).coerceAtLeast(0) })
}

@Composable
fun TimeAdjust(label: String, value: Long, onChange: (Long) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(78.dp), fontSize = 13.sp, color = Dim)
        for (d in listOf(-500L, -100L)) TextButton(onClick = { onChange((value + d).coerceAtLeast(0)) }, contentPadding = PaddingValues(4.dp), modifier = Modifier.defaultMinSize(minWidth = 1.dp)) { Text("${d / 1000.0}") }
        Text(Media.fmt(value), Modifier.width(60.dp), textAlign = TextAlign.Center)
        for (d in listOf(100L, 500L)) TextButton(onClick = { onChange(value + d) }, contentPadding = PaddingValues(4.dp), modifier = Modifier.defaultMinSize(minWidth = 1.dp)) { Text("+${d / 1000.0}") }
    }
}

@Composable
fun WordEditor(
    w: Word, selected: Boolean, onSelect: () -> Unit, onChange: (Word) -> Unit,
    onDelete: () -> Unit, onAddAfter: () -> Unit, onSeek: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = if (selected) Color(0xFF241A45) else CardBg),
        shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().clickable { onSelect() }
    ) {
        if (!selected) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (w.newLine) "↵ " else "", color = Purple)
                Text(w.text, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                Text(Media.fmt(w.startMs), color = Dim, fontSize = 13.sp)
            }
        } else {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(w.text, { onChange(w.copy(text = it.replace(" ", "").replace("\n", ""), charStarts = null)) }, singleLine = true, modifier = Modifier.weight(1f))
                    IconButton(onClick = onSeek) { Icon(Icons.Filled.PlayArrow, "Bu kelimeden çal") }
                    IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Sil") }
                }
                TimeAdjust("Başlangıç", w.startMs) { onChange(retime(w, it, w.endMs)) }
                TimeAdjust("Bitiş", w.endMs) { onChange(retime(w, w.startMs, it)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(w.newLine, { onChange(w.copy(newLine = it)) })
                    Text("Yeni satır başlat", Modifier.weight(1f), fontSize = 13.sp)
                    TextButton(onClick = onAddAfter) { Text("+ Kelime ekle") }
                }
                Text("Harf zamanları (kelime başından, ms)", fontSize = 12.sp, color = Dim)
                val starts = Timing.charStarts(w)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    w.text.forEachIndexed { k, ch ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(ch.toString(), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text("${starts[k] - w.startMs}", fontSize = 11.sp, color = Dim)
                            Row {
                                for (d in listOf(-20L, 20L)) {
                                    TextButton(onClick = {
                                        val l = starts.toMutableList()
                                        l[k] = (l[k] + d).coerceIn(w.startMs, w.endMs)
                                        onChange(w.copy(charStarts = l))
                                    }, contentPadding = PaddingValues(2.dp), modifier = Modifier.defaultMinSize(minWidth = 1.dp)) { Text(if (d < 0) "−" else "+") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TextDialog(p: Project, onDismiss: () -> Unit, onApply: (String, Boolean, Long, Long) -> Unit) {
    var txt by remember { mutableStateOf(Timing.toText(p.words)) }
    var redo by remember { mutableStateOf(p.words.isEmpty()) }
    var s by remember { mutableStateOf("0") }
    var e by remember { mutableStateOf((p.durationMs / 1000).toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Şarkı sözleri") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(txt, { txt = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp), placeholder = { Text("Sözleri satır satır yapıştırın") })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(redo, { redo = it }, enabled = p.words.isNotEmpty())
                    Text("Zamanlamayı baştan dağıt", fontSize = 14.sp)
                }
                if (redo || p.words.isEmpty()) {
                    Text("Vokalin başladığı ve bittiği saniyeyi yazın. Sözler bu aralığa hece sayısına göre dağıtılır; sonra kelime ve harf zamanlarını elle düzeltebilirsiniz.", fontSize = 12.sp, color = Dim)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(s, { s = it }, label = { Text("Başlangıç sn") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(e, { e = it }, label = { Text("Bitiş sn") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                } else {
                    Text("Kelime sayısı değişmezse mevcut zamanlar korunur; değişirse yeniden dağıtılır.", fontSize = 12.sp, color = Dim)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val sm = ((s.replace(',', '.').toDoubleOrNull() ?: 0.0) * 1000).toLong()
                val em = ((e.replace(',', '.').toDoubleOrNull() ?: (p.durationMs / 1000.0)) * 1000).toLong()
                onApply(txt, redo || p.words.isEmpty(), sm, em)
            }) { Text("Uygula") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } }
    )
}

@Composable
fun Transport(pc: PlayerController, durationMs: Long) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { pc.toggle() }) { Icon(if (pc.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Oynat/Duraklat", tint = Purple) }
        Slider(
            value = (pc.posMs.toFloat() / durationMs.coerceAtLeast(1)).coerceIn(0f, 1f),
            onValueChange = { pc.seek((it * durationMs).toLong()) }, modifier = Modifier.weight(1f)
        )
        Text(Media.fmt(pc.posMs), fontSize = 12.sp, color = Dim)
    }
}

@Composable
fun PreviewBox(p: Project, pc: PlayerController, vertical: Boolean) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        PreviewCanvas(p, pc.posMs, if (vertical) Modifier.height(380.dp).aspectRatio(9f / 16f) else Modifier.fillMaxWidth().aspectRatio(16f / 9f))
    }
}

@Composable
fun EditorScreen(vm: AppViewModel, id: String, onBack: () -> Unit, onPlayer: () -> Unit, onExport: () -> Unit, onAnalyze: () -> Unit) {
    val p = vm.project(id)
    if (p == null) { LaunchedEffect(Unit) { onBack() }; return }
    val pc = rememberPlayer(p.audioPath)
    var vertical by remember { mutableStateOf(true) }
    var sel by remember { mutableIntStateOf(-1) }
    var dialog by remember { mutableStateOf(p.words.isEmpty()) }
    fun setWords(ws: List<Word>) = vm.update(p.copy(words = ws))
    fun edit(i: Int, w: Word) = setWords(p.words.toMutableList().also { it[i] = w })

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
        TopBar(p.title, onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { PreviewBox(p, pc, vertical) }
            item { Transport(pc, p.durationMs) }
            item { Choice(listOf("Dikey 9:16", "Yatay 16:9"), if (vertical) 0 else 1) { vertical = it == 0 } }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { dialog = true }, Modifier.weight(1f)) { Text("Sözler") }
                    OutlinedButton(onClick = onPlayer, Modifier.weight(1f)) { Text("Arka plan") }
                }
            }
            item { GradientButton("Video Oluştur", Icons.Filled.Movie, Modifier.fillMaxWidth(), p.words.isNotEmpty()) { onExport() } }
            item {
                OutlinedButton(onClick = onAnalyze, modifier = Modifier.fillMaxWidth()) { Text("Yapay zekâ ile sözleri çıkar") }
            }
            if (p.words.isNotEmpty()) {
                item {
                    Text("Senkronu kaydır (tüm kelimeler)", fontSize = 13.sp, color = Dim)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for ((label, d) in listOf("−1 sn" to -1000L, "−0.1" to -100L, "+0.1" to 100L, "+1 sn" to 1000L))
                            OutlinedButton(onClick = { setWords(shiftAll(p.words, d)) }, contentPadding = PaddingValues(8.dp)) { Text(label, fontSize = 12.sp) }
                    }
                }
            }
            itemsIndexed(p.words) { i, w ->
                WordEditor(
                    w, sel == i, { sel = i }, { edit(i, it) },
                    onDelete = { setWords(p.words.filterIndexed { k, _ -> k != i }); sel = -1 },
                    onAddAfter = {
                        val nw = Word("yeni", w.endMs, w.endMs + 400, false)
                        setWords(p.words.toMutableList().also { it.add(i + 1, nw) }); sel = i + 1
                    },
                    onSeek = { pc.playFrom(w.startMs - 600) }
                )
            }
        }
    }
    if (dialog) {
        TextDialog(p, { dialog = false }) { txt, redo, sm, em ->
            setWords(Timing.retext(p.words, txt, redo, sm, em)); dialog = false; sel = -1
        }
    }
}

// ---------- Oynatıcı / arka plan ----------

@Composable
fun PlayerScreen(vm: AppViewModel, id: String, onBack: () -> Unit) {
    val p = vm.project(id)
    if (p == null) { LaunchedEffect(Unit) { onBack() }; return }
    val pc = rememberPlayer(p.audioPath)
    var vertical by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importBackground(p.id, uri) }
    val vpicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importBackgroundVideo(p.id, uri) }
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        TopBar("Karaoke Oynatıcı", onBack)
        PreviewBox(p, pc, vertical)
        Transport(pc, p.durationMs)
        Choice(listOf("Dikey 9:16", "Yatay 16:9"), if (vertical) 0 else 1) { vertical = it == 0 }
        Spacer(Modifier.height(16.dp))
        Text("Arka plan", fontWeight = FontWeight.SemiBold)
        Choice(BackgroundPainter.names, p.bg, enabledIdx = { (it != 6 || p.bgImagePath != null) && (it != 7 || p.bgVideoPath != null) }) { vm.update(p.copy(bg = it)) }
        OutlinedButton(onClick = { picker.launch(arrayOf("image/*")) }) { Icon(Icons.Filled.Image, null); Spacer(Modifier.width(8.dp)); Text("Kendi fotoğrafımı yükle") }
        OutlinedButton(onClick = { vpicker.launch(arrayOf("video/*")) }) { Icon(Icons.Filled.Movie, null); Spacer(Modifier.width(8.dp)); Text("Kendi videomu yükle") }
        Text("Video arka planda dışa aktarma daha yavaş olur (her kare videodan okunur).", fontSize = 12.sp, color = Dim)
        Spacer(Modifier.height(12.dp))
        Text("Karartma: %${(p.dim * 100).toInt()}", fontWeight = FontWeight.SemiBold)
        Slider(p.dim, { vm.update(p.copy(dim = it)) }, valueRange = 0f..0.8f)
        Spacer(Modifier.height(24.dp))
    }
}

// ---------- Dışa aktarma ----------

@Composable
fun ExportScreen(vm: AppViewModel, id: String, onBack: () -> Unit) {
    val p = vm.project(id)
    if (p == null) { LaunchedEffect(Unit) { onBack() }; return }
    var vertical by remember { mutableStateOf(true) }
    var hd by remember { mutableStateOf(true) }
    var fps by remember { mutableIntStateOf(30) }
    var high by remember { mutableStateOf(false) }
    var mov by remember { mutableStateOf(false) }
    var instr by remember { mutableStateOf(false) }
    val ex = vm.export
    val view = LocalView.current
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { vm.resetExport() }
    DisposableEffect(ex.state) {
        view.keepScreenOn = ex.state == ExportState.Running
        onDispose { view.keepScreenOn = false }
    }
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TopBar("Video Formatı ve Ayarlar", { if (ex.state != ExportState.Running) onBack() })
        when (ex.state) {
            ExportState.Idle, ExportState.Error -> {
                Text("Yön", fontWeight = FontWeight.SemiBold)
                Choice(listOf("Dikey 9:16", "Yatay 16:9"), if (vertical) 0 else 1) { vertical = it == 0 }
                Text("Çözünürlük", fontWeight = FontWeight.SemiBold)
                Choice(listOf("720p", "1080p"), if (hd) 1 else 0) { hd = it == 1 }
                Text("FPS", fontWeight = FontWeight.SemiBold)
                Choice(listOf("30", "60"), if (fps == 60) 1 else 0) { fps = if (it == 1) 60 else 30 }
                Text("Kalite", fontWeight = FontWeight.SemiBold)
                Choice(listOf("Standart", "Yüksek"), if (high) 1 else 0) { high = it == 1 }
                Text("Ses", fontWeight = FontWeight.SemiBold)
                Choice(listOf("Orijinal", "Enstrümantal"), if (instr) 1 else 0, enabledIdx = { it == 0 || p.instrumentalPath != null }) { instr = it == 1 }
                if (p.instrumentalPath == null) Text("Enstrümantal için önce yapay zekâ analizini vokal ayırma açıkken çalıştırın.", fontSize = 12.sp, color = Dim)
                Text("Format", fontWeight = FontWeight.SemiBold)
                Choice(listOf("MP4", "MOV"), if (mov) 1 else 0) { mov = it == 1 }
                if (mov) Text("MOV: aynı H.264+AAC içerik, .mov uzantılı MPEG-4 kapsayıcıda yazılır (QuickTime ve çoğu oynatıcıyla uyumlu).", fontSize = 12.sp, color = Dim)
                if (ex.state == ExportState.Error) Text("Hata: ${ex.error}", color = Color(0xFFFF6B6B))
                if (p.words.isEmpty()) Text("Önce şarkı sözlerini ekleyin.", color = Color(0xFFFFB84D))
                GradientButton("Videoyu Oluştur", Icons.Filled.Movie, Modifier.fillMaxWidth(), p.words.isNotEmpty()) {
                    vm.startExport(p, ExportOptions(vertical, hd, fps, high, mov, instr))
                }
            }
            ExportState.Running -> {
                Spacer(Modifier.height(40.dp))
                Text("Video Oluşturuluyor… %${(ex.progress * 100).toInt()}", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                LinearProgressIndicator(progress = { ex.progress }, modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)))
                if (ex.etaSec > 0) Text("Tahmini kalan: ${ex.etaSec / 60} dk ${ex.etaSec % 60} sn", color = Dim)
                Text("İşlem sürerken uygulamayı açık tutun.", color = Dim, fontSize = 13.sp)
                OutlinedButton(onClick = { vm.cancelExport() }, Modifier.fillMaxWidth()) { Text("İptal Et") }
            }
            ExportState.Done -> {
                Spacer(Modifier.height(24.dp))
                Text("Proje Tamamlandı!", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("Video hazır. Galeriye kaydedebilirsiniz.", color = Dim)
                GradientButton("Galeriye Kaydet", Icons.Filled.Download, Modifier.fillMaxWidth()) { vm.saveToGallery() }
                vm.message?.let { Text(it, color = Dim) }
                ex.galleryUri?.let { uri ->
                    OutlinedButton(onClick = {
                        val i = Intent(Intent.ACTION_SEND).apply {
                            type = "video/mp4"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(Intent.createChooser(i, "Paylaş"))
                    }, Modifier.fillMaxWidth()) { Icon(Icons.Filled.Share, null); Spacer(Modifier.width(8.dp)); Text("Paylaş") }
                }
                OutlinedButton(onClick = { vm.resetExport() }, Modifier.fillMaxWidth()) { Text("Başka format oluştur") }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}


// ---------- Yapay zekâ analizi ----------

@Composable
fun AnalyzeScreen(vm: AppViewModel, id: String, onBack: () -> Unit) {
    val p = vm.project(id)
    if (p == null) { LaunchedEffect(Unit) { onBack() }; return }
    var lang by remember { mutableIntStateOf(0) }
    var quality by remember { mutableIntStateOf(0) }
    var sep by remember { mutableStateOf(true) }
    val a = vm.analysis
    val view = LocalView.current
    LaunchedEffect(Unit) { vm.resetAnalysis() }
    DisposableEffect(a.state) {
        view.keepScreenOn = a.state == ExportState.Running
        onDispose { view.keepScreenOn = false }
    }
    val stages = listOf("Modeller", "Ses çözme", "Vokal ayırma", "Söz çıkarma", "Zamanlama analizi")
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TopBar("Yapay Zekâ Analizi", { if (a.state != ExportState.Running) onBack() })
        when (a.state) {
            ExportState.Idle, ExportState.Error -> {
                Text("Şarkı sözü dili", fontWeight = FontWeight.SemiBold)
                Choice(listOf("Otomatik", "Türkçe", "English"), lang) { lang = it }
                Text("Model", fontWeight = FontWeight.SemiBold)
                Choice(listOf("Hızlı (~57 MB)", "Doğru (~181 MB)"), quality) { quality = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(sep, { sep = it })
                    Text("Önce vokali ayır (~50 MB model; daha doğru söz ve zaman, daha uzun süre)", fontSize = 14.sp)
                }
                Text("Modeller ilk seferde internetten indirilir (anahtar/ücret yok), sonra işlem cihazda yapılır. 4 dakikalık şarkıda ayırma ve söz çıkarma telefona göre birkaç dakikadan 15 dakikaya kadar sürebilir. İşlem yarıda kalırsa tekrar başlatınca biten aşamalar atlanır.", fontSize = 12.sp, color = Dim)
                if (p.words.isNotEmpty()) Text("Mevcut sözler yenileriyle değiştirilecek.", fontSize = 12.sp, color = Color(0xFFFFB84D))
                if (a.state == ExportState.Error) Text("Hata: ${a.error}", color = Color(0xFFFF6B6B))
                GradientButton("Analizi Başlat", Icons.Filled.Mic, Modifier.fillMaxWidth()) {
                    vm.startAnalysis(p, AnalyzeOptions(listOf("auto", "tr", "en")[lang], quality, sep))
                }
            }
            ExportState.Running -> {
                Spacer(Modifier.height(24.dp))
                Text("Analiz Ediliyor… %${(a.progress * 100).toInt()}", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                LinearProgressIndicator(progress = { a.progress }, modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)))
                stages.forEachIndexed { i, name ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (i < a.stage) Icon(Icons.Filled.Check, null, tint = ElectricBlue)
                        else if (i == a.stage) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Spacer(Modifier.size(20.dp))
                        Text(name, color = if (i <= a.stage) Color.White else Dim)
                    }
                }
                Text(a.detail, color = Dim, fontSize = 13.sp)
                if (a.etaSec > 0) Text("Tahmini kalan: ${a.etaSec / 60} dk ${a.etaSec % 60} sn", color = Dim)
                Text("Uygulamayı arka plana alabilirsiniz; işlem bildirimle devam eder.", color = Dim, fontSize = 12.sp)
                OutlinedButton(onClick = { vm.cancelAnalysis() }, Modifier.fillMaxWidth()) { Text("İptal Et") }
            }
            ExportState.Done -> {
                Spacer(Modifier.height(24.dp))
                Text("Analiz Tamamlandı", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("${a.wordCount} kelime bulundu. Yanlışları düzenleme ekranında düzeltebilirsiniz.", color = Dim)
                if (a.detail.isNotEmpty()) Text(a.detail, color = Color(0xFFFFB84D), fontSize = 13.sp)
                GradientButton("Sözleri Düzenle", Icons.Filled.Edit, Modifier.fillMaxWidth()) { onBack() }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
