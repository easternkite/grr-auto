# Weft project manifest

project: grr-auto
profile: cmp-client-only
generator_version: 0.4.0
ui_sharing: compose
backend: none
targets: android
module_layout: top-level-core-feature
module_agents: hierarchical-per-module
auth_flow: none
app_stack: weft-standard
networking: ktor-client-ktorfit-kotlinx-serialization
design_system: montage
dependency_injection: koin-annotations
navigation: nav3-koin-getall
gradle_structure: multi-project-with-build-logic
dependency_policy: required-stack-and-strict-allowlist
ios_implementation: not-selected
toolchain_status: Android local validation only
ci_workflow: .github/workflows/verify.yml
ci_compile: :androidApp:compileDebugKotlin
ci_release: .github/workflows/release-apk.yml

## Targets

- **Android** (`android`): source set `androidMain`, app module `androidApp`, entry points: `androidApp/src/main/AndroidManifest.xml`, `androidApp/src/main/kotlin`.
- Unselected platforms are not scaffolded and are added later with `--targets`.

## Android implementation

2026-12-13. The [Weft 0.10.0 catalog](https://github.com/run-spot/Weft/blob/0.10.0/gradle/libs.versions.toml)
and generated profile provided the starting versions. gradle/libs.versions.toml and
gradle/wrapper/gradle-wrapper.properties record the resolved build choices. Android SDK 37,
target 36, minimum 26, JDK 17. No Apple target or external authentication. Only the board
stores configuration. App drafts and logs live in memory for the current screen session.

The architecture and screen specifications were written into `docs/` on 2026-12-13 from the shipped
code and the aa-proxy-rs `v1.3.0` source, and `DESIGN.md` was brought to the canonical section order
in the same change. Neither file changes runtime behaviour.

## Documentation

`docs/` is the durable context for work after generation: `WEFT.md` records decisions, `DESIGN.md`
records the visual contract, and `docs/` records behaviour. Read the file a change touches before
editing it, and update it in the same commit.

- `docs/README.md` — index, the three layers, maintenance rules, verification.
- `docs/architecture/README.md` — system shape, module graph, one request end to end.
- `docs/architecture/app-state.md` — `Console`: draft, `edits`/`dirty`, validation, actions, failures.
- `docs/architecture/networking.md` — `WeftNetworkClient`: version gate, every request, log tail.
- `docs/architecture/aa-proxy-contract.md` — the aa-proxy-rs v1.3.0 HTTP surface and its quirks.
- `docs/architecture/network-binding.md` — Wi-Fi `Network.socketFactory` binding and detection rules.
- `docs/architecture/build-and-release.md` — toolchain, convention plugins, CI, signing.
- `docs/screens/` — connect state, 기기 / 화면 / 오버레이 / 로그 tabs, shared chrome and dialog.
- `docs/projection.md` — snapshot pipeline: service ID, ETag/304 reuse, frame age, refresh policy.
- `docs/releases/<tag>.md` — release body consumed by `.github/workflows/release-apk.yml`.

## Modules

- `build-logic`: Included Gradle build for versioned app convention plugins, Ktorfit/KSP, Koin Compiler Plugin, and shared build checks.
- `androidApp`: Android application entry, Activity, manifest, variants, and signing; depends on composeApp.
- `composeApp`: Shared Compose root, client composition and Navigation 3 host.
- `core/network`: Shared Kotlin network contracts using Ktor and Ktorfit, with platform HTTP adapters.
- `feature/home`: First capability feature with contracts, use cases, and Kotlin app behavior organized by capability.
