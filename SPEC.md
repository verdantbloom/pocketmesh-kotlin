> **Shared format:** [../MESH-FORMAT.md](https://github.com/verdantbloom/pocketcad/blob/main/MESH-FORMAT.md) overrides anything below that disagrees with it.
> This track's required changes are listed in [../RECONCILIATION.md](https://github.com/verdantbloom/pocketcad/blob/main/RECONCILIATION.md).
> **Licence:** settled as 0BSD for this project's own code. Dependencies keep their own licences.

# pocketcad mesh-kotlin: spec, v1 draft

Track: Blender-style polygon mesh modeler for Android phones, in Kotlin. Written 2026-12-26.
Research and sources: RESEARCH.md. Proposed shared document format: SHARED.md.
Nothing in this spec has been built or run yet. Versions below were read from Maven metadata and vendor
pages today; items marked **[UNVERIFIED]** were not confirmed from a primary source.

Working name of the app: **PocketMesh** (placeholder).

## 1. Goals and non-goals

Goals
1. Box-modelling on a phone with one hand and a thumb: vertices, edges, faces, quads and n-gons.
2. A non-destructive modifier stack (mirror, array, subdivision, solidify, boolean).
3. Open the shared `.pmesh` document written by the other three mesh tracks, and write files they open.
4. Export glTF 2.0 (`.glb`) that passes the Khronos validator; import GLB, OBJ and pocketcad CAD documents.
5. Free and open source end to end, buildable from the command line, installable without Google Play
   services, acceptable to F-Droid.
6. The geometry core is plain Kotlin with no Android dependency, so it is tested on the JVM in seconds.

Non-goals for v1
- Sculpting, dynamic topology, multiresolution. (Different data structure; revisit after M6.)
- Manual UV editing, texture painting, node materials, geometry nodes.
- Animation, rigging, simulation, rendering beyond the viewport.
- Reading `.blend` or FBX. Copying any Blender code (Blender is GPL-2.0-or-later; behaviour is studied
  from its manual only).
- Tablets, foldables, desktop and ChromeOS layouts. Phone portrait first, landscape second.
- Play Store publishing (not planned in this track; the build stays compatible with its rules).

## 2. Prioritised features and milestones

Priority tiers come from the feature inventory in research/r1-features-touch.md. The touch-suitability
ratings there are judgement, not measurement.

| M | Name | Contents | Exit |
|---|---|---|---|
| M0 | Cube on the phone | Gradle project, `:core` + `:app`. Default cube from the core. Orbit, pan, zoom. Tap selects a face. Drag moves the selected face along its normal. Undo, redo. Save and reload the document (`.pmesh.json` in app storage). | Section 10, M0 |
| M1 | Edit basics | Object and Edit mode. Vertex, edge, face select modes; tap, add-to-selection, box select, select all/none. Move, rotate, scale with axis lock and numeric entry. Extrude, inset, delete, dissolve, fill (make face), merge, duplicate. Primitives: plane, cube, cylinder, cone, UV sphere, torus. Several objects, object transforms. Binary `.pmesh`, GLB export, OBJ import and export, Android file picker. | M1 |
| M2 | Loops and precision | Loop cut, edge slide, bevel (edges), loop and ring select, select linked, grow and shrink. Snapping (grid increment, vertex). Pivot choices and global/local/normal orientation. X-ray, hide and reveal. Flat and smooth shading, sharp edges, recalculate normals. Lasso select. | M2 |
| M3 | Modifier stack | Mirror, array, subdivision surface (Catmull-Clark), solidify, triangulate. Reorder, enable, apply. Cage display of the stored mesh over the evaluated mesh. Edge crease. | M3 |
| M4 | Materials and exchange | Material slots, per-face assignment, PBR factors (glTF metallic-roughness). Viewport modes: solid, studio-lit material preview, wireframe. GLB import. Binary STL export. CAD document import without booleans. Shared-fixture conformance runner. | M4 |
| M5 | Booleans and stylus | Boolean modifier and CAD boolean features through Manifold (C++ over JNI). Merge coplanar triangles. Stylus: hover preview, pressure ignored, palm rejection through cancelled touches. Knife tool. | M5 |
| M6 | Scale and release | Large-mesh work: incremental BVH, partial buffer updates, memory budget. Autosave and crash recovery. Accessibility pass. F-Droid metadata. | M6 |

Later, unscheduled: sculpt mode, auto-UV and textures, bevel modifier, vertex colours painting, landscape
and tablet layouts.

## 3. Architecture and module layout

```
mesh-kotlin/
  settings.gradle.kts, build.gradle.kts, gradle/libs.versions.toml, gradle/wrapper/
  core/        Kotlin JVM library. No Android imports. All geometry, documents, IO.
    mesh/        PolyMesh (SoA storage), element handles, Euler operators, validation
    ops/         edit operators: extrude, inset, bevel, loop cut, dissolve, merge ...
    modifiers/   Modifier interface, stack evaluator, mirror, array, subdivision, solidify
    eval/        RenderMesh builder: triangulation, normals, edge and vertex lists
    pick/        ray casting, BVH, screen-space nearest vertex and edge
    doc/         Document, Object, Material, selection, undo history
    io/          pmesh (JSON and binary), GLB, OBJ, STL, CAD import
    math/        Vec3, Mat4, Quat on FloatArray; no allocation in hot paths
  app/         Android application (Compose UI, minSdk 29, target and compile SDK 37)
    viewport/    GLES 3.0 renderer, shaders, camera, GPU buffer management
    input/       gesture state machine (MotionEvent to tool events)
    ui/          Compose screens, tool strip, sheets, numeric entry
    session/     view model, document repository, autosave, file picker glue
  native-boolean/   (M5) Android library, CMake + JNI wrapper around Manifold
  fixtures/         track-local test documents until the shared fixtures exist
```

Rules
- `:app` depends on `:core`. `:core` depends on nothing but the Kotlin standard library and
  kotlinx-serialization-json. `:native-boolean` is behind a `BooleanKernel` interface defined in `:core`.
- Threads: UI thread (Compose), GL thread (renderer), one edit worker thread that owns the document.
  The GL thread never reads the editable mesh. It receives immutable `RenderMesh` snapshots (direct
  `ByteBuffer`s) through a single-slot hand-off.
- The edit worker runs every operator. An operator either completes and commits one undo step, or
  throws and the document is restored from the pre-operation state.
- Renderer and tools talk through small interfaces (`Viewport`, `Tool`, `BooleanKernel`), so the
  renderer or the boolean kernel can be replaced without touching the core.

## 4. Mesh core decision

**Decision: a BMesh-style radial-edge structure stored as struct-of-arrays in Kotlin primitive arrays,
written from scratch in `:core`.**

- Elements: vertex, edge, loop (face corner), face. Three cycles as described in Blender's BMesh design
  document: disk cycle (edges around a vertex), loop cycle (corners around a face), radial cycle (faces
  around an edge). This is the published design, re-implemented, with no Blender code.
- Storage: one `IntArray` or `FloatArray` per field, indexed by element id:
  `vertCo[3n]`, `vertEdge`, `edgeV0`, `edgeV1`, `edgeDiskNext0/Prev0/Next1/Prev1`, `edgeLoop`, `loopVert`,
  `loopEdge`, `loopFace`, `loopNext`, `loopPrev`, `loopRadialNext`, `loopRadialPrev`, `faceLoop`,
  `faceLen`, plus flag bytes (select, hide, sharp, seam, smooth), `faceMaterial`, `edgeCrease`, and corner
  attribute arrays (`loopUV`, `loopColor`). Deleted slots go on a per-element free list. Arrays grow by
  doubling.
- All topology changes go through a small set of Euler operators (make/kill vertex, edge, face; split
  edge; split face; join faces; join edges). Tools are written on top of those and never touch link
  arrays directly.
- `validate()` checks every cycle and is run after every operator in tests and in debug builds.
- N-gons, wire edges, loose vertices and edges with more than two faces are all representable.
  Faces with holes are not (same limit as BMesh).

Why
- Blender's own document says half-edge needs faces for its vertex cycle, while the disk cycle is
  independent of faces, which is what lets wire edges and non-manifold edges live in one structure.
  A modeler passes through non-manifold states all the time (mid-extrude, after delete).
- Few heap objects. ART's default collector is concurrent copying and generational from Android 10, and
  Android's memory guidance warns that allocation inside per-frame loops can push work past the frame
  budget. Primitive arrays give the collector almost nothing to trace.
- Arrays copy cheaply, which makes snapshot undo simple (section 5.4).
- Pure Kotlin: no NDK, nothing to align for 16 KB pages, unit tests run on the desktop JVM.

Rejected alternatives

| Alternative | Why rejected |
|---|---|
| One object per vertex, edge, loop, face (direct BMesh port) | Millions of small objects and references on the ART heap; hard per-app heap limit; GC work grows with the mesh |
| Plain half-edge | Cannot hold wire edges or edges with three or more faces |
| Face-vertex lists only (the file layout) | No adjacency; every edit tool would rebuild connectivity |
| C++ core through JNI (OpenMesh, geometry-central, own code) | JNI marshalling has documented non-trivial cost and pushes toward coarse calls, while editing is thousands of tiny queries; two languages; NDK and ABI work from day one. CGAL and libigl are copyleft |
| Kotlin/Native or Rust core | Leaves the track's language; same JNI boundary |
| OpenSubdiv for subdivision | No documented Android build (its CMake has `NOT ANDROID` guards) **[UNVERIFIED that it cannot be built]**; a CPU Catmull-Clark is small |

Native code is used for exactly one thing: booleans (M5), through Manifold, behind an interface. It
needs closed manifold triangle input and reports an error status otherwise, so it fits the boolean
modifier and nothing else.

## 5. Data model

### 5.1 Document
`Document { name, materials[], objects[] (tree by parent id), meshes[], extensions }`, mirroring SHARED.md
one to one. In memory every `Object` holds: transform (translation, quaternion, scale), `PolyMesh?`,
`modifiers[]`, visibility, and unknown JSON kept for round trip. Units are millimetres, Z up,
right-handed, as in the CAD spec.

### 5.2 Selection and modes
Mode is Object or Edit (one object edited at a time in v1). Select mode is vertex, edge or face.
Selection lives in flag bytes on the elements. Changing select mode converts the selection the way the
Blender manual describes: going up (vertex to edge to face) keeps only complete elements, going down
keeps everything.

### 5.3 Evaluated mesh
`evaluate(object) = modifiers.fold(storedMesh.copy())`. The result is cached per object with a dirty
flag. Position-only edits (dragging) use a fast path: modifiers that preserve topology and the
`RenderMesh` builder update positions and normals in place without re-triangulating.
`RenderMesh` holds: triangle vertex buffer (position, normal, optional UV and colour, face id), edge
line list, vertex point list, and a map from triangle to source face for picking.

### 5.4 Undo
Snapshot undo with copy-on-write per array. Every field array has a version stamp; an undo step stores
references to the arrays that were current before the operator, and only arrays the operator wrote are
copied. A move copies `vertCo` only. History is bounded by bytes (default: one quarter of
`ActivityManager.getMemoryClass()`), oldest steps dropped first. Rejected: inverse commands (every
topology operator would need an exact inverse) and per-element deltas (more code for a saving that is
not needed at v1 mesh sizes). How Blender implements edit-mesh undo was not confirmed.

### 5.5 Numbers
Positions are `Float`. Operators that accumulate error (bevel, booleans, volume and area in tests) compute
in `Double` and store `Float`.

## 6. Rendering

**Decision: own renderer on OpenGL ES 3.0 through `android.opengl.GLES30` and `GLSurfaceView`, in Kotlin,
inside a Compose `AndroidView`.** The renderer sits behind a `Viewport` interface.

Why: a modeler's viewport is mostly overlays (wire, vertex dots, selection, grid, gizmo, x-ray), which
are simple with direct GL and awkward through an engine. It adds no dependency, no native library, no
material compiler, and works for F-Droid as is. OpenGL ES 3.0 is supported from API 18.

Draw passes: (1) solid faces, flat or smooth, lit by a fixed studio rig or a metallic-roughness shader
with material factors; (2) selected-face tint; (3) edges as screen-space quads (two triangles per edge,
expanded in the vertex shader) so width is controllable; (4) vertices as instanced screen-space
quads; (5) grid and axes; (6) gizmo, drawn last without depth test. Depth offset keeps edges in front of
their faces. MSAA 4x through the EGL config.

Picking is on the CPU in `:core`: a BVH over the evaluated triangles for face hits and occlusion tests;
vertices and edges are picked by nearest projected distance within a touch radius (default 24 dp), then
checked for occlusion unless x-ray is on. This keeps picking testable on the JVM.

Rejected alternatives

| Alternative | Why rejected or deferred |
|---|---|
| Filament 1.82.0 (Apache-2.0) | Capable and verified for this use: line and point primitives, `setPolygonOffset`, dynamic `setBufferAt`, 16 KB-aligned arm64 library. Deferred because every material must be compiled with the matching `matc` desktop tool or the `filamat-android` runtime compiler, `View.pick` returns only the renderable and depth, and line width and point size control were not confirmed. Reconsider at M4 if the hand-written material preview is not good enough; the `Viewport` interface is the seam |
| Raw Vulkan | Needs C++ or a binding; far more code for the same picture |
| androidx.webgpu | Only alpha releases (1.0.0-alpha06) |
| SceneView | AR-oriented wrapper over Filament; hides buffer control |
| libGDX | Game framework with its own lifecycle; poor fit with Compose |

Known gaps: the deprecation status of `GLSurfaceView`, the state of ANGLE on current Android, and the
guaranteed GLES version at API 37 were not confirmed **[UNVERIFIED]**. If `GLSurfaceView` is a problem,
the fallback is a `SurfaceView` with an own EGL thread; the renderer code does not change.

## 7. UI and interactions

No primary source was obtained for how Nomad Sculpt, Prisma3D or other phone modelers map gestures, so
this map is a design proposal to be tested with the owner at M0 and M1, not a copy of a convention.

Layout (portrait): viewport fills the screen. Top bar: mode switch, select-mode switch (V/E/F), undo,
redo, menu. Bottom: one-row tool strip that depends on mode, scrollable. A bottom sheet holds tool
options, numeric fields, modifiers and materials; it never covers more than half the screen. Touch
targets are at least 48 dp.

Gestures

| Gesture | Action |
|---|---|
| One-finger drag on empty space or with no tool active | Orbit around the pivot (selection centre, else scene centre) |
| Two-finger drag | Pan |
| Pinch | Zoom toward the pinch centre |
| Two-finger twist | Roll (off by default) |
| Tap | Select the element under the finger; replaces the selection |
| Tap with "add" toggle on | Add to or remove from the selection |
| Long press | Context actions for the element |
| Double tap | Frame the selection |
| Two-finger tap, three-finger tap | Undo, redo (buttons always present as well) |
| Drag with a transform tool active | Apply the tool anywhere on screen, relative to the drag, so the finger never hides the selection |
| Drag on a gizmo handle | Constrained move, rotate or scale |

Transform tools follow Blender's grab/rotate/scale behaviour adapted to touch: choose the tool, drag
anywhere, optional axis-lock chips (X, Y, Z, plane), a numeric field for exact values, confirm on lift,
cancel with the back gesture. Box and lasso select are tools on the strip. Stylus (M5): hover shows the
pick preview; touches the system cancels are rolled back.

All view and tool state survives rotation and process death (saved state plus autosave from M6).

## 8. Import and export

| Format | Read | Write | Milestone | Notes |
|---|---|---|---|---|
| `.pmesh.json` | yes | yes | M0 | SHARED.md, JSON form |
| `.pmesh` | yes | yes | M1 | SHARED.md, binary form |
| `.glb` | M4 | M1 | | Triangulated on export; mm Z-up to metres Y-up; must pass glTF-Validator |
| `.obj` | M1 | M1 | | Keeps n-gons; geometry and UVs only |
| `.stl` binary | no | M4 | | Triangles only, loses topology |
| pocketcad CAD `.json` | M4, booleans M5 | never | | One-way snapshot, SHARED.md section 8 |

Files are opened and saved through the Storage Access Framework, so the app needs no storage permission.
`INTERNET` is its only permission. It is used only by the feedback form, which sends a message, and a picture of the
app's own window if the user leaves it ticked, to become a public GitHub issue. The form says so beside Send, and
nothing is sent before Send is tapped. Document contents, file names and device identifiers are never included.
Cleartext traffic is blocked, and reports waiting for a connection are left out of backups.
All parsers live in `:core` and take streams, so they are fuzzed and tested on the JVM.

## 9. Performance targets

These are goals to be measured on the Pixel 8 Pro. None of them is a measured result, and no source
gave phone benchmark figures. The first measurement happens at M0 and the table is revised then.

| Target | Value | Measured by |
|---|---|---|
| Frame time while orbiting, 100 000 evaluated triangles, edges on | 16.7 ms or less at the 90th percentile | `adb shell dumpsys gfxinfo` and Perfetto |
| Tap to selection visible, 50 000 faces | 50 ms or less | trace sections |
| Drag (move) update, 50 000 faces, 1 000 selected vertices | within one frame | trace sections |
| Extrude or inset commit, 50 000 faces | 100 ms or less | JVM benchmark plus on-device trace |
| Subdivision level 2 of a 5 000-quad cage | 250 ms or less | same |
| Allocation during a steady drag | no per-frame allocations in `:core` hot paths | allocation tracker |
| Cold start to interactive | 1.5 s or less | `adb shell am start -W` |
| APK size, M0 | under 15 MB | file size |

Hard limits: a document larger than the memory budget is refused with a message, never a crash.

## 10. Build and toolchain

Local machine (observed): OpenJDK 25.0.5.1, Gradle 9.8.1, SDK platforms android-35, -36, -37.0, -37.2,
build-tools 35.0.0, 36.0.0, 37.0.0, NDK 30.0.16248370, CMake 4.1.2.

Pins for M0 (all read from Maven metadata or vendor pages on 2026-12-26)

| Component | Version | Note |
|---|---|---|
| Gradle wrapper | 9.9.4 | Runs on JVM 17 to 27. AGP 9.5 needs 9.6.0 or newer. Fallback: the installed 9.8.1 |
| Android Gradle Plugin | 9.5.3 | Maximum API level 37; needs build-tools 36.0.0 or newer; JDK minimum 17 |
| Kotlin Gradle plugin | 2.5.0 | Declared explicitly, see below |
| Compose compiler plugin `org.jetbrains.kotlin.plugin.compose` | 2.5.0 | Same version as Kotlin |
| Compose BOM | 2026.12.00 | ui and foundation 1.13.1, material3 1.5.0 |
| androidx.activity:activity-compose | 1.13.1 | |
| kotlinx-serialization-json | 1.13.0 | Tree API only (`JsonElement`), so no compiler plugin |
| junit | 4.13.2 | Tests only |
| androidx.test:runner, androidx.test.ext:junit | 1.7.0, 1.3.0 | Instrumented tests only |
| compileSdk, targetSdk, minSdk | 37, 37, 29 | minSdk 29 because generational concurrent-copying GC starts at Android 10 |

Known pitfalls, to be handled in the first build session
- AGP 9 has built-in Kotlin: do **not** apply `org.jetbrains.kotlin.android`. Still apply the Compose
  compiler plugin.
- AGP 9.0 to 9.5 default to Kotlin Gradle plugin 2.2.10. Old Kotlin plugins fail on this machine's
  four-part JDK version string (`25.0.5.1`), a pitfall recorded in the local jvm-project-bootstrap skill.
  Put `classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")` in the top-level `buildscript`
  block, which is the documented way to raise it.
- Only JDK 25 is installed. Do not call `jvmToolchain(17)`, which would look for a JDK 17. Compile with
  JDK 25 and set the bytecode target to 17 (`compileOptions` and Kotlin `jvmTarget`).
- No stated maximum JDK for AGP 9.5 was found; its notes list a JDK 25 warning fix, which suggests JDK 25
  is used with it. Not confirmed by a build **[UNVERIFIED]**.
- Whether `compileSdk = 37` resolves to the installed `android-37.0` or `android-37.2` directory is not
  confirmed **[UNVERIFIED]**.
- Gradle 9.9.4's own page says it is tested with AGP up to 9.5.0-alpha10 and Kotlin up to 2.5.0-Beta1;
  the exact pins above are one step past that **[UNVERIFIED as a combination]**.
- `/home` is 95% full: set `GRADLE_USER_HOME` to a directory on `/data` before the first build.
- Background build commands do not inherit earlier `export`s; put them on the same command line.

Commands (standard task names, not run in this wave)
```
./gradlew :core:test
./gradlew :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Native code (M5 only): `:native-boolean` uses `externalNativeBuild` with CMake 4.1.2 and
`ndkVersion "30.0.16248370"`, arm64-v8a first, linked with `-Wl,-z,max-page-size=16384`. Android 15 and
later support 16 KB page devices and any native library must be aligned for them. Manifold documents no
Android build, so M5 starts with a build spike.

## 11. Test plan and acceptance criteria

Layers
1. **Core unit tests (JVM)**: JUnit 4 with `kotlin.test`. Every operator test ends with `validate()`.
2. **Invariant and property tests**: seeded random sequences of operators on random meshes; after each
   step check cycle consistency (`loop.next.prev == loop`, radial and disk cycles close), index ranges,
   no face with a repeated vertex, and for closed manifold meshes the Euler characteristic
   V - E + F = 2 - 2g. Seeds are printed on failure. Hand-rolled generator at first; Kotest property
   (Apache-2.0) if more is needed.
3. **Golden files**: `fixtures/` documents with analytically derived counts, bounding box, area, volume.
   Save and reload must be structurally equal, including unknown keys.
4. **glTF validation**: every exported GLB is checked with the Khronos glTF-Validator (Apache-2.0; a Dart
   tool also published on npm). It is a development-machine tool, not an app dependency.
5. **Cross-track conformance**: the shared fixtures of SHARED.md section 9, once agreed.
6. **Instrumented tests on the Pixel 8 Pro**: Compose UI tests for the screens; gesture tests inject
   touches on the viewport and assert on document state, not pixels.
7. **Screenshots**: `adb exec-out screencap -p` after scripted steps, compared with a tolerance against
   reference images from the same device. JVM screenshot libraries are assumed unable to capture GL
   surfaces **[UNVERIFIED]**.
8. **Performance**: section 9 measurements recorded per milestone in `PERF.md`.

Acceptance per milestone

**M0**
- `./gradlew :core:test` passes on this machine with JDK 25. Tests cover: cube construction (8 vertices,
  12 edges, 6 faces, closed, volume equal to the analytic value within 1e-5 relative), `validate()`,
  move face, undo and redo restoring identical arrays, JSON save and load round trip, ray pick of each
  cube face from six directions.
- `./gradlew :app:assembleDebug` produces an APK with no native libraries of its own.
- The APK installs and starts on the Pixel 8 Pro (API 37) with no crash in `adb logcat` for a
  two-minute scripted session.
- On the phone: the cube is visible; one finger orbits, two fingers pan, pinch zooms; a tap highlights
  the tapped face; dragging moves that face along its normal; undo and redo work; after force-stop and
  restart the saved shape is back.
- `connectedDebugAndroidTest` passes at least: app launches, tap at screen centre selects a face (the
  document reports one selected face), undo restores the original positions.
- One screenshot is captured with `adb` and stored, and orbit frame times for the cube are recorded as
  the baseline.

**M1**
- Each new operator has unit tests with exact expected V, E, F counts on a cube and on a plane, and
  passes 10 000 random-sequence steps without a `validate()` failure.
- Extruding one cube face then moving it gives the analytic volume within 1e-5.
- Primitives match analytic counts (for example a cylinder with n segments: 2n vertices, 3n edges,
  n + 2 faces).
- Binary `.pmesh` round trip is exact. OBJ export then import preserves face sizes. GLB export of every
  fixture has zero validator errors.
- On the phone: build an L-shaped block from the cube using only extrude and move, save, reopen.

**M2**
- Loop cut on a cube adds 4 vertices, 8 edges, 4 faces per cut and keeps the mesh closed.
- Bevel of one cube edge yields the analytic volume for the given width within 1e-4.
- Snapped moves land exactly on grid multiples. Selection-mode conversion matches the rules in 5.2.
- On the phone: lasso and box select behave the same with x-ray on and off as specified.

**M3**
- Mirror of a half cube across X with merge is closed and has the full cube's volume.
- Array count k gives k times the vertex count. Subdivision of a cube: level 1 has 26 vertices and
  24 quads; level n has 6 * 4^n quads; the mesh stays closed.
- Solidify of a unit plane with thickness t is closed with volume area * t within 1e-4.
- Evaluation never changes the stored mesh (array equality before and after).
- Section 9 subdivision target measured and recorded.

**M4**
- Materials round-trip through `.pmesh` and appear field for field in exported GLB.
- GLB import of our own export gives the same bounding box, area and volume within 1e-4.
- Every non-boolean fixture in the top-level CAD `fixtures/` imports closed, with volume and bounding
  box within 1e-3 relative (the CAD conformance rule).
- Shared mesh fixtures pass, if agreed by then.

**M5**
- `:native-boolean` builds for arm64-v8a and its library has 16 KB-aligned load segments (checked with
  `readelf -lW`).
- Cube minus cylinder, cube union shifted cube, and sphere intersect cube match analytic volumes within
  1e-3 and are closed. Non-closed input is refused with a message.
- All CAD fixtures import. Cancelled stylus or palm touches leave the document unchanged.

**M6**
- Section 9 targets met or the table revised with measured numbers and a reason.
- Kill during save never leaves an unreadable file (write to temp, then rename).
- A clean checkout builds with one command using only free repositories (Maven Central, Google Maven).

## 12. Licences

Proposed app licence: **Apache-2.0** (decision for the owner; see open questions). It is compatible
with every dependency below. It means no Blender, CGAL, libigl or MeshLab code may be copied in.

| Dependency | Used in | Licence | How verified |
|---|---|---|---|
| Kotlin standard library, kotlin-test, Kotlin Gradle plugin, Compose compiler plugin 2.5.0 | all | Apache-2.0 | LICENSE in JetBrains/kotlin |
| Android Gradle Plugin 9.5.3 | build | Apache-2.0 | **[UNVERIFIED]**, licence file not fetched |
| Gradle 9.9.4 | build | Apache-2.0 | **[UNVERIFIED]**, licence file not fetched |
| AndroidX Compose (BOM 2026.12.00), activity-compose 1.13.1 | app | Apache-2.0 | LICENSE.txt in androidx/androidx; per-artifact POMs not checked |
| kotlinx-serialization-json 1.13.0 | core | Apache-2.0 | LICENSE.txt in Kotlin/kotlinx.serialization |
| JUnit 4.13.2 | tests only | EPL-1.0 | LICENSE-junit.txt in junit-team/junit4 |
| androidx.test runner 1.7.0, ext.junit 1.3.0 | device tests only | Apache-2.0 | LICENSE in android/android-test |
| Android platform APIs (GLES, GLSurfaceView) | app | part of the Android SDK | SDK licence terms not reviewed **[UNVERIFIED]** |
| Manifold v4.0.0 | M5 | Apache-2.0 | LICENSE in elalish/manifold |
| Kotest property (optional) | tests | Apache-2.0 | LICENSE in kotest/kotest; version not pinned |
| Khronos glTF-Validator | dev tool | Apache-2.0 | LICENSE in the repository |
| Own ear-clipping triangulator | core | ours | Written from the published algorithm; mapbox earcut.hpp (ISC) may be consulted |

Not used: Filament (Apache-2.0), OpenSubdiv (Tomorrow Open Source Technology License 1.0), OpenCascade
(LGPL-2.1 with exception), CGAL and libigl (GPL family).

## 13. Risks

| Risk | Effect | Mitigation |
|---|---|---|
| JDK 25 with AGP 9.5.3 and Kotlin 2.5.0 has not been built here | M0 blocked on build errors | First task of M0 is an empty-app build; fallbacks are Gradle 9.8.1 and AGP 9.6.0 when stable |
| SoA topology code is error-prone (manual links and free lists) | Corrupt meshes | Euler-operator layer, `validate()` after every operator in tests, random-sequence tests from M1 |
| Touch precision on dense meshes | Wrong element picked | Touch radius with nearest-element ranking, zoom-to-selection, x-ray, offset drag for transforms; test with the owner |
| Gesture map is not grounded in other apps (research gap) | Unfamiliar controls | Keep the map in one table-driven class; revisit after a hands-on survey |
| GLES future on Android (ANGLE, `GLSurfaceView` status unknown) | Renderer rework | `Viewport` interface; Filament is the documented fallback |
| Hand-written PBR preview looks poor | M4 slips | Filament behind the same interface |
| Manifold has no documented NDK build | M5 slips | Spike first; fallback is the external `manifold3d` Java binding (licence unverified) or deferring booleans |
| Memory on large meshes with snapshot undo | Out-of-memory | Byte-bounded history, refuse oversize documents, measure at M1 |
| Shared format changes during reconciliation | Rework in `io/` | IO isolated in one package; document model mirrors the file one to one |
| Catmull-Clark details differ between tracks | Conformance failures | Fix the rule in SHARED.md before writing fixtures |
| `/home` nearly full | Gradle cache fills the disk | `GRADLE_USER_HOME` on `/data` |

## 14. Open questions

1. App licence: Apache-2.0 as proposed, or GPL-3.0-or-later (which would allow studying and porting
   Blender code, and would bind all four mesh tracks if code is shared)?
2. Is OpenGL ES acceptable as the renderer, or is Filament or Vulkan wanted from the start?
3. minSdk 29: is support for older phones wanted?
4. Is sculpting really out of v1? It is what phone users of Nomad Sculpt expect, but it is a second
   data structure and a second app in effort.
5. App name and application id (placeholder `PocketMesh`; no id chosen).
6. Should the mesh app embed the cad-kotlin core to open CAD files directly, or only accept `.pmesh`
   and `.glb` exported by the CAD app?
7. Is F-Droid the intended distribution channel? It affects nothing until M6 but rules out any
   proprietary dependency from the start.
8. The shared-format questions in SHARED.md section 10.
