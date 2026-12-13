# `:core:network` kmp-library module

Read the project map in [../../AGENTS.md](../../AGENTS.md) first; this file is the landmark for this module only.

## Role

Shared Kotlin network contracts using Ktor and Ktorfit, with platform HTTP adapters.

## Entry points

Public API and implementation: WeftNetworkClient.kt handles configuration and telemetry. Wifi.kt binds HTTP to the local Wi-Fi network.

Contract and behaviour: [networking.md](../../docs/architecture/networking.md) (the client and its errors) and [aa-proxy-contract.md](../../docs/architecture/aa-proxy-contract.md) (what the board answers). Update both with any request change.

## Dependencies

- Depends on: the platform and library baseline only; never on a feature module.
- Depended on by: the `feature/<capability>` modules and the app shells.

## Rules

- Stay inside the required Weft stack and the direct-dependency allowlist in `harness/dependency-policy.json`.
- Update this landmark when the module's role, entry points, or dependencies change.

## Verification

- `./gradlew :core:network:check`
