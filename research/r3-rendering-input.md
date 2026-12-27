# R3 — Rendering stack + touch/stylus input (pocketcad mesh-kotlin)
Research only. Items not confirmed from a fetched primary source are tagged [UNVERIFIED].

## 1. Rendering options comparison table
| Option | Kotlin-only? | Licence (as fetched) | Status fetched | Modeler fit |
|---|---|---|---|---|
| Raw GLES 3.x (GLSurfaceView / android.opengl) | Yes | platform API | GLES 3.0=API18+, 3.1=API21+, 3.2=API24+ (https://developer.android.com/develop/ui/views/graphics/opengl/about-opengl) | Full control (lines, points, polygon offset, ID buffer, MSAA) but you write every shader/PBR/IBL yourself. [UNVERIFIED: guaranteed GLES version at API 37 — doc above lists only up to 3.2] |
| Raw Vulkan | No (NDK C++ or binding) | Khronos | Not fetched | Highest cost; no Kotlin-only path. [UNVERIFIED: Vulkan versions guaranteed per API level — NDK page fetch returned no body text] |
| Filament | Yes for app code (Java/JNI API, Kotlin-friendly); native engine prebuilt in AAR | Apache-2.0 (GitHub API spdx; LICENSE file header "Apache License Version 2.0"; POM "The Apache Software License, Version 2.0" — https://raw.githubusercontent.com/google/filament/main/android/gradle.properties) | v1.82.0, published 2026-12-14 (api.github.com/repos/google/filament/releases/latest); Maven Central metadata release 1.82.0 | Best fit; see §2 |
| SceneView | Yes | Apache-2.0 (POM of io.github.sceneview:sceneview:4.83.1, repo1.maven.org); repo moved to github.com/sceneview/sceneview (HTTP 301 from SceneView/sceneview-android); the repo-level API licence field returned none | Maven latest 4.83.1; POM depends on com.google.android.filament | Compose wrapper over Filament, AR/glTF-oriented ("3D and AR SDK for Jetpack Compose (Filament, ARCore)" — POM). Hides Filament primitive/buffer control; not verified to expose them. [UNVERIFIED] |
| wgpu / WebGPU | wgpu is Rust; androidx.webgpu exists | wgpu: Apache-2.0 (GitHub API; v31.0.1 2026-12-05) | androidx.webgpu versions on maven.google.com: 1.0.0-alpha01…alpha06 only (https://dl.google.com/android/maven2/androidx/webgpu/group-index.xml) | Alpha only; reject for now. Licence of androidx.webgpu [UNVERIFIED] |
| libGDX | Yes | Apache-2.0 (GitHub API + LICENSE header); gdx-backend-android 1.14.2 (Maven Central; GitHub release 1.14.2 2026-06-05) | | Game framework (own activity/lifecycle); no PBR/IBL comparable to Filament, and awkward with Compose. [UNVERIFIED specifics] |

## 2. Filament capability check
Sources: README https://raw.githubusercontent.com/google/filament/main/README.md ; headers/Java under raw.githubusercontent.com/google/filament/main/ (filament/include/filament/*.h, android/filament-android/src/main/java/...).
| Need | Supported how |
|---|---|
| Backends on Android | README: "OpenGL ES 3.0+ for Android", "Vulkan 1.0", and WebGPU (WebGPU only if built with a flag; gradle.properties comment "enabled, if filament is built with WebGPU support" → not in default AAR) |
| Solid mesh | TRIANGLES primitive (README primitive list) |
| Lines / points / wireframe overlay | RenderableManager.PrimitiveType has POINTS, LINES, LINE_STRIP (RenderableManager.java lines 94–98); README: Points ✓, Lines ✓, Line Strip ✓, Line Loop ✗, Tri Fan ✗. A wireframe/edge overlay = second renderable with an edge index buffer (LINES) sharing the vertex buffer. No built-in wireframe mode confirmed. [UNVERIFIED: line width control — GL core line width is typically 1px; not confirmed] |
| Vertex/edge/face highlight | Own materials + per-vertex attribute/colour or separate renderables with index subsets (geometry() takes index offset/count; RenderableManager.h line ~77 shows geometry(0, TRIANGLES, vb, ib, 0, 3)) |
| Dynamic vertex updates each frame | VertexBuffer.setBufferAt(engine, idx, BufferDescriptor, ...) plus async variant (VertexBuffer.h lines 277, 281); same for IndexBuffer [UNVERIFIED: throughput/latency for large meshes — no benchmark fetched] |
| Picking | View.pick(x, y, ...) with OnPickCallback and PickingQueryResult (View.java 1489, 1512, 2408); View.h mentions transparent-picking toggle. Result is asynchronous with latency (View.h ~904 comment). Returns entity/depth, not face/vertex index → face/edge picking needs CPU BVH or ID-coded material pass [UNVERIFIED which fields PickingQueryResult has beyond renderable/depth/fragCoord] |
| Custom materials (matc) | Yes, Filament material system; runtime compiler filamat-android (README, large, GL+Vulkan). matc offline compiler is a desktop tool [UNVERIFIED: file-level docs fetched] |
| Depth offset for edges | Not confirmed. Material.java exposes isDepthCullingEnabled only. Fallback: shrink edge geometry toward camera in vertex shader or custom depth bias in material [UNVERIFIED: polygonOffset in material format] |
| MSAA | View.setMultiSampleAntiAliasingOptions (View.h 461); setAntiAliasing deprecated-note (358). [UNVERIFIED: MSAA availability on Android GLES backend] |
| PBR / IBL / studio light | Core Filament feature (README: "physically based", HDR/linear lighting); filament-utils has KTX loading (IBL) |
| Grid, gizmos | Build as LINES renderables / small meshes in a second scene or layer [UNVERIFIED: layer masks/overlay View usage not fetched] |
| Matcap | Custom material sampling a texture by view-space normal (inference; not from a doc) [UNVERIFIED] |
| minSdk | [UNVERIFIED] — build.gradle greps returned nothing |

## 3. Android graphics platform facts
- GLES: 3.0 API18, 3.1 API21, 3.2 API24 (about-opengl page above). Doc describes GLSurfaceView/Renderer as the framework classes; no deprecation notice appeared in fetched text.
- Vulkan guaranteed versions per API level, ANGLE status on Android 15/16+ and Pixel devices: [UNVERIFIED] (developer.android.com/ndk/guides/angle 404; vulkan-on-android 404; ndk/guides/graphics gave no text).
- Pixel 8 Pro GPU/driver specifics: [UNVERIFIED].

## 4. Compose integration
- Compose has AndroidView interop and `AndroidExternalSurface` (androidx.compose.foundation; reference page AndroidExternalSurfaceScope exists: https://developer.android.com/reference/kotlin/androidx/compose/foundation/AndroidExternalSurfaceScope). Detailed semantics (zOrder, SurfaceView vs TextureView tradeoffs) [UNVERIFIED].
- Plan: host viewport via AndroidView(SurfaceView/GLSurfaceView or Filament UiHelper-backed SurfaceView) or AndroidExternalSurface; Compose for tool panels. Filament-specific Compose guidance: SceneView is the only Compose wrapper found; its internals [UNVERIFIED].

## 5. Touch + stylus APIs (source: https://developer.android.com/develop/ui/views/touch-and-input/stylus-input/advanced-stylus-features, last updated 2026-12-18; https://developer.android.com/develop/ui/compose/touch-input/pointer-input/understand-gestures)
- MotionEvent: ACTION_DOWN/POINTER_DOWN/MOVE/UP/CANCEL; pointer index/ID per finger/stylus/mouse; getAxisValue(axis, pointerIndex); don't allocate in handlers.
- Stylus detection: `event.getToolType(i) == TOOL_TYPE_STYLUS`. Axes: pressure, AXIS_TILT (radians), orientation, hover distance; hover actions (ACTION_HOVER_*) [exact list partly in omitted middle; UNVERIFIED].
- Palm rejection: ACTION_CANCEL / FLAG_CANCELED indicates unintentional touch; app should undo that touch's effect (page lines ~189–236).
- Low latency / prediction: androidx.input:input-motionprediction:1.0.1 (MotionEventPredictor.record()/predict()); androidx.graphics:graphics-core:1.0.4 in the doc snippet. Maven Google index shows input-motionprediction latest 1.0.1 and graphics-core stable 1.0.4 (1.1.0-beta01 pre-release). These target ink-stroke drawing; relevance to a mesh viewport is low (use for sculpt/draw strokes only).
- Compose: pointerInput modifier gives PointerEvent with PointerType (stylus/finger/mouse); build on highest-level abstraction that suffices (understand-gestures page). For a 3D viewport custom pointerInput (awaitPointerEventScope) or raw View.onTouchEvent with ScaleGestureDetector is needed. ScaleGestureDetector/rotation details [UNVERIFIED — not fetched].

## 6. Gesture conventions in existing apps
Nomad Sculpt, Prisma3D, Sculpt+, Onshape, Shapr3D: **[UNVERIFIED — no primary source fetched]**. Don't treat the following as fact; it is a design hypothesis only: 1-finger orbit on empty space, 2-finger pan/pinch, gizmo drag on handles, box/lasso via tool mode, double-tap focus, 2/3-finger tap undo/redo. Needs a follow-up pass on each app's docs/manuals.

## 7. Recommendation + rejected alternatives
**Recommendation (tentative):** Filament 1.82.0 (Apache-2.0, Maven Central, Java/Kotlin API) rendered in a SurfaceView hosted in Compose (AndroidView or AndroidExternalSurface); custom materials for edges/points/matcap; vertex buffer rewrites via setBufferAt; **CPU picking** (ray-BVH over the editable mesh, possibly per-frame rebuilt/refit) for vertex/edge/face selection because View.pick returns renderable-level results; input via raw MotionEvent/pointerInput with own orbit/pan/zoom state machine, stylus via TOOL_TYPE_STYLUS + hover + pressure, ACTION_CANCEL for palm rejection; motion-prediction library optional.
**Rejected:** raw Vulkan (NDK C++ required, cost); wgpu/androidx.webgpu (alpha06 only, Rust/NDK for wgpu); libGDX (game framework, no PBR/IBL parity, poor Compose fit); SceneView (adds a wrapper layer and AR dependency over Filament; consider only as reference for Compose wiring). Raw GLES is the fallback if Filament depth-offset/line-width limits prove blocking (verify with a spike).

## 8. Library table
| Name | Maven coordinate | Version verified | Licence verified |
|---|---|---|---|
| Filament | com.google.android.filament:filament-android | 1.82.0 | Apache-2.0 |
| Filament utils | com.google.android.filament:filament-utils-android | 1.82.0 | Apache-2.0 (same repo/POM) |
| gltfio | com.google.android.filament:gltfio-android | 1.82.0 | Apache-2.0 (same repo/POM) |
| filamat (runtime matc) | com.google.android.filament:filamat-android | listed in README; version not fetched separately | Apache-2.0 (group POM) |
| SceneView | io.github.sceneview:sceneview | 4.83.1 | Apache-2.0 (POM) |
| libGDX backend | com.badlogicgames.gdx:gdx-backend-android | 1.14.2 | Apache-2.0 |
| Motion prediction | androidx.input:input-motionprediction | 1.0.1 | [UNVERIFIED] |
| Low-latency graphics | androidx.graphics:graphics-core | 1.0.4 stable | [UNVERIFIED] |
| androidx.webgpu | androidx.webgpu:webgpu | 1.0.0-alpha06 | [UNVERIFIED] |

## 9. Unverified items
Vulkan/GLES guarantees at API 37; ANGLE status; GLSurfaceView deprecation status; Filament minSdk, line width, polygon offset, MSAA on GLES, PickingQueryResult fields, matcap/gizmo layering; Compose surface semantics; ScaleGestureDetector; all competitor app gesture mappings; AndroidX licences; Pixel 8 Pro GPU; update throughput benchmarks.
