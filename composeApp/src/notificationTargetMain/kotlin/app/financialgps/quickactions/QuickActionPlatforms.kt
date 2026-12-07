package app.financialgps.quickactions

import androidx.compose.runtime.Composable
import app.financialgps.receipts.ReceiptPlatform

@Composable
internal expect fun rememberReceiptPlatform(inbox: AppLaunchInbox): ReceiptPlatform

@Composable
internal expect fun rememberShortcutSyncService(): ShortcutSyncService
