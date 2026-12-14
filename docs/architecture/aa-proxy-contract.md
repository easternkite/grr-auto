# aa-proxy-rs v1.3.0 — the contract this app depends on

The board runs [aa-proxy-rs](https://github.com/aa-proxy/aa-proxy-rs) `v1.3.0` on a Radxa ZERO 3W
and serves a web UI and a JSON API on `http://10.0.0.1/`. GRR Auto uses a small, fixed slice of that
API. This file records the slice, the response shapes, and the firmware behaviours that forced a
workaround — so a future client change can be judged against the firmware instead of against the
last diff.

Claims here were checked against the `v1.3.0` tag: `src/web.rs` (router and handlers),
`src/config.rs` (`AppConfig`, serialisation), `src/overlay.rs` (`OverlayConfig`),
`src/overlay_vars.rs` (template variables), `src/sdr_ui.rs`, `src/sdr_ui_preview.rs`.

## Version gate

`GET /version` → `{"version": "1.3.0", "board": "radxa03w", "model": "<SBC model or null>"}`

The app requires **`board == "radxa03w"` and `version == "1.3.0"`** on every session and uses
`model` for the header line. There is no capability negotiation and no minimum-version compare; a
board that answers anything else is treated as an incompatible device.

## Endpoints

| Method & path | Purpose here | Response the app relies on |
| --- | --- | --- |
| `GET /version` | gate + header model | JSON object as above |
| `GET /config` | read the editable settings | flat JSON object of `AppConfig` (`ssid`, `band`, `channel`, `dpi`, `mitm`, `media_dump_base_port`, `logfile`, …) |
| `POST /config` | write settings (full replace of the object) | the saved config (the app ignores it and re-reads) |
| `POST /config-entry` | set or clear one key | `{"status": "success", "key": …, "value": …}` |
| `GET /overlay` | read the overlay file | envelope `{enabled, display, text_path, exists, overlay, reconnect_required_for_enable_change}` |
| `PUT /overlay` | write the overlay file and its enabled flag | envelope, same shape |
| `GET /sdr-ui/current` | find the main display's service ID | `{displays: [{display_type, display_id, service_id, …}], …}` or `404` |
| `GET /sdr-ui/preview/:channel` | one PNG snapshot of that service | `200` PNG + `ETag` + `X-Frame-Age-Secs`, `304`, or `404` |
| `GET /download` | log excerpt | `tar.gz` stream of `/var/log/*` log files |
| `POST /reboot` | reboot the board | text `Reboot has been requested` |

Anything else the firmware offers (`/overlay/data`, `/ws/location`, `/speed`, `/odometer`,
`/display-injection`, `/crashes`, `/factory-reset`, Bluetooth endpoints, the WASM script routes) is
**out of scope for this app**, even where a control in the UI looks like it should use it: the two
location and telemetry toggles only flip config keys, they do not subscribe to a stream.

## `GET /config` and `POST /config`

- The body is the serialised `AppConfig`: **flat**, with strings, integers, booleans, and a few
  numeric arrays/objects. The app treats it as an opaque `JsonObject` and only reads the keys it
  renders.
- **`wpa_passphrase` is in the response.** The firmware serialises the stored phrase like any other
  field. The app reads `/config` into `Console.config` but never renders that value: the 기기 tab
  shows a row that says only "변경하지 않음" or "새 비밀번호 입력됨". Do not add code that prints,
  logs, or uploads `config["wpa_passphrase"]`.
- `POST /config` deserialises the body into `AppConfig`; an unknown or wrongly typed field answers
  `400 {"status":"error","message":"Invalid config payload: …"}`. A body missing an optional field is
  accepted — that is the quirk below. The handler replaces the whole live config, saves it to
  `config.toml`, and returns the new config.
- Wi-Fi identity changes (`ssid`, `wpa_passphrase`, `band`, `channel`, `country_code`,
  `external_antenna`) take effect only after a board restart, so a save touching them says
  "동글을 재부팅한 뒤 AA를 다시 연결하세요". `mitm`, `media_dump_base_port`, and `overlay_enabled`
  are instead latched at AA session start (SDR): they need an AA disconnect/reconnect, **not** a
  dongle reboot, and the app gates the preview until the user confirms the reconnect.

### `POST /config-entry`

Body: `{"key": "<config key>", "value": <any JSON value or null>}`.

This exists in the app for exactly one purpose: **clearing an optional key**. In `v1.3.0` an
optional field left out of a full `POST /config` (for example `media_dump_base_port = None`) is
skipped when the config is written back, so the old TOML entry survives and media listeners come back
after a reboot. Turning media sharing off therefore posts the config *and* posts
`{"key":"media_dump_base_port","value":null}`. Any future "turn X off" feature on an optional numeric
key needs the same pair of writes.

## `GET /overlay` and `PUT /overlay`

`GET` returns an **envelope**, not the overlay body:

```json
{
  "enabled": true,
  "display": "main",
  "text_path": "/dev/shm/overlay.json",
  "exists": true,
  "overlay": { "text": "…", "anchor_horizontal": "right", … },
  "reconnect_required_for_enable_change": true
}
```

- `?display=<id>` selects a non-main display's overlay file; the app always reads the main one.
- `exists: false` means no overlay file yet; the app then shows `overlay` defaults (`OverlayConfig::default()`).
- A plain-text overlay file (not JSON) is returned as `overlay.text`; the app writes JSON only.
- `painted` body keys the app edits live in `OverlayConfig`: `text`, `anchor_horizontal`
  (`left|center|right`), `anchor_vertical` (`top|center|bottom`), `offset_x_px`, `offset_y_px`,
  `text_scale`, `box_opacity_percent`, `text_rgb` (3-element array), `font_path`.

`PUT /overlay` takes `{"enabled": <bool>, "overlay": { …OverlayConfig… }}`. The enabled flag is
**latched per Android Auto session** (`reconnect_required_for_enable_change: true`): writing it while
a session is live does not add or remove the video overlay until the phone reconnects, and the app
says `AA 연결을 끊고 다시 연결하세요`. A toggle-only save (style unchanged) must still
`PUT /overlay` — `POST /config` alone does not move the latched flag (fixed in 0.3.2).

Overlay text is a template, expanded by the firmware on every poll
(`src/overlay_vars.rs`):

| Variable | Meaning |
| --- | --- |
| `{{speed_kmh}}`, `{{speed_ms}}`, `{{speed_mph}}` | vehicle speed, only when it is fresh (the car may stop reporting it) |
| `{{time}}`, `{{time_sec}}` | board local clock |
| `{{odometer_km}}`, `{{trip_km}}` | odometer values, when the board has them |
| `{{external_temp_celsius}}`, TPMS and energy fields | only when the board receives them |

A template may carry a fallback (`{{speed_kmh|--}}`). The app's overlay editor inserts
`{{speed_kmh:0}} km/h   |   {{time}}` — the `:0` is the firmware's decimal-precision form — and shows
a sample rendering (`82 km/h`, `14:32`) because the editor has no live vehicle data. Korean text in
the overlay needs a `.ttf` in `font_path` on the board; the built-in bitmap font does not carry Hangul.

**`/dev/shm` is RAM.** The default `text_path` disappears on reboot, so an overlay written to it must
be re-applied after `동글 재부팅`. The app warns about this in the overlay tab.

## `GET /sdr-ui/current`

`200` with the last observed `ServiceDiscoveryResponse` snapshot (also persisted at
`/data/aa-proxy-rs/last-service-discovery-response.json`), or `404 {"error":"sdr_ui_current_not_available"}`
when no phone has connected since boot. It contains `displays[]`; the app looks for the entry whose
`display_type == "DISPLAY_TYPE_MAIN"` and takes its `service_id` (accepted only in `0..255`).

The service ID is the media channel. `display_id` and TCP port offsets are unrelated numbers that
look plausible — do not substitute them.

## `GET /sdr-ui/preview/:channel`

This is a **still frame**, not a live feed:

- `200 image/png`, body scaled to fit 960 px on the long edge, with
  `ETag: "<channel-hex>-<first_pts-hex>-<unit_count-hex>"`, `Cache-Control: no-cache`, and
  `X-Frame-Age-Secs: <n>` — how long ago the IDR keyframe of the decoded burst was cached.
- `304 Not Modified` for an `If-None-Match` equal to the current ETag: the cached IDR burst has not
  changed, so no decode is paid. The app reuses its previous PNG **only if the channel is the same**.
- `404` when there is no media sink for that channel (`is media_dump_base_port configured?`) or no
  cached IDR burst yet (`no preview frame available yet: ch 0x08: no codec config cached yet…`
  or `…: no IDR frame cached yet…`).
- The sink is registered at session SDR only when `mitm = true` **and** `media_dump_base_port`
  was already set before the session started; enabling either mid-session yields the no-sink 404
  until AA reconnects.
- The firmware decodes the cached IDR burst (the keyframe plus the contiguous units right after it)
  on the blocking thread pool, precisely because the decode can take seconds. A preview request while
  no IDR is cached is a 404, not a hang — the app parses the body into a typed
  `FramePending(PreviewReason, channel, status, detail)` and shows the reason in Korean.

Because the PNG is the cached keyframe burst, a static image can be old. The app shows the age
(`X-Frame-Age-Secs` plus elapsed time while the window has focus) instead of implying "live".

## `GET /download`

A streamed `tar.gz` of `/var/log/aa-proxy-*log`, `/var/log/messages`, and the configured `logfile`.
There is no range request and no JSON envelope: the app walks the tar in memory
([networking.md](networking.md#the-log-tail-logtail--readtar)). `?filename=` only renames the
download; it does not select a file.

## `POST /reboot`

Sets the firmware's pending action and answers `Reboot has been requested` **before** the board
restarts. A `2xx` therefore means "the request was accepted", not "the board rebooted". The app
immediately drops to the connect screen and tells the user to rejoin the Wi-Fi.

## Trust and disclosure

- The firmware server is **plain HTTP, unauthenticated, on the board's own subnet**. Anything on that
  Wi-Fi can read `/config` (including `wpa_passphrase`) and post a new config. The app's only defence
  is that it operates on the trusted board network — the README and the connect screen both say so.
- Enabling `mitm` and media sharing opens unauthenticated TCP listeners on the board (video and audio
  taps). The app gates both behind an explicit confirm dialog and a warning; it cannot close the
  listeners except by turning the setting off, saving, and rebooting.
- Nothing in this contract is encrypted, so no secret may be *added* to it. If the app ever needs a
  credential, that is a firmware change (TLS or an auth token), not an app-side field.

## Known gaps against v1.3.0 (0.3.2)

- **Clock sync.** The board has no RTC and its AP has no internet, so it boots
  at 1970; certificate validation for MITM can then fail and the firmware falls
  back to passthrough for that boot. aa-proxy-rs v1.3.0 `src/web.rs` accepts
  `POST /set-time` with a plain-text RFC3339 body (e.g.
  `2025-10-15T16:20:22+02:00`) and sets the clock via `clock_settime`. The app
  posts the phone time on connect (0.3.1+; 0.3.0 wrongly posted JSON to `/time`).
  Open the app and sync before starting AA; an already-passthrough session needs
  a reconnect. fake-hwclock would still help the clock survive reboot.
- **Reverse bridge ports.** The firmware dials the phone on 9999 (HTTP), 9998
  (WS), 9997 (SWUPDATE). The app now listens (foreground service); only the
  9999 identity response is implemented, the rest is accept-and-log until the
  protocol is documented.
