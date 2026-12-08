#!/usr/bin/env python3
"""Validate all exported original models without a GPU or Android emulator."""
import hashlib
import json
import math
from pathlib import Path
import re
import struct

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "android/app/src/main/assets/scene"
manifest = json.loads((ASSETS / "scene.json").read_text())
assert manifest["version"] == 1
assert manifest["sourceSHA256"] == hashlib.sha256((ROOT / "PiyakBank/Views/PiyakScene.swift").read_bytes()).hexdigest(), "Regenerate scene assets after changing original models"
economy = (ROOT / "PiyakBank/Shared/Economy.swift").read_text()
catalog = re.findall(r'\.init\(id: "([A-Za-z]+\.[a-z_]+)"', economy)
assert len(catalog) == len(set(catalog)) == 97
# Each outdoor place's own prop is modelled with that place, not in PiyakScene.swift.
OUTDOOR_SLOTS = {"streetProp", "farmProp", "roofProp", "campProp"}
ids = [item for item in catalog if item.split(".")[0] not in OUTDOOR_SLOTS]
assert len(ids) == 81 and {item.split(".")[0] for item in catalog} - {item.split(".")[0] for item in ids} == OUTDOOR_SLOTS
# The exporter repeats the slot names instead of compiling the SwiftData store.
def slot_cases(source, start):
    body = source[source.index(start):]
    body = body[:body.index("var ")]
    return [name for line in re.findall(r"^\s*case ([^/\n]+)", body, re.M) for name in re.findall(r"\w+", line)]
original_slots = slot_cases(economy, "enum DecorSlot: String, Codable, CaseIterable {")
exported_slots = slot_cases((ROOT / "android/scripts/ExportScene.swift").read_text(), "enum DecorSlot: String, CaseIterable {")
assert original_slots == exported_slots and len(original_slots) == 14, "ExportScene.swift slot list differs from Economy.swift"
assert set(manifest["items"]) == set(manifest["previews"]) == set(ids)
assert len(manifest["rooms"]) == 9
raw = memoryview((ASSETS / "meshes.bin").read_bytes())
cursor = 0
triangles = 0
assert len(manifest["meshBounds"]) == manifest["meshCount"]
mesh_bounds = []
mesh_vertices = []
for index in range(manifest["meshCount"]):
    count, size = struct.unpack_from("<II", raw, cursor)
    cursor += 8
    assert 0 < count < 65536 and size >= 3 and size % 3 == 0
    floats = struct.unpack_from(f"<{count * 6}f", raw, cursor)
    mesh_vertices.append(floats)
    assert all(map(math.isfinite, floats)), f"Nonfinite mesh {index}"
    low = [min(floats[axis::6]) for axis in range(3)]
    high = [max(floats[axis::6]) for axis in range(3)]
    mesh_bounds.append((low, high))
    source = manifest["meshBounds"][index]
    for axis in range(3):
        tolerance = max(.00001, (source["sourceMax"][axis] - source["sourceMin"][axis]) * .0002)
        assert abs(low[axis] - source["sourceMin"][axis]) <= tolerance, f"{source['kind']} {index} lost original minimum dimension"
        assert abs(high[axis] - source["sourceMax"][axis]) <= tolerance, f"{source['kind']} {index} lost original maximum dimension"
    cursor += count * 24
    indices = struct.unpack_from(f"<{size}H", raw, cursor)
    assert max(indices) < count
    cursor += size * 2
    triangles += size // 3
assert cursor == len(raw) and triangles == manifest["triangleCount"]
# A small independent known-dimension sentinel would have caught the former
# Model I/O unit-primitive regression even if the export's checks were removed.
floor = manifest["rooms"]["bg.cozy_cream"][0]
floor_bounds = mesh_bounds[floor["mesh"]]
for axis, extent in enumerate([4.8, .3, 3.9]):
    assert abs(floor_bounds[1][axis] - floor_bounds[0][axis] - extent) < .0001, "Room floor dimensions changed"
# The head is a radius-one sphere scaled to its size; the body is a hand-built pear whose
# height is twice its vertical radius (PiyakScene.Body.ry = 0.64).
head = next(item for item in manifest["base"] if item["rig"] == "headRig")
head_bounds = mesh_bounds[head["mesh"]]
assert manifest["meshBounds"][head["mesh"]]["kind"] == "SCNSphere"
assert abs(head_bounds[1][0] - head_bounds[0][0] - 2) < .0001, "Original radius-one chick sphere became a unit-diameter sphere"
body = next(item for item in manifest["base"] if item["rig"] == "bodyRig")
body_bounds = mesh_bounds[body["mesh"]]
assert manifest["meshBounds"][body["mesh"]]["kind"] == "SCNGeometry"
assert abs(body_bounds[1][1] - body_bounds[0][1] - 1.28) < .0001, "Chick body height changed"
# The right cactus arm used to join +Z-oriented and -Z-oriented cross-section
# rings, twisting through its own centre despite perfectly valid bounds/indices.
# Check actual exported ring correspondence: the intended 90-degree branch bend
# is spread over its three rings, so corresponding normals remain aligned.
cactus_arms = {item["mesh"] for item in manifest["items"]["floorProp.cactus"]["add"]
               if manifest["meshBounds"][item["mesh"]]["kind"] == "SCNGeometry"}
