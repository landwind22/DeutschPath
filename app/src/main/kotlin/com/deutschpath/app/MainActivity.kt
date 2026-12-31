package com.deutschpath.app

import android.app.UiModeManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.deutschpath.app.navigation.DeutschPathApp
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.model.ThemeMode
import com.deutschpath.core.ui.theme.DeutschPathTheme
import com.deutschpath.core.ui.theme.isDark
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var preferencesRepository: UserPreferencesRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val preferences = preferencesRepository.observePreferences()
        var hasPage = false
        keepLaunchScreenUntil { hasPage }
        lifecycleScope.launch {
            // The saved theme comes first, so the first page is never drawn in the wrong one.
            val saved = preferences.first()
            setContent {
                val prefs by preferences.collectAsStateWithLifecycle(initialValue = saved)
                val dark = prefs.themeMode.isDark()
                LaunchedEffect(dark) {
                    val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                    enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                }
                LaunchedEffect(prefs.themeMode) { rememberThemeForLaunchScreen(prefs.themeMode) }

                DeutschPathTheme(
                    themeMode = prefs.themeMode,
                    useDynamicColor = prefs.useDynamicColor,
                ) {
                    DeutschPathApp()
                }
            }
            hasPage = true
        }
    }

    /** Android takes its launch screen away at the first frame, even when that frame is still empty. */
    private fun keepLaunchScreenUntil(isReady: () -> Boolean) {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (isReady()) content.viewTreeObserver.removeOnPreDrawListener(this)
                    return isReady()
                }
            },
        )
    }

    /** Android draws the launch screen before the app runs, so it has to know the chosen theme in advance. */
    private fun rememberThemeForLaunchScreen(themeMode: ThemeMode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (themeMode) {
                ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
            },
        )
    }
}
