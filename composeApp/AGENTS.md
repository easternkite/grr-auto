# `:composeApp` compose-multiplatform-app module

Read the project map in [../AGENTS.md](../AGENTS.md) first; this file is the landmark for this module only.

## Role

Shared Compose root, client composition, and iOS framework target.

## Entry points

Public API and implementation: App.kt renders App. DependencyInjection.kt starts the Koin graph and Navigation.kt hosts the features.

Shape and gates: [docs/architecture/README.md](../docs/architecture/README.md) (module graph, request path) and [build-and-release.md](../docs/architecture/build-and-release.md) (convention plugins, CI).

## Dependencies

- Depends on: `core/<capability>` and `feature/<capability>` modules.
- Depended on by: the selected platform app shells (`androidApp`, `iosApp`, `desktopApp`, `webApp`).

## Rules

- Stay inside the required Weft stack and the direct-dependency allowlist in `harness/dependency-policy.json`.
- Give every concrete `@Composable` a deterministic `@Preview`; `verifyWeftPlugins` fails without it.
- Never declare two unqualified definitions of one shared type (`WeftContribution`, `WeftNavEntry`).
- Contributions keep a distinct concrete type and `binds = [WeftContribution::class]`; this module ships the startup smoke test.
- Update this landmark when the module's role, entry points, or dependencies change.

## Verification

- `./gradlew :composeApp:check`
