# `:feature:home` kmp-feature module

Read the project map in [../../AGENTS.md](../../AGENTS.md) first; this file is the landmark for this module only.

## Role

First capability feature with contracts, use cases, and Kotlin app behavior organized by capability.

## Entry points

Public API and implementation: HomeScreen.kt registers HomeNavEntry. Console.kt owns pending edits and device commands.

Screens and state: [docs/screens/](../../docs/screens/README.md) describes every tab and its failure states; [app-state.md](../../docs/architecture/app-state.md) describes `Console`. A change to a tab updates both the screen file and the doc.

## Dependencies

- Depends on: `core/<capability>` modules.
- Depended on by: the composition root and the app shells.

## Rules

- Stay inside the required Weft stack and the direct-dependency allowlist in `harness/dependency-policy.json`.
- Give every concrete `@Composable` a deterministic `@Preview`; `verifyWeftPlugins` fails without it.
- Never declare two unqualified definitions of one shared type (`WeftContribution`, `WeftNavEntry`).
- Update this landmark when the module's role, entry points, or dependencies change.

## Verification

- `./gradlew :feature:home:check`
