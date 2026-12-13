# Expressive Pastel UI, Multi-Accent Themes & Micro-Delight (v1.5.2)

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** Multi-Accent Theme Engine, Tactile Wallet Cards, Reactive Mascot Companion, and Celebratory Motion
- **Version:** 1.5.2
- **Depends On:** [design system](../../design_system.md) (v1.5.2 update), [v1.5.1 Modular Dashboard Widgets](v1_5_1_modular_dashboard_widgets.md)\
- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`) — *Do not modify or add `iosMain`*
- **Architecture:** 100% Pure Compose Multiplatform (`Canvas`, `Vector`, `Animation` APIs) + Local SQLite Preferences (`commonMain`), Zero Third-Party Animation Bloat

---

## 1. Problem Statement & Design Goals

While BudgetBuddy's user flow, payday cycle logic, and modular widgets (`v1.0`–`v1.5.1`) are functionally complete, a single monochrome blue-indigo palette on flat white/gray surfaces can feel overly clinical, rigid, and "quiet" during everyday personal use—especially for users who enjoy expressive, colorful, companion-style finance apps such as **Ivy Wallet** and **Cashew**.

**v1.5.2** introduces a cohesive visual & emotional upgrade across **both Light Mode (Catppuccin Latte Warm)** and **Dark Mode (Catppuccin Mocha)** without altering the proven 5-slot navigation (`Home | Transaction | + | Reports | More`) or compromising `360.dp` mobile readability:

1. **Warm Canvas + 5 User-Selectable Pastel Accent Themes:** Replace cold off-white backgrounds with warm cream (`#FAF8F6`) in Light Mode and rich twilight (`#11111B`) in Dark Mode, paired with 5 Catppuccin pastel accent themes (*Rose Flamingo*, *Lilac Mauve*, *Warm Peach*, *Matcha Teal*, *Classic Periwinkle*).
2. **Tactile Colored Wallet Cards:** Transform plain wallet rows into mini debit/e-wallet cards with distinct brand/pastel gradients, subtle geometric patterns, and luminance-safe contrast text.
3. **Pastel Category Bubbles:** Give each category a colored squircle icon bubble across feeds, budgets, reports, and pickers.
4. **Reactive Mascot Companion & Celebratory Micro-Delight:** Bring the BudgetBuddy mascot from onboarding into the daily Home card & empty states with mood-aware expressions, rolling balance counters, tactile press feedback, and pure-Compose pastel confetti on financial wins.

---

## 2. Multi-Accent Theme Engine (`Light` & `Dark` Mode Compatible)

### 2.1 `AccentTheme` Registry (`commonMain`)
```kotlin
enum class AccentTheme(
    val key: String,
    val displayName: String,
    val swatchHexLight: String,
    val swatchHexDark: String
) {
    ROSE_FLAMINGO("rose_flamingo", "Rose Flamingo", "#D6336C", "#F5C2E7"),
    LILAC_MAUVE("lilac_mauve", "Lilac Mauve", "#7C3AED", "#CBA6F7"),
    WARM_PEACH("warm_peach", "Warm Peach", "#D9531E", "#FAB387"),
    MATCHA_TEAL("matcha_teal", "Matcha Teal", "#0F766E", "#94E2D5"),
    CLASSIC_PERIWINKLE("classic_periwinkle", "Classic Periwinkle", "#4F63D8", "#B4BEFE")
}
```

### 2.2 Persistence & Theme Resolution

- Persist `selected_accent_theme` (`String`, default `"classic_periwinkle"` for existing users; selectable during onboarding or anytime in `Settings -> Appearance`) alongside `theme_mode` (`SYSTEM`, `LIGHT`, `DARK`) in `app_settings`.
- `BudgetBuddyTheme(themeMode, accentTheme)` dynamically constructs both `LightColorScheme` and `DarkColorScheme` plus `ExtendedBudgetBuddyColors` (`heroGradientStart`, `heroGradientEnd`, `onHero`, `softShadowTint`, `confettiPalette`) so every screen, bottom sheet, and chart adapts immediately in both Light and Dark modes.

