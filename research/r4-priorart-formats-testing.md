# R4: Prior art, licences, file formats, testing (pocketcad mesh-kotlin)

Research only. Dated 2026-12-26. Licences come from LICENSE files or the GitHub licence API (`gh api repos/<o>/<r>/license`). Versions come from `/releases/latest`. Anything not confirmed from a fetched primary source is tagged **[UNVERIFIED]**.

## 1. Prior art table

| Name | URL | Licence as verified | Language | Reuse / learn |
|---|---|---|---|---|
| Blender (latest tag v5.3.1) | https://github.com/blender/blender | GPL. `COPYING` says "GNU General Public License" and points to `doc/license/GPL-license.txt` (GPL v2 text). A `GPL3-license.txt` also exists. A sampled source file (bmesh.hh) carries `SPDX: GPL-2.0-or-later`. | C/C++/Python | Study BMesh loop/radial-cycle design, modifier stack, edge flags (sharp/seam/crease). Do not copy code unless the app is GPL (see section 2). |
| Wings 3D | https://github.com/dgud/wings | `license.terms`: custom permissive terms, "copyrighted by Bjorn Gustavsson, and other parties" (not SPDX-classified by GitHub). I read only the first lines. | Erlang | Winged-edge poly modelling UX. n-gon workflow. |
| Dust3D | https://github.com/huxingyi/dust3d (release 1.1.6) | MIT (LICENSE, "Copyright (c) 2018 Dust3D Project") | C++/Qt | Skeleton-to-mesh modelling. Its `simpleuv` helper (https://github.com/huxingyi/simpleuv) is also MIT. |
| MeshLab (MeshLab-2025.07) / VCGlib (2025.07) | https://github.com/cnr-isti-vclab/meshlab , https://github.com/cnr-isti-vclab/vcglib | GPL-3.0 (LICENSE.txt, both repos) | C++ | Mesh-processing filters. Study only, unless the app is GPL-3.0-or-later. |
| OpenMesh | https://www.graphics.rwth-aachen.de/software/openmesh/license/ | BSD 3-clause from 4.0 onward. Versions up to 3.3 were LGPL v3 with an exception. GitHub mirror not found. | C++ | Half-edge data structure design. Permissive, so it can be ported. |
| CGAL (v6.2.1) | https://github.com/CGAL/cgal | `Installation/LICENSE`: each source file is GPL or LGPL, v3 or later (the repo LICENSE.md says docs and tests without a notice are CC0). Commercial licence also offered. | C++ | Reference algorithms (Surface_mesh, Polygon_mesh_processing). Copyleft, so do not link. Study only. |
| libigl (v2.6.4) | https://github.com/libigl/libigl | The repo's licence file is `LICENSE.GPL` (GPL-3.0). The repo also has a `LICENSE.MPL2`. I did not open it, so which parts are MPL2 is **[UNVERIFIED]**. | C++ | Algorithms reference (UV, boolean, remesh). |
| geometry-central (v1.1.0) | https://github.com/nmwsharp/geometry-central | MIT | C++ | Halfedge mesh, intrinsic triangulation, remeshing ideas. Port-friendly. |
| Manifold (v4.0.0) | https://github.com/elalish/manifold | Apache-2.0 | C++ (JS/WASM bindings exist: **[UNVERIFIED]**) | Robust boolean ops. Could be used as a native library via JNI. Same author as the glTF extension EXT_mesh_manifold. |
| OpenSubdiv (v3_8_0) | https://github.com/PixarAnimationStudios/OpenSubdiv | Tomorrow Open Source Technology License 1.0 (`LICENSE.txt` says it differs from Apache-2.0 only in section 6, Trademarks) | C++ | Catmull-Clark and crease semantics. Defines the subdivision behaviour to match for the modifier stack. |
| meshoptimizer (v1.3) | https://github.com/zeux/meshoptimizer | MIT | C++ | Simplification, vertex-cache optimisation, EXT_meshopt_compression. |
| Assimp (v6.0.6) | https://github.com/assimp/assimp | BSD-style (LICENSE: "Redistribution and use ... permitted", "Neither the name of the assimp team..."). The `test/models-nonbsd` folder is excluded from the BSD terms. The GitHub API reports NOASSERTION. | C++ | Importer/exporter reference for many formats. Its glTF2 exporter has FB_ngon_encoding support. |
| tinygltf (v3.1.0) | https://github.com/syoyo/tinygltf | MIT | C++ | glTF loader/writer reference. |
| cgltf (v1.15) | https://github.com/jkuhlmann/cgltf | MIT | C | Small single-header glTF parser, easy to read as a reference. |
| JglTF (de.javagl) | https://github.com/javagl/JglTF | MIT. No GitHub release tag; Maven version not verified. | Java | JVM glTF read/write. Usable from Kotlin on Android: **[UNVERIFIED]** (not tested). |
| kotlin-math (v1.8.0, dev.romainguy) | https://github.com/romainguy/kotlin-math | Apache-2.0 | Kotlin | Vector/matrix types. |
| JOML (1.10.9) | https://github.com/JOML-CI/JOML | MIT | Java | Vector/matrix maths. |
| earcut.hpp (v3.2.5) | https://github.com/mapbox/earcut.hpp | ISC | C++ | Polygon triangulation (n-gon to triangles, holes). |
| mapbox/earcut.java, cx20/earcut4j | https://github.com/mapbox/earcut.java , https://github.com/cx20/earcut4j | **[UNVERIFIED]**. The API returned 404 for the licence on both repos. | Java | Candidate JVM earcut ports. Check the licence before use. |
| xatlas | https://github.com/jpcy/xatlas | MIT (last push 2024-06-16, no releases) | C++ | UV unwrap/atlas packing. Could be used via JNI. |
| Godot (4.8-stable) | https://github.com/godotengine/godot | MIT (LICENSE.txt) | C++ | CSG module. The module's own licence/code was not inspected: **[UNVERIFIED]**. |
| F3D (v4.0.1) | https://github.com/f3d-app/f3d | BSD-3-Clause | C++ | Viewer. Useful as a glTF/OBJ render reference. |
| OpenCascade OCCT (V8_0_2) | https://github.com/Open-Cascade-SAS/OCCT | LGPL-2.1 (`LICENSE_LGPL_21.txt`) plus `OCCT_LGPL_EXCEPTION.txt`: "Open CASCADE exception (version 1.0) to GNU LGPL version 2.1". It allows distributing object code that incorporates header material under terms of your choice, with conditions. I read only the first lines of the exception. | C++ | STEP import and tessellation (section 6). |
| OpenUSD (v26.11.1) | https://github.com/PixarAnimationStudios/OpenUSD | Tomorrow Open Source Technology License 1.0 (Apache-2.0 variant, as above) | C++ | USD reference. Library size not measured. |
| Existing FOSS Android modelers | F-Droid search "3d model" only returned viewers: "3D Model Viewer" (Apache-2.0), another "3D Model Viewer" (MIT). Source: https://search.f-droid.org/?q=3d+model | n/a | n/a | No FOSS Android mesh modeler found on F-Droid. |
| GitHub candidates | https://github.com/loduf645/Facet (MIT, "3D modeling on Android with texture painting, sculpting, animation"), https://github.com/PedjoeangSolo/taliat3d (MIT, Rust, Android modeling/sculpting) | MIT per GitHub API | unknown / Rust | Both pushed Dec 2026. Maturity and code quality **[UNVERIFIED]**. Other hits (apex3d-android, FreeSculpt3D, nomad-clone) have no licence, so they cannot be reused. |

