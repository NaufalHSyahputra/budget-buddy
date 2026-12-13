# Financial regression datasets

All fixtures use synthetic records and controlled clocks. No user database or live finance service is required.

- `FinancialRegressionDatasetTest` posts salary, freelance income, a refund, transfers and fees, split and ordinary expenses, credit spending and payment, an installment purchase and payment, borrowing and repayment, savings, and a fixed deposit across two months. It checks exact IDR amounts across Reports, intelligence, the assistant, budget rollover, and current and reconstructed balances. The savings goal checks the timeline's remaining amount.
- `IntelligenceStoreTest` covers old budget evidence, merchant conflicts, stale and concurrent confirmations, archived subscription wallets, local personalization, timezone deduplication, ledger revisions, and the schema 16 restore path.
- `SubscriptionEvaluationTest` labels 15 positive, negative and ambiguous examples. The set covers calendar shifts, February and leap years, duplicates, mixed wallets, price changes, discounts, inactive history and an existing schedule. Three annual observations fall outside the one-year lookback, so the annual case expects no candidate.
- `AutomationStoreTest`, `AddedBudgetInstallmentStoreTest`, and `SQLiteSyncTest` cover duplicate capture, statement replay, idempotent posting, installments and fees, offline concurrent edits, encrypted rows, and tombstones. The new sync test verifies that merchant data and preferences stay local, accepted schedules sync normally, and deleting remote evidence invalidates the receiving device's overview.
- `FinancialChatEngineTest` uses a deterministic model stub for grounding and a real local ledger for proposal confirmation across coroutine cancellation.

```bash
./gradlew :composeApp:jvmTest --max-workers=1 --console=plain
```

Subscription corpus baseline was 6 true positives, 0 false positives, 8 true negatives and 1 false negative. Precision was 1.00, recall 0.857 and F1 0.923. Candidate counts are 7, 0, 8 and 0, with precision, recall and F1 each 1.00. These are labeled-fixture results. The positive change covers a monthly payment with a short calendar shift. Different wallets in one merchant history, overlapping payments, large price jumps, and sparse annual history can remain ambiguous.

## Android Draft Inbox semantics

On a disposable Android installation, create a synthetic wallet and category with the labels below. Stage a synthetic expense against them and open Draft Inbox. Run the check at 390 dp and 150% font scale.

```bash
python3 scripts/verify-android-draft-privacy.py --serial emulator-5566 \
  --label 'Private Wallet Rp 91.234' --label 'Private Category Rp 98.765' --label 'Rp 12.345'
```

The check verifies that the unmasked tree contains the three fixture labels. It then verifies that masking removes them while keeping confirmation, reveal, and the “Amount hidden” description available.
