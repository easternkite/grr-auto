# App state — `Console`

`feature/home/Console.kt` is the whole state model of the app. It is a plain class held by
`remember { Console() }` in `HomeNavEntry`, so it lives exactly as long as the `HomeRoute` entry: a
process death loses the draft, and that is intended — the board has the real settings.

```
                 receive(Snapshot)                 set(key, value) / paint(key, value)
  board ──────────────────────────────► original ─┐                      │
                                         config  ─┴─► edits = config − original.config
                                         style   ────► dirty = edits ≠ {} || style ≠ original.overlay
```

## Fields

| Field | Type | Meaning | Reset by |
| --- | --- | --- | --- |
| `original` | `Snapshot?` | Last state read from the board. `null` means "not connected"; the whole tabbed UI is replaced by the connect screen. | `receive(...)`, `reboot` success, `exit` |
| `config` | `JsonObject` | The editable draft of `/config`. Starts as the sample config so the connect screen can render a preview. | `receive(...)`, every `set` |
| `style` | `JsonObject` | The editable draft of the overlay body (the `overlay` object inside `/overlay`). | `receive(...)`, every `paint` |
| `demo` | `Boolean` | The draft is sample data, not a board. Suppresses every network call. | `receive(sample, true)` / `receive(null)` |
| `busy` | `Boolean` | One action in flight. Every control that writes is disabled while true. | the action's `finally` |
| `message` | `String` | One line under the tab bar: a validation error, a completion note, or a failure. Empty means nothing to say. | `receive`, start of `run` |
| `logs` | `String` | The last log excerpt, in memory only. | `receive` |
| `tab` | `Int` | `0 기기`, `1 화면`, `2 오버레이`, `3 로그`. Kept across reloads; forced to 0 when the board is lost. | `receive(null)` |
| `confirm` | `String` | Which dialog is open: `""` (none), `save`, `exit`, `reboot`, `reload`. | any dialog outcome |
| `filter` | `String` | Log search text. Purely local. | never (it is a view preference) |

Derived:

- `edits: JsonObject` — every key of `config` whose value differs from `original.config`. It is a
  diff, not a copy: a key the UI does not render (a firmware option with no control) is absent and
  will be left alone on the board.
- `dirty: Boolean` — `original != null && (edits.isNotEmpty() || style != original.overlay)`. Note
  that a style-only change is dirty but produces an empty `edits`; that is why `save` takes both.
- `port: Int?` — `config.media_dump_base_port` when it parses to a positive int. `null` means media
  sharing is off; `12345` is the value the preview switch invents when the board had none.
- `connected` — `original != null`, computed in the screen.

## Two write paths, on purpose

`set(key, value)` writes a `/config` key; `paint(key, value)` writes an overlay key. Keeping them
apart means a config conflict check never fires on an overlay edit, and `save` can decide
independently whether each write is needed. Both copy the object (`JsonObject(config + (key to value))`)
so Compose sees a new instance.

## The five actions (`run(action)`)

`run` is the only place that touches the network. It is sequential by construction: the first line
returns early when `busy` is already true, so two buttons cannot race a save.

| Action | Triggered by | Network | Effect on success |
| --- | --- | --- | --- |
| `reload` | `동글 찾기`, `새로고침`, dialog `reload`, first composition | `load()` — `/version`, `/config`, `/overlay` | `receive(fresh)`; `dirty` drops; failure leaves the draft untouched |
| `save` | footer `설정 저장` after validation and the confirm dialog | `save(original, edits, style?)` | `receive(load())`, then a message that depends on the keys changed |
| `reboot` | 기기 탭 `동글 재부팅` after the confirm dialog | `reboot()` — `POST /reboot` | `receive(null)`: the board is going away, so the app returns to the connect screen |
| `logs` | 로그 탭 `최근 100줄 불러오기` | `logs()` — `/config` + `/download` | `logs` filled; filtering stays local |
| `exit` | header `체험 종료` in demo mode | none | `receive(null)` |

Demo mode short-circuits before any network call: `save` writes the draft into `original` as if the
board had accepted it and says `체험 화면에만 반영했습니다.`, `logs` returns three fixed `[DEMO]`
lines, `reload` re-reads the sample. Nothing is written and no socket is opened — the sample screen
works on a phone that has never seen a board.

