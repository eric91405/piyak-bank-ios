# Android room model pipeline

The Android room contains the original project's 81 room and outfit SceneKit
models. The catalog has 97 items; the other 16 are the props of the four outdoor
places, which are modelled with those places (`PiyakOutdoorDecor.swift`) and are
not part of the room scene. It does not replace them with icons, sprites, external
assets, a WebView or a network service.
`ExportScene.swift` reads the original source and tessellates SceneKit's parametric
geometry from its explicit dimensions on the CPU. Model I/O's bridge was found to
silently substitute unit boxes and spheres, so it is deliberately not used. Meshes
are deduplicated; clothing, sleeves, hats and hair use additions/removals from the
same character, preserving fitted surfaces. The original item-preview cameras and behavior book/watering can are
exported too. The exporter reads the shared iOS model source without modifying it.

SceneKit's shape primitive exposes no CPU vertices through Model I/O. Its original
star/heart path is therefore triangulated with concave-safe ear clipping, retaining
the original contour and extrusion depth. A narrow inset bevel ring approximates
SceneKit's bevel shading; it is not a replacement drawing or a simplified icon.
Every exported mesh is compared against the original geometry's bounding box
(0.02% relative tolerance, or 0.00001 for tiny geometry). Those original bounds are
bundled in the manifest and independently checked against the binary by the Python
validator. Fixed floor dimensions and the radius-one character sphere are additional
regression sentinels. Visual GPU QA remains necessary to verify shading and poses.

The shared swept-tube model was corrected during catalog review. Choosing a new
world reference at each curve point had flipped the right cactus arm's final ring
by 180 degrees, producing an hourglass shape in both the original iOS thumbnail
and Android render. Cross-section axes now carry their orientation along the
curve; closed curves distribute residual twist across the loop. Small matching
spheres close the cactus branch tips. The asset checker requires both cactus arms'
corresponding ring normals to stay aligned, catching the former `-1` dot product
even though that mesh had valid indices and bounding boxes.

The 1.2 clay redesign replaced the radius-one body sphere with a custom body mesh
and a wider head. The exporter reads the custom geometry's own vertices, so the
regression sentinels are now the head's width (2) and the body's height (1.28).
The behavior effects gained two hearts; notes and sleep letters are text and stay
out of the mesh bundle. With the bedroom and the attic the regenerated bundle contains
496 shared meshes and 318,736 triangles.

## The other rooms and the outdoor places (1.2)

`ExportPlaces.swift` extends the same tool. `scene.json` stays at version 1 and only
gains keys, so an older reader still finds the classic room:

- `shells`: the bedroom and the attic (`PiyakRoomShell.swift`) for each of the nine
  wallpapers, and where the chick sits on the bed.
- `anchors`: where the classic room has its big furniture, floor prop and wall
  decoration. The tool fails unless those three stand there unturned, so a room
  layout (`PiyakRoomLayout.swift`, ported in `core/RoomLayout.kt`) is a plain move of
  the same meshes. The asset checker compares the Kotlin layouts with the Swift ones
  number for number.
- `sources`: fingerprints of the two files above.

`places.json`, `places.bin` and `picture-*.png` hold the four outdoor places. iOS
does not draw a place part by part: `OutdoorBuilder.bake` merges everything static
into one mesh per material, and the tool writes exactly those meshes, in world space,
with each material's colour, glow, two-sidedness and repeating picture. Nothing is
rebuilt from the place's description. Per place the manifest also carries the sky
(16 samples of the original gradient, bottom to top), the fog, the three lights, the
walk's stops with the ground height under each, the prop's stand, and the ground's
height on a half-unit grid (the farm and the camp are not flat). The two camera
framings and the share of the chick's walk the camera follows come from
`PiyakOutdoorCamera`.

Also in the bundle, baked the same way:

- the 16 props of the places (`PiyakOutdoorDecor.swift`), each standing at its own
  origin, with its label, pose and preview camera;
- the street's snack cart and the farm's plot, which the walk adds to the world on
  iOS, as part of those two places;
- every crop at its four stages and picked, every snack and drink, the plot's sparkle
  and the campfire's roasting stick.

The snack cart, snacks and crops are drawn by SceneKit itself on iOS, at its default
48 segments a round and 10 an edge, which baked to half a million triangles for
things a finger wide. They are baked with the segment counts the places' own builder
uses for its parts; their sizes are unchanged. Meshes of one look share a record
while they fit 16-bit indices. The bundle holds 558 meshes and 580,404 triangles.

A record in `places.bin` is a uint32 vertex count, a uint32 index count, the
vertices and uint16 indices. A vertex is position and normal (six float32); under a
picture two texture coordinates follow, already multiplied by the material's repeat
counts. Every model names its buckets and its own byte range, so one place can be
read without the rest.

