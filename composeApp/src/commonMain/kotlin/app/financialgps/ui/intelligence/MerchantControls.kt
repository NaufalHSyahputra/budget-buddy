package app.financialgps.ui.intelligence

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.data.IntelligenceRepository
import app.financialgps.domain.MerchantDirectory
import app.financialgps.domain.MerchantMatch
import app.financialgps.domain.addIdr
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.PrivacyAmountText
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.WalletTextField
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.transactions.GroupedLedger
import androidx.compose.foundation.clickable
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.TransactionType
import app.financialgps.ui.theme.LocalAppTypography

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun MerchantControls(
    directory: MerchantDirectory, masked: Boolean, busy: Boolean, repository: IntelligenceRepository,
    change: (() -> Unit, () -> Unit) -> Unit,
    data: FinanceScreenData,
    onTransaction: (LedgerEntry) -> Unit,
    onAddTransaction: (app.financialgps.ui.transactions.MerchantEntryContext) -> Unit,
    detail: String?,
    onDetail: (String?) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<String?>(null) }
    val typography = LocalAppTypography.current
    val merchant = directory.merchants.firstOrNull { it.id == detail }
    if (merchant == null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Merchant aliases", style = typography.titleMd)
            if (!masked) SecondaryAction("New Merchant", { selected = null; editing = true }, enabled = !busy)
        }
        if (masked) Text("Merchant names are hidden while privacy masking is active.", style = typography.bodySm)
        else if (directory.merchants.isEmpty()) Text("Add an alias to group transactions by merchant.", style = typography.bodySm)
        else directory.merchants.forEach { row ->
            FinanceCard(Modifier.fillMaxWidth().clickable { onDetail(row.id) }) {
                Text(row.name, style = typography.labelLg)
                Text("${row.aliases.size} aliases", style = typography.bodySm)
            }
        }
    } else {
        androidx.compose.ui.backhandler.BackHandler(enabled = !editing) { onDetail(null) }
        val rows = remember(data, directory, merchant.id) {
            data.snapshot.ledger.filter {
                val matched = directory.resolve(it.details.rawMerchant ?: it.details.title) as? MerchantMatch.Confirmed
                matched?.merchant?.id == merchant.id
            }
        }
        val window = data.cycle.inTimeZone(data.zone)
        val cycleSpending = rows.filter { it.details.type == TransactionType.EXPENSE && it.details.transactionAt in window }
            .fold(0L) { amount, row -> addIdr(amount, row.details.amount) }
        val entryAlias = merchant.aliases.sorted().firstOrNull { alias ->
            (directory.resolve(alias) as? MerchantMatch.Confirmed)?.merchant?.id == merchant.id
        }
        FinanceCard(Modifier.fillMaxWidth()) {
            Text(if (masked) "Merchant" else merchant.name, style = typography.titleMd)
            Text("Spent this cycle", style = typography.labelMd)
            PrivacyAmountText(cycleSpending, masked, style = typography.headlineLg)
            if (!masked) {
                SecondaryAction("Manage aliases", { selected = merchant.id; editing = true }, enabled = !busy)
                if (entryAlias != null) SecondaryAction("Add Transaction", { onAddTransaction(app.financialgps.ui.transactions.MerchantEntryContext(merchant.id, entryAlias)) }, enabled = !busy)
            }
        }
        Text("Transaction history", style = typography.titleMd)
        if (rows.isEmpty()) Text("No linked transactions", style = typography.bodySm)
        else GroupedLedger(rows, data, onTransaction, masked = masked)
    }
    if (editing && !masked) {
        val merchant = directory.merchants.firstOrNull { it.id == selected }
        var name by remember(selected) { mutableStateOf("") }
        var alias by remember(selected) { mutableStateOf("") }
        var operation by remember(selected) { mutableStateOf<MerchantOperation?>(null) }
        var chosenAlias by remember(selected) { mutableStateOf<String?>(null) }
        var mergeInto by remember(selected) { mutableStateOf<String?>(null) }
        val close = { editing = false }
        val match = directory.resolve(alias)
        val suggestions = if (merchant == null && alias.isNotBlank()) directory.suggest(alias) else emptyList()
        AlertDialog(onDismissRequest = close, title = { Text(merchant?.name ?: "New merchant") },
            text = {
                Column(Modifier.heightIn(max = 370.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (merchant == null || operation == MerchantOperation.SPLIT) {
                        WalletTextField(name, { name = it.take(120) }, "Merchant name", Modifier.fillMaxWidth(), "Merchant name", enabled = !busy)
                    }
                    if (operation == null && merchant != null) {
                        for (stored in merchant.aliases) {
                            Text(stored)
                            if (directory.resolve(stored) is MerchantMatch.Ambiguous) Text("Shared alias · review required")
                            TextButton({ chosenAlias = stored; operation = MerchantOperation.SPLIT }, enabled = !busy) {
                                Text("Split this alias")
                            }
                        }
                        if (directory.merchants.size > 1)
                            TextButton({ operation = MerchantOperation.MERGE }, enabled = !busy) { Text("Merge merchant") }
                        TextButton({ operation = MerchantOperation.FORGET }, enabled = !busy) { Text("Forget merchant") }
                    }
                    when (operation) {
                        MerchantOperation.SPLIT -> Text("Move ${chosenAlias.orEmpty()} to the new merchant.")
                        MerchantOperation.MERGE -> {
                            Text("Choose the merchant that will receive these aliases.")
                            for (target in directory.merchants.filterNot { it.id == selected }) {
                                FilterChip(mergeInto == target.id, { mergeInto = target.id }, label = { Text(target.name) })
                            }
                        }
                        MerchantOperation.FORGET -> Text("Remove this merchant and its aliases from local memory?")
                        null -> {
                            WalletTextField(alias, { alias = it.take(120) }, "Alias", Modifier.fillMaxWidth(), "Alias", enabled = !busy)
                            if (match is MerchantMatch.Ambiguous || match is MerchantMatch.Confirmed && match.merchant.id != selected)
                                Text("This alias already belongs to another merchant. Matching captures will require review.")
                            suggestions.forEach { suggestion ->
                                TextButton({
                                    change({ repository.addAlias(suggestion.id, alias) }, close)
                                }, enabled = !busy) { Text("Use ${suggestion.name}") }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                val enabled = when (operation) {
                    MerchantOperation.MERGE -> mergeInto != null
                    MerchantOperation.FORGET -> true
                    MerchantOperation.SPLIT -> name.isNotBlank()
                    null -> alias.isNotBlank() && (merchant != null || name.isNotBlank())
                }
                val label = when (operation) {
                    MerchantOperation.MERGE -> "Merge"
                    MerchantOperation.FORGET -> "Forget"
                    MerchantOperation.SPLIT -> "Split alias"
                    null -> if (merchant == null) "Add merchant" else "Add alias"
                }
                TextButton({
                    change({
                        when (operation) {
                            MerchantOperation.MERGE -> repository.merge(checkNotNull(selected), checkNotNull(mergeInto))
                            MerchantOperation.FORGET -> repository.forget(checkNotNull(selected))
                            MerchantOperation.SPLIT -> repository.split(name, checkNotNull(chosenAlias), selected)
                            null -> if (merchant == null) repository.split(name, alias) else repository.addAlias(merchant.id, alias)
                        }
                    }, close)
                }, enabled = enabled && !busy) { Text(label) }
            }, dismissButton = { TextButton(close) { Text("Cancel") } })
    }
}

private enum class MerchantOperation { SPLIT, MERGE, FORGET }
