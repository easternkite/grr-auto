# Connect — the disconnected state

The first thing the app shows, and where it returns after `동글 재부팅` or `체험 종료`. It exists
because the board is only reachable while the phone is joined to its Wi-Fi and Android Auto is
parked; "not connected" is a normal state, not an error.

Screenshot: [`connect.png`](../../screenshots/connect.png). Code: `HomeScreen.kt` → `HomeScreen`
when `original == null`, plus `Header`.

## Layout

```
Header card (gauge, "○  연결 대기", "GRR-AA", "Radxa ZERO 3W / 10.0.0.1")
동글에 연결하기                              Title
┌ Wi-Fi에서 GRR-AA 선택                  › │  ListItem, chevron, opens system Wi-Fi settings
│   이름을 바꿨다면 변경한 이름을 선택하세요. │
└ 인터넷 없이 연결 유지                    │  ListItem, static (no click)
    이 화면으로 돌아와 동글 찾기를 누르세요. │
[ 동글 찾기 ]                                Primary, full width
[ 연결 없이 체험하기 ]                       Secondary, full width
```

No tab bar and no footer actions: there is nothing to edit and nothing to save.

## Behaviour

| Control | Action | Result |
| --- | --- | --- |
| `Wi-Fi에서 GRR-AA 선택` row | `DeviceActions.openWifi()` → `Settings.ACTION_WIFI_SETTINGS` | Leaves the app so the user can join the board network. The app does not join it for them and never asks for a Wi-Fi password here. |
| `인터넷 없이 연결 유지` row | none (static) | Reminds the user to accept Android's "no internet" prompt and keep the connection. |
| `동글 찾기` | `run("reload")` | `load()` against `10.0.0.1`; on success the screen becomes the tabbed UI, on failure the message line explains what to check. Label becomes `찾는 중…` and the button disables while `busy`. |
| `연결 없이 체험하기` | `receive(sample, true)` | Demo mode: the full tabbed UI with the sample snapshot, no network. The app never writes anything; see [shared.md](shared.md#demo-mode). |

The screen also self-loads: `HomeNavEntry` runs `LaunchedEffect(state) { state.run("reload") }` on
first composition, so opening the app at the car already attempts a read.

## The header in this state

The gauge is decorative (`README.md`: "the gauge is decorative"). In the disconnected state it shows:

- status `○  연결 대기` in mint,
- the SSID `GRR-AA` (or the real SSID once connected),
- `Radxa ZERO 3W` and `10.0.0.1` as the second and third lines, because there is no `/version` to read.

Once connected, the same card shows `●  동글 응답 확인`, the board's SSID, and
`<model> · v<version>` with band and channel. In demo mode it shows `●  체험 모드` — the dot and the
word both say the data is not real.

## Failure copy

`동글 찾기` failing with no board network, a timeout, or a version mismatch prints one line:

> `GRR-AA Wi-Fi와 동글 전원을 확인한 뒤 다시 시도하세요.`

That is the generic message from [app-state.md](../architecture/app-state.md#failures); it is
deliberately one sentence for three causes, because the user's next step is the same for all of them:
rejoin the board Wi-Fi, then retry. The specific causes are in the logcat, not in the UI.

## What this state must never do

- **No password entry here.** Joining the network is Android's job; the app only learns a new
  password when the user sets one on the 기기 tab (`DeviceActions.newPassword`), and that dialog is
  masked (`TYPE_TEXT_VARIATION_PASSWORD`) with autofill excluded.
- **No demo data masquerading as real.** `연결 없이 체험하기` is a secondary button, and the header
  switches to `●  체험 모드`; nothing else in the app changes appearance.
- **No retry loop.** The screen does not poll. A failed read stays failed until the user presses the
  button, so a phone parked away from the car does not drain itself.

Since 0.3.0 the connect screen also polls while `awaitingReboot` is set (after
`동글 재부팅`): the board returning reloads the app automatically and re-applies
a wiped overlay. A plain disconnected screen still does not poll.
