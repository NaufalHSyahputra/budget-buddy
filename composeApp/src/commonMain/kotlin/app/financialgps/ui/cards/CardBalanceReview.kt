package app.financialgps.ui.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.financialgps.data.CardBalanceComparison
import app.financialgps.data.CardBalanceObservation
import app.financialgps.data.FinanceStore
import app.financialgps.data.cardBalanceObservation
import app.financialgps.data.compareCardBalance
import app.financialgps.data.storageDispatcher
import app.financialgps.domain.Account
import app.financialgps.ui.components.AdaptiveSheetOrDialog
import app.financialgps.ui.components.PrimaryButton
import app.financialgps.ui.components.PrivacyAmountText
import app.financialgps.ui.components.RupiahField
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

@Composable
internal fun CardBalanceReview(store: FinanceStore, wallet: Account, masked: Boolean, busy: Boolean) {
    val type = LocalAppTypography.current
    val revision by store.revision.collectAsState()
    val observation by produceState<CardBalanceObservation?>(null, wallet.id, revision, store) {
        value = withContext(storageDispatcher) { store.cardBalanceObservation(wallet.id) }
    }
    val scope = rememberCoroutineScope()
    var open by remember(wallet.id) { mutableStateOf(false) }
    var amount by remember(wallet.id, open, masked) { mutableStateOf("") }
    var saving by remember(wallet.id, open) { mutableStateOf(false) }
    var error by remember(wallet.id, open) { mutableStateOf(false) }

    observation?.let { last ->
        Text("Last reported card balance", style = type.labelMd)
        PrivacyAmountText(last.balance, masked)
        Text(last.at.toLocalDateTime(last.zone).toString().replace('T', ' ').take(16), style = type.bodySm)
    }
    SecondaryAction("Review card balance", { open = true }, Modifier.fillMaxWidth(), enabled = !busy)

    if (!open) return
    val close = { if (!saving) open = false }
    val comparison by produceState<CardBalanceComparison?>(null, wallet.id, revision, store) {
        value = withContext(storageDispatcher) { store.compareCardBalance(wallet.id) }
    }
    AdaptiveSheetOrDialog(true, close, "Card balance review") {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            Text("Card balance review", style = type.headlineMd)
            Text(wallet.details.name, style = type.bodyMd)
            Text("Current ledger balance", style = type.labelMd)
            PrivacyAmountText(comparison?.currentLedgerBalance ?: wallet.balance, masked)
            comparison?.let { review ->
                Text("Last reported card balance", style = type.labelMd)
                PrivacyAmountText(review.observation.balance, masked)
                review.ledgerAtObservation?.let { historical ->
                    Text("Ledger at observation", style = type.labelMd)
                    PrivacyAmountText(historical, masked)
                }
                when (val difference = review.difference) {
                    null -> Text("A reliable comparison is unavailable for this cutoff", style = type.bodySm)
                    0L -> Text("Balances match at the observation time", style = type.bodySm)
                    else -> {
                        Text("Unresolved difference at observation", style = type.labelMd)
                        PrivacyAmountText(difference, masked, showPlus = true)
                    }
                }
            }
            if (masked) {
                Text("Show amounts to enter an observation", style = type.bodyMd)
            } else {
                Text("Enter the current card balance from your issuer. Saving an observation leaves the ledger unchanged.",
                    style = type.bodyMd)
                RupiahField("Observed card balance", amount, { amount = it }, enabled = !saving)
            }
            if (error) Text("Couldn't save the observation. Refresh the current card balance and try again.", style = type.bodyMd)
        }
        val value = amount.toLongOrNull()?.takeIf { it >= 0 }
        PrimaryButton("Save observation", {
            val balance = value ?: return@PrimaryButton
            if (saving || masked) return@PrimaryButton
            saving = true
            error = false
            val at = Clock.System.now()
            scope.launch {
                try {
                    val saved = withContext(storageDispatcher) { store.recordCardBalanceObservation(wallet.id, balance, at) }
                    if (saved) open = false else error = true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    error = true
                } finally {
                    saving = false
                }
            }
        }, Modifier.fillMaxWidth(), enabled = !saving && !masked && value != null)
        SecondaryAction("Done", close, Modifier.fillMaxWidth(), enabled = !saving)
    }
}
