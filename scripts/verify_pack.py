#!/usr/bin/env python3
"""Validate the pack graph, selectors, PNGs, Vorbis streams, and optional packaged ZIP."""
import argparse
import hashlib
import json
import re
import struct
import zipfile
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PACK = ROOT / "resource-pack"
ASSETS = PACK / "assets/dieofdeath"
checks = 0


def require(value, message):
    global checks
    checks += 1
    if not value: raise AssertionError(message)


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def model_ref(name):
    if name.startswith("dieofdeath:"):
        require((ASSETS / "models" / (name.split(":", 1)[1] + ".json")).is_file(), "Missing model " + name)


def walk(node):
    if isinstance(node, dict):
        if node.get("type") == "minecraft:model": model_ref(node["model"])
        for value in node.values(): walk(value)
    elif isinstance(node, list):
        for value in node: walk(value)


def png(path):
    data = path.read_bytes(); require(data[:8] == b"\x89PNG\r\n\x1a\n", f"Invalid PNG {path}")
    width, height = struct.unpack(">II", data[16:24])
    require(width > 0 and height > 0 and width <= 4096 and height <= 4096, f"Invalid image size {path}")
    offset = 8; compressed = b""; seen_end = False
    while offset < len(data):
        length = struct.unpack_from(">I", data, offset)[0]
        kind = data[offset + 4:offset + 8]; payload = data[offset + 8:offset + 8 + length]
        crc = struct.unpack_from(">I", data, offset + 8 + length)[0]
        require(zlib.crc32(kind + payload) == crc, f"PNG CRC mismatch {path}")
        if kind == b"IDAT": compressed += payload
        if kind == b"IEND": seen_end = True
        offset += 12 + length
    require(seen_end and bool(zlib.decompress(compressed)), f"Corrupt PNG stream {path}")


def main():
    parser = argparse.ArgumentParser(); parser.add_argument("--zip", type=Path); args = parser.parse_args()
    for path in PACK.rglob("*.json"): read(path)
    meta = read(PACK / "pack.mcmeta")["pack"]
    require(meta["min_format"] == [75, 0] and meta["max_format"] == [75, 0], "Minecraft 1.21.11 requires pack format 75.0")
    for path in ASSETS.rglob("*.png"): png(path)
    png(PACK / "pack.png")

    used_models = set(); selectors = list((PACK / "assets/minecraft/items").glob("*.json"))
    vanilla = read(ROOT / "art/source/vanilla-item-fallbacks.json")
    for path in selectors:
        model = read(path)["model"]
        require(model["type"] == "minecraft:select" and model["property"] == "minecraft:custom_model_data" and model["index"] == 0, f"Bad selector {path}")
        require(model["fallback"] == vanilla[path.stem]["model"], f"Changed vanilla fallback: {path.stem}")
        cases = [case["when"] for case in model["cases"]]
        require(len(cases) == len(set(cases)), f"Duplicate model key {path}")
        used_models.update(cases); walk(model)
    for path in (ASSETS / "items").rglob("*.json"):
        key = "dieofdeath:" + path.relative_to(ASSETS / "items").with_suffix("").as_posix()
        require(key in used_models, "Item definition not assigned to a material: " + key); walk(read(path))
    for path in (ASSETS / "models").rglob("*.json"):
        model = read(path)
        if "parent" in model: model_ref(model["parent"])
        for value in model.get("textures", {}).values():
            if value.startswith("dieofdeath:"):
                require(value.startswith("dieofdeath:item/"), "1.21.11 item models must use the item atlas: " + value)
                require((ASSETS / "textures" / (value.split(":", 1)[1] + ".png")).exists(), "Missing texture " + value)
        for element in model.get("elements", []):
            require(all(-16 <= coordinate <= 32 for corner in ["from", "to"] for coordinate in element[corner]), "Model cube outside allowed bounds")
            require(all(a < b for a, b in zip(element["from"], element["to"])), "Degenerate cube")

    source = (ROOT / "src/main/java/dev/dieofdeath/paper/Ability.java").read_text()
    abilities = [name.lower() for name in re.findall(r'^    ([A-Z_]+)\("[^"\n]+", Material\.', source, re.MULTILINE)]
    sounds = read(ASSETS / "sounds.json")
    for ability in abilities:
        require("ability." + ability in sounds, "Missing ability sound " + ability)
        require("dieofdeath:ability/" + ability in used_models, "Missing ability model " + ability)
    for event, definition in sounds.items():
        for sample in definition["sounds"]:
            name = sample if isinstance(sample, str) else sample["name"]
            path = ASSETS / "sounds" / (name.split(":", 1)[1] + ".ogg")
            require(path.is_file(), "Missing sound " + event)
            data = path.read_bytes()
            require(data.startswith(b"OggS"), "Sound must be Ogg: " + str(path))
            marker = data.find(b"\x01vorbis")
            require(marker >= 0 and data[marker + 11] == 1, "Sound must be mono Vorbis: " + str(path))
            require(struct.unpack_from("<I", data, marker + 12)[0] == 22050, "Unexpected sample rate: " + str(path))
            if event.startswith("music."): require(sample.get("stream") is True, "Music must be streamed")
    for language in ["en_us", "it_it"]:
        entries = read(ASSETS / "lang" / (language + ".json"))
        require(all(definition.get("subtitle") in entries for definition in sounds.values() if "subtitle" in definition), "Missing subtitles")
    if args.zip:
        with zipfile.ZipFile(args.zip) as archive:
            require(archive.testzip() is None, "Corrupt ZIP")
            require("pack.mcmeta" in archive.namelist(), "pack.mcmeta must be at ZIP root")
            expected = {p.relative_to(PACK).as_posix(): p for p in PACK.rglob("*") if p.is_file()}
            actual = {name for name in archive.namelist() if not name.endswith("/")}
            require(actual == expected.keys(), "ZIP does not match resource-pack sources")
            for name, path in expected.items(): require(archive.read(name) == path.read_bytes(), "Stale ZIP file " + name)
        print("Pack SHA-1:", hashlib.sha1(args.zip.read_bytes()).hexdigest())
    print(f"Resource pack validated: {checks} checks; {len(abilities)} abilities; {len(sounds)} sound events; {len(used_models)} custom item routes.")


if __name__ == "__main__": main()
