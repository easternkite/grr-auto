# `grr-auto` project map

Generated from Weft profile `cmp-client-only`. This is the root landmark: read it, then the `AGENTS.md` of the module you are changing. Each module landmark is deliberately short so an agent loads one module's map instead of the whole repository.

## Role

Client-only Compose Multiplatform app with device-local state; no Weft-operated backend is generated.

## Modules

- `build-logic` (`:build-logic`) — Included Gradle build for versioned app convention plugins, Ktorfit/KSP, Koin Compiler Plugin, and shared build checks.
- `androidApp` (`:androidApp`) — Android application entry, Activity, manifest, variants, and signing; depends on composeApp.
- `composeApp` (`:composeApp`) — Shared Compose root, client composition, and iOS framework target.
- `core/network` (`:core:network`) — Shared Kotlin network contracts using Ktor and Ktorfit, with platform HTTP adapters.
- `feature/home` (`:feature:home`) — First capability feature with contracts, use cases, and Kotlin app behavior organized by capability.

## Entry points

- WEFT.md records the selected architecture decisions and the build work still open.
- [docs/README.md](docs/README.md) is the behaviour index: architecture, screens, projection, releases. Read the file that owns a change before making it, and update it in the same commit.
- DESIGN.md at the app root is the visual contract (colour roles, type roles, spacing, shapes, components, guardrails).
- Each module's own `AGENTS.md` names the files to read first there.

## Dependencies

- Every Gradle project applies a `weft.*` convention plugin from `build-logic`.
- App shells depend on the shared UI module and the profile's `core/<capability>` and `feature/<capability>` modules.

## Rules

- Keep every module landmark present and current; `verifyWeftAgents` fails a build whose module document is missing or a placeholder.
- Keep the required Weft stack and the direct-dependency allowlist in every module.
- A change to a request, a tab, a validation rule, or a workflow updates the matching file under `docs/` in the same commit; `docs/README.md` names the owner of each subject.

## Verification

- `python3 scripts/weft.py verify --project .` from the Weft checkout.
- `python3 scripts/verify_compose_resources.py` before a Web release; it fails when Compose
  Resources drifts below the reader the Web target needs.
- `./gradlew check` once the Gradle build exists.
