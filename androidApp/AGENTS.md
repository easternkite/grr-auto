# `:androidApp` android-application module

Read the project map in [../AGENTS.md](../AGENTS.md) first; this file is the landmark for this module only.

## Role

Android application entry, Activity, manifest, variants, and signing; depends on composeApp.

## Entry points

Public API and implementation: MainActivity.kt starts the app and supplies native Wi-Fi and masked password actions.

Platform edges: [network-binding.md](../docs/architecture/network-binding.md) explains the `ConnectivityManager` network choice and the two `DeviceActions` behaviours (open Wi-Fi settings, masked password dialog).

## Dependencies

- Depends on: the shared UI module (CMP profiles) and the `feature/<capability>` modules.
- Depended on by: nothing; this module is a product entry point.

## Rules

- Stay inside the required Weft stack and the direct-dependency allowlist in `harness/dependency-policy.json`.
- Give every concrete `@Composable` a deterministic `@Preview`; `verifyWeftPlugins` fails without it.
- Never declare two unqualified definitions of one shared type (`WeftContribution`, `WeftNavEntry`).
- Update this landmark when the module's role, entry points, or dependencies change.

## Verification

- `./gradlew :androidApp:check`
