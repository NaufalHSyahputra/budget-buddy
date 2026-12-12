# Coin-Free Reactive Mascot Companion & Expressive Empty States (v1.7.2)

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** Pure Compose `Canvas` Coin-Free Mascot Renderer, 5-Mood Expression System (`CURIOUS_SEARCHING` added), Context-Aware Casual Empty States (`MascotEmptyState`), & Interactive Micro-Tap Speech Bubbles
- **Version:** `1.7.2`
- **Depends On:** [v1.7.1 Grouped More Hub & Unified Settings](v1_7_1_grouped_more_hub.md), [v1.7.0 Desktop & Web Workspace](v1_7_0_desktop_web_keyboard.md), [design system](../../design_system.md)
- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`) — *Do not modify or add `iosMain`*
- **Architecture:** 100% Pure Compose `Canvas` Vector Drawing (`commonMain`), Zero External Animation/Lottie Dependencies, Adaptive Layout Parity

## 1. Release Goals & Design Direction (`v1.7.2`)

Build upon the `v1.5.2` *Reactive Mascot Companion* with four targeted refinements that make the bear mascot cleaner, more expressive, and more useful across every empty state in the app:

1. **Coin-Free Silhouette:** Remove the gold coin prop held in front of the bear mascot across all poses and sizes so the silhouette, paws, and facial expressions read crisply even at `28.dp`–`36.dp`.

2. **New `CURIOUS_SEARCHING` Expression:** Add a 5th mascot mood specifically for zero-result search and filter states.

3. **Context-Aware Casual English Empty States (`MascotEmptyState`):** Replace generic empty states across all major screens with tailored mascot expressions, casual non-accounting English headlines/copy, and clear primary action buttons.

4. **Interactive Micro-Tap Speech Bubbles:** Tapping the mascot on `Home` (Safe-to-Spend hero card) or `About` triggers a gentle spring bounce and a friendly, context-aware speech bubble.

## 2. Application Version Bump (`1.7.2`) — Standing Release Rule

Synchronize the version string and build numbers across every module and manifest:

1. **`commonMain`:** Update `AppInfo.VERSION_NAME = "1.7.2"` and increment `AppInfo.VERSION_CODE` (`+1`). Ensure `About` displays `"Version ${AppInfo.VERSION_NAME}"` (`Version 1.7.2`).

2. **Gradle (`gradle/libs.versions.toml` / `composeApp/build.gradle.kts`):** Update Android `versionName = "1.7.2"`, increment `versionCode` (`+1`), and update Desktop `nativeDistributions { packageVersion = "1.7.2" }`.

3. **Web PWA (`wasmJsMain` / `jsMain`):** Update `"version": "1.7.2"` in `manifest.json` (and `package.json` if present).

## 3. Coin-Free Reactive Mascot Renderer (`BudgetBuddyMascot`)

### 3.1 Removal of the Coin Prop

* Remove all coin circle, rim stroke, inner shine, and currency emblem drawing instructions from `BudgetBuddyMascot` (`commonMain`).

* Reposition the bear's paws cleanly per mood so the chest and face remain unobstructed at all sizes (`28.dp` avatar up to `84.dp` empty-state illustration).

### 3.2 Five Mascot Moods (`MascotMood`)

1. **`HAPPY_RELAXED`:** Warm curved smile, relaxed open eyes, soft cheek blush tinted by the active `AccentTheme` (`Rose`, `Lilac`, `Warm`, `Matcha`, `Classic`), and a friendly raised wave paw.

2. **`CAREFUL_SAVING`:** Thoughtful furrowed brows, focused eyes, small attentive mouth, and both paws tucked neatly together.

3. **`CELEBRATING`:** Joyful closed-arc happy eyes (`^ ^`), wide open smile, vibrant cheek blush, and both paws raised in cheer.

4. **`COZY_RESTING`:** Peaceful closed resting eyes, gentle contented smile, slightly tilted head, and relaxed resting paws.

5. **`CURIOUS_SEARCHING` *(New in v1.7.2)*:** Wide curious eyes looking slightly sideways, raised brow, and one paw held up over the forehead in a playful "peeking / searching" gesture.

### 3.3 Theme Color Harmonization

* Derive cheek blush, inner-ear highlight, and subtle scarf/collar accent colors dynamically from the active `AccentTheme` palette in both **Catppuccin Latte (Light)** and **Catppuccin Mocha (Dark)** so the mascot blends naturally into any user theme.

## 4. Context-Aware Casual Empty States (`MascotEmptyState`)

Create a reusable `MascotEmptyState` composable in `commonMain` (`76.dp` mascot illustration, bold headline, 2-line casual subtitle, and optional primary CTA button) and wire it across all empty screen states using warm, casual, jargon-free English:

| Screen / Empty Condition | `MascotMood` | Casual Headline | Casual Subtitle | Primary CTA Button |
| ----- | ----- | ----- | ----- | ----- |
| **`Transactions`** *(No transactions logged in cycle)* | `COZY_RESTING` | **Your wallet is taking a breather** | Nothing logged in this cycle yet. Add your first expense or income whenever you're ready. | `+ Add Transaction` |
| **`Transactions`** *(Search / filter returns 0 matches)* | `CURIOUS_SEARCHING` | **Nothing turned up here** | No transactions match your current search or filters. Try tweaking them a bit. | `Reset Filters` |
| **`Wallets`** *(No wallets created)* | `HAPPY_RELAXED` | **Where do you keep your money?** | Add your bank account, e-wallet, or cash stash to start keeping track of your balance. | `+ Add Wallet` |
| **`Budgets`** *(No budgets configured)* | `CAREFUL_SAVING` | **Give your spending a comfy limit** | Set simple monthly limits for food, bills, or shopping so payday never feels too far away. | `+ Create Budget` |
| **`Borrow & Lend`** *(`0 open` entries)* | `CELEBRATING` | **All squared up!** | Nobody owes you money, and you don't owe anyone either. Enjoy the peace of mind. | `+ Record Entry` |
| **`Credit & PayLater`** *(`0` active cards/facilities)* | `CELEBRATING` | **Zero bills hanging over you** | No active credit card balances or installments right now. Nice and clean! | `+ Add Card / PayLater` |
| **`Recurring`** *(No recurring schedules)* | `COZY_RESTING` | **Never get surprised by a bill again** | Add your subscriptions or monthly bills here so you always know what's coming up. | `+ Add Recurring` |
| **`Auto-Categorize Rules`** *(No rules defined)* | `COZY_RESTING` | **Let the app do the busywork** | Set up a few keyword rules once, and future transactions will sort themselves automatically. | `+ Add Rule` |
| **`Savings & Investments`** *(No pockets or assets)* | `HAPPY_RELAXED` | **A little saved goes a long way** | Create a savings pocket or log an investment to watch your stash grow over time. | `+ Add Savings` |
| **`Pinned Templates`** *(No pinned templates)* | `HAPPY_RELAXED` | **One-tap shortcuts live here** | Pin your daily coffee, commute, or lunch so logging takes just a second. | `+ Add Template` |

## 5. Interactive Micro-Tap Speech Bubbles & Widescreen Discipline

### 5.1 Micro-Tap Speech Bubble (`Home` & `About`)

* Tapping or clicking the mascot on the **`Home` Safe-to-Spend card** or the **`About` card** triggers:

  1. A gentle spring scale bounce (`1.0f -> 1.12f -> 1.0f`).

  2. A dismissible floating speech bubble (`12.dp` radius, `1.dp` hairline `outlineVariant` border, auto-dismisses after `4 seconds` or on outside tap) displaying casual mood-matched copy:

     * **`HAPPY_RELAXED` (Home):** `"You're pacing nicely! Plenty of wiggle room left until payday."`

     * **`CAREFUL_SAVING` (Home):** `"Heads up—spending is running a little hot this cycle."`

     * **`CELEBRATING` (Home / Milestone):** `"Awesome! Another money win in the books."`

     * **`COZY_RESTING` (About):** `"100% offline & private. Your money stays right on this device."`

### 5.2 Desktop & Web Visual Discipline (`>= 600.dp`)

* To preserve the crisp *Structured Finance Manager* aesthetic on widescreen viewports (`Medium` & `Expanded`), render the mascot **only** in:

  1. The `32.dp` status avatar inside the `Home` Safe-to-Spend KPI card.

  2. The `76.dp` centered illustration inside `MascotEmptyState` (and `About`).

* Never render the mascot inside data table rows, navigation sidebars, or modal form headers.

* Ensure `PastelConfettiOverlay` triggers **only** on explicit user-initiated milestone actions (logging an `INCOME`, reaching 100% of a `Savings Goal`, or paying off a debt/bill)—never during background `AUTO_RECORD` or background sync pulls.

## 6. Verification (`commonTest` & Multi-Platform Build)

1. **Unit Tests (`commonTest`):**

   * Assert `AppInfo.VERSION_NAME == "1.7.2"`.

   * Verify all 5 `MascotMood` enum states (`HAPPY_RELAXED`, `CAREFUL_SAVING`, `CELEBRATING`, `COZY_RESTING`, `CURIOUS_SEARCHING`) and their corresponding micro-tap speech bubble strings.

   * Verify `MascotEmptyState` copy resolver returns the expected mood, headline, subtitle, and CTA label for each screen context (including distinguishing empty `Transactions` vs. empty filtered `Transactions`).

2. **Multi-Platform Build & Regression Check:**

   * Compile `commonMain`, `androidMain`, `jvmMain`, and `wasmJsMain`/`jsMain` and run `./gradlew testDebugUnitTest` / `jvmTest` to confirm zero build or test regressions.
