# r5 – Build toolchain facts (verified 2026-12-26)

## Locally installed toolchain (observed, read-only commands)
- JDK: OpenJDK 25.0.5.1 (2026-11-17), Ubuntu build
- Gradle (system): 9.8.1 (built 2026-10-07)
- ~/Android/Sdk: build-tools 35.0.0, 36.0.0, 37.0.0; platforms android-35, android-36, android-37.0 (ApiLevel 37.0, ext level 22), android-37.2 (ApiLevel 37.2, ext level 24); ndk 30.0.16248370; cmake 4.1.2 (`cmake --version` = 4.1.2); also cmdline-tools, emulator, platform-tools, system-images.

## Version table
| Component | Latest stable (verified) | Source | Notes |
|---|---|---|---|
| AGP | 9.5.3 (stable). 9.6.0-rc01 and 9.7.0-alpha01 also on Google Maven, not stable | https://dl.google.com/android/maven2/com/android/tools/build/gradle/maven-metadata.xml ; https://developer.android.com/build/releases/agp-9-5-0-release-notes | 9.5: max API 37; min Gradle 9.6.0; min Build Tools 36.0.0; default NDK 28.2.13676358; JDK min/default 17 |
| Gradle | 9.9.4 (published 2026-12-10) | https://api.github.com/repos/gradle/gradle/releases/latest ; https://docs.gradle.org/current/userguide/compatibility.html | Runs on JVM 17–27 (docs: "28 and later not yet supported"); JDK 25 tested from 9.1.0 |
| Kotlin | 2.5.0 (released 2026-12-02). 2.5.20-Beta1 is on Central, not stable | https://kotlinlang.org/docs/whatsnew25.html ; https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/maven-metadata.xml | Supports Java 28 bytecode target. Gradle docs say Gradle tested with Kotlin 2.0.0–2.5.0-Beta1 (embedded Kotlin differs from KGP) |
| Compose compiler Gradle plugin `org.jetbrains.kotlin.plugin.compose` | 2.5.0 (versioned in lockstep with Kotlin) | https://repo1.maven.org/maven2/org/jetbrains/kotlin/plugin/compose/org.jetbrains.kotlin.plugin.compose.gradle.plugin/maven-metadata.xml | Still needed with built-in Kotlin |
| Compose BOM | 2026.12.00 (latest in Google Maven metadata; no pre-release suffix) | https://dl.google.com/android/maven2/androidx/compose/compose-bom/maven-metadata.xml | Maps ui 1.13.1, material3 1.5.0 (from the BOM pom) |
| Filament (filament-android) | 1.82.0 (GitHub release 2026-12-14) | https://repo1.maven.org/maven2/com/google/android/filament/filament-android/maven-metadata.xml ; https://api.github.com/repos/google/filament/releases/latest | AAR manifest minSdkVersion=21; Apache-2.0 per POM; AAR has arm64-v8a, armeabi-v7a, x86, x86_64 libfilament-jni.so |
| kotlinx-serialization-json / -cbor | 1.13.0 | https://repo1.maven.org/maven2/org/jetbrains/kotlinx/kotlinx-serialization-json/maven-metadata.xml | Licence Apache-2.0 (POM) |
| Okio | 3.19.0 | https://repo1.maven.org/maven2/com/squareup/okio/okio/maven-metadata.xml | Licence Apache 2.0 (POM) |
| Manifold (elalish) | v4.0.0 (2026-12-09); previous v3.5.5 | https://api.github.com/repos/elalish/manifold/releases | See Native build notes |
| CMake (SDK) | 4.1.2 installed | observed | |