## Validation

`validation()` runs on the draft **before** the confirm dialog opens, and again inside `save`. It
returns the first failure as a Korean sentence, or `null`:

| Rule | Condition | Message |
| --- | --- | --- |
| SSID | blank, longer than 32 UTF-8 bytes, or containing a control character | `Wi-Fi 이름은 1~32바이트로 입력하세요.` |
| Password | `wpa_passphrase` edited and not 8–63 printable ASCII characters | `비밀번호는 영문, 숫자, 기호로 8~63자까지 가능합니다.` |
| Media sharing needs MITM | `port != null` and `mitm != "true"` | `미리보기를 끄거나 MITM을 켜세요.` |
| Overlay needs MITM | `overlay_enabled == "true"` and `mitm != "true"` | `오버레이를 쓰려면 화면 탭에서 MITM을 켜세요.` |
| Overlay text size | `text` longer than 8192 UTF-8 bytes | `오버레이 문구가 너무 깁니다.` |

The SSID length counts UTF-8 bytes, not characters: an 11-character Korean name is already 33 bytes
and is rejected (`ConsoleTest.validationProtectsWifiAndOverlay`). The password rule is the firmware's
WPA passphrase range, and the app never shows the phrase it is replacing.

## Messages after a save

`save` classifies the changed keys, because the board needs a different follow-up for each class:

| Changed keys include | Message |
| --- | --- |
| any of `band`, `channel`, `ssid`, `wpa_passphrase`, `country_code`, `external_antenna` (`rebootKeys`) | `저장 완료 · 기기 탭에서 동글을 재부팅한 뒤 AA를 다시 연결하세요.` |
| any of `media_dump_base_port`, `mitm`, `overlay_enabled` (`reconnectKeys`) | `저장 완료 · AA 연결을 끊고 다시 연결하세요. 동글 재부팅은 필요 없습니다…` and `reconnectRequired` gates the preview until `AA 다시 연결했어요` |
| none of the above | `저장 완료 · Android Auto를 다시 연결하세요.` |
| demo mode | `체험 화면에만 반영했습니다.` |

The media-sharing case adds the MITM warning to the confirm dialog before the write
(`MITM과 미디어 공유를 켭니다…`), because enabling it opens unauthenticated TCP listeners on the
board ([projection.md](../projection.md#security-and-privacy-of-the-snapshot)).

## Failures

`run` catches everything except `CancellationException` (which is rethrown so a cancelled
composition does not turn into an error message) and turns it into one line:

| Exception | Message | What the user should do |
| --- | --- | --- |
| `Changed` | `동글 설정이 바뀌었습니다. 다시 불러오세요.` | The board changed under the draft; reload, re-edit |
| any failure during `save` | `일부 설정이 저장됐을 수 있습니다. 다시 불러와 확인하세요.` | The write may have landed: reload before retrying |
| any failure during `logs` | `로그를 읽지 못했습니다. 연결과 로그 경로를 확인하세요.` | Check Wi-Fi and the `logfile` setting |
| anything else (no dongle network, timeout, version mismatch) | `GRR-AA Wi-Fi와 동글 전원을 확인한 뒤 다시 시도하세요.` | Rejoin the board Wi-Fi, retry `동글 찾기` |

`save` is deliberately the ambiguous one: the client writes config, then overlay, then verifies both,
so a failure can mean "nothing was written", "config was written but the overlay was not", or
"everything was written and the verification read failed". The app says so instead of pretending
otherwise.

## Invariants a change must keep

1. **`original` is the board's state, never a guess.** Only `receive()` sets it, and only from
   `load()`, the demo sample, or a successful demo `save`.
2. **Nothing is written without a fresh read in the same action.** Conflict detection compares the
   draft's base with the board's current state, so a save always begins with a read.
3. **`busy` disables writes, not reads of local state.** Tabs, the filter field, and the confirm
   dialog stay usable; every network-writing control passes `enabled = !s.busy`.
4. **A dialog is the only way to spend a write.** `설정 저장`, `동글 재부팅`, `변경 취소` and the demo
   exit all set `confirm` and wait; pressing confirm calls `run`, and dismissing changes nothing.
5. **No screen builds a request.** Screens call `set`/`paint`/`run`; `Console` and
   `WeftNetworkClient` own the protocol.