### 2.3 `Settings -> Appearance` Theme Picker UI

- Render a clean **`Theme Mode`** segmented pill (`System` | `Light` | `Dark`) above a horizontal/wrapped **`Accent Color`** palette selector.
- Each accent option renders a `48.dp` circular pastel swatch with a subtle border ring, animated checkmark badge when selected, and 1-line label (`"Rose Flamingo"`, `"Lilac Mauve"`, etc.) plus a live mini preview card showing how the Home Hero card looks in the active Light/Dark mode.

---

## 3. Tactile Colored Wallet Cards (`My Wallets` & Wallet Picker)

Upgrade `MyWalletsWidget` on `HomeScreen` and `WalletsScreen` from plain text rows to **Tactile Wallet Cards** inspired by physical bank/e-wallet cards:

### 3.1 Curated Indonesian Wallet Card Presets (`WalletCardStyle`)

v1.5.3 expands the wallet picker to 16 styles. The same catalog serves both themes.

| Family | Style | Gradient start | Gradient end | Ink |
| --- | --- | --- | --- | --- |
| Fresh Blues | Blu Tosca | `#74C7EC` | `#94E2D5` | `#11111B` |
| Fresh Blues | BCA Sapphire | `#7287FD` | `#89B4FA` | `#11111B` |
| Fresh Blues | BRI Cerulean | `#38BDF8` | `#818CF8` | `#11111B` |
| Fresh Blues | Mandiri Navy | `#1E3A8A` | `#2563EB` | `#FFFFFF` |
| Playful Pastels | Rose Quartz | `#F5C2E7` | `#F2CDCD` | `#11111B` |
| Playful Pastels | Sakura Blush | `#F38BA8` | `#FAB387` | `#11111B` |
| Playful Pastels | Lilac Lavender | `#CBA6F7` | `#B4BEFE` | `#11111B` |
| Playful Pastels | Peachy Sunset | `#FAB387` | `#F5C2E7` | `#11111B` |
| Nature & Warm | GoPay Matcha | `#A6E3A1` | `#94E2D5` | `#11111B` |
| Nature & Warm | Cash Warm Sand | `#F9E2AF` | `#FAB387` | `#11111B` |
| Nature & Warm | Jago Sunburst | `#FAB387` | `#CBA6F7` | `#11111B` |
| Nature & Warm | Pistachio Cream | `#CBE4B8` | `#94E2D5` | `#11111B` |
| Rich Velvet | OVO Royal Plum | `#7C3AED` | `#9333EA` | `#FFFFFF` |
| Rich Velvet | Berry Maroon | `#9F1239` | `#BE185D` | `#FFFFFF` |
| Rich Velvet | Emerald Forest | `#065F46` | `#0F766E` | `#FFFFFF` |
| Rich Velvet | Midnight Obsidian | `#2B2D42` | `#45475A` | `#FFFFFF` |

Wallet creation suggests a style from the name until the user picks one. Editing loads the wallet's saved or legacy resolved style. The picker has two horizontally scrolling rows with an offset accent ring, and the preview stays above the form. Existing style keys, including `gopay_mint`, `shopeepay_coral`, and `ovo_plum`, still resolve. Saving writes the selected style's starting hex to `color_key`.

### 3.2 Card Layout & Contrast Safety (`360.dp` Safe)

Home, the Wallets list, wallet details, and the wallet editor preview share the card palette and ornaments. The icon, title, balance, and drag handle use the same ink. The ornaments, badge, and action fills use 14% of that ink. The palette maintains 4.5:1 contrast through the gradient and overlays.
- **Dimensions on Home Strip:** `156.dp` width × `96.dp` height, `18.dp` corner radius, rendered inside a horizontal `LazyRow` with `12.dp` spacing.
- **Subtle Geometric Ornament:** Draw two translucent overlapping circles (`alpha = 0.14f`) in the top-right corner via `Modifier.drawBehind` (zero image asset overhead).
- The shared renderer applies a 1 dp theme-specific hairline. It adjusts gradient stops where the ornaments and tonal fills would lower contrast below 4.5:1.

---

