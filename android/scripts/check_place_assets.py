#!/usr/bin/env python3
"""Validate the exported outdoor places, their props and the small models without a GPU."""
import hashlib
import json
import math
from pathlib import Path
import re
import struct

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "android/app/src/main/assets"
SCENE = ASSETS / "scene"
CORE = ROOT / "android/core/src/main/kotlin/com/minseo/piyakbank/core"
manifest = json.loads((SCENE / "places.json").read_text())
assert manifest["version"] == 1

# Every original file the bundle was made from is unchanged since.
SOURCES = {
    "PiyakBank/Views/PiyakScene.swift", "PiyakBank/Views/PiyakOutdoorPaint.swift", "PiyakBank/Views/PiyakOutdoorMeshes.swift",
    "PiyakBank/Views/PiyakOutdoorScene.swift", "PiyakBank/Views/PiyakOutdoorPlaces.swift", "PiyakBank/Views/PiyakOutdoorDecor.swift",
    "PiyakBank/Views/PiyakSnackCart.swift", "PiyakBank/Views/PiyakSnackModels.swift", "PiyakBank/Views/PiyakPlaceModels.swift",
    "PiyakBank/Shared/Garden.swift", "PiyakBank/Shared/Snacks.swift",
}
assert set(manifest["sources"]) == SOURCES
for path, fingerprint in manifest["sources"].items():
    assert hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == fingerprint, f"Regenerate the place assets after changing {path}"

economy = (ROOT / "PiyakBank/Shared/Economy.swift").read_text()
catalog = re.findall(r'\.init\(id: "([A-Za-z]+\.[a-z_]+)"', economy)
PLACES = ["street", "farm", "roof", "camp"]
props = [item for item in catalog if item.split(".")[0] in {place + "Prop" for place in PLACES}]
assert len(props) == 16 and set(manifest["props"]) == set(props)
assert set(manifest["places"]) == set(PLACES)

def ids(swift, kotlin, kind):
    original = re.findall(kind + r'\(id: "([a-z_]+)"', (ROOT / swift).read_text())
    ported = re.findall(kind + r'\("([a-z_]+)"', (CORE / kotlin).read_text())
    assert original and original == ported, f"{kotlin} lists other {kind.lower()}s than {swift}"
    return original
crops = ids("PiyakBank/Shared/Garden.swift", "Garden.kt", "Crop")
snacks = ids("PiyakBank/Shared/Snacks.swift", "Snacks.kt", "Snack")
assert len(crops) == 6 and set(manifest["crops"]) == set(crops)
assert len(snacks) == 10 and set(manifest["snacks"]) == set(snacks)

def color(value):
    assert re.fullmatch(r"[0-9A-F]{6}", value), value

# Pictures: the files named by the manifest, nothing left over, repeatable in OpenGL ES 2.
for name, picture in manifest["pictures"].items():
    data = (SCENE / picture["file"]).read_bytes()
    assert picture["file"] == name + ".png" and hashlib.sha256(data).hexdigest() == picture["sha256"]
    assert data[:8] == b"\x89PNG\r\n\x1a\n" and data[12:16] == b"IHDR"
    width, height = struct.unpack_from(">II", data, 16)
    assert width == height == picture["width"] == picture["height"] and width & (width - 1) == 0 and 2 <= width <= 1024
assert {path.stem for path in SCENE.glob("picture-*.png")} == set(manifest["pictures"]), "Stale picture files"
for name in [f"crop_{crop}" for crop in crops] + [f"snack_{snack}" for snack in snacks] + [prop.replace(".", "_") for prop in props]:
    data = (ASSETS / "thumbs" / f"{name}.png").read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n" and len(data) > 1000, f"Missing picture of {name}"

# Meshes. Every model owns one run of records; together they are the whole file.
raw = memoryview((SCENE / "places.bin").read_bytes())
bounds = manifest["meshBounds"]
assert len(bounds) == manifest["meshCount"]
models = []
def model(value, name):
    assert value["buckets"] and value["length"] > 0
    models.append((value["offset"], value["length"], value["buckets"], name))
    return value
