package app.financialgps.ui.transactions

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.financialgps.ui.components.clockLabel
import app.financialgps.ui.components.shortLabel
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionDateTimePicker(
    value: LocalDateTime,
    today: LocalDate,
    zone: TimeZone,
    onDismiss: () -> Unit,
    onConfirm: (LocalDateTime) -> Unit,
) {
    var pendingDate by remember { mutableStateOf<LocalDate?>(null) }
    val selectedDate = pendingDate
    val colors = LocalAppColors.current
    if (selectedDate == null) {
        val todayMillis = today.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = value.date.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds(),
            yearRange = minOf(1900, value.year, today.year)..maxOf(2100, value.year, today.year),
        )
        val dateColors = DatePickerDefaults.colors(containerColor = colors.surfaceContainer)
        DatePickerDialog(
            onDismissRequest = onDismiss,
            colors = dateColors,
            confirmButton = {
                TextButton(enabled = state.selectedDateMillis != null, onClick = {
                    pendingDate = state.selectedDateMillis?.let {
                        Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date
                    }
                }) { Text("Next") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        state.selectedDateMillis = todayMillis
                        state.displayedMonthMillis = todayMillis
                    }) { Text("Today") }
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
            },
        ) { DatePicker(state, colors = dateColors) }
    } else {
        val state = rememberTimePickerState(value.hour, value.minute, is24Hour = true)
        val chosen = if (selectedDate == value.date && state.hour == value.hour && state.minute == value.minute) {
            value
        } else {
            LocalDateTime(selectedDate, LocalTime(state.hour, state.minute))
        }
        val validTime = chosen.toInstant(zone).toLocalDateTime(zone) == chosen
        TimePickerDialog(
            onDismissRequest = onDismiss,
            title = { Text("Select time", style = LocalAppTypography.current.labelLg) },
            containerColor = colors.surfaceContainer,
            confirmButton = {
                TextButton(onClick = { onConfirm(chosen) }, enabled = validTime) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        ) {
            TimePicker(state)
            if (!validTime) Text(
                "This time does not occur on the selected date in your time zone.",
                style = LocalAppTypography.current.bodySm, color = colors.onErrorContainer,
            )
        }
    }
}

internal fun LocalDateTime.transactionDateTimeLabel(today: LocalDate): String {
    val dateLabel = if (date == today) "Today" else "${date.shortLabel().padStart(6, '0')} $year"
    return "$dateLabel, ${clockLabel()}"
}
