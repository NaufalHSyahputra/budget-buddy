package app.financialgps.ui.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.financialgps.resources.Res
import app.financialgps.resources.budgetbuddy_icon_transparent_512x512
import org.jetbrains.compose.resources.painterResource

/** Decorative when the app name appears alongside it. */
@Composable
internal fun BudgetBuddyLogo(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(Res.drawable.budgetbuddy_icon_transparent_512x512),
        contentDescription = null,
        modifier = modifier,
    )
}
