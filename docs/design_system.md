---
name: "BudgetBuddy — Warm Catppuccin Pastel & Tactile Delight"
description: "Expressive, warm Catppuccin-inspired personal finance design system (Light Latte & Dark Mocha) with 5 user-selectable pastel accent themes, tactile colored wallet cards, reactive mascot delight, and tabular IDR typography."
---

# BudgetBuddy design system

[Docs index](INDEX.md) · [Compose theme](../composeApp/src/commonMain/kotlin/app/financialgps/ui/theme/BudgetBuddyTheme.kt)

## Overview

**BudgetBuddy** is a local-first, privacy-focused personal finance app tailored for Indonesian daily spending, multi-wallet ecosystems, and payday-anchored budgeting. Building on the warm neutrality of **Catppuccin Latte (Light)** and **Catppuccin Mocha (Dark)**, the design system pairs a cozy warm cream canvas (`#FAF8F6` in Light; `#11111B` in Dark) with user-selectable **Pastel Accent Themes**, tactile colored wallet cards, pastel category icon bubbles, and gentle micro-delights (rolling counters, celebratory confetti, and reactive mascot expressions). Use tabular numerals for whole-rupiah amounts, formatted as `Rp 14.850.000`.

- **Brand Personality:** Warm, encouraging, playful yet trustworthy—never clinical or sterile.
- **Target Audience:** Indonesian mobile-first users (men and women alike) managing cash, digital bank pockets (Blu, Jago, SeaBank), e-wallets (GoPay, OVO, DANA, ShopeePay), PayLater, savings, and gold offline.
- **Design Style:** Ivy Wallet / Cashew-inspired tactile pastel cards (`18.dp`–`24.dp` radius), warm tinted surfaces, high-contrast auto-paired card typography, generous touch targets (minimum `44.dp × 44.dp`), and subtle glassmorphism on the 5-slot bottom navigation bar.

## Colors & Multi-Accent Theme System

To prevent the interface from feeling monochromatic or sterile, BudgetBuddy supports **Theme Mode** (`System`, `Light`, `Dark`) combined with **5 Curated Catppuccin Pastel Accent Themes** configurable under **Appearance & Theme** in More or Settings.

### 1. Base Surfaces & Semantic Tokens (Light vs. Dark)

- **Light Mode (Catppuccin Latte Warm):** Warm cream-ivory canvas (`#FAF8F6`) replaces stark clinical gray, paired with elevated ivory-white cards (`#FFFFFF`), soft warm outlines (`#E6E1DA`), and deep charcoal text (`#383A4E`).
- **Dark Mode (Catppuccin Mocha):** Deep velvety twilight canvas (`#11111B` Crust / `#181825` Mantle) paired with `#1E1E2E` Base cards, subtle `#313244` Surface0 hairline borders, and soft moonlight text (`#CDD6F4`).

```yaml
colors:
  light:
    surface: "#FAF8F6"
    on-surface: "#383A4E"
    surface-container: "#FFFFFF"
    surface-container-low: "#F3EFEA"
    surface-container-high: "#EAE4DC"
    on-surface-variant: "#6C6F85"
    outline: "#E6E1DA"
    outline-variant: "#EFECE6"
    success: "#40A02B"
    success-container: "#E4F5E0"
    on-success-container: "#1B570E"
    warning: "#DF8E1D"
    warning-container: "#FFF0D9"
    on-warning-container: "#683F00"
    error: "#D20F39"
    error-container: "#FFE8EC"
    on-error-container: "#8F001E"
    transfer: "#1E66F5"
    transfer-container: "#E6EFFF"
    on-transfer-container: "#124299"

  dark:
    surface: "#11111B"
    on-surface: "#CDD6F4"
    surface-container: "#1E1E2E"
    surface-container-low: "#181825"
    surface-container-high: "#313244"
    on-surface-variant: "#A6ADC8"
    outline: "#313244"
    outline-variant: "#262637"
    success: "#A6E3A1"
    success-container: "#1E3326"
    on-success-container: "#A6E3A1"
    warning: "#F9E2AF"
    warning-container: "#362E1E"
    on-warning-container: "#F9E2AF"
    error: "#F38BA8"
    error-container: "#381E28"
    on-error-container: "#F38BA8"
    transfer: "#89B4FA"
    transfer-container: "#1E2942"
    on-transfer-container: "#89B4FA"
```

### 2. Five Preset Pastel Accent Themes (`AccentTheme`)

Each accent theme defines `primary` (high-contrast buttons/CTA), `heroGradientStart` / `heroGradientEnd` (soft pastel wash for the Home Hero Safe-to-Spend card), and `onHero` (auto-paired readable text color). Light action colors are darkened where needed for 4.5:1 contrast on warm surfaces:

