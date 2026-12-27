# pocketcad mesh-kotlin: research findings

Date: 2026-12-26. Five research subagents ran in parallel; their full reports are in `research/`:

| File | Question |
|---|---|
| research/r1-features-touch.md | Blender feature inventory, touch subset, phone-modeler survey |
| research/r2-mesh-core.md | Mesh data structures on ART, modifiers, subdivision, sculpt, undo, native alternative |
| research/r3-rendering-input.md | Rendering stack, touch and stylus input |
| research/r4-priorart-formats-testing.md | Prior art, licences, file formats, testing |
| research/r5-toolchain.md | Build toolchain versions and compatibility |

How to read this file
- **[LEAD]**: I fetched the primary source myself after the subagents finished and saw the stated fact.
- **[SUB]**: reported by a subagent with a fetched source; I did not recheck it.
- **[UNVERIFIED]**: not confirmed from a primary source by anyone. Do not rely on it.

Nothing was built or run. No benchmark was measured, and no source gave phone benchmark figures.

## 1. Claims the design rests on, checked by the lead

| # | Claim | Result | Source |
|---|---|---|---|
| 1 | Local toolchain: OpenJDK 25.0.5.1, Gradle 9.8.1, platforms android-35/-36/-37.0/-37.2, build-tools 35.0.0/36.0.0/37.0.0, NDK 30.0.16248370, CMake 4.1.2 | [LEAD] observed with `java -version`, `gradle --version`, `ls ~/Android/Sdk/...` | local machine |
| 2 | Latest stable AGP is 9.5.3; 9.6.0 is at rc01, 9.7.0 at alpha01 | [LEAD] | https://dl.google.com/android/maven2/com/android/tools/build/gradle/maven-metadata.xml |
| 3 | AGP 9.5: maximum API level 37, Gradle minimum 9.6.0, build-tools minimum 36.0.0, default NDK 28.2.13676358, JDK minimum and default 17; 9.5.0 fixed "Warning in generateReleaseRFile task when using JDK 25" | [LEAD] No maximum JDK is stated | https://developer.android.com/build/releases/gradle-plugin |
| 4 | Current Gradle is 9.9.4; it runs on JVM 17 to 27; JDK 25 supported for running Gradle from 9.1.0; tested with AGP 9.0 to 9.5.0-alpha10 and Kotlin 2.0.0 to 2.5.0-Beta1 | [LEAD] | https://services.gradle.org/versions/current , https://docs.gradle.org/current/userguide/compatibility.html |
| 5 | Latest stable Kotlin Gradle plugin is 2.5.0 (2.5.20-Beta1 exists) | [LEAD] | https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-gradle-plugin/maven-metadata.xml |
| 6 | AGP 9.0+ has built-in Kotlin, on by default; `org.jetbrains.kotlin.android` must not be applied; AGP 9.0 to 9.5 use KGP 2.2.10 unless a higher one is put on the `buildscript` classpath; AGP 9.6+ defaults to 2.5.0 | [LEAD] | https://developer.android.com/build/releases/agp-9-0-0-release-notes , https://developer.android.com/build/migrate-to-built-in-kotlin |
| 7 | Compose BOM 2026.12.00 is the newest; it maps ui, foundation and ui-test-junit4 to 1.13.1 and material3 to 1.5.0 | [LEAD] | https://dl.google.com/android/maven2/androidx/compose/compose-bom/maven-metadata.xml and the 2026.12.00 POM |
| 8 | activity-compose latest stable 1.13.1; androidx.test runner 1.7.0; androidx.test.ext:junit 1.3.0; junit 4.13.2; kotlinx-serialization-json 1.13.0 | [LEAD] | Google Maven and Maven Central `maven-metadata.xml` for each artifact |
| 9 | Android 17 is set up with `compileSdk = 37` and `targetSdk = 37` | [LEAD] | https://developer.android.com/about/versions/17/setup-sdk |
| 10 | 16 KB pages: supported from Android 15; apps with only Kotlin/Java code already comply; Google Play blocks non-compliant updates from 2027-02-01 for apps targeting API 35+ | [LEAD] | https://developer.android.com/guide/practices/page-sizes |
| 11 | OpenGL ES 3.0 is supported from API 18, 3.1 from API 21, 3.2 from API 24 | [LEAD] | https://developer.android.com/develop/ui/views/graphics/opengl/about-opengl |
| 12 | ART: concurrent copying collector is the default from Android 8, uses a bump-pointer thread-local allocator, and is generational from Android 10 | [LEAD] | https://source.android.com/docs/core/runtime/gc-debug |
| 13 | BMesh: non-manifold boundary representation comparable to the radial edge structure; vertices, edges, loops, faces; disk, loop and radial cycles; n-gons; wire edges; the disk cycle is independent of face data "unlike half edge"; faces with holes were left as future work | [LEAD] | https://developer.blender.org/docs/features/objects/mesh/bmesh/ |
| 14 | glTF 2.0: right-handed, metres; mesh primitive `mode` has exactly the constants 0 to 6; any object may carry `extras`; GLB magic 0x46546C67, JSON chunk 0x4E4F534A, BIN chunk 0x004E4942 | [LEAD] | https://github.com/KhronosGroup/glTF/blob/main/specification/2.0/Specification.adoc , https://github.com/KhronosGroup/glTF/blob/main/specification/2.0/schema/mesh.primitive.schema.json |
| 15 | Neither FB_ngon_encoding nor EXT_mesh_polygon is in the Khronos extension registry on `main` (EXT_mesh_manifold is) | [LEAD] HTTP 404 for both README paths under `extensions/2.0/Vendor/`. That the pull requests 1620 and 2570 are still open is [SUB] | https://github.com/KhronosGroup/glTF/tree/main/extensions/2.0/Vendor |
| 16 | Manifold: Apache-2.0, latest release v4.0.0, needs manifold meshes as input and returns an error status otherwise, no required dependencies, README lists an external Java binding and never mentions Android | [LEAD] | https://github.com/elalish/manifold (LICENSE, README, releases/latest) |
| 17 | Filament: Apache-2.0, latest release v1.82.0, also on Maven Central with filamat-android, gltfio-android and filament-utils-android at 1.82.0; AAR manifest minSdkVersion 21; arm64-v8a `libfilament-jni.so` has all LOAD segments aligned to 0x4000 | [LEAD] downloaded the AAR, ran `readelf -lW`, then deleted it | https://repo1.maven.org/maven2/com/google/android/filament/filament-android/1.82.0/ |
| 18 | Filament Java API: primitive types POINTS, LINES, LINE_STRIP, TRIANGLES, TRIANGLE_STRIP; `MaterialInstance.setPolygonOffset`, `setDepthCulling`, `setDepthWrite`, `setCullingMode`; `VertexBuffer.setBufferAt`; `IndexBuffer` USHORT and UINT; `View.pick` whose result carries `renderable`, `depth`, `fragCoords` only | [LEAD] | https://github.com/google/filament/tree/main/android/filament-android/src/main/java/com/google/android/filament |
| 19 | Licences: Kotlin, kotlinx.serialization, androidx, android-test, Kotest, glTF-Validator are Apache-2.0; JUnit 4 is EPL-1.0; earcut.hpp is ISC (latest v3.2.5); OpenSubdiv is the Tomorrow Open Source Technology License 1.0, which says it differs from Apache-2.0 in the trademark section | [LEAD] first lines of each repository's licence file | raw.githubusercontent.com for JetBrains/kotlin, Kotlin/kotlinx.serialization, androidx/androidx, android/android-test, kotest/kotest, KhronosGroup/glTF-Validator, junit-team/junit4, mapbox/earcut.hpp, PixarAnimationStudios/OpenSubdiv |
| 20 | 3MF core spec default unit is millimetre | [LEAD] | https://github.com/3MFConsortium/spec_core |

