package com.xcleaner.app.core.model
import java.io.File
data class ScanItem(val file: File, val sizeBytes: Long, val reason: String, val packageName: String? = null)
enum class AppThemePreset { EMERALD_LIGHT, OCEAN_DARK, AMBER_WARM, CRIMSON_CONTRAST }
