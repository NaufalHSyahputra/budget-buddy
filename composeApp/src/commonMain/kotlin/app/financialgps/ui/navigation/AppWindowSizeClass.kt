package app.financialgps.ui.navigation

import androidx.compose.runtime.staticCompositionLocalOf

internal enum class AppWindowSizeClass {
    Compact, Medium, Expanded;

    val isWide: Boolean get() = this != Compact

    companion object {
        fun forWidth(widthDp: Float): AppWindowSizeClass = when {
            widthDp < 600f -> Compact
            widthDp < 1024f -> Medium
            else -> Expanded
        }
    }
}

internal val LocalAppWindowSizeClass = staticCompositionLocalOf { AppWindowSizeClass.Compact }
