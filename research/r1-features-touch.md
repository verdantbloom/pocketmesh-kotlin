# r1 — Blender mesh features vs. phone touch (pocketcad mesh-kotlin)

Status: PARTIAL. Fetched pages are cited. Touch-suitability and priority are my own design judgements, not sourced facts. Most phone-app interaction details could not be confirmed (see the unverified list).
Manual version fetched: Blender 5.3 manual (pages carry the "5.3" title). Behaviour only is studied. No Blender code is copied.

## 1. Blender feature inventory

Priority tiers: MUST = first milestone, SHOULD = soon after, LATER, NEVER (on phone v1).
Only manual-page existence and the quoted behaviour are sourced. Columns 3-5 are judgement.

| Feature | Blender manual URL (fetched) | Touch suitability | Tier | Reason |
|---|---|---|---|---|
| Selection modes vertex/edge/face (switching ascending keeps only complete elements; descending keeps all; Shift enables multiple) | https://docs.blender.org/manual/en/latest/modeling/meshes/selecting/introduction.html | High, as a 3-button toggle | MUST | Core of the edit model. Shift-multi-mode becomes long-press on the toggle. |
| Box/Circle/Lasso select (the manual notes dense meshes drop vertices without X-Ray) | same page, "Known Issues" | Medium. Lasso is natural by finger, but fingers occlude. | SHOULD | Needs an X-ray toggle and the dense-mesh workaround. |
| Move/Rotate/Scale | https://docs.blender.org/manual/en/latest/modeling/meshes/editing/mesh/transform/basic.html | High via an on-screen gizmo | MUST | Basic manipulation. |
| Extrude (vertices; also edges/faces) | https://docs.blender.org/manual/en/latest/modeling/meshes/editing/vertex/extrude_vertices.html | High (extrude button, then drag) | MUST | Primary shape-building op. |
| Bevel | https://docs.blender.org/manual/en/latest/modeling/meshes/editing/vertex/bevel_vertices.html | Medium (drag plus segment stepper) | SHOULD | Needs numeric parameters. |
| New Edge/Face from vertices | https://docs.blender.org/manual/en/latest/modeling/meshes/editing/vertex/make_face_edge.html | High (single button) | MUST | Fill and repair. |
| Connect vertex path/pairs | https://docs.blender.org/manual/en/latest/modeling/meshes/editing/vertex/connect_vertex_path.html | Medium | LATER | Niche. |
| Slide vertices; Edge Slide | https://docs.blender.org/manual/en/latest/modeling/meshes/editing/edge/edge_slide.html | Medium | LATER | Needs constrained 1D drag. |
| Subdivide edge ring, Un-Subdivide, Rotate Edge | https://docs.blender.org/manual/en/latest/modeling/meshes/editing/edge/subdivide_edge_ring.html | Medium | SHOULD (subdivide) / LATER (others) | Loop cut analogue. |
| Smooth vertices / Laplacian smooth | https://docs.blender.org/manual/en/latest/modeling/meshes/editing/vertex/smooth_vertices.html | High (button + slider) | SHOULD | Cheap and forgiving. |
| Vertex Crease | https://docs.blender.org/manual/en/latest/modeling/meshes/editing/vertex/vertex_crease.html | Medium | LATER | Only matters with subsurf. |
| Vertex Groups, Blend/Propagate shapes | https://docs.blender.org/manual/en/latest/modeling/meshes/editing/vertex/vertex_groups.html | Low | NEVER (v1) | Rig/animation oriented. |
| Subdivision Surface modifier (OpenSubdiv backend; does not allow editing the subdivided geometry; Multires does, in Sculpt Mode) | https://docs.blender.org/manual/en/latest/modeling/modifiers/generate/subdivision_surface.html | High (level stepper) | MUST (non-destructive preview level) | Gives smooth organic shapes from few vertices. |
| Modifier stack in general (order matters) | https://docs.blender.org/manual/en/latest/modeling/modifiers/index.html | Medium (list UI) | SHOULD: Mirror, Subsurf, Solidify, Array, Bevel. LATER: Boolean. NEVER: the rest. | Which specific modifiers to ship is my judgement. I did not fetch the per-modifier pages. |
| Sculpt mode (brushes, mask, face sets, multires) | https://docs.blender.org/manual/en/latest/sculpt_paint/sculpting/introduction/brush.html (listed in the nav of the fetched editing index) | High for a stylus or finger. Nomad shows it works on phones. | LATER | A different product axis from polygon editing. Needs GPU-heavy dyntopo. |
| UV editor (island select, sync selection, unwrap) | https://docs.blender.org/manual/en/latest/editors/uv/index.html | Low to medium. Small-screen precision is poor. | LATER (auto-unwrap only) | Nomad ships an automatic UV unwrap on the phone (Play listing, section 2), so auto-unwrap with no manual UV editor is feasible. |
| Materials (basic colour/roughness/metal) | https://docs.blender.org/manual/en/latest/render/materials/index.html (not fetched) [UNVERIFIED] | High (colour picker + sliders) | SHOULD | Needed for sharing renders. Node materials: NEVER. |
| Snapping (increment/grid/vertex/edge/face; base Closest/Center/Median/Active; Affect move/rotate/scale) | https://docs.blender.org/manual/en/latest/editors/3dview/controls/snapping.html | High as a toggle. Hold-Ctrl becomes a sticky toggle. | MUST (grid + vertex) | A finger is imprecise, so snapping is the main accuracy aid. |
| Pivot point (Bounding Box Center, 3D Cursor, Individual Origins, Median Point, Active Element) | https://docs.blender.org/manual/en/latest/editors/3dview/controls/pivot_point/index.html | Medium (dropdown) | SHOULD (Median + Active; 3D Cursor LATER) | The pivot sets where the gizmo appears. |
| Transform orientation (global/local/normal; axis lock) | https://docs.blender.org/manual/en/latest/editors/3dview/controls/orientation.html | Medium. The gizmo handles axis locking. | SHOULD (Global/Local/Normal) | Blender's X-X toggle for an alternate orientation is keyboard-driven and has no direct phone equivalent. |
| Object mode basics (add primitive, move/rotate/scale, duplicate, delete, origin) | https://docs.blender.org/manual/en/latest/scene_layout/object/origin.html | High | MUST | Starting point for every model. |
| Geometry nodes, curves, metaballs, grease pencil, simulations | https://docs.blender.org/manual/en/latest/modeling/geometry_nodes/instances/set_instance_transform.html (nav only) | Low | NEVER | Out of scope for a phone modeler. |

