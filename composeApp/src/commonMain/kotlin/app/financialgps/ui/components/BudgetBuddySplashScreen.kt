package app.financialgps.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.financialgps.domain.MascotMood
import app.financialgps.ui.theme.LatteColors
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.MochaColors
import app.financialgps.ui.theme.appTypography

internal const val SPLASH_FADE_MILLIS = 220

@Composable
internal fun BudgetBuddySplashScreen(dark: Boolean, openingFailed: Boolean = false) {
    val colors = if (dark) MochaColors else LatteColors
    val typography = appTypography()
    Box(
        Modifier.fillMaxSize().background(colors.surface).padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CompositionLocalProvider(LocalAppColors provides colors) {
                BudgetBuddyMascot(MascotMood.HAPPY_RELAXED, Modifier.size(112.dp))
            }
            Text("BudgetBuddy", color = colors.onSurface, style = typography.headlineLg)
            Text(
                if (openingFailed) "Could not open the local database." else "Opening workspace…",
                color = colors.onSurface,
                style = typography.bodyMd,
                textAlign = TextAlign.Center,
            )
            if (!openingFailed) {
                LinearProgressIndicator(
                    modifier = Modifier.widthIn(max = 144.dp).fillMaxWidth(),
                    color = colors.primary,
                    trackColor = colors.primary.copy(alpha = 0.16f),
                )
            }
        }
    }
}
