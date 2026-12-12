# Feature Spec (v2.0.0): Voice-to-Transaction Input (Dual-Path STT)

**Module:** `SpeechToTextEngine` (`expect`/`actual`), Spoken IDR Normalizer & Voice Overlay UI  
**Target Release:** v2.0.0  
**Depends On:** v1.4.0 (5-Tab Bottom Navigation FAB), v1.5.0 (Savings Pockets), v1.5.2 (Catppuccin Theme Tokens), v1.7.0 (Desktop/Web Command Palette & Keyboard Shortcuts), v1.7.3 (Active Non-Archived `wallets`), v1.8.0 (Unified `budgetbuddy://` Deep-Link Router), v1.8.1 (Smart Transaction Rules Engine)  
**Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`)  
**Architecture:** Dual-Path STT (`System / Web Speech` Default 0 MB + Optional `whisper.cpp` Offline Pack on Android/Desktop) $ightarrow$ Tier 1 Rules (v1.8.1) & Tier 2 Local SLM Tool-Calling

---

## 1. Overview & User-Selectable Dual-Path Architecture

To let users log **Expense**, **Income**, **Transfer** (with automatic admin fees), **Borrow/Lend**, and **Savings Pocket Top-Ups** hands-free in seconds, **BudgetBuddy v2.0.0** provides a **user-selectable dual-path Speech-to-Text (STT)** engine behind a unified `commonMain` interface:

| Capability | Path A: System / Web Speech (Default) | Path B: Local Whisper (Optional Offline Pack) |
| :--- | :--- | :--- |
| **Native Engine** | Android `SpeechRecognizer` (`id-ID` + `en-US`) & Web `SpeechRecognition` API | `whisper.cpp` (`whisper-base` / `tiny` quantized `Q5_0`) via JNI on `androidMain` & `jvmMain` |
| **App Footprint** | **0 MB** (uses OS / browser speech services) | **~55–75 MB** (user-downloaded via `More -> Automation & Organization -> Automation & AI`) |
| **Transcription Mode** | Real-time word-by-word streaming (`PartialTranscript`) | Fast post-recording batch inference (`~0.5–1.0 s` after speech ends) |
| **Privacy & Offline** | On-device on Android 12+ (when offline pack installed); OS/browser-managed otherwise | **100% air-gapped on-device** across Android & Desktop |
| **Domain Vocabulary** | Standard OS Indonesian/English dictionary | Custom `initial_prompt` seeded with user's active non-archived `Wallet`, `Category` & `Savings Pocket` names (`is_archived = 0 AND deleted_at_epoch IS NULL`) + Indonesian finance terms (`QRIS`, `BI-FAST`, `admin`, `talangan`, `nabung`) |

### 1.1 Runtime Selection & Graceful Fallback
* Users on Android and Desktop switch between **`System Speech (Default)`** and **`Local Whisper (100% Offline)`** in `More -> Automation & Organization -> Automation & AI -> Voice Input` (and `Settings` on Desktop/Web; Web defaults automatically to `Web Speech API` when available).
* Selecting **Local Whisper** when the model binary is not yet downloaded reveals an inline download card (file size, Wi-Fi recommendation, progress bar, SHA-256 verification, and delete button).
* **Graceful Fallback:** If `Local Whisper` is selected but the model file is missing, corrupted, or device free RAM is `< 600 MB`, `SpeechToTextEngine` automatically falls back to `System Speech` with a subtle status caption so voice logging never fails.

---

## 2. Database & Settings Extensions (`app_settings`)

* `voice_stt_engine` (`TEXT NOT NULL DEFAULT 'SYSTEM'`): `'SYSTEM'` or `'WHISPER_LOCAL'`.
* `voice_auto_stop_silence_ms` (`INTEGER NOT NULL DEFAULT 1500`): Silence duration (`ms`) before automatically stopping capture (`1000–3000 ms`).
* `voice_auto_confirm_single` (`INTEGER NOT NULL DEFAULT 0`): `0` = show pre-filled transaction confirmation sheet/dialog (default); `1` = auto-post high-confidence (`>= 0.90`) single transactions directly to the ledger (subject to `automation_auto_post_max_amount_idr` and stamping `updated_hlc` for v1.8.0 sync).

---

## 3. Spoken Indonesian Number & Slang Normalizer (`commonMain`)

Before passing the final transcript to **Tier 1 Deterministic Rules** (`feature_spec_v2_0_staging_inbox_deterministic_rule_engine.md`, including **v1.8.1 Smart Transaction Rules**) and **Tier 2 Local SLM Tool-Calling** (`feature_spec_v2_0_local_ai_tool_calling_engine.md`), a deterministic normalizer converts colloquial Indonesian spoken numbers into exact `Long` IDR strings:

1. **Standard Spoken Multipliers:**
   * `"dua puluh lima ribu"` / `"25 rebu"` $ightarrow$ `25000`
   * `"satu setengah juta"` / `"1,5 juta"` $ightarrow$ `1500000`
   * `"dua setengah"` (in admin-fee context, e.g., `"admin dua setengah"`) $ightarrow$ `2500`
2. **Colloquial Indonesian Slang:**
   * `"ceban"` $ightarrow$ `10000`, `"noceng"` $ightarrow$ `2000`, `"goceng"` $ightarrow$ `5000`, `"seceng"` $ightarrow$ `1000`, `"gocap"` $ightarrow$ `50000`, `"cepek"` $ightarrow$ `100000`.
3. **Multi-Transaction Utterances:**
   * If a user speaks multiple expenses in one sentence (e.g., *"Beli kopi 25 ribu pakai GoPay sama bayar parkir 2 ribu tunai"*), the SLM tool-calling orchestrator emits two `create_expense_draft` tool calls, routing both items into the **Staging Inbox** for 1-tap batch confirmation.

---

## 4. UX Entry Points & Theme-Adaptive Voice Overlay Flow

### 4.1 Multi-Platform 1-Tap & Keyboard Triggers
1. **Long-Press Center `+` (FAB on Mobile):** Holding the center `+` button in the 5-tab navigation bar from any main screen (`Home`, `Transaction`, `Reports`, `Budgets`, `More`) triggers haptic feedback and opens the **Voice Input Overlay** immediately.
2. **Command Palette & Keyboard Shortcut (`Desktop` & `Web`):** Accessible via Command Palette (`"Voice Transaction Entry"`) or keyboard shortcut (`Ctrl/Cmd + Shift + V`) without touching the mouse.
3. **Mic Icon in `New Transaction` (Step 1):** Compact circular mic button beside the `New Transaction` header title.
4. **External URI Shortcut (`budgetbuddy://voice`):** Supported by `feature_spec_v2_0_uri_based_automation_protocol.md` so Android Quick Settings Tiles, Home Screen widgets, or Desktop shortcuts can launch voice capture directly.

