# r2 — Editable polygon mesh core for pocketcad (Kotlin/Android)

Research only. Sources were fetched in this session; anything not confirmed is tagged **[UNVERIFIED]**. No benchmark numbers of my own; only quoted ones. Blender code is GPL; only its docs were read.

## 1. Mesh representation options

| Option | Description | Pros | Cons | Status |
|---|---|---|---|---|
| (a) Object-per-element BMesh/half-edge on ART heap | `Vert/Edge/Loop/Face` objects with references | Closest to Blender's design; easy to write | Per-object allocation and GC load; no heap compaction control; per-app heap limit applies | Rejected for the main store |
| (b) Struct-of-arrays in `IntArray`/`FloatArray`, index-based radial/loop links | Same BMesh cycles, but pointers become int indices into primitive arrays | Few objects, so little GC pressure; arrays copy cheaply for undo snapshots; upload to GL without conversion | Manual free-lists and index validity; more bug-prone | **Recommended** |
| (c) Native C++ core via JNI/NDK (OpenMesh, CGAL Surface_mesh, geometry-central, libigl, Manifold) | Core lives in C++ | Off the Java heap; mature algorithms | JNI marshalling cost; NDK build and ABI complexity; some libraries are GPL or only half-edge-manifold | Use only for specific kernels (Booleans) |

