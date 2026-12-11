package io.github.akrishna87.podcasts

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import io.github.akrishna87.podcasts.ui.PodwaveApp
import io.github.akrishna87.podcasts.ui.PodwaveTheme
import io.github.akrishna87.podcasts.ui.ThemeSettings

class MainActivity : ComponentActivity() {
    private val vm: PodcastViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Light status-bar icons to start with; the app switches them when the theme is light.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        ThemeSettings.load(this)
        Backups.start(this)
        setContent {
            PodwaveTheme(ThemeSettings.mode, ThemeSettings.wallpaperColors, ThemeSettings.accent) {
                PodwaveApp(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        // The player service may have stopped while the app was out of sight: connect again.
        vm.ensureController()
    }

    /**
     * Handles a link or notification once. Reopening the app from Recents hands the first intent
     * over again (marked as launched from history), so it's ignored then, and the one kept as the
     * activity's intent is replaced by a plain launch once handled.
     */
    private fun handle(intent: Intent) {
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) vm.handleIntent(intent)
        setIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClass(this, MainActivity::class.java))
    }
}
