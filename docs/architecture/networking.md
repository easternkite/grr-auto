# Networking — `WeftNetworkClient`

`core/network/src/commonMain/.../WeftNetworkClient.kt` plus the `androidMain` actuals in `Wifi.kt`.
This module is the only place in the app that knows a URL, a header, or a JSON shape. The contract
it implements is written down in [aa-proxy-contract.md](aa-proxy-contract.md); this file is about the
client's own structure.

## Shape

```kotlin
class WeftNetworkClient internal constructor(private val base: String, private val open: () -> HttpClient) {
    constructor() : this("http://10.0.0.1/", ::wifiClient)   // production
}
```

The base URL and the client factory are constructor parameters **only** so a host test can point the
same code at `http://127.0.0.1:<port>/` with a plain OkHttp client
(`core/network/src/androidHostTest/kotlin/ProtocolTest.kt`). There is no mock layer and no fake
client: the protocol is tested against a real loopback HTTP server, which is why the test asserts
the write *order* and the round-trip verification rather than stubbing return values.

## The session gate

Every public call goes through one private helper:

```
session { http, version -> ... }
  ├─ open()                     a fresh HttpClient bound to the board's Wi-Fi (Wifi.kt)
  ├─ GET /version  (Ktorfit)    {"board": "...", "version": "..."}
  ├─ require(board == "radxa03w" && version == "1.3.0")
  ├─ block(http, version)       the actual request(s)
  └─ finally: http.close()      always, including on failure
```

Three consequences worth knowing before changing it:

1. **One client per action.** The network client is created and closed inside each user action, not
   kept as a long-lived singleton. That costs a socket setup per action and buys two things: the
   socket is always bound to the network that is up *now* (a phone can change Wi-Fi between actions),
   and no half-configured client survives a board reboot.
2. **The gate is exact, not a minimum.** `require(...)` throws `IllegalArgumentException`, which
   `Console` reports as the generic connection message. A board answering `1.3.1` is refused on
   purpose: the config and preview behaviour this app relies on was verified against `1.3.0`, and
   `1.3.x` is not assumed to be compatible.
3. **Each action re-reads what it needs.** The version gate is the only state carried between calls;
   `save` re-reads `/config` even though `Console.original` holds a config, because that read is the
   conflict check.

## HTTP client settings (`Wifi.kt` actual)

| Setting | Value | Why |
| --- | --- | --- |
| Engine | OkHttp | It can be given a `SocketFactory` from a specific Android `Network` |
| `followRedirects` | `false` | The firmware does not redirect; following one would silently leave the board |
| `expectSuccess` | `true` | Any non-2xx on a config write is a failure, not a body to parse |
| connect timeout | 3 000 ms | A board on the same subnet answers immediately or is not there |
| request timeout | 12 000 ms | `/download` streams a tar.gz through a log tail; a preview can decode a burst server-side |
| proxy | `Proxy.NO_PROXY` | A user VPN must not capture board traffic |
| `retryOnConnectionFailure` | `false` | A retry after a half-written config is worse than an error message |

The preview request overrides `expectSuccess = false` for itself (`prepareGet { expectSuccess = false }`)
because `304 Not Modified` and `404 Not Found` are normal answers there, not errors.

## Requests

Every path is relative to `base`. Bodies are `application/json`; responses are JSON objects with
flat string/int/boolean values unless noted.

| Call | Request | Reads | Notes |
| --- | --- | --- | --- |
| `load()` | `GET /version`, `GET /config`, `GET /overlay` | `Snapshot(version, config, overlay.overlay)` | `/overlay` is an envelope; only its `overlay` member is kept |
| `save(previous, changes, style)` | `GET /config`, `POST /config`, [`POST /config-entry`], `PUT /overlay`, verification GETs | nothing (throws on failure) | see the write sequence below |
| `reboot()` | `POST /reboot` | response text | The board replies before it restarts; the app drops to the connect screen |
| `logs()` | `GET /config`, `GET /download` | last 100 log lines as text | `/config` is read only to learn the `logfile` basename |
| `preview(previous)` | `GET /sdr-ui/current`, `GET /sdr-ui/preview/{channel}` | `ProjectedFrame(png, tag, age, channel)` | The only call with a conditional request; detailed in [projection.md](../projection.md) |
| `version()` (Ktorfit `FirmwareApi`) | `GET /version` | string body | Used by the gate; the only Ktorfit interface in the app |

### The write sequence in `save`

```
live = GET /config
conflict?  live.ssid != previous.config.ssid
        or changes[key] != previous.config[key]   for any changed key
        or (style != null and GET /overlay.overlay != previous.overlay)
   → throw Changed                                   (nothing written)
POST /config        merged = live + changes          (only when changes is not empty)
POST /config-entry  {"key":"media_dump_base_port","value":null}   (only when clearing that port)
saved = GET /config
check every changes[key] == saved[key]               (else IllegalStateException)
PUT  /overlay       {"enabled": merged.overlay_enabled, "overlay": style}   (style differs OR overlay_enabled toggled)
saved = GET /overlay
check every style[key] == saved.overlay[key] and saved.enabled == merged.overlay_enabled
```

Why each step exists:

- **The conflict check runs before the first write.** The user edited a snapshot; if the board's
  `ssid` or any edited key changed since that snapshot, somebody else (the board UI, a script) owns
  the change and the app refuses instead of overwriting it.
