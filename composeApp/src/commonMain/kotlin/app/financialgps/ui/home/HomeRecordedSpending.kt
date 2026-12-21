package app.financialgps.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import app.financialgps.data.storageDispatcher
import app.financialgps.domain.DateRange
import app.financialgps.domain.RecordedCashflow
import app.financialgps.domain.ReportPreset
import app.financialgps.domain.ReportWindow
import app.financialgps.domain.ReportsAnalyticsEngine
import app.financialgps.domain.formatIdr
import app.financialgps.ui.components.SectionHeading
import app.financialgps.ui.components.displayLabel
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.reports.GroupedCashflowChart
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

internal fun FinanceScreenData.recordedSpendingWindow() =
    ReportWindow(ReportPreset.CUSTOM, custom = DateRange(cycle.start, today))

internal fun FinanceScreenData.recordedSpending(window: ReportWindow): RecordedCashflow =
    ReportsAnalyticsEngine.recordedCashflow(window.resolve(today, paydayRule), zone, snapshot.ledger, categories)

@Composable
internal fun HomeRecordedSpending(data: FinanceScreenData, masked: Boolean, onReports: ((ReportWindow) -> Unit)?) {
    val typography = LocalAppTypography.current
    val muted = LocalAppColors.current.onSurfaceVariant
    val window = data.recordedSpendingWindow()
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        if (onReports == null) SectionHeading("Recorded spending")
        else WorkspacePanelHeader("Recorded spending", "Open Reports") { onReports(window) }
        Text("${checkNotNull(window.custom).displayLabel()} · All wallets", color = muted, style = typography.bodySm)
        if (masked) {
            Text("Amounts hidden", color = muted, style = typography.bodySm)
        } else key(data) {
            val result by produceState<Result<RecordedCashflow>?>(null) {
                value = try {
                    Result.success(withContext(storageDispatcher) { data.recordedSpending(window) })
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Result.failure(failure)
                }
            }
            val current = result
            val recorded = current?.getOrNull()
            when {
                current == null -> Text("Loading recorded spending", color = muted, style = typography.bodySm)
                recorded == null -> Text("Couldn't load recorded spending", color = muted, style = typography.bodySm)
                recorded.summary.expense == 0L -> Text("No spending recorded for this period", color = muted, style = typography.bodySm)
                else -> {
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.xxl),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                    ) {
                        Text("Today ${recorded.lastDaySpending.formatIdr()}", style = typography.labelLg.tabularNumerals())
                        Text("Cycle to date ${recorded.summary.expense.formatIdr()}", style = typography.labelLg.tabularNumerals())
                    }
                    GroupedCashflowChart(recorded.buckets, masked = false, spendingOnly = true)
                }
            }
        }
    }
}
