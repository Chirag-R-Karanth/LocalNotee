package com.localnote.app.ui

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class AppTheme { System, Light, Dark }

internal data class Settings(
    val theme: AppTheme = AppTheme.System,
    val darkPaper: Boolean = false,
    val invertPdf: Boolean = false,
    val palmRejection: Boolean = true,
    val fingerDraw: Boolean = true,
    val historyGestures: Boolean = true,
)

internal class LocalSettings(context: Context) {
    private val preferences = context.getSharedPreferences("localnote_settings", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(
        Settings(
            theme = AppTheme.entries.firstOrNull { it.name == preferences.getString("theme", null) } ?: AppTheme.System,
            darkPaper = preferences.getBoolean("darkPaper", false),
            invertPdf = preferences.getBoolean("invertPdf", false),
            palmRejection = preferences.getBoolean("palmRejection", true),
            fingerDraw = preferences.getBoolean("fingerDraw", true),
            historyGestures = preferences.getBoolean("historyGestures", true),
        ),
    )
    val state = mutable.asStateFlow()

    fun update(transform: (Settings) -> Settings) {
        val settings = transform(mutable.value)
        preferences.edit()
            .putString("theme", settings.theme.name)
            .putBoolean("darkPaper", settings.darkPaper)
            .putBoolean("invertPdf", settings.invertPdf)
            .putBoolean("palmRejection", settings.palmRejection)
            .putBoolean("fingerDraw", settings.fingerDraw)
            .putBoolean("historyGestures", settings.historyGestures)
            .apply()
        mutable.value = settings
    }
}