## 2. Licence compatibility notes
- **Shipping Apache-2.0 or MIT:** you can bundle MIT, BSD, ISC, Apache-2.0 and the Tomorrow OSTL (Apache-like) code: geometry-central, Manifold, meshoptimizer, tinygltf, cgltf, JglTF, kotlin-math, JOML, earcut.hpp, xatlas, OpenMesh 4.x, OpenSubdiv, Assimp, Dust3D. Keep copyright notices and attribution.
- **GPL-3.0-or-later app:** can also absorb GPL-3.0 code (MeshLab, VCGlib, libigl GPL parts, CGAL GPL parts). Apache-2.0 into GPL-3 is the usual one-way direction. The FSF compatibility text was not fetched, so this is **[UNVERIFIED]**.
- **Blender code:** Blender's files are `GPL-2.0-or-later` (one sampled file). Copying it into an Apache-2.0 or MIT app is not allowed, because the combined work would have to be GPL. In a GPL-3.0-or-later app, "or later" lets you relicense that code as GPL-3. Safe approach: study the design, and reimplement from scratch or from the papers.
- **LGPL (OCCT, LGPL-2.1 plus exception):** LGPL-2.1 does not give a clean fit with Apple App Store distribution (relevant to the swift track). Android dynamic linking is the normal route. The legal effect of the exception on an Apache app was not analysed: **[UNVERIFIED]**.
- **CGAL, libigl:** copyleft. Avoid them in Apache/MIT builds.
- **Unlicensed GitHub repos:** no licence means no right to reuse.