Checks that failed or changed a subagent's conclusion
- r3 recommended Filament and listed polygon offset and minSdk as unverified. I confirmed both exist
  (rows 17 and 18), and still chose OpenGL ES for the reasons in SPEC.md section 6. A search of
  Filament's `docs/Materials.md.html` found no `pointSize` or line-width setting, so those stay
  **[UNVERIFIED]**.
- I could not confirm whether `GLSurfaceView` is deprecated: the reference pages returned no readable
  text to `curl` **[UNVERIFIED]**.
- The GitHub API hit its unauthenticated rate limit during my checks, so release tags were read from the
  `releases/latest` redirect instead. glTF-Validator has no "latest" release redirect; r4 reports tag
  `2.0.0-dev.3.10` [SUB].
- glTF "+Y up" is [SUB] (r4, spec section "coordinate system and units"); my own search matched only
  the right-handed and metres sentences.

## 2. Blender features and touch (r1)

- Blender 5.3 manual pages fetched for selection modes, snapping, pivot point, transform orientation,
  the Subdivision Surface modifier, and the mesh-editing and UV indexes [SUB].
  https://docs.blender.org/manual/en/latest/modeling/meshes/selecting/introduction.html ,
  https://docs.blender.org/manual/en/latest/editors/3dview/controls/snapping.html ,
  https://docs.blender.org/manual/en/latest/editors/3dview/controls/pivot_point/index.html ,
  https://docs.blender.org/manual/en/latest/editors/3dview/controls/orientation.html ,
  https://docs.blender.org/manual/en/latest/modeling/modifiers/generate/subdivision_surface.html
