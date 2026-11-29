package com.aikaraoke.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aikaraoke.studio.ui.*

sealed interface Screen {
    data object Main : Screen
    data class Editor(val id: String) : Screen
    data class Player(val id: String) : Screen
    data class Export(val id: String) : Screen
    data class Analyze(val id: String) : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val crash = java.io.File(filesDir, "crash.txt")
        if (crash.exists()) { showCrash(crash); return }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
                .launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { KaraokeTheme { AppRoot() } }
    }

    /** Düz Android görünümleriyle (Compose kullanmadan) çökme raporu ekranı */
    private fun showCrash(f: java.io.File) {
        val text = f.readText()
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.BLACK)
            setPadding(pad, pad * 2, pad, pad)
        }
        val tv = android.widget.TextView(this).apply {
            this.text = "Uygulama önceki açılışta çöktü. Aşağıdaki metni kopyalayıp gönderin:\n\n" + text
            setTextColor(android.graphics.Color.WHITE)
            textSize = 11f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        val sv = android.widget.ScrollView(this).apply { addView(tv) }
        root.addView(sv, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(android.widget.Button(this).apply {
            this.text = "Kopyala"
            setOnClickListener {
                val cm = getSystemService(android.content.ClipboardManager::class.java)
                cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", text))
            }
        })
        root.addView(android.widget.Button(this).apply {
            this.text = "Temizle ve yeniden dene"
            setOnClickListener { f.delete(); recreate() }
        })
        setContentView(root)
    }
}

@Composable
fun AppRoot(vm: AppViewModel = viewModel()) {
    var screen by remember { mutableStateOf<Screen>(Screen.Main) }
    var tab by remember { mutableIntStateOf(0) }
    BackHandler(screen !is Screen.Main) {
        screen = when (val s = screen) {
            is Screen.Player -> Screen.Editor(s.id)
            is Screen.Export -> Screen.Editor(s.id)
            is Screen.Analyze -> Screen.Editor(s.id)
            else -> Screen.Main
        }
    }
    when (val s = screen) {
        Screen.Main -> MainShell(vm, tab, { tab = it }, { screen = it })
        is Screen.Editor -> EditorScreen(vm, s.id, { screen = Screen.Main }, { screen = Screen.Player(s.id) }, { screen = Screen.Export(s.id) }, { screen = Screen.Analyze(s.id) })
        is Screen.Player -> PlayerScreen(vm, s.id) { screen = Screen.Editor(s.id) }
        is Screen.Analyze -> AnalyzeScreen(vm, s.id) { screen = Screen.Editor(s.id) }
        is Screen.Export -> ExportScreen(vm, s.id) { screen = Screen.Editor(s.id) }
    }
}

@Composable
fun MainShell(vm: AppViewModel, tab: Int, setTab: (Int) -> Unit, go: (Screen) -> Unit) {
    val items = listOf("Ana Sayfa" to Icons.Filled.Home, "Projelerim" to Icons.Filled.Folder, "Şablonlar" to Icons.Filled.Star, "Arşiv" to Icons.Filled.Archive)
    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar(containerColor = CardBg) {
                items.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { setTab(i) },
                        icon = { Icon(icon, label) }, label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Purple, selectedTextColor = Purple, indicatorColor = Bg)
                    )
                }
            }
        }
    ) { pad ->
        androidx.compose.foundation.layout.Box(Modifier.padding(pad).fillMaxSize().background(Bg)) {
            when (tab) {
                0 -> HomeTab(vm, { go(Screen.Editor(it)) }, setTab)
                1 -> ProjectsTab(vm, false, { go(Screen.Editor(it)) }, { go(Screen.Player(it)) }, { go(Screen.Export(it)) })
                2 -> TemplatesTab(vm)
                else -> ProjectsTab(vm, true, { go(Screen.Editor(it)) }, { go(Screen.Player(it)) }, { go(Screen.Export(it)) })
            }
        }
    }
}
