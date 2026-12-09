# Feature Specification: Theme & Appearance System (v1)

> **Status:** Extended by [v1.5.2 Expressive Pastel UI & Accent Palettes](../releases/v1_5_2_expressive_pastel_ui.md).

## 1. Overview & Design Principles

The **Theme & Appearance System** provides first-class **Light Mode** (**Catppuccin Latte**) and **Dark Mode** (**Catppuccin Mocha**) support across **BudgetBuddy**, with automatic OS synchronization (**System** default) and instant manual switching during **Onboarding** and in **More / Settings**.

* **Three-Way Theme Preference:** Supports `system` (default — follows device/OS `prefers-color-scheme`), `light` (Catppuccin Latte), and `dark` (Catppuccin Mocha).
* **Zero-Flash Local Persistence:** The active theme preference is persisted locally in SQLite (`app_settings.theme`) and mirrored in `localStorage` so the SvelteKit shell applies the `.dark` root class before first paint, preventing white-screen flashes on cold launch.
* **Semantic Token Architecture:** All UI surfaces, borders, typography, and financial status indicators map cleanly between Catppuccin Latte (`light`) and Catppuccin Mocha (`dark`) via CSS custom properties and Tailwind design tokens.
* **Adaptive 12-Color Preset Palette:** Both **Wallets & Accounts** and **Categories** use the shared 12-color preset keys (`color_key`), dynamically resolving high-contrast foreground accents and translucent/elevated dark-surface tints in Dark Mode.

---

## 2. Theme Selection Entry Points

