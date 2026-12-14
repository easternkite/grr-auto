# 화면 tab

Projection: the snapshot preview, media sharing, MITM, DPI, and GPS. Code: `HomeScreen.kt` →
`Projection` and `ProjectionPreview`; screenshot
[`projection-preview.png`](../../screenshots/projection-preview.png). The snapshot mechanism itself —
service-ID selection, ETag reuse, frame age, refresh policy — is [../projection.md](../projection.md);
this file is the screen.

## Layout, top to bottom

```
프로젝션 미리보기                       Title
┌──────────────────────────────────────────┐  aspect 2.05 (or the PNG's own, clamped 0.8–3)
│  one of: example road / the snapshot /   │  background #17283B
│  a state line ("미디어 공유 꺼짐" …)      │
└──────────────────────────────────────────┘
caption: 마지막 캡처 · N초 전 · W × H          (only with a frame)
error (Label, colors.error)                  (when the last fetch failed)
[ 화면 불러오기 ]                              Primary, full width
자동 새로고침                            [switch]  ListItem, supporting "이 탭에서 5초 간격으로 확인"
미디어 공유                              [switch]  ListItem, supporting "기본 포트 12345" / "켜면 MITM도…"
caption: 같은 네트워크에 영상과 음성 포트가 열립니다. …
────────────── WeftDivider ──────────────
화면 설정                               Title
MITM 모드                               [switch]  supporting: 동글에서 화면과 센서 데이터를 처리합니다.
┌ DPI card ───────────────────────────────┐
│  차량 기본 DPI  |  130 DPI   (Amount)    │
│  slider 80..300                          │
│  낮출수록 더 많은 정보가 표시됩니다…       │
│  chips: 기본 · 130 · 160                  │
└──────────────────────────────────────────┘
차량 GPS 공유                            [switch]  supporting: 로컬 WebSocket으로 위치를 제공
caption: 미디어·MITM 변경은 저장 후 AA 연결을 끊고 다시 연결해야 적용됩니다. 동글 재부팅은 필요 없습니다.
```

## What the preview can show

The state is decided in this order (`ProjectionPreview`):

| Condition | Panel |
| --- | --- |
| demo mode | the sample road with `예시 화면` and `82 km/h \| 14:32` |
| a frame has been decoded | the PNG, `ContentScale` filling the box |
| media sharing off (`port == null`) | `미디어 공유 꺼짐` |
| media/MITM/overlay saved, AA not yet reconnected | `AA 연결을 끊고 다시 연결하세요` |
| media sharing or MITM edited but not saved | `설정을 저장하세요` |
| a fetch is in flight | `화면을 불러오는 중…` |
| none of the above | `Android Auto 연결 후 화면을 불러오세요` |

`ready` — the condition that enables the two fetch controls — is narrower than `configured`: it
requires `media_dump_base_port > 0`, `mitm == "true"`, neither `media_dump_base_port` nor `mitm`
in the unsaved `edits`, and `reconnectRequired == false`. The board's media sink is registered at
session SDR, so after saving media/MITM/overlay changes fetching stays gated behind
`AA 다시 연결했어요` until the user disconnects and reconnects AA (no dongle reboot).

`key(s.original, s.port, s.config.str("mitm"))` wraps the whole preview: when the snapshot, the port,
or MITM changes, the preview composable is rebuilt and its remembered frame, age and error are
discarded. That is intentional — a frame from the previous channel or the previous MITM setting must
not be shown as if it belonged to the new one.

## Media sharing

The `미디어 공유` switch is not a config key of its own; it edits `media_dump_base_port`:

- **On** → keeps an existing positive port from the loaded snapshot, otherwise writes `12345`, and
  sets `mitm = true` (a base port without MITM does nothing).
- **Off** → writes JSON `null`. Saving then also posts `/config-entry` to clear the TOML entry, because
  a full config save cannot express an absent optional key
  ([contract](../architecture/aa-proxy-contract.md#post-config-entry)).

Both directions make the draft dirty and need a save + reboot. The confirmation dialog for a save that
includes this key spells out the consequence:

> `MITM과 미디어 공유를 켭니다. 같은 네트워크에서 영상과 통화 등 음성 스트림에 인증 없이 접근할 수
> 있습니다. 신뢰하는 네트워크에서만 사용하세요. 다른 변경 사항도 함께 저장합니다.`

Turning it off does not stop listeners that are already running: the user must switch it off, save,
and reboot. The caption under the preview says so.

## DPI

`dpi = 0` is the car's default and is rendered as `차량 기본 DPI`; any other value is `N DPI` in
`WeftTextRole.Amount` (tabular figures, so the number does not jitter while the slider moves). The
slider is 80–300 and a `0` shows at 160; the chips set `0`, `130`, `160`. Lower DPI means more
information on screen, and the setting only takes effect in MITM mode — both stated in the card.

## MITM and GPS

- `MITM 모드` → `mitm`. It is the prerequisite for media sharing, the overlay, and DPI. Turning it off
  while media sharing is on fails validation (`미리보기를 끄거나 MITM을 켜세요.`) rather than writing an
  inconsistent pair.
- `차량 GPS 공유` → `collect_location`. The app only flips the flag; it does not subscribe to
  `/ws/location` and shows no map. The firmware streams the head unit's GPS on the board's local
  WebSocket for whoever needs it.

Both are network-side settings, so the tab ends with `변경 후 Android Auto를 다시 연결하세요.`

## What the screen does not do

- No live video: the preview is a still snapshot of the last keyframe burst, refreshed by hand or every
  5 seconds ([../projection.md](../projection.md#refresh)).
- No screenshot export, no sharing: the PNG lives in composition memory and nowhere else.
- No playback, no audio monitoring, no media tap client — the app enables the listeners, it does not
  consume them. A tap client is another program on another device.
