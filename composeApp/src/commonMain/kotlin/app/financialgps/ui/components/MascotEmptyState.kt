package app.financialgps.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.financialgps.domain.MascotMood
import app.financialgps.domain.MascotMood.*
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

internal enum class MascotEmptyContext(val mood: MascotMood, val title: String, val message: String, val action: String) {
    AUTOMATION(COZY_RESTING, "All caught up", "Captured transactions will appear here for review.", "Automation & AI Settings"),
    TRANSACTIONS(COZY_RESTING, "Your wallet is taking a breather",
        "Nothing logged in this cycle yet. Add your first expense or income whenever you're ready.", "+ Add Transaction"),
    TRANSACTION_FILTERS(CURIOUS_SEARCHING, "Nothing turned up here",
        "No transactions match your current search or filters. Try tweaking them a bit.", "Reset Filters"),
    WALLETS(HAPPY_RELAXED, "Where do you keep your money?",
        "Add your bank account, e-wallet, or cash stash to start keeping track of your balance.", "+ Add Wallet"),
    BUDGETS(CAREFUL_SAVING, "Give your spending a comfy limit",
        "Set simple monthly limits for food, bills, or shopping so payday never feels too far away.", "+ Create Budget"),
    BORROW_AND_LEND(CELEBRATING, "All squared up!",
        "Nobody owes you money, and you don't owe anyone either. Enjoy the peace of mind.", "+ Record Entry"),
    CREDIT_AND_PAYLATER(CELEBRATING, "Zero bills hanging over you",
        "No active credit card balances or installments right now. Nice and clean!", "+ Add Card / PayLater"),
    RECURRING(COZY_RESTING, "Never get surprised by a bill again",
        "Add your subscriptions or monthly bills here so you always know what's coming up.", "+ Add Recurring"),
    RULES(COZY_RESTING, "Let the app do the busywork",
        "Set up a few keyword rules once, and future transactions will sort themselves automatically.", "+ Add Rule"),
    SAVINGS_AND_INVESTMENTS(HAPPY_RELAXED, "A little saved goes a long way",
        "Create a savings pocket or log an investment to watch your stash grow over time.", "+ Add Savings"),
    TEMPLATES(HAPPY_RELAXED, "One-tap shortcuts live here",
        "Pin your daily coffee, commute, or lunch so logging takes just a second.", "+ Add Template"),
}

@Composable
internal fun MascotEmptyState(
    context: MascotEmptyContext,
    modifier: Modifier = Modifier,
    onAction: (() -> Unit)? = null,
    enabled: Boolean = true,
    actionLabel: String = context.action,
) {
    val type = LocalAppTypography.current
    Column(
        modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BudgetBuddyMascot(context.mood, Modifier.size(76.dp))
        Text(context.title, style = type.titleMd, textAlign = TextAlign.Center)
        Text(context.message, Modifier.widthIn(max = 380.dp), style = type.bodySm,
            color = LocalAppColors.current.onSurfaceVariant, textAlign = TextAlign.Center)
        if (onAction != null) {
            PrimaryButton(actionLabel, onAction, Modifier.padding(top = 4.dp).heightIn(min = 48.dp), enabled = enabled)
        }
    }
}
