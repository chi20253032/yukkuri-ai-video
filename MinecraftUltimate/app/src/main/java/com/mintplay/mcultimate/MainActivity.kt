package com.mintplay.mcultimate

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        immersive()
        val isTv = (getSystemService(Context.UI_MODE_SERVICE) as UiModeManager).currentModeType ==
            Configuration.UI_MODE_TYPE_TELEVISION || packageManager.hasSystemFeature("android.software.leanback")
        setContent {
            var openId by rememberSaveable { mutableStateOf<String?>(intent.getStringExtra("open")) }
            val open = Catalog.all.firstOrNull { it.id == openId }
            MuTheme(tv = isTv) {
                if (openId == "records") {
                    BackHandler { openId = null }
                    RecordsScreen(tv = isTv, onBack = { openId = null })
                } else if (open == null) {
                    LibraryScreen(tv = isTv, onRecords = { openId = "records" }, onScene = {
                        startActivity(android.content.Intent(this, NativeViewerActivity::class.java).putExtra("part", it.part).putExtra("seek", it.t.toFloat()).putExtra("scene", true))
                    }, onOpen = {
                        if (it.id in NATIVE_PARTS) startActivity(android.content.Intent(this, NativeViewerActivity::class.java).putExtra("part", it.id))
                        else openId = it.id
                    })
                } else {
                    BackHandler { openId = null }
                    BgmScreen(tv = isTv, onBack = { openId = null })
                }
            }
        }
    }

    override fun onResume() { super.onResume(); LibraryRefresh.tick++ }

    private fun immersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    // Bars come back after dialogs, notifications or app switches; hide them again so nothing reserves the bottom strip.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) immersive()
    }
}

/** Episodes that play on the native engine. */
val NATIVE_PARTS = Catalog.episodes.map { it.id }.toSet()
