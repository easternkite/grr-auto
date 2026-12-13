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

## Targets

- **Android** (`android`): source set `androidMain`, app module `androidApp`, entry points: `androidApp/src/main/AndroidManifest.xml`, `androidApp/src/main/kotlin`.
- Unselected platforms are not scaffolded and are added later with `--targets`.

## Android implementation

2026-12-13. The [Weft 0.10.0 catalog](https://github.com/run-spot/Weft/blob/0.10.0/gradle/libs.versions.toml)
and generated profile provided the starting versions. gradle/libs.versions.toml and
gradle/wrapper/gradle-wrapper.properties record the resolved build choices. Android SDK 37,
target 36, minimum 26, JDK 17. No Apple target or external authentication. Only the board
stores configuration. App drafts and logs live in memory for the current screen session.

## Modules

- `build-logic`: Included Gradle build for versioned app convention plugins, Ktorfit/KSP, Koin Compiler Plugin, and shared build checks.
- `androidApp`: Android application entry, Activity, manifest, variants, and signing; depends on composeApp.
- `composeApp`: Shared Compose root, client composition and Navigation 3 host.
- `core/network`: Shared Kotlin network contracts using Ktor and Ktorfit, with platform HTTP adapters.
- `feature/home`: First capability feature with contracts, use cases, and Kotlin app behavior organized by capability.
