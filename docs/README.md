# GRR Auto — documentation

This directory is the part of the repository that survives a rewrite of the code. A Weft scaffold
generates a building, not a memory: `WEFT.md` records the decisions it was generated with and
`AGENTS.md` maps the modules, but neither says why the app talks to the firmware the way it does,
what each tab is allowed to do, or how a snapshot becomes a frame on screen. Those answers live
here, so the next session — human or agent — starts from the design instead of re-deriving it from
Kotlin.

## What lives where

| File | Owns | Read it before |
| --- | --- | --- |
| [`architecture/README.md`](architecture/README.md) | System shape: profile, modules, one request's path from a tap to the board and back | touching more than one module, or adding a module |
| [`architecture/app-state.md`](architecture/app-state.md) | `Console`: the editable draft, `dirty`, validation, the action verbs, and how errors become Korean messages | changing what a tab edits or what save sends |
| [`architecture/networking.md`](architecture/networking.md) | `WeftNetworkClient`: the version-gated session, every request the app makes, the error types, and the log tail | changing a request, a timeout, or an error message |
| [`architecture/aa-proxy-contract.md`](architecture/aa-proxy-contract.md) | The aa-proxy-rs v1.3.0 HTTP surface this app depends on, with response shapes and the quirks that forced workarounds | touching a path, a body, or the firmware version gate |
| [`architecture/network-binding.md`](architecture/network-binding.md) | `Wifi.kt`: how HTTP is pinned to the board's Wi-Fi network instead of the phone's default route | changing sockets, permissions, or connection detection |
| [`architecture/build-and-release.md`](architecture/build-and-release.md) | Toolchain, module graph, the two CI workflows, signing, and the verification commands | changing a version, a workflow, or a release |
| [`screens/README.md`](screens/README.md) | The four tabs, the connection state, and the rules every screen follows | changing any screen |
| [`screens/connect.md`](screens/connect.md) | The disconnected state and demo mode | changing the first screen a user sees |
| [`screens/device.md`](screens/device.md) | 기기 탭: Wi-Fi identity, band, channel, country, antenna, SSH, reboot | editing device settings |
| [`screens/projection.md`](screens/projection.md) | 화면 탭: the snapshot preview, media sharing, MITM, DPI, GPS | editing the projection tab or its preview states |
| [`screens/overlay.md`](screens/overlay.md) | 오버레이 탭: anchor, text templates, size, opacity, colour | editing the overlay editor |
| [`screens/logs.md`](screens/logs.md) | 로그 탭: the log excerpt, filtering, and what is deliberately never shown | editing log handling |
| [`screens/shared.md`](screens/shared.md) | Header, tab bar, footer actions, the confirm dialog, and demo mode | adding a confirmation or a global control |
| [`projection.md`](projection.md) | The snapshot pipeline: service-ID selection, ETag/304 reuse, frame age, refresh policy | changing how a frame is fetched, cached, or aged |
| [`releases/`](releases/) | One release note per tag; `.github/workflows/release-apk.yml` publishes `docs/releases/<tag>.md` as the release body | cutting a release |

## The three layers, and why they do not overlap

1. **`WEFT.md`** — machine-read manifest of the selected profile and the decisions behind it
   (client-only, Android, Montage, Koin Annotations, Navigation 3). It is short on purpose.
2. **`DESIGN.md`** — the visual contract in Google's `DESIGN.md` format: colour roles, text roles,
   spacing, shapes, component patterns, and the guardrails a screen review checks. Screens read
   `LocalWeftTheme.current`, never a value copied out of this file.
3. **`docs/`** — behaviour and structure: what the app does with the board, what each screen may
   change, and which firmware behaviour is load-bearing. This is where a non-obvious decision is
   argued once instead of being rediscovered in a diff.

`AGENTS.md` files stay short module landmarks and link here rather than repeating any of it.

## Rules for changing this directory

- **Same commit.** A change to a request, a validation rule, a tab, or a workflow updates the file
  that owns it in the same commit. A doc that describes an older app is worse than no doc: it
  teaches the next agent a contract the firmware no longer has.
- **Name the code.** Each file names the Kotlin, Gradle, or workflow file it describes, so a reader
  can check the claim.
- **Facts, not hopes.** Distinguish what the app does today, what the firmware does (with the
  version), and what is merely planned. `v1.3.0` is pinned by the client itself, so an unversioned
  claim about the board is a bug in the doc.
- **No secrets, no Wi-Fi password, no log contents.** Log excerpts are quoted only as shapes
  (`hello\nworld`), never as real device output, and the stored `wpa_passphrase` is never written
  here even when the firmware's `/config` returns it.
- **Screenshots.** `screenshots/*.png` are captured against a local fixture server, so they show
  the layout, not real vehicle data. When a screen changes, replace the screenshot in the same
  commit or remove the reference.

## Verify

```bash
./gradlew verifyWeftPlugins verifyWeftDependencies verifyWeftAgents   # architecture gates
./gradlew :androidApp:compileDebugKotlin testAndroidHostTest           # compiles the described code
./gradlew :androidApp:assembleRelease                                 # the variant CI also builds (R8)
npx --yes @google/design.md lint DESIGN.md                             # the visual contract, when Node is available
```

The doc set has no build step of its own: it is reviewed by reading it against the files it names.
`docs/releases/<tag>.md` is the one file with a runtime consumer — the release workflow reads its
first line as the release title and the rest as the release body.