assert len(cactus_arms) == 2, "Expected both original swept cactus branches"
for mesh in cactus_arms:
    vertices = mesh_vertices[mesh]
    assert len(vertices) == 3 * 8 * 6, "Cactus branch cross-section topology changed; review regression coverage"
    for ring in range(2):
        for side in range(8):
            first = (ring * 8 + side) * 6 + 3
            second = ((ring + 1) * 8 + side) * 6 + 3
            alignment = sum(vertices[first + axis] * vertices[second + axis] for axis in range(3))
            assert alignment > .5, f"Cactus branch {mesh} twists between rings {ring} and {ring + 1}: normal alignment {alignment}"
rigs = {rig["name"] for rig in manifest["rigs"]}
assert {"piyak", "bodyRig", "headRig", "eyes", "wing.left", "wing.right", "foot.left", "foot.right"} == rigs

def inspect(instances):
    assert instances
    for instance in instances:
        assert 0 <= instance["mesh"] < manifest["meshCount"]
        assert instance["rig"] in rigs | {""}
        assert len(instance["matrix"]) == 16 and all(map(math.isfinite, instance["matrix"]))
        assert len(instance["color"]) == 4 and all(0 <= v <= 1 for v in instance["color"])

inspect(manifest["base"])
base = {item["key"] for item in manifest["base"]}
for name, delta in manifest["items"].items():
    assert set(delta["remove"]) <= base
    if not name.startswith("bg."):
        inspect(delta["add"])
for instances in manifest["rooms"].values():
    inspect(instances)
for preview in manifest["previews"].values():
    inspect(preview["instances"])
    assert len(preview["camera"]) == len(preview["target"]) == 3 and preview["scale"] > 0
for instances in manifest["effects"].values():
    inspect(instances)
assert {"book", "wateringCan", *(f"drop.{i}" for i in range(6)), "heart.0", "heart.1"} == set(manifest["effects"])
# The bedroom and the attic: their own walls and built-in pieces for every wallpaper.
for path, fingerprint in manifest["sources"].items():
    assert hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == fingerprint, f"Regenerate scene assets after changing {path}"
assert set(manifest["sources"]) == {"PiyakBank/Views/PiyakRoomShell.swift", "PiyakBank/Shared/PiyakRoomLayout.swift"}
assert set(manifest["shells"]) == {"bedroom", "attic"}
for shell in manifest["shells"].values():
    assert set(shell["instances"]) == set(manifest["rooms"])
    for instances in shell["instances"].values():
        inspect(instances)
bed = manifest["shells"]["bedroom"]["seats"]["interaction.bed"]
assert len(bed) == 3 and all(map(math.isfinite, bed)) and .3 < bed[1] < .8, "The bed's seat moved off the bed"
# A layout moves the furniture, floor prop and wall decoration from where the classic room
# has them; the Kotlin layouts must be the original ones, number for number.
layouts = (ROOT / "PiyakBank/Shared/PiyakRoomLayout.swift").read_text()
ported = (ROOT / "android/core/src/main/kotlin/com/minseo/piyakbank/core/RoomLayout.kt").read_text()
number = r"(-?[0-9.]+)"
original_anchors = re.findall(rf"anchor\({number}, {number}, visit: \({number}, {number}\)\)", layouts)
assert len(original_anchors) == 14 and original_anchors == re.findall(rf"anchor\({number}, {number}, {number}, {number}\)", ported), "Room layouts differ from PiyakRoomLayout.swift"
original_walls = re.findall(rf"wall: \.init\(x: {number}, y: {number}, z: {number}", layouts)
assert len(original_walls) == 7 and original_walls == re.findall(rf"WallSpot\({number}, {number}, {number}", ported), "Wall spots differ from PiyakRoomLayout.swift"
standard = {"furniture": [float(original_anchors[0][0]), 0, float(original_anchors[0][1])],
            "prop": [float(original_anchors[1][0]), 0, float(original_anchors[1][1])],
            "wall": [float(value) for value in original_walls[0]]}
assert manifest["anchors"].keys() == standard.keys()
for name, expected in standard.items():
    assert all(abs(a - b) < .0001 for a, b in zip(manifest["anchors"][name], expected)), f"The classic room's {name} anchor moved"
print(f"PASS: 81 room and outfit models of the 97-item catalog, 9 wallpapers in 3 rooms, {manifest['meshCount']} deduplicated meshes, {triangles:,} triangles; original dimensions, floor/head/body sentinels, cactus frame continuity, binary indices, finite transforms, rig composition, source fingerprints, room layouts and effects verified.")
