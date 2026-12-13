---
name: GRR Auto
description: Korean device console for the aa-proxy-rs board — one screen, four tabs, Montage light and dark.
version: 2
spacing:
  xxs: 2px
  xs: 4px
  sm: 8px
  md: 12px
  lg: 16px
  xl: 24px
  xxl: 32px
rounded:
  small: 4px
  medium: 8px
  large: 16px
  pill: 999px
colors:
  gauge-navy-deep: "#102452"
  gauge-navy: "#1647A8"
  gauge-navy-bright: "#2876EE"
  gauge-signal: "#65F9CC"
  gauge-detail: "#DFEAFF"
  preview-surface: "#17283B"
  road-line: "#30445B"
  road-route: "#579DFF"
components:
  gauge-card:
    backgroundColor: "{colors.gauge-navy-deep}"
    textColor: "{colors.gauge-detail}"
    rounded: "{rounded.large}"
    padding: "{spacing.lg}"
  projection-panel:
    backgroundColor: "{colors.preview-surface}"
    textColor: "#FFFFFF"
    rounded: "{rounded.large}"
---
# GRR Auto

## Overview

A quiet Korean device console for one car accessory: a phone that configures an aa-proxy-rs board
while parked. The mood is calm and mechanical — a dashboard gauge, not a settings app; precise,
sparing, and legible at arm's length in a car. It must not feel like a store page, a developer tool, or
a chat app: no illustration-led hero, no accent colour on every row, no celebratory motion.

**Light/dark:** follow the system. The app installs Montage with `darkTheme = null`
(`WeftApp(weft)` with the Montage contribution and no `WeftThemeProvider` override), so
`isDarkTheme` resolves from the system setting. The palette values this file names describe the
**light** Montage theme; dark mode is the leaf's own dark palette and needs no separate record.

The behaviour those screens implement — what a tab may write, how a snapshot is fetched — lives in
[`docs/`](docs/README.md): [`docs/screens/`](docs/screens/README.md) for each tab,
[`docs/architecture/`](docs/architecture/README.md) for the board contract and state, and
[`docs/projection.md`](docs/projection.md) for the frame cache. This file governs how they look; that
directory governs what they do.

## Colors

Seventeen semantic roles come from `LocalWeftTheme.current.colors` (Montage leaf). A screen reads the
role, never a hex value:

| Role | Meaning in this app |
| --- | --- |
| `primary` | The message line under the tab bar, and the active segment of the tab control. Gauge blue in Montage. |
| `onPrimary` | Text/icons inside a `Primary` button (`설정 저장`, `동글 찾기`, `화면 불러오기`). |
| `secondary` | Reserved for a filled secondary surface; today no screen uses one. |
| `onSecondary` | Text on such a surface. |
| `background` | The scaffold behind every tab. |
| `onBackground` | Body copy that is not inside a card. |
| `surface` | Cards and list rows: the DPI card, the log panel, every `WeftListItem`. |
| `onSurface` | Headlines and labels on a surface. |
| `surfaceVariant` | Nested content inside a card (the sample canvas sits on its own decorative colour instead). |
| `onSurfaceVariant` | Supporting text and captions. |
| `outline` | `WeftDivider` between the preview and the screen settings. |
| `error` | The preview's failure line only. |
| `onError` | Text on an error surface. |
| `success` | Not used by a screen today; the connect state uses the decorative mint instead. |
| `onSuccess` | Same. |
| `disabledContainer` | Disabled buttons and switches while `busy`. |
| `onDisabled` | Their labels. |

Contrast: body text at least 4.5:1 against its surface, large text and icons at least 3:1, and
`onPrimary` is never painted directly on `background`.

The YAML `colors` group above is **not** an app palette and does not define a role. It records the
decorative values that are hardcoded in three illustrations today, so a reviewer can see them in one
place:

- `gauge-*` — the header gauge and its gradient (`#102452 → #1647A8 → #2876EE`), the mint ticks
  (`#65F9CC`), and the detail line (`#DFEAFF`).
