package com.bekti.bektty

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.bekti.bektty.data.Settings
import com.bekti.bektty.ui.BekttyApp
import com.bekti.bektty.ui.theme.BekttyTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Shortcuts of the screen showing, for the system's keyboard shortcut list. */
    var keyboardShortcuts: KeyboardShortcutGroup? = null

    /** The host a notification asked to open. The app opens it, then clears this. */
    private var hostToOpen by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        hostToOpen = (savedInstanceState ?: intent.extras)?.getString(EXTRA_HOST)
        val app = application as BekttyApplication
        val start = lifecycleScope.launch {
            val lastHost = app.sessions.lastHost()
            show(app.vault.settings, app.vault.settings.first(), lastHost)
        }
        // Keeps the launch screen until the first screen is known, so the host list doesn't flash before a terminal.
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (start.isCompleted) content.viewTreeObserver.removeOnPreDrawListener(this)
                return start.isCompleted
            }
        })
    }

    private fun show(saved: Flow<Settings>, initial: Settings, lastHost: String?) {
        setContent {
            val settings by saved.collectAsStateWithLifecycle(initial)
            val dark = when (settings.theme) {
                Settings.AppTheme.System -> isSystemInDarkTheme()
                Settings.AppTheme.Light -> false
                Settings.AppTheme.Dark -> true
            }
            // System bar icons follow the app's theme, which may differ from the system's.
            SideEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(style, style)
            }
            BekttyTheme(darkTheme = dark) {
                BekttyApp(settings, lastHost, hostToOpen, onHostOpened = { hostToOpen = null })
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(EXTRA_HOST, hostToOpen)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_HOST)?.let { hostToOpen = it }
    }

    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        keyboardShortcuts?.let(data::add)
    }

    companion object {
        private const val EXTRA_HOST = "com.bekti.bektty.HOST"

        /** Opens the app on [hostId]'s terminal, or brings it forward if it is open. */
        fun openHost(context: Context, hostId: String): Intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_HOST, hostId)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
    }
}