## 3. File format comparison

| Format | Polygons / n-gons? | Attributes | Materials | Openness | Spec |
|---|---|---|---|---|---|
| glTF 2.0 | No. Triangles, lines and points only. The mesh-primitive mode enum has 7 values (0 to 6). Quads and n-gons are not representable. | POSITION, NORMAL, TANGENT, TEXCOORD_n, COLOR_n, JOINTS_n, WEIGHTS_n, plus extension attributes | PBR metallic-roughness plus KHR_materials_* extensions | Open standard, Khronos | https://github.com/KhronosGroup/glTF/blob/main/specification/2.0/Specification.adoc |
| OBJ | Yes (arbitrary polygon faces). Bourke says "polygon and free-form objects". | v, vt, vn per face corner | Separate .mtl, Phong-style (not PBR). I did not verify this from Bourke's page. | De facto, documented | https://paulbourke.net/dataformats/obj/ |
| PLY | Yes. The format is named "Polygon File Format". | Per-vertex and per-face properties are user-defined. Per-corner needs custom properties: **[UNVERIFIED]**. | None built in | Open, documented | https://paulbourke.net/dataformats/ply/ |
| STL | No. "In practice ... all facets are simple triangles" (LoC). | Facet normal only | None | Open, simple | https://www.loc.gov/preservation/digital/formats/fdd/fdd000506.shtml |
| 3MF | Triangles. Spec page fetch failed to confirm. | Colours, materials and metadata are in the spec: **[UNVERIFIED]** | Yes: **[UNVERIFIED]** | Open (3MF Consortium) | https://3mf.io/specification/ |
| USD / USDZ | Yes. `UsdGeomMesh` has `faceVertexCounts`, so n-gons are native. | Primvars (not fetched in detail) | UsdPreviewSurface and others: **[UNVERIFIED]** | OpenUSD under the Tomorrow OSTL. Library size not measured. | https://openusd.org/release/api/class_usd_geom_mesh.html |
| FBX | **[UNVERIFIED]**. Not fetched. Autodesk proprietary. | n/a | n/a | Proprietary SDK | not fetched |
| .blend | Yes. Blender native, but the DNA binary layout is undocumented. Not fetched. | n/a | n/a | Not an interchange format | **[UNVERIFIED]** |
| OpenMesh OM | Yes, half-edge based: **[UNVERIFIED]** (not fetched) | n/a | n/a | Tied to the OpenMesh library | https://www.graphics.rwth-aachen.de/software/openmesh/ |
| Alembic | **[UNVERIFIED]**. Baked-geometry cache. The LoC page lists ABC among formats Preview supports. | n/a | n/a | Open source | https://www.loc.gov/preservation/digital/formats/fdd/fdd000504.shtml |

