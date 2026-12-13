# Shared chrome — header, tabs, footer, dialog, demo mode

Everything that surrounds the tab body. Code: `HomeScreen.kt` → `HomeScreen` (frame, footer, dialog),
`Header`, `Toggle`.

## Header

One card: 174 dp tall, 24 dp corner, a navy gradient background, a gauge drawn on a `Canvas`, and
three text lines.

| Line | Connected | Disconnected | Demo |
| --- | --- | --- | --- |
| status (Label, mint) | `●  동글 응답 확인` | `○  연결 대기` | `●  체험 모드` |
| SSID (Headline, white, ≤2 lines, 62% width) | board `ssid` | `GRR-AA` | sample `ssid` |
| detail (Label, pale blue) | `<model>   ·   v<version>` + `<band> GHz  /  CH <channel>` | `Radxa ZERO 3W` + `10.0.0.1` | sample values |

The gauge is decorative and stays fixed: 41 ticks (the first 28 mint, the rest translucent white), a
1 dp circle, and a white needle. It does not encode speed, temperature, or connection quality, and it
must not start to — the README already says it is decorative. The gradient, the mint, and the pale
blue are the recorded colour exceptions in `DESIGN.md`.

The top-right button is context-dependent:

- connected → `Wi-Fi 설정` (Text variant) → `DeviceActions.openWifi()`;
- demo → `체험 종료` (Text variant) → opens the exit confirmation.

## Tab bar

`WeftSegmentedControl(listOf("기기", "화면", "오버레이", "로그"), s.tab, { s.tab = it }, wide, !s.busy)`.

- Rendered only when connected; the disconnected and demo states hide it (demo is connected to the
  sample, so demo *does* show it).
- `s.tab` is a plain `Int` in `Console`: there is no Navigation 3 route per tab, so the tab survives a
  reload and is forced back to `기기` when the board is lost.
- Disabled while `busy` — switching tabs mid-write would show a half-updated draft.

## Message line

`s.message`, in `WeftTextRole.Label` with `colors.primary`, directly under the tab bar. It carries
validation errors, save completions, reboot notices, and failures. It is cleared at the start of every
action and on every `receive`, so it never outlives the state it describes. Colour is always
`primary`, not `error`: the app distinguishes severity by wording, and using `error` for a routine
"설정이 바뀌었습니다" would make every conflict look like a crash.

## Footer

Only when connected:

```
[ 새로고침 | 변경 취소 ]   Secondary, weight 1
[ 설정 저장 | 체험 적용 ]   Primary,   weight 1
```

- Left button: `새로고침` when clean → `run("reload")`; `변경 취소` when dirty → confirm `reload`
  ("저장하지 않은 변경 사항은 사라집니다.").
- Right button: `설정 저장` (or `체험 적용` in demo; `처리 중…` while busy). Enabled only when `dirty`.
  It validates first; a validation failure prints the message and does not open the dialog.

## `WeftConfirmDialog`

One dialog, four jobs, chosen by `Console.confirm`:

| `confirm` | Title | Text | Confirm runs |
| --- | --- | --- | --- |
| `save` | `저장할까요?` | `설정 N개…` (+ overlay line if the overlay changed); the MITM warning when media sharing is being enabled; `실제 동글에는 적용되지 않습니다.` in demo | `save` |
| `reload` | `설정을 다시 불러올까요?` | `저장하지 않은 변경 사항은 사라집니다.` | `reload` |
| `reboot` | `동글을 재부팅할까요?` | `Wi-Fi와 Android Auto 연결이 끊깁니다. 주차 중에만 진행하세요.` | `reboot` |
| `exit` | `체험을 마칠까요?` | `저장하지 않은 변경 사항은 사라집니다.` | `exit` |

Dismissing (`취소`, outside tap, back) sets `confirm = ""` and changes nothing. The dialog is the only
way a write is spent; see [app-state.md](../architecture/app-state.md#invariants-a-change-must-keep).

## Demo mode

Entered only from the connect screen (`연결 없이 체험하기`), left only through `체험 종료`.

- The tabbed UI renders the `sample` snapshot defined in `Console.kt` (Radxa ZERO 3W, v1.3.0, 5 GHz
  CH 36, DPI 130, MITM on, overlay on, media sharing off).
- **No request is made.** `run` short-circuits before the client; the socket factory is never asked
  for a network.
- Saving writes the draft into the sample snapshot and says `체험 화면에만 반영했습니다.`; reloading
  returns to the pristine sample.
- `동글 재부팅` is disabled; the preview draws the road illustration instead of fetching.
- The header says `●  체험 모드` so a screenshot of demo mode is never mistaken for a real board.

Demo mode exists because the app is useless away from the car, and a user (or a reviewer) wants to see
what the tabs do before parking. It must never become a way to write a partial config to a board that
happens to be reachable: the demo flag is set only by that one button, and `run` checks it first.

## Accessibility and touch

- Every row is a `WeftListItem` with a headline and supporting text, so a screen reader announces the
  label and the hint together; a switch is always inside a labelled row, never floating alone.
- Tappable targets are the full width rows and full-width buttons; the only small targets are the
  colour chips and channel chips, which are `WeftChip`s with their own minimum size.
- The preview and overlay canvases are visual; the overlay canvas has a text equivalent in the fields
  below it, and the preview has the caption line (age and dimensions) plus the error line. Neither
  canvas carries a content description, because a bitmap of somebody's car screen is not describable
  in one sentence — the surrounding labels carry the state instead.
