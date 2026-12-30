package com.xcleaner.app.ui.theme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.xcleaner.app.core.model.AppThemePreset
@Composable
fun GriffinTheme(preset: AppThemePreset, content: @Composable () -> Unit) {
    val scheme = when (preset) {
        AppThemePreset.EMERALD_LIGHT -> lightColorScheme(primary = Color(0xFF1B7F4B))
        AppThemePreset.OCEAN_DARK -> darkColorScheme(primary = Color(0xFF38BDF8), background = Color(0xFF0B1220), surface = Color(0xFF0B1220))
        AppThemePreset.AMBER_WARM -> lightColorScheme(primary = Color(0xFFD97706))
        AppThemePreset.CRIMSON_CONTRAST -> darkColorScheme(primary = Color(0xFFF87171))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
