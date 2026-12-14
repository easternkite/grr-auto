# Architecture

GRR Auto is a Compose Multiplatform Android app that configures one device: an aa-proxy-rs board
(Radxa ZERO 3W) reachable at `http://10.0.0.1/` while the phone is parked on the board's Wi-Fi. The
board owns every piece of durable state; the app owns a draft of that state for the length of a
screen session and nothing else.

## Decisions in one screen

| Decision | Value | Where it is recorded |
| --- | --- | --- |
| Weft profile | `cmp-client-only` | `WEFT.md` |
| Backend | none (no Weft-operated server) | `WEFT.md`, `README.md` |
| Targets | `android` only | `WEFT.md` |
| UI | Compose Multiplatform through `:weft-core` | `composeApp`, `feature/home` |
| Design system | `:weft-designsystem:montage` (one leaf, `darkTheme = null`) | `WEFT.md`, `DESIGN.md` |
| DI | Koin Annotations, `AppWeftModule` + `@KoinApplication` | `composeApp/DependencyInjection.kt` |
| Navigation | Navigation 3 through `weft-navigation`, one `WeftNavEntry` | `composeApp/Navigation.kt`, `feature/home/HomeScreen.kt` |
| Networking | Ktor Client (OkHttp) + Ktorfit + kotlinx.serialization on the board Wi-Fi socket | `core/network` |
| Persistence | none on the phone; no database, no preferences, no export | `WEFT.md`, this directory |

`cmp-client-only` means "no generated backend", not "no remote": the remote here is the board's own
unauthenticated HTTP firmware API, which the app treats as an external service with a pinned
version. There is no identity provider, no token, and no account — see
[aa-proxy-contract.md](aa-proxy-contract.md) for what that implies about the network you may use.

## Modules and dependency direction

```
androidApp ──► composeApp ──► feature/home ──► core/network
    │              │                │                 │
    │              └────────────────┴─────────────────┘
    │  (Koin graph, Navigation 3 host, App composable)
    └─ MainActivity: DeviceActions (Wi-Fi settings, masked password dialog), Wifi.manager

build-logic   included build: weft.* convention plugins, Ktorfit/KSP, Koin compiler, gates
```

- **`core/network`** — the only module that knows the firmware. `WeftNetworkClient` (common) plus
  `Wifi.kt` (androidMain) and the `expect`/`actual` seams `firmware()`, `wifiClient()`, `logTail()`.
  It depends on nothing in the app; it must stay usable from a host test with a loopback base URL,
  which is exactly what `androidHostTest/ProtocolTest.kt` does.
- **`feature/home`** — `Console` (state), `HomeScreen` and its tab composables, `HomeNavEntry`
  (Navigation 3 entry, Koin `@Factory`), `LocalActions` (the platform seam for Wi-Fi settings and the
  password dialog), and the `androidMain` `decodeProjection` actual.
- **`composeApp`** — `App` (`WeftApp`, `LocalActions` provider), `AppNavigation` (`WeftNavHost` from
  `koin.getAll<WeftNavEntry>()`), `AppWeftModule` (`Weft(contributions)` + the Montage
  contribution), and the startup smoke test in `commonTest/GraphTest.kt`.
- **`androidApp`** — `MainActivity` only: `enableEdgeToEdge()`, `Wifi.manager`, `setContent { App(weft, this) }`,
  and the two `DeviceActions` implementations.
- **`build-logic`** — the convention plugins every project applies; no app code.

Dependency direction is one-way: `core → feature → composeApp → androidApp`. Nothing in
`core/network` may reference `feature`, and no screen may open a socket.

## One request, end to end

`기기` tab, user changes `channel` from 36 to 44 and presses `설정 저장`:

1. `Device` calls `s.set("channel", JsonPrimitive(44))`; `Console.config` now differs from
   `Console.original.config`, so `edits` has one key and `dirty` is true. The footer's save button
   enables itself; nothing has left the phone.
2. The save button runs `s.validation()` first. A blank SSID, a short password, media sharing with
   MITM off, or an overlay with MITM off stops here with a Korean message — no request is made.