## 2. Phone/tablet modeler survey

Only what I fetched is stated. Everything else is [UNVERIFIED].

| App | Licence / price | Platform | Interaction conventions | Source |
|---|---|---|---|---|
| Nomad Sculpt | Paid per store ("Each store is a separate purchase"). Price [UNVERIFIED]. Licence not stated, so assume proprietary [UNVERIFIED]. | Mobile, plus Windows/macOS desktop and an unofficial web demo | The Play listing says "Easy-to-use interface, designed for mobile experience. Customization is possible." Features: multires, voxel remesh, dyntopo, decimate, face groups, auto UV unwrap, layers, primitives. Gesture details: the manual TOC lists Camera, Interface and History menus, but I could not retrieve those pages. [UNVERIFIED] | https://nomadsculpt.com/ , https://nomadsculpt.com/manual , https://play.google.com/store/apps/details?id=com.stephaneginier.nomad |
| Shapr3D | Subscription, tiered. Every plan exports STL and 3MF. Paid plans add STEP/IGES/OBJ etc. Prices [UNVERIFIED]. | Mac, iPad, iPhone, Windows, Vision Pro. No Android. | Uses the Siemens Parasolid kernel. Exact solids, not meshes. Gestures [UNVERIFIED]. | https://www.shapr3d.com/ |
| uMake | Subscription. Basic $9.99/mo regular, Pro $16.66, Studio $33.33 (yearly-plan monthly equivalents), 7-day trial. Page dated Dec 2026, with a promo to 2027-01-05. | iPad, iPhone, Mac. No Android. | Sketch-then-lift curves into surfaces and solids. Gestures [UNVERIFIED]. | https://umake.com/ |
| Womp | Free browser editor ("Free 3D Modeling Software, Online"). Business print services are separate. | Browser, cloud-rendered, "runs on any computer" | SDF-based "push, pull and blend shapes like clay". Touch behaviour [UNVERIFIED]. | https://womp.com/ |
| Forger | Maxon. Licence/price [UNVERIFIED]. | iOS (the page is "Forger for iOS Reference Manual") | Only a help-system shell loaded. [UNVERIFIED] | https://www.forger.app/ |
| Prisma3D | [UNVERIFIED]. prisma3d.com is a parked domain, and the guessed Play URL 404'd. | Android (claim not confirmed) | [UNVERIFIED] | https://prisma3d.com/ |
| Spatial / Shapeyard | Fetch failed (SSL error). [UNVERIFIED] | | | https://www.shapeyard.com/ |
| Sculpt+, 3D Modeling App | Not fetched. [UNVERIFIED] | | | |
| Feather 3D, Valence 3D | Fetch blocked by the tool's private-network filter. [UNVERIFIED] | | | |
| Blender official tablet/touch effort (2025) | No primary source found. Guessed URLs 404'd, and the blender.org news index I fetched shows only recent 2026 items. Its existence is [UNVERIFIED]. | | | https://www.blender.org/news/ |

