> **Superseded.** This is the track's original proposal, kept for the record.
> The settled format is [../MESH-FORMAT.md](https://github.com/verdantbloom/pocketcad/blob/main/MESH-FORMAT.md).

# pocketmesh: proposed shared mesh document format, v1 (draft for reconciliation)

Proposed by the mesh-kotlin track, 2026-12-26. Status: proposal. Nothing here is agreed with the
mesh-node, mesh-rust or mesh-swift tracks yet. Sources for the facts used are in RESEARCH.md.

## 1. Summary

Two formats with separate jobs:

| Job | Format | Why |
|---|---|---|
| Editable native document | **pocketmesh** (`.pmesh`), defined here | Keeps quads and n-gons, edge flags, modifier stack, materials, object tree |
| Interchange with other tools | **glTF 2.0 binary (`.glb`)** | Open Khronos standard, but triangles/lines/points only |
| N-gon-preserving exchange | Wavefront OBJ (optional, geometry only) | OBJ faces are arbitrary polygons |

glTF cannot be the native format: its mesh primitive `mode` enum has exactly seven values (points, three
line modes, three triangle modes), so quads and n-gons cannot be stored. The two n-gon extension
proposals (FB_ngon_encoding, PR 1620; EXT_mesh_polygon, PR 2570) are not in the Khronos extension
registry, so v1 does not depend on either.

A file saved by one mesh app must open in the other three. glTF export is one-way: re-importing a GLB
gives triangles, never the original document.

## 2. Conventions

Same as the CAD spec (top-level SPEC.md), so a CAD result needs no conversion:

- Millimetres, right-handed, **Z up**. Angles in the JSON are degrees, except rotations, which are
  unit quaternions `[x, y, z, w]`.
- Faces wind counter-clockwise seen from outside.
- All numbers are finite. Positions are 32-bit floats in binary buffers.
- Binary data is little-endian.

## 3. Container

One logical model, two encodings. Every app must read both and write at least the binary one.

**3.1 JSON form (`.pmesh.json`)**: a single UTF-8 JSON document, arrays inline as JSON numbers. Used for
fixtures, diffs and debugging.

**3.2 Binary form (`.pmesh`)**: the GLB chunk layout with a different magic, so each track can reuse
its GLB reader/writer and needs no ZIP library:

```
bytes 0-3    magic   0x48534D50  (ASCII "PMSH")
bytes 4-7    version uint32 = 1
bytes 8-11   length  uint32, total file length
then chunks: uint32 chunkLength, uint32 chunkType, chunkData padded to 4 bytes
  chunk 0: type 0x4E4F534A ("JSON"), the document, padded with spaces
  chunk 1: type 0x004E4942 ("BIN\0"), optional, padded with zeros
```

Files over 4 GB are out of scope for v1.

**3.3 Arrays.** Wherever the schema says *array*, the JSON value is one of:

```
{ "type": "f32" | "u32" | "u8", "width": 1|2|3|4, "data": [ ... ] }                 inline
{ "type": "f32" | "u32" | "u8", "width": 1|2|3|4, "offset": N, "count": M }          in the BIN chunk
```

`count` is the number of elements (each `width` scalars). `offset` is in bytes from the start of the BIN
chunk data and must be a multiple of 4. Readers must accept both forms in either container.

Rejected containers: ZIP of JSON plus buffers (Swift and the browser need a third-party ZIP library);
single JSON with base64 (size); glTF with a custom extension as the source of truth (forces Y-up metres,
stores every mesh twice, and every writer would have to triangulate identically); SQLite (WASM weight in
the browser); Protobuf/FlatBuffers (code generation in four toolchains).

## 4. Document

```
{ "format": "pocketmesh", "version": 1, "name": "...",
  "materials": [ ... ], "meshes": [ ... ], "objects": [ ... ],
  "extensions": { } }
```

Unknown top-level keys, unknown keys inside any object, and everything under `extensions` must be
preserved on save (round-trip), and otherwise ignored.

### 4.1 Materials

Field names and meanings are copied from glTF 2.0 `pbrMetallicRoughness`, so GLB export is a copy:

```
{ "name": "...", "baseColorFactor": [r,g,b,a], "metallicFactor": 0..1, "roughnessFactor": 0..1,
  "emissiveFactor": [r,g,b], "doubleSided": false }
```

Defaults as in glTF: `[1,1,1,1]`, 1, 1, `[0,0,0]`, false. Colours are linear. Textures are not in v1
(see open questions).

### 4.2 Meshes

A mesh is a polygon mesh in face-vertex form (the layout USD uses for `faceVertexCounts`):

| field | array | meaning |
|---|---|---|
| `positions` | f32 x3, per vertex | required |
| `faceVertexCounts` | u32 x1, per face | each >= 3; no holes in faces |
| `faceVertexIndices` | u32 x1, per corner | concatenated in face order, CCW |
| `faceMaterial` | u32 x1, per face | optional, index into the mesh's `materials` slot list; default 0 |
| `faceSmooth` | u8 x1, per face | optional, 1 = smooth shaded; default 0 |
| `cornerUV` | f32 x2, per corner | optional, UV set 0, origin bottom-left |
| `cornerColor` | f32 x4, per corner | optional, linear RGBA |
| `edges` | u32 x2 | optional list of vertex pairs that carry data or are loose |
| `edgeFlags` | u8 x1, per `edges` entry | bit 0 sharp, bit 1 seam, bit 2 loose (edge with no face) |
| `edgeCrease` | f32 x1, per `edges` entry | optional, 0..1 subdivision crease |

Plus `"name"` and `"materials": [index into document.materials, ...]` (the slot list).

Rules:
- Edges are implicit: every pair of consecutive corners of a face is an edge. `edges` lists only edges
  that have a non-zero flag or crease, or that are loose. An `edges` entry that is neither loose nor used
  by a face is an error.
- Non-manifold meshes are legal (an edge may have any number of faces; loose vertices are legal).
- Errors, rejected with a readable message: index out of range, a face with fewer than 3 corners, a
  face that repeats a vertex, array length mismatch, non-finite number, duplicate `edges` entry.
- Corner normals are not stored in v1. They are derived: flat faces use the face normal, smooth faces use
  the area-weighted vertex normal, split across sharp edges.

### 4.3 Objects

```
{ "id": "unique string", "name": "...", "parent": "<id>" | null,
  "translation": [x,y,z], "rotation": [x,y,z,w], "scale": [x,y,z],
  "mesh": <index> | null, "visible": true, "modifiers": [ ... ] }
```

Parents must appear earlier in the array than their children, so one in-order pass resolves the tree
and cycles are impossible (same rule as CAD feature inputs). World transform = parent world * T * R * S.

### 4.4 Modifiers

An ordered list, evaluated top to bottom on a copy of the object's mesh. The stored mesh is never
changed by evaluation. Each has `"type"`, `"enabled": true`, and its fields:

| type | fields | v1 semantics |
|---|---|---|
| `mirror` | `axes` [bool x3], `merge` bool, `mergeDistance` | mirror across the object's local planes; flipped copy is re-wound; vertices within `mergeDistance` of the plane are welded when `merge` |
| `array` | `count` >= 1, `offset` [x,y,z] in mm | `count` copies, copy k translated by k * offset; no merging in v1 |
| `subdivision` | `levels` 0..6 | Catmull-Clark; boundary edges and creases as in section 6 |
| `solidify` | `thickness`, `offset` -1..1 | shell along vertex normals, rim faces on boundary edges |
| `triangulate` | none | section 5 rule |
| `boolean` | `operation` "union"/"subtract"/"intersect", `operand` object id | operand must appear earlier in `objects`; both evaluated meshes must be closed; result is triangles |

An app that does not implement a modifier type (or meets an unknown type) must keep it in the document
unchanged, show it as unsupported, and skip it in evaluation. `bevel` is expected in v2.

## 5. Triangulation rule (used by export and by `triangulate`)

- 3 corners: unchanged. 4 corners c0..c3: triangles (c0,c1,c2) and (c0,c2,c3).
- More than 4 corners: project to the plane of the face's Newell normal and ear-clip. The exact ears
  chosen are not normative.

## 6. Subdivision rule

Catmull-Clark, one new vertex per face, per edge and per old vertex; output is all quads after level 1.
Boundary edges: edge point is the edge midpoint; boundary vertices use the 1/8, 3/4, 1/8 rule along the
boundary. Crease 1.0 makes an edge behave as a boundary; fractional creases and loose edges are not
normative in v1 (apps may ignore them). This section needs agreement before fixtures are written.

## 7. glTF 2.0 export and import

Export (per object with a mesh, after modifiers):
1. Triangulate by section 5.
2. Convert coordinates: glTF is right-handed with metres and +Y up, so `(x, y, z) mm -> (x, z, -y) * 0.001`,
   applied to mesh data; node transforms are converted the same way.
3. Split vertices where corner attributes differ (UV, colour, normal across sharp edges or flat faces).
   Write POSITION, NORMAL, and TEXCOORD_0 / COLOR_0 when present.
4. One primitive per material slot in use, `mode` 4 (TRIANGLES). Materials are copied field for field.
5. Object tree becomes the node tree. `asset.generator` names the app. No extensions are required.
6. Output must pass the Khronos glTF-Validator with zero errors.

Import: each triangle primitive becomes triangle faces; vertices with bit-identical positions in one
mesh are welded; TEXCOORD_0 and COLOR_0 become corner attributes; `pbrMetallicRoughness` factors are
copied; coordinates are converted back. Turning triangles into quads is an app tool, not part of import.

## 8. Importing a CAD document

A pocketcad CAD document (`"format": "pocketcad"`) is imported as a **one-way snapshot**. The feature
tree stays in the CAD file; the mesh app never writes CAD. Units and axes already match.

Two routes, same result within tolerance:

1. **Direct open.** The mesh app evaluates the feature list in order:
   - `box`, `cylinder`, `extrude` map straight to polygons: a box is 6 quads, a cylinder is `segments`
     side quads plus two `segments`-gons, an extrude is one side quad per polygon edge plus two caps.
   - `sphere` uses the CAD spec's tessellation (the CAD spec does not yet say which; see open questions).
   - `transform` is baked into positions (rotate X, then Y, then Z, then translate).
   - `union`, `subtract`, `intersect` need a boolean kernel. The result is triangles. Apps without a
     kernel must refuse with a readable error and not import a partial result.
   - Result: one object, one mesh, named after the CAD document, with
     `"extensions": { "pocketcad": { "source": "<document name>", "root": "<feature id>" } }`.
2. **Hand-off.** The CAD app exports `.pmesh` (preferred) or `.glb`; the mesh app opens it normally.

After a boolean import the app may offer "merge coplanar triangles" to recover n-gons. That is a tool,
not part of the format.

Import passes the CAD conformance check: closed mesh, volume and bounding box within 1e-3 relative of
the fixture's expected values.

## 9. Conformance (proposal)

Shared `fixtures/mesh/*.pmesh.json`, each with expected values derived analytically, never copied from
an app. For each fixture every track's core must:

1. Load, save in binary form, load again: all arrays and fields equal (exact for integers and stored
   floats; unknown keys preserved).
2. Report vertex, edge and face counts of the stored mesh equal to the expected values.
3. Evaluate modifiers and report: face count, whether closed (every directed edge matched by exactly one
   opposite), bounding box, surface area, and volume when closed, within 1e-4 relative. Volume fixtures
   use planar faces only, so the quad diagonal cannot change the answer.
4. Export GLB with zero validator errors, and re-import it with the same bounding box, area and volume
   (after unit conversion) within 1e-4 relative.
5. Reject each file in `fixtures/mesh/invalid/` with an error.

## 10. Open questions for the other tracks and the owner

1. Binary container: GLB-style chunks as proposed, or ZIP? (Swift and browser ZIP support was not
   checked against sources.)
2. Units: keep millimetres and Z up to match CAD, or metres and Y up to match glTF?
3. Is float32 enough for positions, or should the document allow f64?
4. Textures and more than one UV set: v1 or v2? If v1, images go in the BIN chunk as PNG or JPEG bytes.
5. Exact Catmull-Clark boundary and crease rules; whether to match OpenSubdiv's defaults.
6. Should faces with holes be allowed? (Blender's BMesh does not have them.)
7. Which modifiers are mandatory for conformance, and is `bevel` in v1?
8. The CAD spec does not define the sphere tessellation, which blocks an exact CAD-import fixture.
9. Custom per-corner normals: needed in v1?
