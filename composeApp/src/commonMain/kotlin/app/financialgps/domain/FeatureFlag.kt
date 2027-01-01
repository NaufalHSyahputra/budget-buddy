package app.financialgps.domain

import kotlinx.coroutines.flow.StateFlow

enum class FeatureFlag(
    val key: String,
    val defaultEnabled: Boolean,
    val title: String,
    val description: String,
    private val workspaceDefault: Boolean = defaultEnabled,
    internal val legacyEnabled: Boolean = true,
) {
    INVESTMENTS(
        "feature_investments_enabled", false, "Investments",
        "Manage time deposits, gold, and other holdings.", workspaceDefault = true, legacyEnabled = false,
    ),
    OCR("feature_ocr_enabled", true, "Scan receipts", "Review transactions from receipts."),
    SYNC("feature_sync_enabled", false, "Sync on this device", "Pause or resume data exchange for your configured Turso connection."),
    WIDGETS("feature_widgets_enabled", true, "Home screen widgets", "Use BudgetBuddy shortcuts on the launcher."),
    BUDGETS("feature_budgets_enabled", true, "Budgets", "Manage category limits and added budgets."),
    DEBT("feature_debt_enabled", true, "Debt management", "Track money borrowed and lent."),
    SAVINGS("feature_savings_enabled", true, "Savings goals", "Manage savings pockets and targets."),
    RECURRING("feature_recurring_enabled", true, "Recurring transactions", "Manage scheduled entries."),
    REPORTS("feature_reports_enabled", true, "Reports", "Review spending and financial position."),
    MERCHANTS("feature_merchants_enabled", false, "Merchant management", "Review merchant names and aliases.", true),
    ASSISTANT("feature_assistant_enabled", true, "Financial assistant", "Ask about your ledger and review proposals."),
    QWEN("feature_qwen_enabled", false, "Local Qwen", "Suggestions require a bundled runtime and a downloaded pack."),
    NOTIFICATIONS("feature_notification_capture_enabled", false, "Notification automation", "Capture from authorized apps."),
    VOICE("feature_voice_enabled", false, "Voice input", "Draft transactions from speech.", true),
    URI_AUTOMATION("feature_uri_automation_enabled", false, "URI automation", "Accept supported automation links.", true),
    WHISPER("feature_whisper_enabled", false, "Local Whisper", "Transcription requires a bundled runtime and a downloaded pack."),
    INTELLIGENCE("feature_intelligence_enabled", false, "Financial intelligence", "Review insights and briefings.", true),
    TIMELINE("feature_timeline_enabled", false, "Financial timeline", "Review posted and planned activity.", true),
    INBOX("feature_inbox_enabled", false, "Draft inbox", "Browse captured drafts and review them before saving.", true),
    PAYDAY("feature_payday_cycle_enabled", true, "Payday cycle", "Set a payday and weekend rule for reporting periods."),
    SAFE_TO_SPEND("feature_safe_to_spend_enabled", true, "Daily Safe-to-Spend", "Estimate daily spending using available cash or a compatible budget."),
    TEMPLATES("feature_templates_enabled", true, "Pinned Templates", "Reuse saved details for frequent transactions."),
    AUTO_CATEGORIZE("feature_auto_categorize_enabled", true, "Auto-categorize", "Apply and manage transaction rules and suggestions."),
    STATEMENT_IMPORT("feature_statement_import_enabled", false, "Bank statement import", "Review entries from bank statements.", true),

    SMART_CARD_SCAN(
        "feature_smart_card_scan_enabled", false, "Smart Card scanning",
        "Open a foreground NFC scan from Wallets. Card profiles need a verified read-only adapter.",
        legacyEnabled = false,
    ),

    SMART_CARD_REVIEW(
        "feature_smart_card_review_enabled", false, "Card balance review",
        "Compare an observed card balance with its wallet. Review can run without NFC.",
        legacyEnabled = false,
    ),

    ;

    internal fun recommended(platform: FeaturePlatform): Boolean =
        if (platform == FeaturePlatform.DESKTOP || platform == FeaturePlatform.WEB) workspaceDefault else defaultEnabled
}

internal enum class FeatureAvailability { DISABLED, SETUP_REQUIRED, READY, UNAVAILABLE }

internal fun featureAvailability(
    desired: Boolean, supported: Boolean, setupComplete: Boolean = true,
): FeatureAvailability = when {
    !supported -> FeatureAvailability.UNAVAILABLE
    !desired -> FeatureAvailability.DISABLED
    !setupComplete -> FeatureAvailability.SETUP_REQUIRED
    else -> FeatureAvailability.READY
}

internal val automationFeatures = setOf(
    FeatureFlag.NOTIFICATIONS, FeatureFlag.INBOX, FeatureFlag.ASSISTANT, FeatureFlag.VOICE,
    FeatureFlag.QWEN, FeatureFlag.WHISPER, FeatureFlag.URI_AUTOMATION, FeatureFlag.STATEMENT_IMPORT,
)

internal enum class FeaturePlatform {
    ANDROID, DESKTOP, WEB, IOS;

    fun supports(flag: FeatureFlag): Boolean = when (flag) {
        FeatureFlag.WIDGETS, FeatureFlag.NOTIFICATIONS, FeatureFlag.SMART_CARD_SCAN -> this == ANDROID
        FeatureFlag.QWEN, FeatureFlag.WHISPER -> this == ANDROID || this == DESKTOP
        FeatureFlag.OCR, FeatureFlag.SYNC, FeatureFlag.VOICE, FeatureFlag.URI_AUTOMATION,
        FeatureFlag.STATEMENT_IMPORT, FeatureFlag.SMART_CARD_REVIEW -> this != IOS
        else -> true
    }
}

internal interface FeatureDisableGuard {
    fun hasActiveData(): Boolean
    val warning: String
}

internal interface FeatureFlagManager {
    val flagsState: StateFlow<Map<FeatureFlag, Boolean>>
    fun observe(flag: FeatureFlag): StateFlow<Boolean>
    fun isEnabled(flag: FeatureFlag): Boolean
    fun supports(flag: FeatureFlag): Boolean
    fun recommendedDefaults(): Map<FeatureFlag, Boolean>
    fun disableWarning(flag: FeatureFlag): String?
    suspend fun setEnabled(flag: FeatureFlag, enabled: Boolean)
    suspend fun applyRecommendedDefaults()
}