## JDK 25 compatibility analysis
- Gradle: JDK 25 is officially supported for running Gradle since 9.1.0 (docs table); 9.8.1 (installed) and 9.9.4 are fine. Source: https://docs.gradle.org/current/userguide/compatibility.html
- AGP 9.5 lists JDK 17 as minimum and default (no stated maximum). The 9.5.0 fixed-issues list includes "Warning in generateReleaseRFile task when using JDK 25", so JDK 25 is an expected configuration, and a warning bug was fixed in 9.5.0. Source: AGP 9.5.0 release notes URL above. I did not find an explicit "max JDK" statement. [UNVERIFIED] as a guarantee; an actual build has not been run (research only).
- Kotlin 2.5.0 can target up to Java 28 bytecode, so running on 25 is fine (kotlinlang whatsnew25).
- Practical rule: JDK 25 may run Gradle/AGP; set Java/Kotlin compile target to 17 (AGP default is 17-compatible; AGP 9.0 notes show default source/target moved 8→11). Android code is dexed anyway; pin `jvmToolchain`/`compileOptions` to 17 for safety. [recommendation, not a sourced claim]

## Built-in Kotlin (AGP 9)
- AGP 9.0 enables built-in Kotlin by default: you no longer apply `org.jetbrains.kotlin.android` / `kotlin-android`; that plugin is incompatible with the new DSL. Source: https://developer.android.com/build/releases/agp-9-0-0-release-notes
- AGP 9.0 has a runtime dependency on KGP 2.2.10 (min). In 9.0–9.5, lower KGP gets upgraded to 2.2.10. To use a newer Kotlin (2.5.0) declare KGP 2.5.0 on the build classpath (e.g. via the Compose plugin or buildscript dependency). The page says in AGP 9.6+ the default KGP is 2.5.0 and you can declare a version directly. Same page; AGP 9.6 notes: https://developer.android.com/build/releases/agp-9-6-0-release-notes (referenced, not fetched).
- Still apply `org.jetbrains.kotlin.plugin.compose` for Compose. kapt is incompatible with built-in Kotlin (use KSP). Opt-out: `android.builtInKotlin=false` (AGP 9.0–9.5 only for old KGP).
- AGP 9.0 also removes the old DSL types/variant API (use `androidComponents`).

## Recommended version pins for a minimal app
(Choose stable only.)
- Gradle wrapper 9.9.4 (min for AGP 9.5.x is 9.6.0)
- AGP 9.5.3 (stable; supports API 37). AGP 9.6.0-rc01 is RC, avoid.
- Kotlin 2.5.0 + `org.jetbrains.kotlin.plugin.compose` 2.5.0 (no `kotlin.android` plugin)
- Compose BOM 2026.12.00
- Filament 1.82.0 (`com.google.android.filament:filament-android`, plus `gltfio-android`/`filament-utils-android` if needed; those artifacts not checked)
- kotlinx-serialization-json/cbor 1.13.0; Okio 3.19.0
- compileSdk 37 (AGP 9.5 max; installed platforms 37.0 and 37.2), targetSdk 37 (default target follows compileSdk in 9.0), minSdk 26+ app choice (Filament needs ≥21), buildTools 37.0.0 (≥36.0.0 required), ndkVersion "30.0.16248370", JDK 25 to run Gradle.
- Whether AGP 9.5.3 accepts `compileSdk = 37` with platform dir `android-37.0` vs `37.2` (minor-API syntax `release(37, minorApiLevel = 2)`): [UNVERIFIED].

## Android API 37
- Android 17 = API 37 (developer.android.com/about/versions/17: betas Feb–Apr 2026, Beta 3 reached platform stability 2026-03-26; page last updated 2026-07-01). Final stable release date/status from that page: [UNVERIFIED]. Local SDK has non-preview platforms android-37.0 and android-37.2 (CodeName empty, PreviewSdkInt=0), implying released SDKs. Pixel 8 Pro getting Android 17 stable: [UNVERIFIED].
- Google Play: from 2026-08-31 new apps/updates must target API 36+ (extension to 2026-11-01 available). Source: https://developer.android.com/google/play/requirements/target-sdk