## 4. Pastel Category Bubbles

### 4.1 Pastel Category Icon Bubbles

- Render every category icon inside a `40.dp × 40.dp` (`12.dp` radius) squircle container using `categoryColor.copy(alpha = 0.16f)` in Light Mode (`0.22f` in Dark Mode) and crisp `100%` tinted Phosphor icon (`20.dp`), ensuring rich visual variety across transaction feeds, budgets, and reports.

### 4.2 Existing transaction metadata

The audit removes spending tags from transaction entry, editing, feeds, and filters. Existing values remain in SQLite and survive edits to expense transactions.

---

## 5. Reactive Mascot Companion & Celebratory Micro-Delight

### 5.1 Reactive BudgetBuddy Mascot (`MascotCompanionBadge`)

Extend the vector mascot introduced in v1.3.1 onboarding into a reusable `48.dp`–`56.dp` Compose vector/canvas component with **4 mood states** that work seamlessly in both Light and Dark modes:
1. **`HAPPY_RELAXED`:** Shown on the Home Hero card when `todaySpending <= dailySafeToSpend` and cycle pacing is on track.
2. **`CAREFUL_SAVING`:** Shown when `todaySpending > dailySafeToSpend` or remaining daily safe-to-spend drops below `25%` of initial daily allowance (accompanied by gentle, non-judgmental microcopy).
3. **`CELEBRATING`:** Shown when logging `INCOME` (e.g., payday!), paying off a Credit/PayLater balance, or completing `100%` of a `Savings Goal`.
4. **`COZY_RESTING`:** Shown on empty states (e.g., `"Belum ada pengeluaran hari ini—dompet masih istirahat 🌿"`).

### 5.2 Pure-Compose Celebratory Confetti & Tactile Motion

- **`PastelConfettiOverlay` (`commonMain` Compose `Canvas`):**
  - Renders 28–36 lightweight pastel geometric confetti pieces (circles, rounded pills, tiny stars in Catppuccin `Pink`, `Peach`, `Yellow`, `Green`, `Mauve`, `Teal`) falling smoothly over `1200ms` with gentle horizontal sway and alpha fade-out.
  - Triggered non-blockingly (`pointerInput` passthrough so UI remains immediately tappable) when:
    - User logs a new `INCOME` transaction, OR
    - A `Savings Pocket` reaches `>= 100%` of its `target_idr`, OR
    - User settles/pays off a `Credit & PayLater` balance to `Rp 0`.
- **Animated Rolling Balance (`AnimatedRupiahText`):**
  - Uses `animateIntAsState` / `animateFloatAsState` (`320ms`, `FastOutSlowInEasing`) when hero wallet or Safe-to-Spend balances update, preserving `tabular-nums` and auto font-size step-down (`30.sp` → `24.sp` → `20.sp`).
- **Tactile Card Press (`Modifier.tactileCardPress()`):**
  - Subtle spring scale (`1.0f` → `0.98f` on press) on interactive cards and quick-add template chips.

---

## 6. Automated Verification (`commonTest` & Multi-Platform Build)

1. **Version & Theme Persistence Test:** Verify `AppInfo.VERSION_NAME == "1.5.3"`, verify all 5 `AccentTheme` presets resolve distinct Light & Dark color schemes, and verify `selected_accent_theme` persists across repository restarts.
2. **Wallet Card Contrast & Preset Mapping Test:** Verify all 16 `WalletCardStyle` presets return valid luminance-safe foreground text colors (`WCAG contrast >= 4.5:1`) in both Light and Dark modes.
3. **Mascot Mood Resolver & Spending Tag Migration Test:** Verify `MascotMoodResolver` selects `HAPPY_RELAXED`, `CAREFUL_SAVING`, `CELEBRATING`, and `COZY_RESTING` accurately from cycle metrics, and verify non-destructive `spending_tag` persistence on `transactions`.
4. **Multi-Platform Build Verification:** Compile `commonMain`, `androidMain`, `jvmMain`, and `wasmJsMain`/`jsMain` and run `./gradlew testDebugUnitTest` / `jvmTest` with zero regressions.