The small model files `import UIKit` for colours. `ModelSupport.swift` is given to
them under that name with a module alias; the shared scene sources must not see it,
because they choose AppKit where UIKit is missing, which is why the models are a
module of their own. The pictures of snacks and crops that iOS draws when a menu
opens are drawn once by the tool into `assets/thumbs/` (`snack_<id>.png`,
`crop_<id>.png`). The GPU does not paint the same pixels twice, so a picture that
differs only by that noise keeps its file and the tool's output stays reproducible.

`check_place_assets.py` verifies the fingerprints of every original file the bundle
was made from, the binary layout, original dimensions, unit normals, that the stops
lie on the exported ground, the street's and the roof's known heights, the picture
files, and that the crops and snacks are the ones in `core`. The walk
(`PiyakOutdoorBehavior.swift`) places the plot but is not fingerprinted, as it changes
for many reasons that leave the meshes alone; the checker holds the plot's place
against it instead. After a change to any fingerprinted file the check fails until
the assets are regenerated.

## Generating

Generate on a Mac, one process at a time with simulators closed:

```sh
OUT=/tmp/piyak-android-scene-export; V=PiyakBank/Views; mkdir -p $OUT
nice -n 15 xcrun swiftc -j 1 -parse-as-library -emit-module -emit-library -static \
  -module-name PiyakModelSupport android/scripts/ModelSupport.swift \
  -emit-module-path $OUT/PiyakModelSupport.swiftmodule -o $OUT/libPiyakModelSupport.a
nice -n 15 xcrun swiftc -j 1 -parse-as-library -enable-testing \
  -module-alias UIKit=PiyakModelSupport -I $OUT -emit-module -emit-library -static \
  -module-name PiyakSmallModels $V/PiyakSnackModels.swift $V/PiyakSnackCart.swift \
  $V/PiyakPlaceModels.swift \
  -emit-module-path $OUT/PiyakSmallModels.swiftmodule -o $OUT/libPiyakSmallModels.a
nice -n 15 xcrun swiftc -j 1 -I $OUT -L $OUT -lPiyakSmallModels -lPiyakModelSupport \
  $V/PiyakScene.swift PiyakBank/Shared/PiyakActivityPlan.swift \
  PiyakBank/Shared/PiyakRoomLayout.swift PiyakBank/Shared/PiyakSpots.swift \
  $V/PiyakBehavior.swift $V/PiyakRoomShell.swift $V/PiyakOutdoorPaint.swift \
  $V/PiyakOutdoorMeshes.swift $V/PiyakOutdoorScene.swift $V/PiyakOutdoorPlaces.swift \
  $V/PiyakOutdoorDecor.swift android/scripts/ExportScene.swift \
  android/scripts/ExportPlaces.swift -o $OUT/export
nice -n 15 $OUT/export "$PWD"
python3 android/scripts/check_scene_assets.py
python3 android/scripts/check_place_assets.py
```

`ExportScene.swift` carries its own copy of the `DecorSlot` cases, because the
original lives in a SwiftData file that a command-line tool cannot compile. The
asset checker compares that copy with `Economy.swift` and fails when they differ.

