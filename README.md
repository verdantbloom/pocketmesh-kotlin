# pocketmesh-kotlin

3D mesh modeler (Blender-style): Kotlin for Android. Part of [pocketcad](https://github.com/verdantbloom/pocketcad).

Status: milestone M0. The app starts with a cube that you can shape by touch, and opens and saves `.pmesh` files.

- Object Mode and Edit Mode; vertices, edges and faces are selected by tap. **Add** keeps what was selected.
- **Move** and **Extrude** (faces) work by dragging: along the normal, freely, or along X, Y or Z.
- With **Orbit**, one finger turns the view. Two fingers always pan and zoom. A double tap fits the view.
- Undo and redo have buttons; a tap with two or three fingers does the same. A second finger during a drag cancels it.
- Mirror, array, triangulate and subdivide modifiers in a file are computed and shown, but cannot be edited yet.
  Solidify and boolean are kept in the file and skipped, with a message.
- GLB export. Work in progress is saved in the app and is back after a restart.
- Files go through the system file picker. The app has no storage permission. It uses the internet only for
  [feedback](#feedback) that you send yourself.

## Feedback

**Menu > Feedback** opens a form. Nothing is sent before you tap Send. The message, and the picture if it
stays ticked, become a public issue in this repository.

- Sent: your words, the chosen button, the app and Android versions, the phone model, the screen size, a few counts
  (such as vertices and faces) and the error on screen, with names replaced by "…".
- The picture shows only this app's window, with the model as you see it, taken before the form opens. Names and
  messages are painted over.
- Not sent: the document itself, file names, or anything that identifies the device.
- Without a connection the report waits in the app's private storage, which is left out of backups, and goes when the
  app is next opened. At most 10 reports or 4 MB wait; beyond that the oldest pictures are dropped, then the oldest
  reports.
- Reports go to `https://mesh.verdantbloom.bar/api/feedback` over HTTPS; unencrypted traffic is blocked. The
  tests use a server of their own.

## Build

You need:

- A full JDK, 17 or newer (built with 21). Set `JAVA_HOME` to it; a runtime without `javac` is not enough.
- The Android SDK, with `ANDROID_HOME` set (or `sdk.dir` in an untracked `local.properties`), and:
  `sdkmanager "platforms;android-37.2" "build-tools;36.0.0"`

```
./gradlew :app:assembleDebug
```

The APK is `app/build/outputs/apk/debug/app-debug.apk`, for Android 10 or newer. There is no native code of our own.

## Test

The conformance tests need the
[shared fixtures](https://github.com/verdantbloom/pocketcad/tree/main/fixtures/mesh). They are found by themselves
when this repository is checked out inside pocketcad. Otherwise set `POCKETCAD_MESH_FIXTURES` to the `fixtures/mesh`
folder.

```
./gradlew test                            # on this machine
./gradlew :app:connectedDebugAndroidTest  # on a connected phone or emulator
```

Both run every shared fixture. The device tests also check drawing and drive the screen itself; the screen tests are
skipped while the phone is locked. They replace the app's work in progress, and Gradle removes the app afterwards, so
save your work first and install the app again.

The host tests also export the fixtures as GLB. To check those files with the Khronos glTF validator (needs Node.js):

```
npm ci --prefix tools/gltf
node tools/gltf/check.js conformance/build/glb
```

## Install

With USB debugging on:

```
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Layout

| Folder | Contents |
|---|---|
| `core` | Documents, editing, modifiers, picking, camera maths, GLB. Plain Kotlin, no Android |
| `feedback` | Feedback reports: contents, sending and the queue. Plain Kotlin, no Android |
| `conformance` | The fixture runner used by host and device tests |
| `app` | The Android app: OpenGL ES 3 view, touch controls, screens |
| `tools/gltf` | The GLB check |

## Documents

- [SPEC.md](SPEC.md): what gets built, milestone by milestone
- [PERF.md](PERF.md): measured speed
- [RESEARCH.md](RESEARCH.md): sources, and what was not verified
- [Shared file format](https://github.com/verdantbloom/pocketcad/blob/main/MESH-FORMAT.md), which overrides this repo's SPEC.md where they differ
- SHARED.md: this track's original format proposal, superseded

## Licence

0BSD. Third-party dependencies keep their own licences; see [THIRD-PARTY.md](THIRD-PARTY.md).