- **The merge is over the *live* config**, not over the user's snapshot: unrendered firmware keys
  and anything changed concurrently but not edited here survive.
- **`/config-entry` exists because a full POST cannot delete an optional key.** In v1.3.0 an absent
  optional value such as `media_dump_base_port` is skipped on a full save, so posting a config
  without it leaves the old TOML entry in place. Turning media sharing off therefore posts the config
  *and* clears the single entry with a null value
  ([contract: config-entry](aa-proxy-contract.md#post-config-entry)).
- **Verification is a read, not a status code.** The firmware returns 200 for a save it accepted, but
  the app only trusts the value coming back from the next GET. A failed verification produces
  "일부 설정이 저장됐을 수 있습니다" rather than a false success.

### Errors

| Type | Thrown when | Reported as |
| --- | --- | --- |
| `Changed` | The board's config or overlay moved under the draft | `동글 설정이 바뀌었습니다. 다시 불러오세요.` |
| `FramePending(reason, channel, status, detail)` | Preview unavailable: no SDR, no main display, no media sink, no codec config, no IDR, wrong channel, or an unknown 404 body | Reason-specific Korean text with channel/status (inside the preview panel) |
| `ClientRequestException` | Any non-2xx on `/config`, `/overlay`, `/config-entry`, `/download`, `/reboot` | generic or save-specific message, per [app-state.md](app-state.md#failures) |
| `IllegalArgumentException` / `IllegalStateException` | Version gate, `require` on a PNG content type, size check, verification mismatch | generic connection message (except verification, see above) |
| `IllegalStateException("No dongle Wi-Fi")` | `wifiClient()` found no Wi-Fi network with a `10.0.0.x` address | generic connection message |

## The log tail (`logTail` + `readTar`)

`GET /download` is a gzipped tar of `/var/log/aa-proxy-*log`, `/var/log/messages`, and the configured
log file. The app never extracts files to disk; it streams the gzip, walks the tar in memory, and
keeps one text excerpt:

```
GZIPInputStream → readTar(stream, target = basename(config.logfile))
  header 512 B: name = bytes 0..100, size = octal bytes 124..136
  require size in 0..64 MiB            (refuse a corrupt or hostile header)
  keep this member if name == target or name ends with ".log"
      keep at most 65 536 B of it
      last 100 lines, dropping lines matching /password|passphrase|token|secret|authorization/i
  stop at the target member            (it is the one the user asked for)
  total budget 64 MiB across the archive
```

Guard rails that must not be removed:

- **No path handling.** Only the trailing name component is compared; nothing is written to the
  filesystem, so a tar member named `../../data/x` cannot escape anywhere.
- **Bounded.** 64 MiB of decompressed tar and 64 KiB per member; a `size` that does not parse or
  exceeds the bound throws instead of allocating.
- **Filtered twice.** The tar reader drops obvious secret-bearing lines, and the UI shows the excerpt
  in a `SelectionContainer`. Neither is a guarantee of privacy — logs are private even after
  filtering, which is why the screen says so and why nothing is uploaded anywhere.

`TarTest` covers the filter (`wpa_passphrase=hidden` disappears) and a truncated archive (throws).

## Extension points

- **A new request** belongs in `WeftNetworkClient` behind `session { ... }`, with its conflict or
  verification behaviour written into this file and [aa-proxy-contract.md](aa-proxy-contract.md),
  and a loopback test in `ProtocolTest` that asserts the order of writes.
- **A new platform capability** (Bluetooth, a file picker, a notification) does not belong in
  `core/network`: it is an `expect`/`actual` or a `DeviceActions` member, with the Android
  implementation in `androidApp`.
- **A retry, a second host, or a cached config** is an architecture decision, not a tweak: record it
  in [architecture/README.md](README.md) first, because the "read → check → write → verify" shape and
  the "board is the only source of truth" rule are what every screen relies on.

## Polling, repair, and typed errors (0.3.0)

`ping()` is the version gate alone; `Console.poll()` runs it every 5 s and flips
`online` after two failures, without touching the draft. After a reboot request
the poll loop reloads by itself when the board answers again. `load()` keeps the
whole overlay envelope; when `exists` is false and the app remembers a previous
overlay body, `applyOverlay()` re-writes and verifies it (the `/dev/shm` file
does not survive reboot). Loads retry transient failures (`DongleUnreachable`,
`NoDongleWifi`, HTTP 5xx) with 0.5 s/1 s backoff; writes never auto-retry.
Errors are typed — `NoDongleWifi`, `IncompatibleFirmware`, `DongleHttp`,
`DongleUnreachable` — and `Console.describe` maps each to its own message.
`syncTime()` posts the phone time as plain-text RFC3339 to `POST /set-time`
best-effort (aa-proxy-rs v1.3.0 `src/web.rs`, `clock_settime`). The board has
no RTC, so sync is not one-shot (0.3.3): `Console.syncClock` re-posts every
30 s while connected, forces a sync when the dongle answers again after poll
failures (reboot/Wi-Fi drop while the app stayed open) or when `/version`
betrays a reset (uptime backwards / board time far off — v1.3.0 exposes
neither, so the failure transition and cadence are the signals), and a clean
draft auto-reloads on that transition to re-apply the wiped overlay. Open the
app before starting AA, because a session that already fell back to
passthrough (1970 clock, MITM cert failure) stays passthrough until
reconnect.