- `preview-surface`, `road-line`, `road-route` — the sample road and the projection panel background.

These are **recorded exceptions**, not tokens. They do not flip with dark mode and they are the only
place a literal colour is allowed; moving them into the design system is a separate change. The
`gauge-card` and `projection-panel` component entries exist so the linter can check the two surfaces'
text contrast; they describe the illustration, not a reusable card style. There is
deliberately no `primary` (or any other role) token here: the role values are whatever the installed
Montage leaf resolves, and writing a hex for one would create a second, unenforced source of truth.

## Typography

Six roles from `LocalWeftTheme.current.typography`, used through `WeftText(role = …)`. Sizes and
weights are the Montage leaf's scales; the job is what this app fixes:

| Role | Montage scale | Job in GRR Auto |
| --- | --- | --- |
| `Display` | `display1Bold` | Not used. There is no splash statement; the header gauge is the hero. |
| `Headline` | `heading1Bold` | `"GRR Auto"` in the header row and the SSID inside the gauge card (white, max 2 lines). |
| `Title` | `title1Bold` | Section headings: `동글에 연결하기`, `Wi-Fi`, `화면 설정`, `최근 로그`, `프로젝션 미리보기`. |
| `Body` | `body1ReadingRegular` | The overlay text sample at scale 2. |
| `Label` | `label1Medium` | The message line, the gauge's status and detail lines, control labels (`글자 크기  2`). |
| `Caption` | `caption1Regular` | Supporting text under controls, the frame-age line, warnings. |
| `Amount` | leaf tabular role | Numeric readouts: `130 DPI`. Tabular figures on every leaf; never a hand-set font feature. |

Hierarchy: the header card holds the only two `Headline` lines (app name and SSID) and nothing is
above them; `Title` only for sections; `Label` and `Caption` never both carry the same sentence. The
app has no numeric token of its own — `Amount` is the leaf's tabular role and is used exactly where a
number changes under the user's finger (DPI).

## Layout

The 4 px grid through `LocalWeftTheme.current.spacing`:

| Token | Value | Use in this app |
| --- | --- | --- |
| `xxs` | 2px | Hairline separation inside the gauge legend |
| `xs` | 4px | Icon-to-label gaps |
| `sm` | 8px | Gap between the footer's two buttons; inner padding of the overlay text box |
| `md` | 12px | Vertical gap between the frame's blocks (header, tab bar, message, body, footer) |
| `lg` | 16px | Gap between blocks inside a tab body (title → control → control) |
| `xl` | 24px | Not used inside a tab; reserved for a future section break |
| `xxl` | 32px | Not used |

- **Screen gutter:** 20 px horizontal, applied once in the frame
  (`Column(padding(horizontal = 20.dp))`). It is a literal: the closest token is `lg` (16 px). Kept
  at 20 because the gauge card and the 4-column chips need the extra 4 px on a 1080-wide screen;
  treat it as the one recorded layout exception, and do not add a second gutter inside a tab.
- **Card padding:** `lg` inside the DPI card; the header card pads 20 px (same as the gutter, part of
  the illustration exception).
- **Gap between cards:** `lg`.
- **Footer:** two buttons, equal weight, `sm` apart, `sm` bottom padding above the safe area.
- **Screen rhythm:** every tab body is one `Column` with `spacedBy(spacing.lg)` and a trailing 12 px
  spacer; there is no per-screen vertical rhythm to invent.

## Elevation & Depth

`WeftTheme` exposes no elevation or shadow token, so depth is colour and border contrast:

- `surface` — every card, list row, and panel.
- `surfaceVariant` — nested content inside a surface.
- `outline` — the one divider on the 화면 tab.
- The header gauge card and the projection panel are the only bounded, colourful surfaces; they earn
  their weight by being the screen's single hero and its single image, not by a shadow.

Maximum nesting: two container levels (a `surface` card containing a `surfaceVariant` block). Nothing
in this app nests a card inside a card inside a card — the DPI card holds chips and a slider, not
another card.

## Shapes