Notes from sources:
- BMesh "is a non-manifold boundary representation… comparable to the Radial Edge Structure" with persistent adjacency, locally modifiable topology, n-gons, and trivial non-manifold support including wire edges (https://developer.blender.org/docs/features/objects/mesh/bmesh/).
- Pure half-edge cannot hold wire edges or edges with more than 2 faces, because the BMesh docs say the disk cycle is "completely independent from face data" "unlike half edge" (same URL). Winged-edge is not covered by anything I fetched; I make no claim about it **[UNVERIFIED]**.

## 2. ART / GC / JNI facts

- ART default GC is Concurrent Copying (CC) since Android 8; it uses a bump-pointer TLAB allocator (RegionTLAB) and copies objects concurrently to defragment. CC is generational on Android 10+ (https://source.android.com/docs/core/runtime/gc-debug).
- The same page says "bad mutator behavior, such as excessive allocation, can still cause performance problems". It also describes the young/full-heap collection strategy.
- Android docs say GC in an intensive loop can push work past the 16 ms frame threshold, and that allocating many objects in inner loops pollutes the heap (https://developer.android.com/topic/performance/memory-overview).
- Per-app heap: "Android sets a hard limit on the heap size for each app", varying by device RAM. `getMemoryClass()` returns the MB available to the app heap, and exceeding it can give `OutOfMemoryError` (same memory-overview page).
- Memory modified by the app stays resident and cannot be paged out (same page).
- JNI: "Marshalling across the JNI layer has non-trivial costs", so design coarse-grained calls (https://developer.android.com/training/articles/perf-jni). `Get/Set<Type>ArrayRegion` avoids pinning and extra copies, and `@CriticalNative` methods skip `JNIEnv` (same page). The same page says Android 8 moved to a moving GC, which reduces cases where ART can hand out a direct pointer to array data without copying (the page says this for strings, and I did not confirm it for primitive arrays).
- **[UNVERIFIED]** (not fetched or not found): the Concurrent Mark-Compact (CMC/userfaultfd) GC details, the `largeHeap` manifest attribute semantics, direct `ByteBuffer` costs on ART, and exact JNI call timings. The page only confirms that CC is the documented default. Do not state CMC behaviour until the AOSP page is fetched.

## 3. BMesh design summary (from developer docs)

- Four element types: Vert (coordinate plus one edge link into its disk cycle), Edge (two verts, plus a link into the radial cycle via a loop), Loop (per-face-corner: `v`, `e`, `f`, with next/prev; holds UV/colour data), Face (`len` and `l_first`, normal, `mat_nr`). Every element has a persistent flag bitfield (hide/select).
- Three explicit cycles:
  - **Disk cycle**: circular list of edges around a vertex. Each edge holds two disk links, one per endpoint.
  - **Loop cycle**: circular list of loops around a face. Loops are directed by winding, like half-edges.
  - **Radial cycle**: circular list of loops (faces) around an edge, which is what makes non-manifold edges (more than 2 faces) work.
- Other adjacency is derived by combining cycles.
- Operators use named typed "slots" (int, float, pointer, element buffer, map) and can be chained. Only tools may touch header flags (selection and similar).
- Holes in faces were a non-goal.
- Source: https://developer.blender.org/docs/features/objects/mesh/bmesh/

SoA translation for Kotlin: `vertCo: FloatArray(3n)`, `vertEdge: IntArray`, `edgeV1/V2`, `edgeDisk1Next/Prev`, `edgeDisk2Next/Prev`, `edgeLoop`, `loopV/E/F/next/prev/radialNext/radialPrev`, `faceLoop/len`, plus free-lists and a flags `ByteArray` or `IntArray`. This is my design inference from the cited structure, not a quoted source.

## 4. Modifier stack evaluation

- Modifiers are "automatic operations that affect an object's geometry in a non-destructive way". They are calculated top to bottom, and order changes the result (e.g. Mirror then Subdivision Surface). Modifiers can be applied to make changes permanent. There are four categories: Edit, Generate (change topology), Deform (shape only), Simulate. "On Cage" lets the modified geometry be edited, but it is still editing the original data (https://docs.blender.org/manual/en/latest/modeling/modifiers/introduction.html).
- Multires is the only modifier that cannot be placed after topology-changing modifiers (https://docs.blender.org/manual/en/latest/modeling/modifiers/generate/multiresolution.html).
- Plan: keep the base editable mesh unchanged, and evaluate a list of `Modifier(mesh) -> mesh` functions into a separate cached evaluated mesh. Re-evaluate on dirty flags. How Blender caches or invalidates evaluated meshes: **[UNVERIFIED]**.

## 5. Subdivision

- OpenSubdiv: "high performance subdivision surface evaluation on massively parallel CPU and GPU architectures", "optimized for drawing deforming subdivs with static topology" (https://github.com/PixarAnimationStudios/OpenSubdiv, README).
- Its README build backends are OpenMP/TBB/CUDA/Metal/OpenCL/GL, and the CMake has `NOT ANDROID` guards (lines 376 and 875 of CMakeLists.txt, the first on the GLFW examples). **No documented Android/NDK build or Android CI found, so Android support is [UNVERIFIED].** Its NO_* flags allow a CPU-only build, but a successful NDK build was not confirmed.
- Licence file reads: "Tomorrow Open Source Technology License 1.0", which "differs from the original Apache License 2.0" only in Section 6 (Trademarks) (https://raw.githubusercontent.com/PixarAnimationStudios/OpenSubdiv/dev/LICENSE.txt). GitHub reports `NOASSERTION`.
- Catmull-Clark on the CPU: a simple implementation is feasible from the published algorithm (new face points, edge points, and moved vertex positions). I did not fetch the paper **[UNVERIFIED]**.
- Simpler option: for 1-2 levels, apply Catmull-Clark to the SoA mesh and output quads. For deep levels use GPU tessellation or limit the viewport level.

## 6. Sculpting

- Blender Dyntopo: with it on, "most brushes will subdivide the mesh during the stroke". It has Relative, Constant, Brush and Manual detail, and Subdivide, Collapse, or both refine methods (https://docs.blender.org/manual/en/latest/sculpt_paint/sculpting/tool_settings/dyntopo.html).
- Multires: subdivide mesh levels (Catmull-Clark, Simple, Linear) and sculpt on higher levels. There is also a "Sculpt Base Mesh" option (multiresolution manual URL above).
- **[UNVERIFIED]**: Blender's BVH/PBVH internals, and how Nomad Sculpt stores meshes (no primary source fetched). The developer-docs sculpt page returned 404.
- Suggested design: keep sculpt as a separate triangle-mesh mode (dense, index arrays, spatial BVH for brush queries), not as the editable n-gon mesh. This is an inference.

## 7. Triangulation of n-gons

- Earcut (JS): "fastest and smallest JavaScript polygon triangulation library. 4KB gzipped", handles holes, twisted polygons, degeneracies and self-intersections; based on ear clipping and FIST by Held (https://github.com/mapbox/earcut). Its README quotes ~445 ms for a map-tile test on a MacBook Pro M1 Pro, which is not an Android number and not usable as a phone estimate.
- earcut.hpp: header-only C++ port of earcut.js, ISC licence (raw LICENSE: "ISC License, Copyright (c) 2015, Mapbox"). Latest release v3.2.5 (API).
- earcut JS: ISC (GitHub SPDX), latest release v3.3.0 (API).
- Kotlin ports of earcut: **[UNVERIFIED]**, none found or checked. The algorithm is small enough to port, since the licence is ISC and permissive (ISC permits copying and modification with the notice kept).
- Note: earcut is 2D, so n-gons must be projected to their plane first. For planar convex quads, plain fan triangulation is enough.
- Manifold also contains a serial polygon triangulation (README).

## 8. Booleans (Manifold)

- https://github.com/elalish/manifold: C++, licence file is Apache License 2.0 (raw LICENSE, GitHub SPDX `Apache-2.0`). Latest release **v4.0.0** (2026-12-09 via API).
- Input: "you need manifold meshes as input"; an imported mesh that isn't manifold gets an error status. A `Merge` function fixes "slightly non-manifold" meshes. Output is guaranteed manifold (README).
- Build: CMake plus a C++ compiler only, "no longer any required dependencies". Optional TBB for parallelism. It falls back to serial when only one thread is available. Bindings listed in the README: JS/WASM, Python (internal) and Java via Maven `manifold3d` (external, CommonWealthRobotics/manifold3d-java), plus C#, Rust, Swift and others.
- **No Android/NDK build or Kotlin binding is mentioned in the README** (grep found no "android" except the ones in unrelated links). The Java binding's Android suitability, licence and release were **[UNVERIFIED]** (the API call returned nothing).
- Integration: triangulate the evaluated mesh, check manifoldness, call Manifold over a thin JNI layer, then map the result back. Triangles lose n-gon structure after a Boolean.
- Cost note: Manifold requires solid, closed manifold inputs, so it fits Boolean modifiers and not general editing.

## 9. Undo

- Command pattern (each op has do/undo): small memory, but every op needs an exact inverse, which is hard for topology edits.
- Operation delta (changed elements only): moderate memory and complexity.
- Snapshot: copy all SoA arrays. Simple and robust; memory grows with mesh size times the undo depth.
- How Blender's edit-mesh undo works: **[UNVERIFIED]**. The developer-docs pages I tried returned 404, so I make no claim.
- Recommendation: snapshot-based undo via `copyOf()` of the SoA arrays, with a bounded history. Add per-stroke deltas (position-only) for sculpting. This is my inference, not a sourced claim.

## 10. Recommendation and rejected alternatives

**Recommended:** Option (b), a Kotlin SoA radial-edge/BMesh-style core (verts/edges/loops/faces in primitive arrays with free-lists). It gives Blender's topological model with n-gons and non-manifold support, few objects for the GC, and cheap array snapshots. Add native C++ only for Booleans (Manifold, Apache-2.0) as a later spike, and keep sculpt on a separate triangle representation.

**Rejected:**
- (a) Per-element objects: documented GC/allocation risk and per-app heap limits; no ART-side compaction control for large long-lived graphs.
- (c) as the main core: JNI marshalling costs are documented as non-trivial; CGAL is GPL/LGPL-mixed (see table); libigl's LICENSE file is GPL-3.0; OpenMesh and geometry-central are not documented as n-gon/non-manifold radial structures **[UNVERIFIED]**.
- OpenSubdiv: no confirmed Android build; heavy dependencies; use CPU Catmull-Clark first.

**Size targets:** I found no Android-specific benchmark numbers in the fetched sources, so I will not quote a face count. Define targets by measuring on the Pixel 8 Pro (memory via `getMemoryClass()`, GC pauses via Perfetto as the AOSP page recommends). Treat any figure as **[UNVERIFIED]** until measured.

## 11. Library table

| Name | URL | Licence (as verified) | Latest release tag (as verified) | Language | Android suitability |
|---|---|---|---|---|---|
| Manifold | https://github.com/elalish/manifold | Apache License 2.0 (raw LICENSE) | v4.0.0 | C++ (CMake) | NDK build not documented [UNVERIFIED]; Java binding exists (external) |
| manifold3d-java | https://github.com/CommonWealthRobotics/manifold3d-java | [UNVERIFIED] | [UNVERIFIED] | Java + native | [UNVERIFIED] |
| OpenSubdiv | https://github.com/PixarAnimationStudios/OpenSubdiv | Tomorrow Open Source Technology License 1.0 (modified Apache 2.0, Section 6 differs) | v3_8_0 | C++ | CMake has ANDROID conditionals; no documented support [UNVERIFIED] |
| earcut.hpp | https://github.com/mapbox/earcut.hpp | ISC (raw LICENSE) | v3.2.5 | C++ header-only | Likely fine via NDK; not tested [UNVERIFIED] |
| earcut (JS) | https://github.com/mapbox/earcut | ISC (GitHub SPDX) | v3.3.0 | JavaScript | Port needed (Kotlin) |
| OpenMesh | https://github.com/OpenMesh/OpenMesh | 3-clause BSD (README statement; LICENSE file text not checked) | no GitHub release found | C++ | Half-edge; not manifold-robust [UNVERIFIED] |
| CGAL | https://github.com/CGAL/cgal | GPL/LGPL mix per `Installation/LICENSE` (component-dependent) | v6.2.1 | C++ | Licence too complex for a permissive app; not evaluated |
| libigl | https://github.com/libigl/libigl | GitHub SPDX GPL-3.0 (LICENSE.GPL present) | v2.6.4 | C++ | GPL: only if the app is GPL-compatible |
| geometry-central | https://github.com/nmwsharp/geometry-central | [UNVERIFIED] (fetch failed) | [UNVERIFIED] | C++ | [UNVERIFIED] |

## 12. Unverified items

- Concurrent Mark-Compact (CMC/userfaultfd) GC behaviour on Android 14+/37.
- `largeHeap` semantics and the actual `getMemoryClass()` value on a Pixel 8 Pro.
- Direct ByteBuffer vs array JNI costs, and `GetPrimitiveArrayCritical` behaviour on ART.
- Winged-edge comparison details; Blender evaluated-mesh caching; Blender edit-mesh undo; BVH/PBVH internals; Nomad Sculpt internals.
- Catmull-Clark algorithm details (paper not fetched).
- Kotlin earcut ports; manifold3d-java licence/release; geometry-central licence/release; OpenMesh latest release and LICENSE text.
- Any Android NDK build of Manifold or OpenSubdiv.
- Any phone face-count target.