## 4. glTF 2.0 facts (spec = Specification.adoc in the Khronos repo, main branch)
- Coordinate system: right-handed, +Y up, front faces +Z (section `coordinate-system-and-units`).
- Primitive `attributes` is a flat key to accessor-index map. Indexed semantics are `TEXCOORD_n` and `COLOR_n`. Extension semantics use the `<extension>:<attribute>` syntax and must be listed in `extensionsUsed` (section 3.7.2.1 area; line ~1649 of spec).
- Winding: triangle winding is flipped by the determinant sign of the node's global transform (spec line ~2201).
- Extras: any object may carry `extras`, arbitrary application data, recommended to be a JSON object (spec line ~3718, section "Specifying Extensions" area).
- Extensions: all used extensions must appear in `extensionsUsed`. `extensionsRequired` exists (spec lines ~3679, ~3650 `specifying-extensions`).
- GLB container (section `glb-file-format-specification`, anchors `binary-gltf-layout`, `binary-gltf-glb-header`, `binary-gltf-chunks`): the header magic is `0x46546C67` ("glTF"). The JSON chunk type is `0x4E4F534A`. The BIN chunk type is `0x004E4942`.
- Media types: `model/gltf+json` and `model/gltf-binary`. `.gltf` is the JSON extension.
- Khronos extensions present in `extensions/2.0/Khronos` (fetched via GitHub API): KHR_materials_anisotropy, clearcoat, diffuse_transmission, dispersion, emissive_strength, ior, iridescence, retroreflection, sheen, specular, transmission, unlit, variants, volume. Also KHR_mesh_quantization, KHR_meshopt_compression, KHR_draco_mesh_compression, KHR_texture_transform, KHR_texture_basisu, KHR_lights_punctual, KHR_animation_pointer, KHR_node_visibility. `README.md` lists KHR_materials_pbr and subsurface in text. Whether those two are ratified specs is **[UNVERIFIED]**.
- Vendor: EXT_mesh_manifold (all primitives TRIANGLES, uses sparse accessors to recover the manifold mesh), EXT_meshopt_compression, EXT_mesh_gpu_instancing, EXT_mesh_primitive_edge_visibility, EXT_mesh_primitive_restart, FB_geometry_metadata. Source: https://github.com/KhronosGroup/glTF/tree/main/extensions/2.0/Vendor
- **N-gon proposals** (both still open):
  - FB_ngon_encoding: Khronos PR #1620, opened 2019-05-29. It retains ngon structure inside triangle meshes. https://github.com/KhronosGroup/glTF/pull/1620. Assimp's glTF2 exporter added support (assimp PR #3695).
  - EXT_mesh_polygon: PR #2570, opened 2026-04-21. It encodes n-gons, optionally with holes, as LINE_LOOP topology. It depends on a restart extension. https://github.com/KhronosGroup/glTF/pull/2570
  - Issue #1687 "Quad support" is open. Neither proposal is ratified, so do not depend on them.
