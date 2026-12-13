# Build and release

The build is a standard Weft `cmp-client-only` multi-project build with an included `build-logic`.
Nothing here is exotic; the parts worth recording are the pinned versions, the two CI workflows, and
what signing means for an APK that is installed by sideload.

## Toolchain

| Item | Value | Source |
| --- | --- | --- |
| Kotlin | 2.5.0 | `gradle/libs.versions.toml` |
| AGP | 9.3.1 | same |
| Gradle | 9.7.0 | `gradle/wrapper/gradle-wrapper.properties` |
| Compose (Multiplatform) | 1.12.1 | `libs.versions.toml`; Compose Resources must track it |
| Weft | 0.10.0 (`weft-core`, `weft-navigation`, `weft-designsystem-montage`, verify plugin) | same |
| Koin | 4.2.2, compiler plugin 1.3.0-Beta1 | same |
| Ktor / Ktorfit | 3.6.2 / 2.7.5 | same |
| Navigation 3 / lifecycle-navigation3 | 1.2.0 / 2.10.0 | same |
| JDK | 17 (`jvmTarget = JVM_17`) | `build-logic/.../weft.kmp-library.gradle.kts` |
| `compileSdk` | 37 (from `gradle.properties`) | overrides the convention's 36 default |
| `targetSdk` / `minSdk` | 36 / 26 | `androidApp/build.gradle.kts` / convention default (Montage's floor) |
| Application id | `run.thespot.grrauto` | `androidApp/build.gradle.kts` |
| `versionName` / `versionCode` | `0.2.0` / `2` | same — the release workflow reads these |

`compileSdk 37` is the reason the CI SDK step is not the scaffold's: `platforms;android-37` does not
exist, `platforms;android-37.0` does. Any workflow that installs the SDK must try the bare name and
fall back to the minor-versioned package (see the comment in `verify.yml`).

## Module graph and convention plugins

```
settings.gradle.kts
  includeBuild("build-logic")
  :androidApp  :composeApp  :core:network  :feature:home

build.gradle.kts
  plugins { alias(libs.plugins.weft.verify) }
  subprojects { apply("run.thespot.weft.verify") }     ← verifyWeftPlugins/Dependencies/Agents

build-logic/src/main/kotlin/
  weft.android-app.gradle.kts   com.android.application + compose + serialization; namespace, compileSdk, minSdk
  weft.kmp-library.gradle.kts   KMP library; compileSdk/minSdk; JVM 17
  weft.network.gradle.kts       KMP + KSP + Ktorfit
  weft.koin.gradle.kts          Koin compiler plugin
  weft.ui.gradle.kts            Compose compiler plugin
  weft.target-android.gradle.kts  Android target wiring for KMP modules
```

A module never declares a version itself: it applies a `weft.*` plugin and reads the version catalog.
That is also why `harness/dependency-policy.json` referenced by the `AGENTS.md` files does not exist
— the allowlist is enforced by the `run.thespot.weft.verify` plugin, not by a JSON file in this repo.

## CI

### `verify.yml` — the pull-request gate

Runs on `push: [main]`, every pull request, and `workflow_dispatch`; Linux runner, JDK 17,
`timeout-minutes: 20` on `main` today.

```
sdkmanager  platforms;android-<compileSdk>       (falls back to platforms;android-<n>.0)
./gradlew verifyWeftPlugins verifyWeftDependencies verifyWeftAgents
./gradlew :androidApp:compileDebugKotlin testAndroidHostTest
```

A prepared follow-up in `pickle-wiki` `drafts/grr-auto-release-apk-workflow.patch` changes three
things, none of which is on `main` yet:

- the SDK step above (the first `main` run, `49107332993`, died in 15 s on `platforms;android-37`);
- adds `./gradlew :androidApp:assembleRelease` and an APK-exists check, because R8 only runs in the
  release variant and a tag is the worst place to discover a minification regression;
- raises the timeout to 30 minutes for that extra build.

The `.github/workflows/` push is refused for the automation token that opened this repository
(`refusing to allow a GitHub App to create or update workflow … without workflows permission`), so
the patch has to land through a credential that carries the `workflows` permission.

### `release-apk.yml` — the tag build (prepared, same patch)

Design, once it is on `main`:

- **Trigger:** a `v*` tag, or `workflow_dispatch` with a tag name.
- **Guards before building:** the tag must be `v<major>.<minor>.<patch>` and equal `versionName`;
  `versionCode` must be greater than the previous `v*` tag's. Both are checked by `sed` on
  `androidApp/build.gradle.kts`, so a release is one commit that bumps the two numbers and one tag on
  that commit.
- **Artifacts:** `grr-auto-<tag>-debug.apk` always (installable by sideload), and
  `grr-auto-<tag>-release.apk` when the keystore secrets exist. With no secrets it publishes
  `grr-auto-<tag>-release-unsigned.apk` and says so in the run summary — a tag never fails merely
  because signing was not prepared.
- **Signing secrets:** `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`,
  `ANDROID_KEY_PASSWORD`. The keystore never goes into the repository; `apksigner` reads the
  passwords from the environment so they do not appear on a command line.
- **Release body:** `docs/releases/<tag>.md` when that file exists (first line becomes the title),
  otherwise generated notes. That is why release notes live in `docs/releases/`.

There is no `signingConfig` in `androidApp/build.gradle.kts`: the release variant is unsigned by the
Gradle build and is signed in CI only. `v0.2.0` was built by hand and signed with a local test key
(`GRR-Auto-0.2.0-test.apk`, 13 925 028 B, sha256 `07eecce3…`); it is a sideload build, not a store
upload.

## Verified state

| Check | Result | When |
| --- | --- | --- |
| `verifyWeftPlugins verifyWeftDependencies verifyWeftAgents` | not run by this documentation change; the gates are expected to pass because no source or build file changed | — |
| `:androidApp:compileDebugKotlin`, `testAndroidHostTest` | the v0.2.0 APK was built by hand from this tree (13.9 MB), so the code compiled; the host tests (`ProtocolTest`, `TarTest`, `ConsoleTest`, `GraphTest`) live in the repository | commit `47328e4` |
| `gh run list` on `main` | run `49107332993` failed at SDK install (15 s), before any gate ran | 2026-12-13 12:05Z |
| Release `v0.2.0` | published, one APK, sha-matched | 2026-12-13 12:07Z |

Documentation changes do not require a Gradle build; nothing above may be quoted as "CI is green"
until a run on `main` after the workflow patch actually completes.

## Local commands

```bash
# what a contributor can run (Gradle is not run by the doc change itself)
./gradlew verifyWeftPlugins verifyWeftDependencies verifyWeftAgents
./gradlew :androidApp:compileDebugKotlin testAndroidHostTest
./gradlew :androidApp:assembleDebug          # androidApp/build/outputs/apk/debug/androidApp-debug.apk

# Web releases only, and only when the Web target exists
python3 scripts/verify_compose_resources.py
```

`scripts/verify_compose_resources.py` is the one script in the repository. It guards the Compose
Resources version against the Compose runtime (the Web blank-page bug in Compose 1.10 / Kotlin 2.5.0);
since this app has no Web target it is inert, but it is kept in step with the catalog so adding one
later does not reintroduce the bug.
