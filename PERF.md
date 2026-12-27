# Measured speed

Milestone M0, debug build, Pixel 8 Pro, Android API 37. One run each, so treat these as a baseline and not as limits.

| What | Result |
|---|---|
| Cube, orbiting by swipe: time between shown frames (62 intervals) | median 8.3 ms, 90th percentile 16.7 ms, longest 16.7 ms |
| 49,152 triangles with edges: one offscreen frame of 512 x 512, mean of 60 | 7.9 ms |
| Cube with 6 levels of Catmull-Clark (24,576 faces): evaluate and prepare to draw | 580 ms |
| 24,576 faces: start of an extrusion | 514 ms |
| 24,576 faces: one step of a drag, mean of 20 | 46 ms |

The last four come from `RenderTest.largeMeshesDrawQuickly`, which logs them under the tag `pocketmesh`. The first
comes from `dumpsys SurfaceFlinger --latency` for the app's 3D view.