### 2.1 Onboarding — Step 1 (Welcome Screen)
* **Placement:** Compact 3-way segmented pill control (`System` / `Light` / `Dark`) positioned cleanly in the top-right header area of the **Welcome** screen (`Step 1`), allowing users to preview and pick their preferred visual mode immediately upon first launch before starting setup or restoring a backup.
* **Behavior:**
  * Defaults to `System` (automatically reflecting the device's active Light or Dark appearance).
  * Tapping `Light` or `Dark` updates the entire onboarding UI immediately and carries the chosen `theme` value into the atomic finalization transaction on Step 3 (or persists it if the user restores a backup).

### 2.2 More / Settings Hub (`Appearance & Privacy` Section)
* **Placement:** **Theme** row inside the **Appearance & Privacy** card in **More / Settings**, featuring a 3-way segmented pill control (`System` | `Light` | `Dark`).
* **Behavior:**
  * Switching between options immediately updates the live UI theme and persists the selection to SQLite (`app_settings.theme`) and `localStorage` without requiring an app restart.
  * When `System` is active, a live media-query listener (`matchMedia('(prefers-color-scheme: dark)')`) automatically transitions the app whenever the OS theme changes.

---

## 3. Core Surface & Semantic Token Mapping (Latte vs. Mocha)

| Design Token | Light Mode (Catppuccin Latte) | Dark Mode (Catppuccin Mocha) | UI Role |
| :--- | :--- | :--- | :--- |
| `--color-surface` (`surface`) | `#EFF1F5` *(Base)* | `#1E1E2E` *(Base)* | Main screen canvas & bottom sheet surface |
| `--color-surface-low` (`surface-container-low`) | `#F6F7FA` *(Mantle lift)* | `#181825` *(Mantle)* | Recessed input fields, subtle wells, inactive pills |
| `--color-surface-container` (`surface-container`) | `#FFFFFF` *(Elevated)* | `#313244` *(Surface0)* | Primary cards, list rows, modal sheets, keypad |
| `--color-surface-high` (`surface-container-high`) | `#E6E9EF` *(Surface0)* | `#45475A` *(Surface1)* | Pressed states, switch tracks, secondary chips |
| `--color-outline` (`outline`) | `#DCE0E8` *(Surface1)* | `#45475A` *(Surface1)* | Card borders, sheet top dividers |
| `--color-outline-variant` (`outline-variant`) | `#E6E9EF` *(Surface0)* | `#313244` *(Surface0)* | Subtle row hairlines inside cards |
| `--color-on-surface` (`on-surface`) | `#4C4F69` *(Text)* | `#CDD6F4` *(Text)* | Primary headings, body copy, tabular IDR amounts |
| `--color-on-surface-variant` (`on-surface-variant`) | `#6C6F85` *(Subtext0)* | `#A6ADC8` *(Subtext0)* | Secondary labels, timestamps, muted captions |
| `--color-primary` (`primary`) | `#4F63D8` *(Indigo)* | `#89B4FA` *(Blue)* / `#B4BEFE` *(Lavender)* | Primary CTA buttons, active tabs, selected switches |
| `--color-on-primary` (`on-primary`) | `#FFFFFF` | `#11111B` *(Crust)* | High-contrast label on primary buttons |
| `--color-brand-accent` (`brand-accent`) | `#7287FD` *(Lavender)* | `#B4BEFE` *(Lavender)* | Active input focus rings, selected swatch rings |
| `--color-primary-container` (`primary-container`) | `#DEE0FF` | `#2B304C` *(20% Lavender tint)* | Step badges, soft active pills |
| `--color-on-primary-container` (`on-primary-container`) | `#2038AE` | `#B4BEFE` *(Lavender)* | Text/icons inside primary containers |
| `--color-success` (`success`) | `#40A02B` *(Green)* | `#A6E3A1` *(Green)* | Income amounts, safe budget progress (`< 75%`) |
| `--color-success-container` (`success-container`) | `#E6F4E3` | `#23362B` *(18% Green tint)* | Income tab highlight, positive adjustment badge |
| `--color-on-success-container` (`on-success-container`) | `#1E5C11` | `#A6E3A1` *(Green)* | Text inside success containers |
| `--color-warning` (`warning`) | `#DF8E1D` *(Yellow)* | `#F9E2AF` *(Yellow)* | Near-limit budget warning (`75%–99%`), CC due alerts |
| `--color-warning-container` (`warning-container`) | `#FFEEDE` | `#3A3327` *(18% Yellow tint)* | Warning banners, backup reminder strip |
| `--color-on-warning-container` (`on-warning-container`) | `#653E00` | `#F9E2AF` *(Yellow)* | Text inside warning banners |
| `--color-error` (`error`) | `#D20F39` *(Red)* | `#F38BA8` *(Red)* | Expense amounts, overspent progress (`>= 100%`), delete CTAs |
| `--color-error-container` (`error-container`) | `#FFEDEA` | `#3B2632` *(18% Red tint)* | Expense tab highlight, destructive icon badges |
| `--color-on-error-container` (`on-error-container`) | `#93000A` | `#F38BA8` *(Red)* | Text inside error containers |
| `--color-transfer` (`transfer`) | `#1E66F5` *(Sapphire)* | `#74C7EC` *(Sapphire)* | Transfer amounts and route indicators |
| `--color-transfer-container` (`transfer-container`) | `#E8F0FE` | `#223344` *(18% Sapphire tint)* | Transfer tab highlight, transfer badges |
| `--color-on-transfer-container` (`on-transfer-container`) | `#1446A0` | `#74C7EC` *(Sapphire)* | Text inside transfer containers |

---

## 4. Shared 12-Color Preset Palette (Light & Dark Resolution)

The `color_key` stored on **Wallets & Accounts** and **Categories** resolves automatically to calibrated **Catppuccin Latte** (Light) and **Catppuccin Mocha** (Dark) pairs:

| `color_key` | Light Primary / Tint (Latte) | Dark Primary / Tint (Mocha) |
| :--- | :--- | :--- |
| `indigo` *(Default)* | `#7287FD` / `#EEF0FF` | `#B4BEFE` / `rgba(180, 190, 254, 0.16)` |
| `sapphire` | `#1E66F5` / `#E8F0FE` | `#74C7EC` / `rgba(116, 199, 236, 0.16)` |
| `sky` | `#04A5E5` / `#E5F6FD` | `#89DCEB` / `rgba(137, 220, 235, 0.16)` |
| `teal` | `#179299` / `#E6F4F5` | `#94E2D5` / `rgba(148, 226, 213, 0.16)` |
| `emerald` | `#40A02B` / `#E6F4E3` | `#A6E3A1` / `rgba(166, 227, 161, 0.16)` |
| `olive` | `#7C9A2E` / `#EFF4E4` | `#B8D989` / `rgba(184, 217, 137, 0.16)` |
| `amber` | `#DF8E1D` / `#FFF3E0` | `#F9E2AF` / `rgba(249, 226, 175, 0.16)` |
| `peach` | `#FE640B` / `#FFEDE3` | `#FAB387` / `rgba(250, 179, 135, 0.16)` |
| `crimson` | `#D20F39` / `#FFEDEA` | `#F38BA8` / `rgba(243, 139, 168, 0.16)` |
| `coral` | `#DD7878` / `#FCEBEB` | `#EBA0AC` / `rgba(235, 160, 172, 0.16)` |
| `rose` | `#EA76CB` / `#FCEBF7` | `#F5C2E7` / `rgba(245, 194, 231, 0.16)` |
| `mauve` | `#8839EF` / `#F3EAFF` | `#CBA6F7` / `rgba(203, 166, 247, 0.16)` |

---

## 5. Component & Elevation Rules in Dark Mode

* **Border-Driven Elevation (No Heavy Drop Shadows):** In Dark Mode (`#1E1E2E` base), cards (`#313244`) rely on crisp `1px` borders (`#45475A`) rather than dark drop shadows to maintain clear hierarchy.
* **Modal & Bottom Sheet Scrim:** Backdrop overlays use `#11111B` (Catppuccin Mocha *Crust*) at `65%` opacity (`bg-[#11111B]/65`) so elevated bottom sheets (`#1E1E2E` or `#313244`) stand out cleanly from the dimmed background screen.
* **Native System Bar Sync (Tauri Mobile):** Whenever the resolved theme switches between Light and Dark, the frontend updates the status bar / navigation bar icon style (`dark-content` on Light Mode, `light-content` on Dark Mode) to match the active surface.
* **Backup & Restore Behavior:** Restoring a SQLite backup replaces `app_settings.theme` with the backed-up preference and immediately re-applies the restored theme upon redirecting to the **Dashboard**.
