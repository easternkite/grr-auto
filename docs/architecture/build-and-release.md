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
`timeout-minutes: 30`.

```
sdkmanager  platforms;android-<compileSdk>       (bare name first, then platforms;android-<n>.0)
./gradlew verifyWeftPlugins verifyWeftDependencies verifyWeftAgents
./gradlew :androidApp:compileDebugKotlin testAndroidHostTest
./gradlew :androidApp:assembleRelease
ls androidApp/build/outputs/apk/release/ && test -f <first .apk>
```

Three of these lines exist because of what went wrong before `a93a95c`:

- **The SDK step tries the bare package first and falls back to the minor-versioned one.** SDK 37 is
  published as `platforms;android-37.0`; a bare `platforms;android-37` does not exist, so main's
  first two runs (`49107332993`, `49118186029`) each died in 15 s before any gate ran.
- **The release variant is built on every pull request.** R8 only runs there
  (`isMinifyEnabled`/`isShrinkResources` in `androidApp/build.gradle.kts`), with an empty
  `proguard-rules.pro` and reflective Koin/serialization/Ktorfit code — a tag is the worst place to
  discover a minification regression.
- **The timeout is 30 minutes** to pay for that extra build.

The `.github/workflows/` write was refused for the automation token that opened the repository
(`refusing to allow a GitHub App to create or update workflow … without workflows permission`, also
for the Git Data API), so the two files landed as `a93a95c` through the repository owner's own
browser session, not through an app token. A future workflow edit has the same constraint.

### `release-apk.yml` — the tag build

Landed in the same commit (`a93a95c`); nothing in this section is aspirational.

- **Trigger:** a `v*` tag, or `workflow_dispatch` with a tag name. `permissions: contents: write`;
  a run for the same ref is never cancelled half-way because it publishes assets.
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
| `Verify` on `a93a95c` (run `49118407682`) | **success**, 13:57:38Z → 14:03:43Z (~6 min): SDK 37.0 install, the three Weft gates, `compileDebugKotlin` + `testAndroidHostTest`, `assembleRelease`, and the APK-existence check all green | 2026-12-13 |
| `Verify` on `47328e4`, `802c88e` | failure, 15 s each, at `Install the Android SDK platform` (`platforms;android-37` not found) | 2026-12-13 |
| `assembleRelease` (R8 + resource shrinking) | passed for the first time in the `a93a95c` run — the minified APK builds | 2026-12-13 |
| `docs/` tree (16 files) | passed the same `verifyWeftAgents` gate in that run; no doc is read at build time | 2026-12-13 |
| Release `v0.2.0` | published by hand, one APK, sha `07eecce3…`; not built by `release-apk.yml` (the workflow did not exist yet) | 2026-12-13 |

`release-apk.yml` itself is unexercised: no `v*` tag has been pushed since it landed. Its first real
run is the next release, and its tag/`versionName` guard means the release commit must bump
`versionName` and `versionCode` before the tag.

## Local commands

```bash
# what a contributor runs before pushing
./gradlew verifyWeftPlugins verifyWeftDependencies verifyWeftAgents
./gradlew :androidApp:compileDebugKotlin testAndroidHostTest
./gradlew :androidApp:assembleRelease     # the R8 variant CI now builds too
./gradlew :androidApp:assembleDebug       # androidApp/build/outputs/apk/debug/androidApp-debug.apk

# Web target only, and only when that target exists
python3 scripts/verify_compose_resources.py
```

`scripts/verify_compose_resources.py` is the one script in the repository. It guards the Compose
Resources version against the Compose runtime (the blank-page bug on Compose 1.10 / Kotlin 2.5.0);
since this app has no Web target it is inert, but it is kept in step with the catalog so adding one
later does not reintroduce the bug.