- glTF-Validator (https://github.com/KhronosGroup/glTF-Validator): Apache-2.0, written in Dart, distributed as an npm package `gltf-validator` (https://www.npmjs.com/package/gltf-validator), and its README builds a CLI with the Dart SDK. Latest tag found: `2.0.0-dev.3.10`.

## 5. Native document: options and recommendation
Requirements: n-gons and quads, per-corner UV/normal/colour, sharp/crease/seam edge flags, a modifier stack, PBR materials (glTF metallic-roughness), hierarchy and transforms. Must be implementable in TypeScript, Rust, Swift and Kotlin.

| Option | Pros | Cons |
|---|---|---|
| A. ZIP of `document.json` + binary `.bin` buffers | JSON is trivial in all 4 languages. Binary arrays are typed and fast. Diffable. Mirrors glTF buffer/accessor mental model. Needs a ZIP library (all four have one). | Two parsers (ZIP + JSON). |
| B. Single JSON (base64 buffers) | Simplest. | Large and slow. 33% base64 overhead. Poor for big meshes. |
| C. glTF/GLB with custom extension (e.g. `POCKETCAD_polymesh` holding face-vertex counts, corner indices, edge flags, and the modifier stack in `extras`) | Opens in any glTF viewer (as the triangulated fallback). One format. | Extensions plus extras get stripped by other tools. Fragile for a source-of-truth document. |
| D. SQLite | Incremental saves, queries. | Heavy for web (needs WASM). Opaque. Not diffable. |
| E. FlatBuffers/Protobuf/CBOR | Compact and typed. FlatBuffers is Apache-2.0 (latest v26.12.11). | Codegen in 4 toolchains. Harder to inspect and hand-edit. CBOR and Protobuf language support not verified: **[UNVERIFIED]**. |

**Recommendation:**
- **Native `.pcmesh`:** option A, a ZIP with `scene.json` and `buffers/*.bin`. The native document stores a polygon mesh as: `faceVertexCounts` (u32), `cornerVertex` (u32), per-corner attributes (`uv`, `normal`, `color`) as arrays aligned to corners, per-edge flag bits (sharp, seam, crease value), and per-face material index. The JSON also holds the node tree with TRS transforms, the modifier stack (an ordered list of `{type, params}`), and materials matching glTF's `pbrMetallicRoughness` field names so export is a direct copy. This layout mirrors USD's `faceVertexCounts`, which is a proven design.
- **Interchange:** export glTF 2.0 (GLB). Triangulate with earcut or fan. Put `extras: {pcmesh_*}` data and a sidecar reference to the original for a lossless round trip. Re-import prefers the native file. Offer OBJ export for n-gon-preserving exchange (OBJ supports polygons). Treat FB_ngon_encoding and EXT_mesh_polygon as optional future work, because both are unratified.
- Version the schema from day one (`"format": "pcmesh", "version": 1`), and reserve a `extensions` map.

## 6. CAD import path
- Pocketcad cad tracks produce B-rep with a feature tree. The mesh modeler imports a **tessellated snapshot**, not the feature tree. Parametric history stays in the CAD document.
- Tessellate B-rep to triangles on the CAD side (OCCT's mesher, or each cad track's own tessellator), then hand off glTF 2.0 (GLB) or the native format with an `origin: cad` provenance tag. glTF suits this since CAD output is triangles anyway.
- STEP import via OpenCascade: LGPL-2.1 plus the Open CASCADE exception (verified from the repo files above). OCCT is C++ and large. Browser or phone use means a build per target (size not measured: **[UNVERIFIED]**).
- Quad remeshing options (not researched with sources, hence unverified): quad-dominant remeshing such as Instant Meshes, QuadriFlow, and Blender-style "tris to quads" joins. Their licences were not checked: **[UNVERIFIED]**. A simple fallback is merging coplanar triangle pairs into quads/n-gons using the CAD face IDs, which keeps CAD faces as n-gons and needs no remeshing library.

## 7. Testing tools

| Name | Licence | Covers | Limits |
|---|---|---|---|
| JUnit 5 | EPL-2.0 (junit-team/junit5 API) | JVM unit tests | No Android UI. |
| kotlin.test | **[UNVERIFIED]** (not fetched) | Assertions, multiplatform | n/a |
| Kotest (v6.3.0) | Apache-2.0 | Property-based testing via kotest-property | JVM/KMP. |
| jqwik (1.10.2) | EPL-2.0 | Property-based testing on the JUnit platform | JVM only. |
| MockK | Apache-2.0 | Mocking | n/a |
| Khronos glTF-Validator | Apache-2.0 | Validates .gltf/.glb structure and buffers | Does not check semantics of the native format, nor mesh quality. |
| Robolectric | NOASSERTION from API: **[UNVERIFIED]** | JVM-side Android framework | Native Graphics mode is needed for screenshots. |
| Roborazzi (1.84.0) | Apache-2.0 | Screenshot tests on Robolectric with Native Graphics (RNG), per its README | Whether it renders GLSurfaceView/GL content: **[UNVERIFIED]**. Assume it cannot. |
| Paparazzi (2.0.0-alpha06) | Apache-2.0 | JVM screenshot tests, README shows use with `GraphicsMode.NATIVE` snippets | GL/SurfaceView: **[UNVERIFIED]**. Assume it cannot. |
| Compose Preview Screenshot Testing | **[UNVERIFIED]** (page fetched but text not extracted) | Compose previews | GL content unconfirmed. |
| AndroidX Test (android/android-test) | Apache-2.0 | Instrumented tests on device | Slower. |
| Espresso, Compose UI test, UI Automator | **[UNVERIFIED]** | UI automation on device | Not fetched individually. |
| Gradle Managed Devices | docs: https://developer.android.com/studio/test/gradle-managed-devices | Emulator-backed CI | Page confirmed; details **[UNVERIFIED]**. |
| Macrobenchmark / Jetpack Microbenchmark | Apache-2.0 (android/performance-samples repo) | Startup, frame timing, hot loops | Needs device. Microbenchmark doc: https://developer.android.com/topic/performance/benchmarking/microbenchmark-overview |
| Perfetto | Apache-2.0 | Tracing | n/a |
| FrameMetrics / JankStats | **[UNVERIFIED]** | Frame timing | n/a |
| `adb screencap` | part of the Android platform tools | Real-device screenshots including GL | Manual diff only. |

## 8. Recommended test strategy
1. **Pure geometry core in plain Kotlin (JVM module, no Android deps):** JUnit 5 + kotlin.test for example tests. Kotest-property (Apache-2.0) for properties: random polygon soups, extrude/bevel/subdivide ops.
2. **Mesh invariants** after every operation: Euler characteristic V − E + F = 2(1 − genus) for closed meshes. Every edge has 1 or 2 faces (manifold). Every half-edge/loop cycle returns to its start in face-size steps, and `next(prev(l)) == l`. Check twin symmetry, no degenerate faces, indices in range.
3. **Golden-file round trips:** native save then load equals original (structural equality). Export glTF then re-import equals the triangulated mesh. Also check the vertex/face count and bounding box for OBJ. Keep golden files small and in the repo.
4. **glTF validation:** run Khronos glTF-Validator on every exported GLB in CI (npm package `gltf-validator`). Fail on errors.
5. **Cross-track conformance:** the same golden `.pcmesh` and glTF files must load and re-export identically in node, rust, swift and kotlin. This is the real point of a shared format.
6. **Device tests (Pixel 8 Pro):** instrumented smoke test on a real device. Screenshot the GL view with `adb screencap` and compare with a tolerance, since screenshot libraries probably cannot capture GL (verify first).
7. **Performance:** Jetpack Microbenchmark for mesh kernels. Macrobenchmark/Perfetto for sculpt-frame timing on the Pixel 8 Pro. No numbers were measured or invented here.

## 9. Unverified items
- Roborazzi, Paparazzi, Compose Preview Screenshot Testing: GL/SurfaceView rendering.
- Licences: kotlin.test, Espresso, Compose UI test, UI Automator, JankStats, Robolectric (API gave NOASSERTION), earcut.java, earcut4j, libigl MPL2 parts, Godot CSG module, Wings 3D licence full text, OCCT exception full text.
- Format details: 3MF, PLY per-corner attributes, USD materials and library size, FBX, .blend, OpenMesh OM, Alembic.
- glTF: whether KHR_materials_pbr/subsurface are ratified. Spec section numbers (I cited anchors and line numbers).
- FSF GPL compatibility claims; LGPL on app stores; quad remesher licences (Instant Meshes, QuadriFlow); Manifold's JS bindings; JglTF on Android.
- Facet and taliat3d maturity and code quality.
