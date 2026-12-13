# Onboarding (v1.3.1)

[Docs index](../../INDEX.md) · [Core specs](../../INDEX.md#core-specs)

BudgetBuddy opens Home when `app_settings.onboarding_completed` is true and at least one wallet exists. Otherwise it opens Welcome. Resetting all data returns the user to Welcome. Pending shortcuts and shared receipts wait until both readiness checks pass, then resume after Home opens.

The shared Compose layout is in [`OnboardingFlow.kt`](../../../composeApp/src/commonMain/kotlin/app/financialgps/ui/onboarding/OnboardingFlow.kt).

## Step 1 of 3 — Welcome

Show the BudgetBuddy mascot with “Welcome to BudgetBuddy” and “Your friendly offline money companion.” The single highlights card covers Daily Safe-to-Spend, Wallets & Split Bills, and Private & Smart. The theme control previews System, Light, or Dark. **Get Started** opens Wallets.

**Restore from backup** opens the platform picker for a `.db` or `.sqlite` file. The app checks that the backup is compatible and contains at least one wallet before replacing the database and opening Home. A failed restore leaves the live database intact and shows an inline error.

## Step 2 of 3 — Wallets

Cash is preselected on a fresh setup. The other shortcuts are BCA, Mandiri, BNI, BRI, SeaBank, Jago, blu, GoPay, OVO, DANA, and ShopeePay. Bank and e-wallet shortcuts add their account group, icon, and institution accent. **Custom Wallet** opens a name field and **Add** action. Custom wallets start in Cash with the wallet icon and a randomly chosen preset color, preferring colors still available.

Selected wallets have an optional whole-Rupiah starting balance. An empty balance saves as zero. Names must be unique, ignoring case and surrounding whitespace. The selected list offers a remove action when it contains more than one wallet. Shortcuts can also be toggled off. **Continue** requires at least one selected wallet.

## Step 3 of 3 — Payday

Day 25 is selected by default. **1st of month (Flexible)**, **25th**, and **28th** offer quick selection. The seven-column grid covers 1–31 with 44 dp day buttons. The first-cycle preview updates using the payday engine, including short-month clamping. Exact Date is the weekend rule for a fresh database. Users can adjust it in **More → Financial Cycle**.

Back is available on Steps 2 and 3. In-session selections stay in place when going back. Closing the app before saving discards the draft.

## Save and resume

**Start Tracking** commits the selected wallets, any nonzero opening-balance ledger entries, the category seed, the selected theme and payday (`app_settings.payday_day`), and `onboarding_completed = true` in one SQLite transaction. Opening-balance entries use the hidden **Initial Balance** category. A failed commit leaves the database as it was before the attempt so the user can retry. Budget setup remains in the Budgets module.

The [starter categories](categories.md#32-starter-categories) are installed automatically. Seeding preserves existing category records and recognizes the legacy Transport & Parking and Admin & Bank Fees names.
