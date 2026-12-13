# Screens

The app has one route (`HomeRoute`) and six visible states: the connect state, four tabs, and a
confirm dialog that can appear over any of them. Everything is in
`feature/home/.../HomeScreen.kt`; there is no back stack and no second screen.

| Screenshot | State | Spec |
| --- | --- | --- |
| [`connect.png`](../../screenshots/connect.png) | not connected | [connect.md](connect.md) |
| [`device.png`](../../screenshots/device.png) | `기기` tab (index 0) | [device.md](device.md) |
| [`projection-preview.png`](../../screenshots/projection-preview.png) | `화면` tab (index 1) | [projection.md](projection.md) |
| [`overlay.png`](../../screenshots/overlay.png) | `오버레이` tab (index 2) | [overlay.md](overlay.md) |
| — | `로그` tab (index 3) | [logs.md](logs.md) |
| — | header, footer, dialog, demo mode | [shared.md](shared.md) |

Images are 1080 × 2400 captures against a local fixture server (`README.md`): they show the layout,
and the numbers in them are simulated.

## The frame every state shares

```
WeftScaffold { insets ->
  Column(fillMaxSize, padding(insets), imePadding(), padding(horizontal = 20.dp), spacedBy(spacing.md))
    ├─ Header row:  "GRR Auto" (Headline)                    [Wi-Fi 설정 | 체험 종료]  (Text button)
    ├─ WeftSegmentedControl(기기 화면 오버레이 로그)          only when connected
    ├─ message line (Label, colors.primary)                  only when message is not blank
    ├─ key(tab, connected) {
    │    Column(weight 1f, verticalScroll(rememberScrollState()), spacedBy(spacing.lg))
    │      … tab content …
    │      Spacer(12.dp)
    │  }
    └─ Footer row: [새로고침 | 변경 취소] [설정 저장 | 체험 적용]   only when connected
  }
WeftConfirmDialog(visible = confirm.isNotEmpty(), …)          over everything
```

Rules that hold for every state:

1. **One vertical scroll container per state.** The tab body is a single `Column` with
   `verticalScroll(rememberScrollState())`. `key(s.tab, connected)` gives each tab its own scroll
   state, so switching tabs starts at the top instead of inheriting the previous tab's offset. Do not
   add a nested vertical scrollable inside a tab; a long list becomes a `LazyColumn` *instead of*
   that scroll container, never inside it.
2. **The header is the only hero.** `Header` is one gradient card with the gauge, the SSID, and the
   board version — no second `display`/`headline` block below it.
3. **Writes are disabled, reading is not.** Every control that changes the draft takes
   `enabled = !s.busy`; the tab bar, the filter field, and the dialog stay usable while an action
   runs.
4. **Window insets come from `WeftScaffold`.** The body applies `insets` and `imePadding()`; no screen
   adds `navigationBarsPadding()` or a status-bar spacer of its own. The activity calls
   `enableEdgeToEdge()`.
5. **A failure is text, not a toast.** Messages appear in the line under the tab bar (or inside the
   preview panel for frame errors) and are replaced by the next action. There is no snackbar host in
   this app yet; if one is added, route the same messages through `WeftSnackbarHost` in
   `WeftScaffold`'s `snackbarHost` slot instead of inventing a second mechanism.
6. **No literal theme values, with recorded exceptions.** Colours, text roles, and control states come
   from `LocalWeftTheme.current` (`DESIGN.md`). The exceptions — the gauge gradient, the road
   illustration, the overlay sample, and a few decorative corner radii — are listed in `DESIGN.md` and
   must not spread to a new surface.

## Component map

| Need | Used | Notes |
| --- | --- | --- |
| Screen frame | `WeftScaffold` | default `contentWindowInsets = safeDrawing` |
| Tabs | `WeftSegmentedControl(listOf("기기","화면","오버레이","로그"), selectedIndex, onSelect)` | 4 options, one always selected, index owned by `Console.tab` |
| Text | `WeftText(text, role = Headline/Title/Label/Caption/Body/Amount)` | `Amount` only for the DPI readout |
| Buttons | `WeftButton(text, onClick, enabled, variant = Primary/Secondary/Text)` | Primary: 설정 저장 / 동글 찾기. Secondary: 동글 재부팅, 변경 취소, 체험하기 |
| Fields | `WeftTextField(value, onValueChange, modifier, placeholder, enabled, singleLine)` | SSID, overlay text, log filter |
| Toggles | `WeftSwitch` inside `WeftListItem(trailing = …)` | never a bare switch without its label |
| Choices | `WeftChip` | channels, DPI presets, overlay colours |
| Ranges | `WeftSlider(value, onValueChange, valueRange, enabled)` | DPI, overlay size, opacity |
| Rows | `WeftListItem(headline, supporting, trailing, showsChevron, onClick)` | static rows pass `onClick = null` |
| Containers | `WeftCard` | DPI card only |
| Separator | `WeftDivider` | between the preview and the screen settings |
| Confirmation | `WeftConfirmDialog(visible, onDismissRequest, title, confirmLabel, onConfirm, dismissLabel, text)` | one dialog for save/exit/reboot/reload |

A component that is missing here (a tab bar with icons, a status badge, a search field) is a
`:weft-core` change, not something to hand-build in a screen.

## Previewing

`HomePreview` renders the whole screen from the demo sample; `PartsPreview` renders the header and
each tab section in one column. Both wrap `WeftApp(Weft(listOf(MontageDesignSystemWeftContribution())))`
so the preview has a real theme. A new composable needs the same coverage, or a
`// WEFT_MISSING_COMPOSE_PREVIEW: <reason>` comment above a function-level
`@Suppress("WEFT_MISSING_COMPOSE_PREVIEW")` — `verifyWeftPlugins` fails otherwise.