```yaml
accent_themes:
  rose_flamingo:
    label: "Rose Flamingo"
    light:
      primary: "#D6336C"
      on-primary: "#FFFFFF"
      primary-container: "#FFE3EC"
      on-primary-container: "#7A1038"
      hero-start: "#FFE5EE"
      hero-end: "#FFF2E6"
      on-hero: "#38222C"
    dark:
      primary: "#F5C2E7"
      on-primary: "#1E1E2E"
      primary-container: "#3B2436"
      on-primary-container: "#F5C2E7"
      hero-start: "#342030"
      hero-end: "#261E2E"
      on-hero: "#F5E0DC"

  lilac_mauve:
    label: "Lilac Mauve"
    light:
      primary: "#7C3AED"
      on-primary: "#FFFFFF"
      primary-container: "#EFE6FF"
      on-primary-container: "#43188F"
      hero-start: "#EFE6FF"
      hero-end: "#FCE7F3"
      on-hero: "#2B1E42"
    dark:
      primary: "#CBA6F7"
      on-primary: "#1E1E2E"
      primary-container: "#2E2342"
      on-primary-container: "#CBA6F7"
      hero-start: "#2C213E"
      hero-end: "#211E30"
      on-hero: "#CDD6F4"

  warm_peach:
    label: "Warm Peach"
    light:
      primary: "#D9531E"
      on-primary: "#FFFFFF"
      primary-container: "#FFEBDD"
      on-primary-container: "#7A2807"
      hero-start: "#FFEBDD"
      hero-end: "#FFF6DB"
      on-hero: "#3B2418"
    dark:
      primary: "#FAB387"
      on-primary: "#1E1E2E"
      primary-container: "#3A2820"
      on-primary-container: "#FAB387"
      hero-start: "#36251E"
      hero-end: "#282028"
      on-hero: "#F5E0DC"

  matcha_teal:
    label: "Matcha Teal"
    light:
      primary: "#0F766E"
      on-primary: "#FFFFFF"
      primary-container: "#DDF5F0"
      on-primary-container: "#094742"
      hero-start: "#DFF6F0"
      hero-end: "#EEF7DF"
      on-hero: "#18332E"
    dark:
      primary: "#94E2D5"
      on-primary: "#1E1E2E"
      primary-container: "#1E3534"
      on-primary-container: "#94E2D5"
      hero-start: "#1D3232"
      hero-end: "#1E2630"
      on-hero: "#CDD6F4"

  classic_periwinkle:
    label: "Classic Periwinkle"
    light:
      primary: "#4F63D8"
      on-primary: "#FFFFFF"
      primary-container: "#DEE0FF"
      on-primary-container: "#2038AE"
      hero-start: "#E3E7FF"
      hero-end: "#EEF2FF"
      on-hero: "#1E264A"
    dark:
      primary: "#B4BEFE"
      on-primary: "#1E1E2E"
      primary-container: "#232742"
      on-primary-container: "#B4BEFE"
      hero-start: "#22263E"
      hero-end: "#1E1E2E"
      on-hero: "#CDD6F4"
```

### 3. Tactile Wallet Cards & Pastel Category Bubbles

- **Tactile Wallet Cards:** Wallets render as mini physical cards (`156.dp × 96.dp` on compact wallet strips) with curated Catppuccin gradient fills (`Blu Tosca`, `BCA Sapphire`, `Jago Amber/Mauve`, `GoPay Mint`, `Cash Warm Sand`, `ShopeePay Coral`, `OVO Plum`) and automatic luminance-checked text contrast (`#1E1E2E` on bright pastels; `#FFFFFF` on rich tones). Light stops are lifted toward white where needed so a single ink color stays readable across both stops and the two circle overlays.
- **Category Pastel Bubbles:** Every category uses a soft rounded squircle (`40.dp × 40.dp`, `12.dp` radius) filled with `16%` alpha in Light and `22%` in Dark of its Catppuccin pastel color (`Pink`, `Peach`, `Yellow`, `Green`, `Teal`, `Sapphire`, `Mauve`, `Flamingo`) paired with a crisp `100%` tinted Phosphor icon so transaction lists look vibrant and scannable.

## Typography

**Plus Jakarta Sans** drives headings, hero balance figures, and card titles with friendly geometric curves, while **Inter** handles dense transaction rows, dates, and form controls with crisp legibility. **Source Code Pro** is reserved for optional monospace identifiers. Use `TextStyle.tabularNumerals()` (`fontFeatureSettings = "tnum"`) for rupiah amounts, percentages, and dates that need aligned digits.

Use the bundled Phosphor icons (`ph-*`). The typography reference below uses Compose `sp`.

