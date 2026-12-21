# Milestone 7c — Dark Mode

This document records the post-M7 addition of dark mode across all three frontends, requested by the owner on 2026-12-22.

## Implementation

- **Theme palettes as CSS custom properties** in each app's `src/index.css`: light values on `:root` (the previous palette, unchanged appearance) and dark overrides on `:root[data-theme='dark']`. `color-scheme` is set per theme so native form controls and scrollbars match. All component stylesheets (`App.css`) now reference the variables; no hardcoded colors remain in component styles.
- **`useTheme` hook** (`src/hooks/useTheme.ts`, identical per app, no shared package): initial theme = localStorage (`super-mario-theme`) → system `prefers-color-scheme` → light. The hook applies `data-theme` to `<html>` and persists changes.
- **`ThemeToggle` component** (`src/components/ThemeToggle.tsx`): 🌙 Dark / ☀️ Light button with an accessible label ("Switch to dark/light mode"). Placement: registration top bar; participant top bar (code entry) and header controls (authenticated); admin login top bar and header identity controls (authenticated).
- Dark palette keeps the Mario red identity with a brighter accent (`#ff6b5e`) on dark surfaces, adjusted banners/badges/tables for contrast, and dark text on primary buttons.
- No new runtime dependencies.

## Tests

`src/theme.test.tsx` in each app (4 tests × 3 apps): light default + attribute application, toggle persists to localStorage and flips the attribute/label, stored theme restored on mount, system preference honored when nothing is stored. Test setup stubs `window.matchMedia` for jsdom.

## Verification results

| App | Lint | Tests | Build |
|---|---|---|---|
| registration | 0 warnings/errors | 14 passed | ✓ |
| participant | 0 errors (2 pre-existing fetch-pattern warnings) | 18 passed | ✓ |
| admin | 0 errors (6 pre-existing fetch-pattern warnings) | 21 passed | ✓ |

Backend unchanged.

## Manual check

Run any app (`npm run dev`), click 🌙 Dark: the whole UI switches instantly; reload the page — the choice persists; clear localStorage and set the OS to dark — the app follows the system preference.
