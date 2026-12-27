package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppPreferences
import com.example.data.local.LocalRepertoireStore
import com.example.data.local.ThemeMode
import com.example.ui.navigation.AppNavigation
import com.example.ui.theme.AcordesAlabanzaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val preferences = remember { AppPreferences(applicationContext) }
            val localStore = remember { LocalRepertoireStore(applicationContext) }
            val settings by preferences.settings.collectAsStateWithLifecycle()

            val systemDark = isSystemInDarkTheme()
            val isDark = when (settings.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            AcordesAlabanzaTheme(
                darkTheme = isDark,
                dynamicColor = settings.dynamicColor
            ) {
                AppNavigation(
                    preferences = preferences,
                    localStore = localStore,
                    settings = settings
                )
            }
        }
    }
}