### 4.2 Voice Input Overlay Sheet / Dialog (Catppuccin Theme-Compliant)
* **Header:** Title `"Voice Entry"`, active engine pill badge (`"System STT"` or `"Whisper Offline"`), and circular `"X"` close button.
* **Live Waveform & Transcript Card:**
  * Animated audio amplitude bars styled with `MaterialTheme.colorScheme.primary` (adapting automatically to all 5 Catppuccin Latte & Mocha accent themes).
  * Live streaming text (for `System / Web Speech`) or `"Listening... speak your transaction"` prompt (for `Local Whisper`).
  * Rotating Indonesian example hint below (e.g., *"Try: 'Transfer 500 ribu dari BCA ke GoPay admin seribu'"*).
* **Auto-Stop & Controls:** Automatically stops after `1.5 seconds` of silence (or manual tap / `Space` / `Enter` on the central **Stop / Done** button), displays a brief `"Understanding transaction..."` state (`< 1s`), and transitions directly into the pre-filled **New Transaction Confirmation Sheet** (or **Staging Inbox** for multi-transaction utterances).

---

## 5. Runtime Permissions & Privacy Guardrails

* **Permissions:** Requests `RECORD_AUDIO` on Android (and standard browser/OS microphone permission on Desktop/Web) only when the user first invokes voice input—never during initial onboarding.
* **Zero Raw Audio Persistence:** PCM audio buffers are held strictly in memory during capture and discarded immediately once transcription completes; raw audio files are never saved to disk or uploaded externally.