## 3. Recommended gesture map (design proposal, not sourced)

The proposal follows the structure of the Blender behaviour above. It has not been tested against the apps.
- One-finger drag on empty space: orbit. Two-finger pinch: zoom. Two-finger drag: pan. Two-finger twist: roll (optional).
- Tap: select the element under the finger in the current mode. Tap empty space: deselect.
- Long-press: add to selection, or open the context menu on a selected element.
- Drag on a gizmo handle: constrained move/rotate/scale. Drag on the gizmo centre: free move in the view plane.
- Lasso/box: a toolbar toggle that switches one-finger drag from orbit to select.
- Undo/redo: two-finger tap = undo, three-finger tap = redo, plus visible buttons. Undo gestures in other apps are unverified.
- Selection-mode toggle: a 3-button strip (V/E/F). Long-press a button for multi-mode, mirroring Blender's Shift-switch.
- Snapping: a sticky toggle button, as a stand-in for Ctrl-hold.
- Numeric entry: tap a value field to type, since there is no keyboard modal input.

## 4. Minimal tool sets

Milestone 1 (MUST): add primitive, object select and transform gizmo, vertex/edge/face selection, move/rotate/scale, extrude, make face/edge, delete/dissolve, subsurf level preview, grid and vertex snap, undo/redo, orbit/pan/zoom, OBJ/STL export. The export formats are my pick. Shapr3D and Nomad both export STL/OBJ according to their pages.
Milestone 2 (SHOULD): bevel, subdivide/loop cut, smooth, lasso select with X-ray, mirror modifier, solidify, array, pivot and orientation menus, basic materials.
Later: sculpt mode, auto UV unwrap, boolean, crease, edge slide, 3D cursor, selection tools such as select linked.
Never (v1): geometry nodes, node materials, manual UV editing, rigging and vertex groups, simulation.

## 5. Unverified items

- Gesture, undo and tool-palette conventions of every surveyed app. None were confirmed.
- Prices and licences of Nomad, Forger, Prisma3D, Sculpt+, Shapeyard, Feather, Valence and the 3D Modeling App.
- Anything about a Blender 2025 touch/tablet effort.
- The per-modifier list and the materials page (not fetched).
- Platform claims for Prisma3D, Forger on Android, and all unfetched apps.
- The Blender page sections omitted by the extraction truncation (I read only the heads of the selection, snapping and subsurf pages).