for name, place in manifest["places"].items(): model(place["model"], name)
for name, prop in manifest["props"].items(): model(prop["model"], name)
for name, crop in manifest["crops"].items():
    assert len(crop["stages"]) == 4 and 0.2 < crop["height"] < 3
    for stage, value in enumerate(crop["stages"]): model(value, f"{name} stage {stage}")
    model(crop["produce"], name + " picked")
for name, snack in manifest["snacks"].items():
    model(snack["model"], name)
    color(snack["crumb"])
    assert isinstance(snack["steams"], bool) and snack.get("drink") in (None, "straw", "can")
model(manifest["stick"], "stick")
model(manifest["plot"]["sparkle"], "sparkle")
models.sort(key=lambda entry: entry[0])
cursor = 0
triangles = 0
next_mesh = 0
extents = {}
for offset, length, buckets, name in models:
    assert offset == cursor, f"{name} does not follow the model before it"
    low = [math.inf] * 3
    high = [-math.inf] * 3
    for bucket in buckets:
        assert bucket["mesh"] == next_mesh, f"{name} meshes out of order"
        next_mesh += 1
        color(bucket["c"])
        if "e" in bucket: color(bucket["e"])
        textured = "t" in bucket
        assert bounds[bucket["mesh"]]["kind"] == ("baked.uv" if textured else "baked")
        assert not textured or bucket["t"] in manifest["pictures"]
        width = 8 if textured else 6
        count, size = struct.unpack_from("<II", raw, cursor)
        cursor += 8
        assert 0 < count < 65536 and size >= 3 and size % 3 == 0
        floats = struct.unpack_from(f"<{count * width}f", raw, cursor)
        assert all(map(math.isfinite, floats)), f"Nonfinite mesh in {name}"
        for vertex in range(count):
            normal = floats[vertex * width + 3:vertex * width + 6]
            assert abs(math.sqrt(sum(v * v for v in normal)) - 1) < .001, f"Normal of {name} is not a unit vector"
        source = bounds[bucket["mesh"]]
        for axis in range(3):
            least, most = min(floats[axis::width]), max(floats[axis::width])
            tolerance = max(.00001, (source["sourceMax"][axis] - source["sourceMin"][axis]) * .0002)
            assert abs(least - source["sourceMin"][axis]) <= tolerance and abs(most - source["sourceMax"][axis]) <= tolerance, f"{name} lost its original size"
            low[axis] = min(low[axis], least)
            high[axis] = max(high[axis], most)
        cursor += count * width * 4
        indices = struct.unpack_from(f"<{size}H", raw, cursor)
        assert max(indices) < count
        cursor += size * 2
        triangles += size // 3
    assert cursor == offset + length, f"{name} does not end where the manifest says"
    extents[name] = (low, high)
assert cursor == len(raw) and next_mesh == manifest["meshCount"] and triangles == manifest["triangleCount"]

def unit(vector):
    assert len(vector) == 3 and abs(math.sqrt(sum(v * v for v in vector)) - 1) < .001

POSES = {"greet", "cheer", "lookAround", "stretch", "water", "read", "inspect", "rest", "pass", "dance", "comfort"}
def height(grid, x, z):
    """The ground under a point, as the app reads it: between the four heights around it."""
    column = (x - grid["minX"]) / grid["step"]
    row = (z - grid["minZ"]) / grid["step"]
    assert 0 <= column <= grid["columns"] - 1 and 0 <= row <= grid["rows"] - 1, "A stop lies off the ground grid"
    c, r = min(int(column), grid["columns"] - 2), min(int(row), grid["rows"] - 2)
    u, v = column - c, row - r
    at = lambda rr, cc: grid["heights"][rr * grid["columns"] + cc]
    return (at(r, c) * (1 - u) + at(r, c + 1) * u) * (1 - v) + (at(r + 1, c) * (1 - u) + at(r + 1, c + 1) * u) * v