- Behaviour taken into the spec [SUB]: switching select mode upward keeps only complete elements and
  downward keeps everything; several select modes can be active at once; box, circle and lasso select
  miss hidden vertices unless X-Ray is on; Subdivision Surface cannot edit the subdivided geometry.
- Modifiers are evaluated top to bottom and order changes the result; Multires must come before
  topology-changing modifiers [SUB].
  https://docs.blender.org/manual/en/latest/modeling/modifiers/introduction.html
- The touch-suitability column and the must/should/later/never tiers are the subagent's judgement.
- Phone-modeler survey, confirmed parts only [SUB]: Nomad Sculpt is a paid app per store and its Play
  listing names multiresolution, voxel remesh, dynamic topology, auto-UV and glTF/OBJ/STL export
  (https://nomadsculpt.com/); Shapr3D is subscription-based with no Android version listed
  (https://www.shapr3d.com/); uMake is a subscription on Apple platforms (https://umake.com/); Womp is a
  browser editor built on signed distance fields (https://womp.com/).
- **[UNVERIFIED]**: gesture, undo and palette conventions of every surveyed app; anything about
  Prisma3D, Forger, Shapeyard, Sculpt+, Feather 3D, Valence 3D; Blender's 2025 tablet effort; the
  Blender manual pages for materials, sculpt, extrude, bevel and the individual modifiers other than
  Subdivision Surface.

## 3. Mesh core on ART (r2)

- Android memory guidance: each app has a hard heap limit, `getMemoryClass()` reports it in MB, and
  garbage collection during intensive loops can push work past the 16 ms frame threshold [SUB].
  https://developer.android.com/topic/performance/memory-overview
- JNI guidance: "marshalling across the JNI layer has non-trivial costs"; prefer few coarse calls;
  region calls avoid pinning [SUB]. https://developer.android.com/training/articles/perf-jni
- Dynamic topology subdivides and collapses edges during a stroke; Multires adds sculptable levels [SUB].
  https://docs.blender.org/manual/en/latest/sculpt_paint/sculpting/tool_settings/dyntopo.html
- OpenSubdiv's CMake contains `NOT ANDROID` guards and no Android build is documented [SUB].
  https://github.com/PixarAnimationStudios/OpenSubdiv
- CGAL files are GPL or LGPL; libigl's licence file is GPL-3.0 (an MPL2 file also exists, scope not
  read); MeshLab and VCGlib are GPL-3.0; geometry-central, meshoptimizer, xatlas, cgltf, tinygltf, JOML
  are MIT; kotlin-math is Apache-2.0 [SUB].
- The struct-of-arrays layout, the snapshot undo and the separate sculpt representation are design
  inferences, not sourced facts.
- **[UNVERIFIED]**: the concurrent mark-compact collector and which collector a Pixel 8 Pro on API 37
  uses; `largeHeap` semantics; direct `ByteBuffer` versus array JNI cost; how Blender implements
  edit-mesh undo and evaluated-mesh caching; BVH internals of Blender and Nomad Sculpt; Catmull-Clark
  rules (the 1978 paper was not fetched); any Kotlin ear-clipping port; licence and state of the
  `manifold3d` Java binding; whether Manifold or OpenSubdiv build with the NDK; any achievable face
  count on a phone.

## 4. Rendering and input (r3)

- Filament's README lists OpenGL ES 3.0+ and Vulkan 1.0 for Android; points, lines and line strips are
  supported, line loops and triangle fans are not [SUB]. https://github.com/google/filament
- SceneView 4.83.1 is Apache-2.0 and depends on Filament; libGDX 1.14.2 is Apache-2.0; wgpu is
  Apache-2.0; `androidx.webgpu` exists only as 1.0.0-alpha01 to alpha06 [SUB].
  https://dl.google.com/android/maven2/androidx/webgpu/group-index.xml
- Stylus: tool type, pressure, tilt and hover are exposed on `MotionEvent`; `ACTION_CANCEL` and
  `FLAG_CANCELED` mark touches to discard (palm rejection); `androidx.input:input-motionprediction` is at
  1.0.1 and `androidx.graphics:graphics-core` at 1.0.4 [SUB].
  https://developer.android.com/develop/ui/views/touch-and-input/stylus-input/advanced-stylus-features
- Compose exposes pointer type through `pointerInput` [SUB].
  https://developer.android.com/develop/ui/compose/touch-input/pointer-input/understand-gestures
- **[UNVERIFIED]**: Vulkan versions guaranteed per API level; ANGLE status on Android 15 and later and on
  Pixel devices; `GLSurfaceView` status; GLES version guaranteed at API 37; Filament line width, point
  size and MSAA on the GLES backend; `AndroidExternalSurface` semantics; `ScaleGestureDetector` details;
  every competitor gesture mapping; Pixel 8 Pro GPU and display refresh rate.

## 5. Prior art, formats, testing (r4)

- Blender's source files carry `GPL-2.0-or-later` (one file sampled) [SUB].
  https://github.com/blender/blender
- No free-software mesh modeler was found on F-Droid, only model viewers. Two MIT-licensed GitHub
  projects claim Android modelling (`loduf645/Facet`, `PedjoeangSolo/taliat3d`); maturity unknown [SUB].
  https://search.f-droid.org/?q=3d+model
- OBJ faces are arbitrary polygons (https://paulbourke.net/dataformats/obj/); PLY is a polygon format
  (https://paulbourke.net/dataformats/ply/); STL facets are triangles
  (https://www.loc.gov/preservation/digital/formats/fdd/fdd000506.shtml); USD's `UsdGeomMesh` uses
  `faceVertexCounts` (https://openusd.org/release/api/class_usd_geom_mesh.html) [SUB].
- OpenCascade is LGPL-2.1 with the "Open CASCADE exception 1.0"; only the opening lines of the exception
  were read [SUB]. https://github.com/Open-Cascade-SAS/OCCT
- glTF-Validator is written in Dart and published on npm as `gltf-validator` [SUB].
  https://github.com/KhronosGroup/glTF-Validator
- Kotest (6.3.0) is Apache-2.0, jqwik (1.10.2) is EPL-2.0, Roborazzi and Paparazzi are Apache-2.0 [SUB].
- **[UNVERIFIED]**: whether Roborazzi, Paparazzi or Compose Preview Screenshot Testing can capture GL
  surfaces (assumed not); licences of Robolectric, Espresso, UI Automator, JankStats; the two Java earcut
  ports; details of 3MF beyond its unit, PLY per-corner data, FBX, `.blend`, OpenMesh OM, Alembic;
  USD library size; quad-remesher licences (Instant Meshes, QuadriFlow); GPL compatibility statements
  from the FSF; whether JglTF runs on Android; ZIP library availability and licences for Swift and the
  browser.

## 6. Toolchain (r5)

- Kotlin 2.5.0 was released 2026-12-02 and can target Java 28 bytecode [SUB].
  https://kotlinlang.org/docs/whatsnew25.html
- Okio 3.19.0 is Apache-2.0 (not used in the spec) [SUB].
- Google Play requires new apps and updates to target API 36 or higher from 2026-08-31 [SUB].
  https://developer.android.com/google/play/requirements/target-sdk
- F-Droid: the app must be free software; proprietary analytics, ads and Play Services are not allowed;
  prebuilt free binaries from Maven Central and Google Maven are accepted; F-Droid builds from source
  [SUB]. https://f-droid.org/docs/Inclusion_Policy/
- Manifold's CMake needs 3.18 or newer; `MANIFOLD_PAR` is off by default [SUB].
- **[UNVERIFIED]**: a maximum JDK for AGP 9.5; that JDK 25, Gradle 9.9.4, AGP 9.5.3 and Kotlin 2.5.0
  build together (no build was run); whether `compileSdk = 37` picks platform 37.0 or 37.2; whether
  Android 17 is final and installed on the test phone beyond the "API 37" given in the brief; whether
  NDK 30 aligns to 16 KB by default; `externalNativeBuild` and prefab DSL details in AGP 9; exact Gradle
  task names (standard names, from memory); compatibility of kotlinx-serialization 1.13.0 with Kotlin
  2.5.0; licences of AGP and Gradle themselves.

## 7. Gaps worth a second pass

1. Hands-on or documented gesture conventions of Nomad Sculpt and Prisma3D on Android.
2. A real build of the empty M0 project, which settles most toolchain unknowns at once.
3. A Manifold NDK build spike before M5 is scheduled.
4. ANGLE and `GLSurfaceView` status on Android 17.
5. Catmull-Clark boundary and crease rules from the paper and the OpenSubdiv documentation, needed for
   the shared fixtures.
