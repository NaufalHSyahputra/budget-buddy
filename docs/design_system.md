---
name: "BudgetBuddy — Warm Catppuccin Pastel & Tactile Delight"
description: "Expressive, warm Catppuccin-inspired personal finance design system (Light Latte & Dark Mocha) with 5 user-selectable pastel accent themes, tactile colored wallet cards, reactive mascot delight, and tabular IDR typography."
---

## Overview

**BudgetBuddy** is a local-first, privacy-focused personal finance app tailored for Indonesian daily spending, multi-wallet ecosystems, and payday-anchored budgeting. Building on the warm neutrality of **Catppuccin Latte (Light)** and **Catppuccin Mocha (Dark)**, the design system pairs a cozy warm cream canvas (`#FAF8F6` in Light; `#11111B` in Dark) with user-selectable **Pastel Accent Themes**, tactile colored wallet cards, pastel category icon bubbles, and gentle micro-delights (rolling counters, celebratory confetti, and reactive mascot expressions). Every monetary figure uses tabular lining numerals (`tabular-nums`) for effortless vertical scanning of whole Indonesian Rupiah (`Rp`) amounts.

- **Brand Personality:** Warm, encouraging, playful yet trustworthy—never clinical or sterile.
- **Target Audience:** Indonesian mobile-first users (men and women alike) managing cash, digital bank pockets (Blu, Jago, SeaBank), e-wallets (GoPay, OVO, DANA, ShopeePay), PayLater, savings, and gold offline.
- **Design Style:** Ivy Wallet / Cashew-inspired tactile pastel cards (`18px`–`24px` radius), warm tinted surfaces, high-contrast auto-paired card typography, generous touch targets (minimum `44px × 44px`), and subtle glassmorphism on the 5-slot bottom navigation bar.

## Colors & Multi-Accent Theme System

To prevent the interface from feeling monochromatic or sterile, BudgetBuddy supports **Theme Mode** (`System`, `Light`, `Dark`) combined with **5 Curated Catppuccin Pastel Accent Themes** configurable in `Settings -> Appearance`.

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

- **Tactile Wallet Cards:** Wallets render as mini physical cards (`156dp × 96dp` on mobile strips) with curated Catppuccin gradient fills (`Blu Tosca`, `BCA Sapphire`, `Jago Amber/Mauve`, `GoPay Mint`, `Cash Warm Sand`, `ShopeePay Coral`, `OVO Plum`) and automatic luminance-checked text contrast (`#1E1E2E` on bright pastels; `#FFFFFF` on rich tones). Light stops are lifted toward white where needed so a single ink color stays readable across both stops and the two circle overlays.
- **Category Pastel Bubbles:** Every category uses a soft rounded squircle (`40dp × 40dp`, `12dp` radius) filled with `16%` alpha in Light and `22%` in Dark of its Catppuccin pastel color (`Pink`, `Peach`, `Yellow`, `Green`, `Teal`, `Sapphire`, `Mauve`, `Flamingo`) paired with a crisp `100%` tinted Phosphor icon so transaction lists look vibrant and scannable.

## Typography

**Plus Jakarta Sans** drives headings, hero balance figures, and card titles with friendly geometric curves, while **Inter** handles dense transaction rows, dates, and form controls with crisp legibility. **Source Code Pro** is reserved for optional monospace identifiers. All Rupiah (`Rp`) amounts, percentages, and dates apply `font-variant-numeric: tabular-nums` (`tabular-nums`) so digits align cleanly in vertical lists.

Icons: Phosphor Icons (`ph-*`)