When the shared scene source changes, also run `scripts/GenerateAssets.swift` to
refresh the iOS/watchOS thumbnails, mascots, icons and source fingerprint. Copy the
97 refreshed iOS `thumb_*.imageset/image.png` files to Android's
`app/src/main/assets/thumbs/` (the 16 `snack_` and `crop_` pictures there are the
export tool's own), refresh the app and Wear `piyak_icon.png` copies
from the generated iOS app icon, refresh the widget's `drawable-nodpi/widget_mascot.png`
from `AppMascot.imageset/image.png`, cropped to the chick's opaque bounds with a few
pixels of margin and resampled to 420 px tall (then recapture `widget_preview.png` as
`layout/widget_bank_preview.xml` describes), and keep `launcher_colors.xml` at the middle of the
icon's own background so the adaptive icon's edge does not show a seam. Shared portrait renderer changes must also bump
`WatchPortrait.rendererVersion` so Apple Watch does not retain old artwork.

`scene.json` stores the source fingerprint, rig rest poses, all nine background
rooms, equipment deltas, preview framing and effect meshes. `meshes.bin` stores
little-endian float32 positions/normals and uint16 triangle indices. Every record
starts with a uint32 vertex count and a uint32 index count. Every vertex is six
float32 values, position XYZ then normal XYZ. There is no runtime asset download.

`PiyakRoomView` batches static model transforms on one low-priority CPU worker,
uploads vertex/index buffers to OpenGL ES 2 and animates eight character rigs.
Travel stays in the front aisle. Equipped plants, books, sofa, piano and puppy
change the choreography; repeated taps cannot queue overlapping interactions.
The Android renderer uses its own mobile clay lighting, rather than SceneKit's
physically based/shadow renderer, so exact pixel identity is not expected.

Host integration must call `onHostResume()` / `onHostPause()` with the host
lifecycle, pass user motion preference through `configure`, and expose accessible
buttons for play, rotate, zoom and reset. Rendering uses dirty mode, at most 23.81
animation frame requests per second, only while attached, visible and resumed.
Battery saver, thermal pressure at MODERATE or higher, and Android's disabled
animator scale stop the automatic animation. Still views redraw only on changes.
Lost EGL contexts restore the retained composition. Missing assets or unsupported
OpenGL show an explanatory fallback and leave the rest of the app usable.

The CPU asset validator is necessary but cannot prove GPU visual correctness.
Release QA must still inspect fitted equipment, all nine rooms, walking/contact
points, pause/resume and context loss on supported physical Android GPU vendors.

## Completed emulator rendering validation

On 2026-09-21, `SceneRenderingTest` passed on the minimum supported Android API 26
emulator using `Android Emulator OpenGL ES Translator (Apple M4)`. This is emulator
evidence, not a physical Android GPU certification. The test creates an EGL
pbuffer and uses production `SceneAssets` and `RoomRenderer`; it does not capture
an app screen, interact with UI controls or modify bank data.

The final run rendered all 81 catalog previews at 320×320, nine complete room
combinations at 512×384, and nine combined outfits at 384×384. The nine room
combinations cover every catalog item once in its slot. Close-up outfit cameras
make hats, eyewear, neckwear and clothing intersections visible. The test also
destroyed and recreated the EGL context while retaining the scene; the restored
static render had identical pixels to the original.

Checks cover finite vertex data, unit normals, valid triangle indices, GL errors,
successful frames, foreground visibility, contrast, border clipping and duplicate
catalog images. Three intentionally flat, single-material rugs use a lower color
bin threshold: the cloud and star correctly produced only nine quantized bins,
while retaining 55 and 73 levels of contrast and unclipped silhouettes. All other
checks remain active. The final report had zero findings.

All nine category contact sheets, both combination sheets, and the cactus close-up
were visually reviewed after regeneration. The cactus branches were continuous
and capped. The reviewed static views showed no clipped hats, detached clothing
seams, exploding triangles or new unintended garment intersections. Curved hat
bands, glasses, necklaces and rug details retained their intended forms.

On 2026-12-08, on the unmerged `android-catchup` branch (code commit `459f3a2`,
meshes re-exported from the 1.2 clay models), both `SceneRenderingTest` methods
passed on the API 36 emulator with 16 KB pages, again on
`Android Emulator OpenGL ES Translator (Apple M4)`. The first rendered the 81
catalog previews, nine room combinations and nine outfits with zero findings and
identical pixels after the EGL context was recreated. The second,
`roomsWithLayoutsAndOutdoorPlacesRenderOnRealGles`, drew the three rooms in their
layouts and the four outdoor places with their props and actions (20 checked
frames, zero findings); its pictures and `report.json` are written to
`files/scene-gpu-qa/places/`. The four places, the bedroom and the attic were
looked at once after an API 36 run. Both methods also passed on the local
API 26 ARM64 emulator with the same APK and the same zero findings; of its
pictures only the four outdoor places were looked at. The catalog sheets were not reviewed again one by one, so the
2026-09-21 review above still describes the earlier meshes.

Run the instrumentation class
`com.minseo.piyakbank.scene.SceneRenderingTest` on a single emulator with builds
finished beforehand. It writes generated artifacts to the target app's private
`files/scene-gpu-qa/` directory:

- `report.json`: API/renderer identity, per-render metrics, findings and context recovery.
- `catalog-all-81.png` and `catalog-<slot>.png`: overview and detailed category sheets.
- `rooms-nine-combinations.png` and `outfits-nine-combinations.png`: fitted combinations.
- `catalog/`, `rooms/`, `outfits/`, `context-before.png`, `context-after.png`: individual renders.
- `places/`: the three rooms in their layouts, the four outdoor places with props and actions, and their own `report.json`.

Pull those generated files with `adb exec-out run-as <target-package>`; the isolated
UI test build uses `com.minseo.piyakbank.uitest`, while the ordinary debug build uses
`com.minseo.piyakbank`. Review the PNGs alongside the JSON report. Pixel metrics
cannot establish design quality alone. Physical Adreno/Mali GPU behavior, vendor
power management, and long-running animation/contact behavior still require
device testing; the emulator results do not replace that work.