for name, place in manifest["places"].items():
    grid = place["ground"]
    assert grid["step"] == .5 and len(grid["heights"]) == grid["columns"] * grid["rows"] and all(map(math.isfinite, grid["heights"]))
    assert len(place["sky"]) == 16
    for value in place["sky"] + [place["fog"]]: color(value)
    assert 0 < place["fogStart"] < place["fogEnd"] and place["fogExponent"] > 0
    light = place["light"]
    unit(light["direction"]); unit(light["fillDirection"])
    assert light["direction"][1] < -.3 and 0 < light["sun"] <= 2000 and 0 < light["ambient"] <= 2000 and 0 <= light["shadowStrength"] <= 1
    for key in ("sunColor", "ambientColor", "fill", "shadow"): color(light[key])
    for lamp in place["lamps"]:
        assert len(lamp["position"]) == 3 and lamp["intensity"] > 0
        color(lamp["color"])
    assert 0 < place["follow"] <= 1 and place["chickScale"] == 1 and place["walkLabel"]
    home = place["home"]
    assert abs(height(grid, home[0], home[2]) - home[1]) < .03
    stops = place["stops"]
    assert stops[0]["pose"] == "greet" and len([stop for stop in stops if stop["pose"] != "pass"]) >= 5
    low, high = extents[name]
    for stop in stops:
        assert stop["pose"] in POSES and (stop["pose"] == "pass" or (stop["label"] and stop["duration"] > 0))
        assert abs(height(grid, stop["x"], stop["z"]) - stop["y"]) < .03, f"{name}: the ground grid misses a stop's height"
        assert low[0] < stop["x"] < high[0] and low[2] < stop["z"] < high[2]
    stand = place["prop"]
    assert 0 <= stand["after"] < len(stops) and len(stand["visit"]) == 3
    assert abs(height(grid, stand["x"], stand["z"]) - stand["y"]) < .05
    for point in [stand["visit"][:2]] + stand["detour"]: height(grid, point[0], point[1])
    assert high[0] - low[0] > 40 and high[2] - low[2] > 40, f"{name} shrank"
# Known ground: the street's road and raised pavements, the roof's flat deck.
assert set(round(value, 4) for value in manifest["places"]["street"]["ground"]["heights"]) == {.04, .22}
assert set(round(value, 4) for value in manifest["places"]["roof"]["ground"]["heights"]) == {.05}

for name, prop in manifest["props"].items():
    low, high = extents[name]
    assert -.2 < low[1] < .05 and .5 < high[1] < 6, f"{name} no longer stands on the ground"
    assert prop["label"] and prop["pose"] in POSES - {"pass"}
    assert len(prop["camera"]) == len(prop["target"]) == 3 and prop["scale"] > 0
cart = manifest["cart"]
street = manifest["places"]["street"]["ground"]
assert abs(height(street, cart["x"], cart["z"]) - cart["y"]) < .001 and len(cart["stand"]) == 2
height(street, cart["stand"][0], cart["stand"][1])
plot = manifest["plot"]
farm = manifest["places"]["farm"]["ground"]
assert abs(height(farm, plot["x"], plot["z"]) + .02 - plot["y"]) < .03
# The plot is placed by the walk, whose file is not fingerprinted: it changes for many
# reasons that leave the meshes alone. Hold just the plot's place against it.
walk = (ROOT / "PiyakBank/Views/PiyakOutdoorBehavior.swift").read_text()
at = re.search(r"static let plotAt = SIMD2<Float>\((-?[0-9.]+), (-?[0-9.]+)\)", walk)
turn = re.search(r"plot\.root\.simdEulerAngles\.y = (-?[0-9.]+)", walk)
assert at and turn and [float(at[1]), float(at[2]), float(turn[1])] == [plot["x"], plot["z"], round(plot["yaw"], 6)], "Regenerate the place assets: the farm's plot moved"
assert len(plot["plant"]) == len(plot["picture"]) == 3 and 0 < plot["pictureScale"] <= 1
for name in crops:
    for stage in range(4):
        low, high = extents[f"{name} stage {stage}"]
        assert -.1 < low[1] and high[1] < manifest["crops"][name]["height"] + .6, f"{name} grows out of its plot"
for framing in (manifest["close"], manifest["wide"]):
    assert len(framing["eye"]) == len(framing["look"]) == 3 and 10 < framing["fov"] < 90 and framing["eye"][2] > framing["look"][2]

print(f"PASS: 4 places, 16 props, 6 crops in 4 stages, 10 snacks, {manifest['meshCount']} meshes, {triangles:,} triangles, "
      f"{len(manifest['pictures'])} repeating pictures; source fingerprints, original dimensions, unit normals, binary layout, "
      "walk stops on the ground grid, known street and roof heights and menu pictures verified.")