3. The confirm dialog opens (`WeftConfirmDialog`, heading `저장할까요?`). Confirming calls
   `Console.run("save")`, which sets `busy = true` and fires the network work on the composition's
   coroutine scope.
4. `WeftNetworkClient.save(previous, edits, style?)` opens a fresh HTTP client bound to the board's
   Wi-Fi network, reads `/version`, and refuses to continue unless the board answers
   `board = radxa03w` and `version = 1.3.0`.
5. It re-reads `/config` and compares it with the snapshot the user was editing. If the board's
   config changed underneath the draft (`Changed`), the save is abandoned rather than overwriting a
   setting the user never saw.
6. Otherwise it POSTs the merged config to `/config`, GETs `/config` again and checks that every
   edited key came back with the edited value. If the edit was "clear media sharing", it also POSTs
   `/config-entry` with a null value, because a full save cannot express an absent optional key
   (see the contract doc).
7. The overlay is written when it differs from the loaded one **or** `overlay_enabled` was toggled
   (`PUT /overlay`), and verified by re-reading `/overlay` including the `enabled` flag.
8. `Console.receive(client.load())` replaces the draft with the board's fresh state, `dirty` drops,
   and the message line classifies the follow-up: Wi-Fi identity keys need a dongle reboot,
   media/MITM/overlay keys need an AA disconnect/reconnect (preview gated until confirmed),
   everything else just an Android Auto reconnect. Any failure becomes one of the
   Korean messages in [app-state.md](app-state.md#failures).

The same shape holds for every action: **read → check → write → verify → reload**. The app never
assumes a write succeeded because the request returned 2xx.

## Why the flags are the way they are

- **No caching layer on the phone.** The board is the source of truth and the app is a remote
  control; a cache would let the UI show a setting the board does not have. The one exception is the
  projection snapshot, which reuses the previous PNG on an ETag 304 — that is a bandwidth decision
  inside one request, not persistence ([projection.md](../projection.md)).
- **Draft-in-memory, not form state per field.** `Console` keeps one `config` JSON object, so a
  field the app does not render (firmware keys the UI has no control for) survives a save unchanged
  — the app merges its diff into the live config instead of posting a hand-built subset.
- **Version gate, not a minimum version.** The contract differs between firmware releases (the
  optional-port behaviour in v1.3.0 is one example). The client pins `1.3.0` and fails loudly rather
  than half-working against 1.4.
- **One screen, four tabs, no nested navigation.** Navigation 3 hosts a single `HomeRoute`; tabs are
  local state (`Console.tab`). There is nothing to deep-link to and no per-tab back stack, which is
  what keeps "unsaved changes" a single boolean.
- **Platform edges are `expect`/`actual` or a composition local, never a `Context` in a screen.**
  `DeviceActions` carries "open Wi-Fi settings" and "ask for a new password" from `MainActivity`;
  `Wifi.manager` carries `ConnectivityManager`. Screens stay testable and previewable.

## Known gaps

These are true today and recorded so a reviewer does not rediscover them:

- `AGENTS.md` files mention `harness/dependency-policy.json`, `scripts/weft.py`, and an iOS framework
  target. This repository has none of the three: the policy lives in the `weft.*` convention plugins,
  `scripts/` holds only `verify_compose_resources.py`, and the only target is Android. The root
  `AGENTS.md` also still says `./gradlew check` "once the Gradle build exists"; the build exists, and
  the commands that work are in [build-and-release.md](build-and-release.md#local-commands).
- The release variant has no `signingConfig` in `androidApp/build.gradle.kts`; signing happens in
  `.github/workflows/release-apk.yml` with repository secrets, and without them the workflow
  publishes an unsigned APK beside a debuggable one
  ([build-and-release.md](build-and-release.md#release-apk)).
- The app hardcodes a handful of decorative colours and corner radii in the gauge, the road
  illustration, and the overlay sample. `DESIGN.md` records them as exceptions; they are not theme
  tokens, and no other surface may copy them.