Through `LocalWeftTheme.current.shapes`:

| Token | Value | Use |
| --- | --- | --- |
| `small` | 4px | Reserved; no screen uses it today |
| `medium` | 8px | Buttons, text fields, chips |
| `large` | 16px | Sheets and dialogs |
| `pill` | 999px | Switch tracks, segmented-control indicator |

Recorded exceptions: the header card uses 24 px, the projection panel and the overlay canvas 18 px, and
the overlay's text box 7 px. These are part of the two illustrations and the sample overlay; a new
surface uses a `WeftShapes` token instead.

## Components

The screen vocabulary is `:weft-core`; the app composes these and nothing below them:

| Pattern | Component | Rule |
| --- | --- | --- |
| Screen frame | `WeftScaffold` | Sole owner of window insets; body applies `insets` + `imePadding()` |
| Tabs | `WeftSegmentedControl` with 4 options | One selected always; disabled while `busy` |
| Primary action | `WeftButton(variant = Primary)` in the footer row, full width | Not a floating control inside the scroll container |
| Secondary action | `WeftButton(variant = Secondary)` | `동글 재부팅`, `변경 취소`, `연결 없이 체험하기` |
| Header action | `WeftButton(variant = Text)` | `Wi-Fi 설정` / `체험 종료` |
| Settings row | `WeftListItem(headline, supporting, trailing, onClick)` | A switch always sits in a labelled row; a static row passes `onClick = null` |
| Chooser | `WeftChip` | Channels, DPI presets, overlay colours; `selected` doubles as the a11y state |
| Range | `WeftSlider` | Continuous, caller owns the value (DPI, size, opacity) |
| Input | `WeftTextField` | SSID, overlay copy, log filter |
| Container | `WeftCard` | The DPI card only |
| Separator | `WeftDivider` | Once, on the 화면 tab |
| Confirmation | `WeftConfirmDialog` | The only way to spend a write; one dialog for save/reload/reboot/exit |
| Message | one `WeftText` in `colors.primary` under the tab bar | Replaces the next action; no snackbar host exists yet |
| Icons | none in-screen | Launcher icon only, generated by the Weft icon flow |

States: empty and loading are a `Label` inside the projection panel or `표시할 로그가 없습니다.` in the
log tab; an error is a `Label` in `colors.error` inside the panel plus the message line for actions. A
neutral `surface` alone never represents an error.

The YAML `components` group carries only the two bespoke surfaces (`gauge-card`, `projection-panel`) so
their text-on-background contrast is checkable. Every other component takes its colours, radius, and
padding from the Montage leaf's own tokens; there is no app-level `button-primary` or `card` entry to
keep in step, because the app does not restyle them.

## Do's and Don'ts

- Keep exactly one vertical scroll container per tab body (`key(tab, connected)` around a single
  `verticalScroll` column); never nest a vertical scrollable.
- Never nest a card inside a card beyond one container level.
- Never write a literal colour, corner radius, or spacing value in a screen except the recorded
  exceptions (header card, sample road, overlay text box, 20 px gutter, 12 px trailing spacer).
- Preview every concrete `@Composable` with deterministic sample state, or mark it
  `@Suppress("WEFT_MISSING_COMPOSE_PREVIEW")` with a reason on the line above.
- Never install or import a second design system: no `MaterialTheme`, `MiuixTheme`,
  `androidx.compose.material*`, `org.jetbrains.compose.material*`, or `run.thespot.montage.*` in app code.
- Never copy a value out of this file into Kotlin; read the matching `WeftTheme` token.
- Never invent a navigation animation; the single route uses `WeftNavTransitions`.
- Never display or copy the stored Wi-Fi password; the 기기 tab shows only `변경하지 않음` /
  `새 비밀번호 입력됨`.
- Never present sample data as a real board: demo mode always shows `●  체험 모드` and saving says
  `체험 화면에만 반영했습니다.`
- Never show the projection snapshot as live video; the caption must carry its age, and a failed
  refresh keeps the last frame visible with the error beneath it.