```yaml
typography:
  display-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 36sp
    fontWeight: 700
    lineHeight: 44sp
    letterSpacing: -0.5sp
  display-lg-mobile:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 30sp
    fontWeight: 700
    lineHeight: 38sp
    letterSpacing: -0.5sp
  headline-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 24sp
    fontWeight: 600
    lineHeight: 32sp
    letterSpacing: -0.25sp
  headline-md:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 20sp
    fontWeight: 600
    lineHeight: 28sp
    letterSpacing: -0.15sp
  title-md:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 16sp
    fontWeight: 600
    lineHeight: 24sp
    letterSpacing: 0sp
  body-lg:
    fontFamily: "Inter"
    fontSize: 15sp
    fontWeight: 400
    lineHeight: 22sp
    letterSpacing: 0sp
  body-md:
    fontFamily: "Inter"
    fontSize: 14sp
    fontWeight: 400
    lineHeight: 20sp
    letterSpacing: 0sp
  body-sm:
    fontFamily: "Inter"
    fontSize: 12sp
    fontWeight: 400
    lineHeight: 16sp
    letterSpacing: 0.1sp
  label-lg:
    fontFamily: "Inter"
    fontSize: 14sp
    fontWeight: 500
    lineHeight: 20sp
    letterSpacing: 0sp
  label-md:
    fontFamily: "Inter"
    fontSize: 12sp
    fontWeight: 500
    lineHeight: 16sp
    letterSpacing: 0.1sp
  label-sm:
    fontFamily: "Inter"
    fontSize: 11sp
    fontWeight: 500
    lineHeight: 14sp
    letterSpacing: 0.2sp
  mono-sm:
    fontFamily: "Source Code Pro"
    fontSize: 12sp
    fontWeight: 500
    lineHeight: 16sp
    letterSpacing: 0sp
```

## Layout & Spacing

Design compact screens around a 390 dp viewport and check overflow at 360 dp. The single-column layout uses 16 dp page margins and space below the content for the floating navigation bar (**Home**, **Transaction**, **+**, **Reports**, **More**). Use a 4 dp spacing base and 96 dp clearance where content scrolls beneath the bottom navigation.

| Window size | Available width | Navigation |
| --- | --- | --- |
| Compact | Below 600 dp | Floating bottom navigation |
| Medium | 600 dp to below 1024 dp | Navigation rail |
| Expanded | 1024 dp and above | Left sidebar and multi-pane workspaces |

[Window size resolution](../composeApp/src/commonMain/kotlin/app/financialgps/ui/navigation/AppWindowSizeClass.kt) · [Shared dimensions](../composeApp/src/commonMain/kotlin/app/financialgps/ui/theme/AppDimensions.kt)

```yaml
spacing:
  xs: 4dp
  sm: 8dp
  md: 12dp
  lg: 16dp
  xl: 20dp
  2xl: 24dp
  3xl: 32dp
```

## Elevation and borders

Hierarchy is achieved through **warm tonal contrast** (`#FAF8F6` cream canvas vs `#FFFFFF` elevated cards in Light; `#11111B` vs `#1E1E2E` in Dark), soft accent-tinted hero washes, and subtle `1.dp` borders (`#E6E1DA` Light / `#313244` Dark). Interactive cards apply a gentle press scale (`0.98f`) and ultra-soft ambient shadow (`0 4px 14px rgba(56, 58, 78, 0.05)` in Light). The 5-slot bottom navigation bar uses **subtle glassmorphism** (`rgba(255, 255, 255, 0.88)` in Light; `rgba(30, 30, 46, 0.88)` in Dark) so scrolled ledger items softly diffuse beneath the tab bar.

## Shapes

Use 24 dp for hero cards and 18 dp for standard widget cards. Use 12–14 dp for wide workspace cards and inset elements. Small status badges and progress bars use 8 dp or a pill shape.

```yaml
rounded:
  sm: 8dp
  DEFAULT: 12dp
  md: 14dp
  lg: 18dp
  xl: 24dp
  full: 9999dp
```

## Motion, Mascot & Micro-Delight

- **Tactile Press & Rolling Numbers:** Card presses settle in `120ms` (`scale 0.98f`), sheets enter smoothly over `240ms`, and primary currency figures animate smoothly over `320ms` (`FastOutSlowInEasing`) when balances update.
- **Reactive Mascot Companion:** The BudgetBuddy mascot appears in the corner of the Home Hero card and empty states, adapting its expression automatically (`Happy / Relaxed` when within daily Safe-to-Spend, `Careful / Saving Mode` when daily allowance is tight, and `Celebrating` on Income logged or Savings Goal reached).
- **Celebratory Confetti:** Lightweight Compose `Canvas` pastel confetti bursts briefly (`1200ms`, zero external libraries) when logging `INCOME`, paying off a PayLater/Credit bill, or hitting `100%` on a Savings Goal.

## Voice and content

- **Tone of Voice:** Warm, encouraging, human, and companion-like—never robotic or judgmental. Empty states use friendly Indonesian/English microcopy (e.g., *"No spending yet today—your wallet is taking a breather 🌿"*).
- **Capitalisation:** Sentence case for descriptions, alerts, and empty states; Title Case for screen headers, navigation tabs, and primary actions.
- **Currency & Numbers:** Whole Indonesian Rupiah without decimals, using dot thousand separators (`Rp 12.450.000`, `-Rp 45.000`, `+Rp 8.500.000`). Masked state displays `Rp ••••••`.
