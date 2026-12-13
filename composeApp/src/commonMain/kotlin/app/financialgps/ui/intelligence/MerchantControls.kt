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
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun MerchantControls(
    directory: MerchantDirectory, masked: Boolean, busy: Boolean, repository: IntelligenceRepository,
    change: (() -> Unit, () -> Unit) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<String?>(null) }
    FinanceCard(Modifier.fillMaxWidth()) {
        Text("Merchant aliases", style = LocalAppTypography.current.titleMd)
        if (masked) {
            Text("Show amounts to manage merchant names and aliases.")
        } else {
            if (directory.merchants.isEmpty()) Text("No confirmed aliases")
            directory.merchants.forEach { merchant ->
                TextButton({ selected = merchant.id; editing = true }, enabled = !busy) { Text(merchant.name) }
            }
            TextButton({ selected = null; editing = true }, enabled = !busy) { Text("Add merchant") }
        }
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
                        OutlinedTextField(name, { name = it.take(120) }, label = { Text("Merchant name") }, singleLine = true)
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
                            OutlinedTextField(alias, { alias = it.take(120) }, label = { Text("Alias") }, singleLine = true)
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
