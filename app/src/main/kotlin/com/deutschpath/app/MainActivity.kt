package com.deutschpath.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deutschpath.app.navigation.DeutschPathApp
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.ui.theme.DeutschPathTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var preferencesRepository: UserPreferencesRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs by preferencesRepository.observePreferences()
                .collectAsStateWithLifecycle(initialValue = UserPreferences())

            DeutschPathTheme(
                themeMode = prefs.themeMode,
                useDynamicColor = prefs.useDynamicColor,
            ) {
                DeutschPathApp()
            }
        }
    }
}