```yaml
typography:
  display-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 36px
    fontWeight: 700
    lineHeight: 44px
    letterSpacing: -0.5px
  display-lg-mobile:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 30px
    fontWeight: 700
    lineHeight: 38px
    letterSpacing: -0.5px
  headline-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 24px
    fontWeight: 600
    lineHeight: 32px
    letterSpacing: -0.25px
  headline-md:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 20px
    fontWeight: 600
    lineHeight: 28px
    letterSpacing: -0.15px
  title-md:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 16px
    fontWeight: 600
    lineHeight: 24px
    letterSpacing: 0px
  body-lg:
    fontFamily: "Inter"
    fontSize: 15px
    fontWeight: 400
    lineHeight: 22px
    letterSpacing: 0px
  body-md:
    fontFamily: "Inter"
    fontSize: 14px
    fontWeight: 400
    lineHeight: 20px
    letterSpacing: 0px
  body-sm:
    fontFamily: "Inter"
    fontSize: 12px
    fontWeight: 400
    lineHeight: 16px
    letterSpacing: 0.1px
  label-lg:
    fontFamily: "Inter"
    fontSize: 14px
    fontWeight: 500
    lineHeight: 20px
    letterSpacing: 0px
  label-md:
    fontFamily: "Inter"
    fontSize: 12px
    fontWeight: 500
    lineHeight: 16px
    letterSpacing: 0.1px
  label-sm:
    fontFamily: "Inter"
    fontSize: 11px
    fontWeight: 500
    lineHeight: 14px
    letterSpacing: 0.2px
  mono-sm:
    fontFamily: "Source Code Pro"
    fontSize: 12px
    fontWeight: 500
    lineHeight: 16px
    letterSpacing: 0px
```

## Layout & Spacing

Designed primarily for a **360×800px – 390×844px** mobile-native viewport with a fluid single-column vertical flow (`16px` horizontal page margins, `14px`–`18px` vertical section gaps) and generous bottom padding (`96px`) to clear the floating glassmorphic 5-slot bottom navigation bar (`Home | Transaction | + | Reports | More`). On wider desktop/web viewports (`>= 840px`), the layout transitions to a persistent left `NavigationRail` and balanced multi-column Bento grid. A strict `4px` base unit governs all spacing tokens.

```yaml
spacing:
  xs: 4px
  sm: 8px
  md: 12px
  lg: 16px
  xl: 20px
  2xl: 24px
  3xl: 32px
```

## Elevation & Depth

Hierarchy is achieved through **warm tonal contrast** (`#FAF8F6` cream canvas vs `#FFFFFF` elevated cards in Light; `#11111B` vs `#1E1E2E` in Dark), soft accent-tinted hero washes, and subtle `1px` borders (`#E6E1DA` Light / `#313244` Dark). Interactive cards apply a gentle press scale (`0.98f`) and ultra-soft ambient shadow (`0 4px 14px rgba(56, 58, 78, 0.05)` in Light). The 5-slot bottom navigation bar uses **subtle glassmorphism** (`rgba(255, 255, 255, 0.88)` in Light; `rgba(30, 30, 46, 0.88)` in Dark) so scrolled ledger items softly diffuse beneath the tab bar.

## Shapes

Hero cards use a plush **24px** corner radius (`rounded-xl`), while standard widget cards use a friendly **18px** corner radius (`rounded-lg`). Inner nested elements step down to `14px` (`rounded-md`) or `12px` (`rounded`), while small status badges, mood tags, and progress bars use `8px` (`rounded-sm`) or pill (`rounded-full`) geometry.

```yaml
rounded:
  sm: 8px
  DEFAULT: 12px
  md: 14px
  lg: 18px
  xl: 24px
  full: 9999px
```

## Motion, Mascot & Micro-Delight

- **Tactile Press & Rolling Numbers:** Card presses settle in `120ms` (`scale 0.98f`), sheets enter smoothly over `240ms`, and primary currency figures animate smoothly over `320ms` (`FastOutSlowInEasing`) when balances update.
- **Reactive Mascot Companion:** The BudgetBuddy mascot appears in the corner of the Home Hero card and empty states, adapting its expression automatically (`Happy / Relaxed` when within daily Safe-to-Spend, `Careful / Saving Mode` when daily allowance is tight, and `Celebrating` on Income logged or Savings Goal reached).
- **Celebratory Confetti:** Lightweight Compose `Canvas` pastel confetti bursts briefly (`1200ms`, zero external libraries) when logging `INCOME`, paying off a PayLater/Credit bill, or hitting `100%` on a Savings Goal.

## Voice & Content Strategy

- **Tone of Voice:** Warm, encouraging, human, and companion-like—never robotic or judgmental. Empty states use friendly Indonesian/English microcopy (e.g., *"No spending yet today—your wallet is taking a breather 🌿"*).
- **Capitalisation:** Sentence case for descriptions, alerts, and empty states; Title Case for screen headers, navigation tabs, and primary actions.
- **Currency & Numbers:** Whole Indonesian Rupiah without decimals, using dot thousand separators (`Rp 12.450.000`, `-Rp 45.000`, `+Rp 8.500.000`). Masked state displays `Rp ••••••`.