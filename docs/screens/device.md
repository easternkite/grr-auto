# 기기 tab

The board's own identity and network: SSID, password, band, channel, country, antenna, SSH, and the
reboot that applies them. Code: `HomeScreen.kt` → `Device`, `Toggle`; screenshot
[`device.png`](../../screenshots/device.png).

## Layout, top to bottom

| Control | Draft key | Notes |
| --- | --- | --- |
| `Wi-Fi` (Title) | — | Section heading |
| `WeftTextField("네트워크 이름")` | `ssid` | 1–32 UTF-8 bytes; validation refuses a blank name, a control character, or >32 bytes |
| `비밀번호` row (chevron) | `wpa_passphrase` | Shows `변경하지 않음` or `새 비밀번호 입력됨` — **never the stored phrase** |
| `WeftSegmentedControl("2.4 GHz" / "5 GHz")` | `band` (+ `channel`) | Choosing 5 GHz also sets channel 36; 2.4 GHz sets 6 |
| `채널  <n>   ·   국가  <CC>` (Label) | `channel`, `country_code` | Read-out of the current draft |
| Channel chips | `channel` | 5 GHz: 36, 40, 44, 48. 2.4 GHz: 1, 6, 11 |
| `대한민국으로 설정` button | `country_code` | Only rendered when the draft is not already `KR` |
| `외장 안테나` switch | `external_antenna` | Supporting text: enable only with a real antenna attached |
| `SSH` switch | `enable_ssh` | Supporting text: turn it off after maintenance |
| `네트워크 설정을 저장한 뒤 재부팅하세요.` (Caption) | — | The board only re-reads the Wi-Fi config on start |
| Time-sync caption | — | `동글 시간 동기화됨 · 마지막 동기화 HH:mm:ss · 30초마다 자동 동기화`; failure/stale states keep the last success time (0.3.3) |
| `동글 재부팅` (Secondary, full width) | — | Opens the reboot confirmation; disabled while `busy`, in demo mode, or when `dirty` |

## Interactions worth knowing

**The password never round-trips.** The firmware's `GET /config` does return `wpa_passphrase`, and the
app's draft contains it, but the row renders only a two-state label. Editing goes through
`DeviceActions.newPassword(onChange)` — a platform `AlertDialog` with a masked, autofill-excluded
field — and the result is written into the draft as `wpa_passphrase`. Nothing displays it afterwards.
Keep it that way: a password shown once is a password in a screenshot.

**Band and channel move together.** Selecting a band resets the channel to that band's first valid
one; the chips then offer only channels valid in that band. A manually edited firmware config with a
channel outside the list still reads back correctly (`채널  <n>`), it just has no selected chip.

**Reboot is gated on a clean draft.** `동글 재부팅` is disabled while `dirty` is true. Rebooting drops
the Wi-Fi session the draft was loaded over, so any unsaved edit would be lost silently; requiring a
save or `변경 취소` first makes the loss explicit. The confirmation says the same thing:

> `Wi-Fi와 Android Auto 연결이 끊깁니다. 주차 중에만 진행하세요.`

On confirm, `run("reboot")` posts `/reboot` and the app returns to the connect state — the board
answers before it restarts, so there is nothing to wait for.

**These settings need a reboot.** `ssid`, `wpa_passphrase`, `band`, `channel`, `country_code`,
`external_antenna` are applied by the board on start. After a save that touches them the message line
says `저장 완료 · 기기 탭에서 재부팅한 뒤 다시 연결하세요.`, which is why this is the tab that also
offers the reboot button.

## Demo mode

Every control edits the sample draft and nothing else; `동글 재부팅` stays disabled because there is
no board. Saving in demo mode writes the draft into the sample snapshot so the user can see their edit
"take", and says `체험 화면에만 반영했습니다.`

## Out of scope on this tab

- No Wi-Fi scan, no SSID picker, no signal strength: joining is Android's settings screen.
- No firmware update, no factory reset, no crash upload — the firmware offers all three, the app does
  not.
- `enable_ssh` is a stored flag only; the app never opens an SSH connection.
