package app.financialgps.ui.rules

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import app.financialgps.data.HistoricalRuleMatch
import app.financialgps.data.RuleApplyScope
import app.financialgps.data.storageDispatcher
import app.financialgps.domain.CategoryRuleDraft
import app.financialgps.domain.RuleMatchType
import app.financialgps.domain.SmartCategorizationEngine
import app.financialgps.domain.categoryDisplayName
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.transactions.KeyboardLookup
import app.financialgps.ui.transactions.workspaceTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.datetime.toLocalDateTime

@Composable
internal fun RuleBuilderDialog(
    request: RuleEditorRequest, data: FinanceScreenData, busy: Boolean, error: String?, onClose: () -> Unit,
    preview: (CategoryRuleDraft) -> List<HistoricalRuleMatch>, onSave: (CategoryRuleDraft) -> Unit,
    onApply: (CategoryRuleDraft, RuleApplyScope) -> Unit, onDelete: () -> Unit,
) {
    val initial = request.draft
    val heading = if (request.id == null) "Add Rule" else "Edit Rule"
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val keywordFocus = remember { FocusRequester() }
    var keyword by remember(request) { mutableStateOf(initial?.keyword.orEmpty()) }
    var match by remember(request) { mutableStateOf(initial?.matchType ?: RuleMatchType.CONTAINS) }
    var category by remember(request) { mutableStateOf(initial?.categoryId?.takeIf { it > 0L }) }
    var wallet by remember(request) { mutableStateOf(initial?.walletId) }
    var minimum by remember(request) { mutableStateOf(initial?.minAmount?.toString().orEmpty()) }
    var maximum by remember(request) { mutableStateOf(initial?.maxAmount?.toString().orEmpty()) }
    var conditions by remember(request) { mutableStateOf(minimum.isNotEmpty() || maximum.isNotEmpty()) }
    var enabled by remember(request) { mutableStateOf(initial?.enabled ?: true) }
    var scope by remember(request) { mutableStateOf(RuleApplyScope.UNCATEGORIZED) }
    val min = minimum.toLongOrNull()
    val max = maximum.toLongOrNull()
    val invalidRange = (minimum.isNotEmpty() && min == null) || (maximum.isNotEmpty() && max == null) ||
        (min != null && max != null && min > max)
    val draft = category?.takeIf {
        !invalidRange && SmartCategorizationEngine.normalizeKeyword(keyword).any(Char::isLetter)
    }?.let { CategoryRuleDraft(keyword, it, match, wallet, min, max, enabled) }
    val result by produceState<Pair<CategoryRuleDraft, Result<List<HistoricalRuleMatch>>>?>(null, draft, data.snapshot.ledger) {
        if (draft != null) {
            delay(120)
            val matches = try {
                Result.success(withContext(storageDispatcher) { preview(draft) })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
            value = draft to matches
        }
    }
    val loaded = result?.takeIf { it.first == draft }?.second
    val rows = loaded?.getOrNull().orEmpty()
    val changes = rows.count { it.eligible(scope) }
    val categories = data.snapshot.categories.filterNot { it.isSystem }
        .map { it.id to "${it.name.categoryDisplayName()} · ${it.type.name.lowercase()}" }
    LaunchedEffect(request) {
        withFrameNanos { }
        keywordFocus.requestFocus()
    }

    AdaptiveSheetOrDialog(true, { if (!busy) onClose() }, paneLabel = heading, centeredWidth = 680.dp,
        bottomPadding = 16.dp, autofocusContent = true) {
        ScreenHeader(heading, if (busy) null else onClose) {
            if (request.id != null) DeleteHeaderButton("Delete rule", !busy, onDelete)
        }
        Row(Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = 488.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(0.47f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel("Keyword / Pattern")
                WalletTextField(keyword, { keyword = it }, "Keyword / Pattern", Modifier.fillMaxWidth().focusRequester(keywordFocus),
                    "e.g. Indomaret", !busy)
                FieldLabel("Match Type")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    RuleMatchType.entries.forEach { option ->
                        ChoiceChip(option.label, match == option, !busy, minWidth = 44.dp) { match = option }
                    }
                }
                KeyboardLookup("Target Category", category, categories, !busy,
                    leading = { data.categories[category]?.let { CategoryBubble(it) } }) { category = it }
                val walletChoices = listOf(0L to "Any wallet") + data.snapshot.accounts.map { it.id to it.details.name }
                KeyboardLookup("Target Wallet", wallet ?: 0L, walletChoices, !busy) { wallet = it.takeUnless { id -> id == 0L } }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SingleLineText("Active", Modifier.weight(1f), style = type.labelLg)
                    Switch(enabled, { enabled = it }, enabled = !busy)
                }
                WorkspaceLink(if (conditions) "Hide amount limits" else "Amount limits", { conditions = !conditions }, enabled = !busy)
                if (conditions) {
                    RupiahField("Min amount", minimum, { minimum = it }, !busy, placeholder = "Optional")
                    RupiahField("Max amount", maximum, { maximum = it }, !busy, placeholder = "Optional")
                }
                if (invalidRange) SetupError("Enter a valid minimum and maximum amount.")
            }
            Column(Modifier.weight(0.53f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SingleLineText("Historical matches", style = type.titleMd)
                val summary = when {
                    draft == null -> "Enter a keyword and category"
                    loaded == null -> "Checking transactions…"
                    loaded?.isFailure == true -> "Couldn't read matching transactions"
                    rows.size == 1 -> "Matches 1 past transaction"
                    else -> "Matches ${rows.size} past transactions"
                }
                Text(summary, style = type.labelMd.tabularNumerals(), color = colors.onSurfaceVariant)
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(rows, key = { it.transaction.id }) { result ->
                        val row = result.transaction
                        val current = data.categories[row.details.categoryId]
                        HorizontalDivider(color = colors.outlineVariant)
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            SingleLineText(row.workspaceTitle(current), style = type.labelLg)
                            val status = when {
                                !result.differentCategory -> "Already in target category"
                                result.uncategorized -> "Uncategorized"
                                else -> current?.name?.categoryDisplayName() ?: "Different category"
                            }
                            val date = row.details.transactionAt.toLocalDateTime(data.zone).date
                            SingleLineText("${date.shortLabel()} · $status", style = type.labelSm.tabularNumerals(),
                                color = if (result.differentCategory) colors.onWarningContainer else colors.onSurfaceVariant)
                        }
                    }
                }
                FieldLabel("Apply to")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ChoiceChip("Uncategorized", scope == RuleApplyScope.UNCATEGORIZED, !busy) { scope = RuleApplyScope.UNCATEGORIZED }
                    ChoiceChip("All matches", scope == RuleApplyScope.ALL, !busy) { scope = RuleApplyScope.ALL }
                }
            }
        }
        error?.let { SetupError(it) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryAction("Save Rule", { draft?.let(onSave) }, enabled = !busy && draft != null)
            val noun = if (changes == 1) "Transaction" else "Transactions"
            PrimaryButton("Save & Apply to $changes $noun", { draft?.let { onApply(it, scope) } },
                Modifier.weight(1f), enabled = !busy && draft != null && changes > 0)
        }
    }
}