## Native build notes
- AGP supports `externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "4.1.2" } }` and `ndkBuild`; the SDK-installed CMake here is 4.1.2; `ndkVersion = "30.0.16248370"` for NDK pin. (Shape from knowledge; AGP 9.5 notes list NDK default 28.2.13676358.) Prefab consumption is via `buildFeatures { prefab = true }` [UNVERIFIED, not fetched this session].
- Filament Java/Kotlin API is a prebuilt AAR with JNI libs; no CMake needed to use it.
- Manifold v4.0.0: Apache-2.0 (GitHub licence API/README). Root CMakeLists requires CMake ≥3.18; options include `MANIFOLD_PAR` (default OFF), `MANIFOLD_TEST` (default ON, turn OFF when cross-compiling). A grep of the root CMakeLists.txt and README for "android" returned nothing: no documented Android/NDK support in the CMake build or README. Cross-compile with NDK toolchain file is plausible but untested: [UNVERIFIED]. C API exists (README table "C: internal"); an external Java binding exists (CommonWealthRobotics/manifold3d-java). Sources: https://github.com/elalish/manifold/blob/master/README.md ; https://raw.githubusercontent.com/elalish/manifold/master/CMakeLists.txt

## 16 KB page size
- Google Play: all apps targeting API 35+ must support 16 KB page sizes on 64-bit devices; from 2027-02-01 updates that do not are blocked. Pure Java/Kotlin apps already comply. Source: https://developer.android.com/guide/practices/page-sizes
- Filament 1.82.0 arm64-v8a `libfilament-jni.so` (downloaded the AAR, `readelf -lW`): all LOAD segments have alignment 0x4000 (16 KB). So it is 16 KB aligned. Only arm64 was checked; other ABIs not inspected. Source: https://repo1.maven.org/maven2/com/google/android/filament/filament-android/1.82.0/filament-android-1.82.0.aar
- Page also documents RELRO end-address check, `check_elf_alignment.sh`, and compat mode (`android:pageSizeCompat`). Own native libs: NDK 30 builds are expected to default to 16 KB alignment [UNVERIFIED for r30; page text on NDK versions was not read in the portion fetched]. Safe flag: `-Wl,-z,max-page-size=16384`.

## Distribution (F-Droid)
Source: https://f-droid.org/docs/Inclusion_Policy/
- App must be FLOSS (e.g. GPL/Apache). Binary deps must come from source builds or Debian; prebuilt FLOSS binaries are allowed from trusted Maven repos (Maven Central, Google Maven, etc.) if freely licensed.
- Proprietary tracking/ads/analytics (Google Play Services, Firebase, Crashlytics) are forbidden. Build uses a FLOSS toolchain on F-Droid infrastructure from public source; they compile and verify. Reproducible builds are encouraged via that build transparency policy (details of reproducible-build verification not read: [UNVERIFIED]).
- All chosen libs (Filament, kotlinx-serialization, Okio, Compose, Manifold) are Apache-2.0 per POM/README; AndroidX licence not verified individually [UNVERIFIED].

## Command-line build/test commands
(Standard Gradle/AGP tasks; not executed here.)
```
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew connectedDebugAndroidTest      # needs device/emulator; "connectedAndroidTest" via task name
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Wrapper: `gradle wrapper --gradle-version 9.9.4`. Set `ANDROID_HOME=~/Android/Sdk` / `sdk.dir` in local.properties. Task names are from knowledge, not fetched: [UNVERIFIED].

## Unverified items
- Explicit max JDK for AGP 9.5 (only min/default 17 and the JDK 25 warning fix are documented).
- AGP 9.6 release notes not fetched (only referenced in 9.0 page).
- API 37 final release status; Pixel 8 Pro update; compileSdk 37 vs 37.2 DSL.
- Prefab/externalNativeBuild DSL specifics; NDK 30 default 16 KB alignment; Filament non-arm64 ABIs alignment.
- Manifold Android support (none documented); AndroidX/Compose licence; F-Droid reproducibility details; gltfio/filament-utils versions.
- Task names/commands above.
