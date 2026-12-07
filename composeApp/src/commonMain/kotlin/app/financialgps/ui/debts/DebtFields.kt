package app.financialgps.ui.debts

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.financialgps.domain.DebtDirection
import app.financialgps.ui.components.FieldLabel
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.WalletTextField
import app.financialgps.ui.theme.AppSpacing
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

internal data class NewLoan(
    val direction: DebtDirection, val person: String, val amount: Long, val wallet: Long,
    val at: Instant, val due: LocalDate?, val note: String?,
)

internal data class ExpenseSplit(val person: String, val amount: Long)

@Composable
internal fun CounterpartyField(value: String, onChange: (String) -> Unit, names: List<String>, enabled: Boolean) {
    FieldLabel("Person")
    WalletTextField(value, onChange, "Person", Modifier.fillMaxWidth(), "Who is this with?", enabled, clearable = true)
    val matches = names.asSequence().distinctBy(String::lowercase)
        .filter { !it.equals(value.trim(), ignoreCase = true) && it.contains(value.trim(), ignoreCase = true) }.take(8).toList()
    if (matches.isNotEmpty()) FlowRow(
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
    ) {
        matches.forEach { name ->
            SecondaryAction(name, { onChange(name) }, Modifier.widthIn(max = 140.dp), enabled = enabled)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DebtDuePicker(current: LocalDate?, today: LocalDate, close: () -> Unit, onDate: (LocalDate?) -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = current?.atStartOfDayIn(TimeZone.UTC)?.toEpochMilliseconds(),
        initialDisplayedMonthMillis = (current ?: today).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds(),
    )
    DatePickerDialog(
        onDismissRequest = close,
        confirmButton = {
            TextButton(enabled = state.selectedDateMillis != null, onClick = {
                state.selectedDateMillis?.let { onDate(Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date) }
            }) { Text("Apply") }
        },
        dismissButton = {
            TextButton(onClick = { onDate(null) }) { Text("Clear due date") }
            TextButton(onClick = close) { Text("Cancel") }
        },
    ) { DatePicker(state) }
}
