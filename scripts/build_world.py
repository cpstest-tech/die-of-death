#!/usr/bin/env python3
"""Build The Block HQ directly as Minecraft Java Anvil files. Never starts Minecraft."""
from __future__ import annotations

import collections
import gzip
import hashlib
import json
import math
import struct
import time
import zipfile
import zlib
from pathlib import Path
from map_nbt import read_nbt, write_nbt

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "maps"
WORLD_NAME = "DieOfDeath-TheBlockHQ"
DATA_VERSION = 4671
BLOCKS: dict[tuple[int, int, int], str] = {}
AIR = "minecraft:air"
SPAWNS = {"lobby": [0.5, 81.0, -45.5], "killer": [-20.5, 73.0, 4.5],
          "civilians": [[-20.5, 81.0, -24.5], [20.5, 81.0, -24.5], [-28.5, 81.0, 23.5], [22.5, 81.0, 26.5]]}


def block(x, y, z, state):
    state = state if ":" in state else "minecraft:" + state
    if state == AIR: BLOCKS.pop((x, y, z), None)
    else: BLOCKS[x, y, z] = state


def fill(x1, y1, z1, x2, y2, z2, state):
    for y in range(y1, y2 + 1):
        for z in range(z1, z2 + 1):
            for x in range(x1, x2 + 1): block(x, y, z, state)


def shell(x1, y1, z1, x2, y2, z2, state):
    fill(x1, y1, z1, x2, y1, z2, state); fill(x1, y2, z1, x2, y2, z2, state)
    fill(x1, y1, z1, x1, y2, z2, state); fill(x2, y1, z1, x2, y2, z2, state)
    fill(x1, y1, z1, x2, y2, z1, state); fill(x1, y1, z2, x2, y2, z2, state)


def letters(text, x, y, z, color):
    alphabet = {"D": ["110", "101", "101", "101", "110"], "O": ["111", "101", "101", "101", "111"],
                "H": ["101", "101", "111", "101", "101"], "Q": ["111", "101", "101", "111", "001"]}
    for index, character in enumerate(text):
        for row, pattern in enumerate(alphabet[character]):
            for col, value in enumerate(pattern):
                if value == "1": block(x + index * 4 + col, y + 4 - row, z, color)


def crate(x, z, color="oak_planks", y=81, size=2):
    fill(x, y, z, x + size - 1, y + size - 1, z + size - 1, color)
    for k in range(size): block(x + k, y + size - 1, z, "stripped_dark_oak_log[axis=x]")


def office(x1, x2, accent):
    shell(x1, 80, -19, x2, 88, 6, "smooth_quartz")
    fill(x1 + 1, 81, -18, x2 - 1, 87, 5, "air")
    fill(x1 + 1, 80, -18, x2 - 1, 80, 5, "light_gray_concrete")
    for x in range(x1 + 2, x2 - 1, 4):
        for z in [-19, 6]: fill(x, 82, z, min(x + 2, x2 - 1), 85, z, "light_blue_stained_glass")
    for z in range(-16, 3, 5):
        for x in [x1, x2]: fill(x, 82, z, x, 85, z + 2, "light_blue_stained_glass")
    fill(x1, 87, -19, x2, 87, 6, accent)
    fill(x1 + 1, 87, -18, x2 - 1, 87, 5, "white_concrete")
    for x in range(x1 + 3, x2 - 1, 6):
        for z in [-15, -7, 2]: fill(x, 87, z, x + 1, 87, z + 1, "sea_lantern")
    # Solid roof parapet is taller than a normal jump; the play area is on the ground floor.
    for y in [89, 90]:
        fill(x1, y, -19, x2, y, -19, "polished_andesite")
        fill(x1, y, 6, x2, y, 6, "polished_andesite")
        fill(x1, y, -19, x1, y, 6, "polished_andesite")
        fill(x2, y, -19, x2, y, 6, "polished_andesite")
    for x in [x1 + 3, x1 + 10]:
        for z in [-13, -4]:
            fill(x, 81, z, x + 3, 82, z, "gray_concrete")
            fill(x, 81, z + 1, x, 82, z + 4, "gray_concrete")
            fill(x + 1, 81, z + 1, x + 3, 81, z + 1, "birch_slab[type=top,waterlogged=false]")
            block(x + 2, 82, z + 1, "black_concrete")
            block(x + 2, 82, z + 2, "lime_stained_glass")
            block(x + 2, 81, z + 3, "oak_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]")
    # Storage shelves against the back wall.
    for x in range(x1 + 2, x2 - 2, 4):
        fill(x, 81, -18, x + 1, 83, -18, "bookshelf")
    # Two outdoor exits in addition to the connecting hallway.
    center = (x1 + x2) // 2
    fill(center - 2, 81, 6, center + 2, 84, 6, "air")
    outside_x = x1 if center < 0 else x2
    fill(outside_x, 81, -2, outside_x, 84, 1, "air")
    letters("HQ", center - 3, 83, 7, accent)


def jeep(x, z, color):
    for dx in [-2, 1]:
        for dz in [-2, 1]: block(x + dx, 81, z + dz, "black_concrete")
    fill(x - 1, 81, z - 2, x, 82, z + 2, color)
    fill(x - 1, 83, z - 1, x, 83, z + 1, "light_blue_stained_glass")
    fill(x - 1, 84, z - 1, x, 84, z + 1, color)
    block(x - 1, 82, z - 3, "sea_lantern"); block(x, 82, z - 3, "sea_lantern")


def tree(x, z):
    fill(x - 2, 80, z - 2, x + 2, 80, z + 2, "moss_block")
    fill(x, 81, z, x, 85, z, "oak_log[axis=y]")
    for y, radius in [(84, 2), (85, 2), (86, 1), (87, 0)]:
        fill(x - radius, y, z - radius, x + radius, y, z + radius,
             "oak_leaves[distance=1,persistent=true,waterlogged=false]")


def build_geometry():
    # A foundation makes the export self-contained, including a real basement.
    fill(-36, 72, -34, 36, 79, 36, "stone")
    fill(-36, 80, -34, 36, 80, 36, "gray_concrete")
    fill(-36, 72, -34, 36, 72, 36, "bedrock")
    # Perimeter is solid and closed; the transparent upper boundary contains aerial abilities.
    for y in range(81, 85):
        fill(-36, y, -34, 36, y, -34, "polished_deepslate")
        fill(-36, y, 36, 36, y, 36, "polished_deepslate")
        fill(-36, y, -34, -36, y, 36, "polished_deepslate")
        fill(36, y, -34, 36, y, 36, "polished_deepslate")
    for y in range(85, 97):
        fill(-36, y, -34, 36, y, -34, "barrier"); fill(-36, y, 36, 36, y, 36, "barrier")
        fill(-36, y, -34, -36, y, 36, "barrier"); fill(36, y, -34, 36, y, 36, "barrier")
    fill(-36, 97, -34, 36, 97, 36, "barrier")
    for x in [-32, -20, -8, 8, 20, 32]:
        for z in [-30, -22, 10, 30]:
            fill(x, 80, z, x + 1, 80, z + 1, "sea_lantern")
    # Two office towers and a broad connecting lobby.
    office(-27, -7, "blue_concrete"); office(7, 27, "red_concrete")
    shell(-7, 80, -8, 7, 88, 0, "smooth_quartz")
    fill(-6, 81, -7, 6, 87, -1, "air")
    fill(-6, 80, -7, 6, 80, -1, "polished_andesite")
    fill(-8, 81, -6, -6, 84, -2, "air"); fill(6, 81, -6, 8, 84, -2, "air")
    fill(-2, 81, 0, 2, 83, 0, "air")
    fill(-2, 81, -8, 2, 84, -8, "air")
    fill(-6, 88, -7, 6, 88, -1, "light_blue_stained_glass")
    fill(-6, 89, -8, 6, 90, -8, "polished_andesite")
    fill(-6, 89, 0, 6, 90, 0, "polished_andesite")
    letters("DOD", -5, 84, 1, "yellow_concrete")

    # Reception and presentation stage in the east tower.
    fill(9, 81, 2, 13, 81, 3, "dark_oak_planks")
    fill(17, 81, -17, 24, 81, -14, "dark_oak_planks")
    fill(18, 82, -18, 24, 85, -18, "black_concrete")
    fill(19, 83, -17, 23, 84, -17, "cyan_concrete")
    # Large coloured demo blocks on the screen are an original nod to Roblox's blocky style.
    block(20, 84, -16, "red_concrete"); block(22, 83, -16, "yellow_concrete")

    # Basement: two independently usable staircases rather than a single campable doorway.
    fill(-26, 73, -8, -8, 79, 15, "air")
    fill(-26, 72, -8, -8, 72, 15, "deepslate_tiles")
    for x in [-24, -12]:
        for z in [-5, 7, 13]: block(x, 79, z, "sea_lantern")
    for x, z in [(-25, 10), (-15, 11), (-12, 4), (-24, -3)]: crate(x, z, "stripped_spruce_log[axis=y]", y=73)
    fill(-10, 73, -5, -9, 73, 1, "polished_andesite")
    for z in [-4, -1]:
        block(-9, 74, z, "black_concrete"); block(-10, 74, z, "green_stained_glass")
    for k in range(9):
        z = -8 - k; y = 72 + k
        fill(-16, y + 1, z, -12, 85, z, "air")
        fill(-16, y, z, -12, y, z, "polished_deepslate_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]")
    for k in range(9):
        x = -26 - k; y = 72 + k
        fill(x, y + 1, 9, x, 85, 12, "air")
        fill(x, y, 9, x, y, 12, "polished_deepslate_stairs[facing=west,half=bottom,shape=straight,waterlogged=false]")
    # Light strips make both staircase entrances visually readable.
    block(-14, 80, -17, "sea_lantern"); block(-34, 80, 13, "sea_lantern")

    # Courtyard, fountain, benches and a garden loop.
    fill(-10, 80, 9, 10, 80, 29, "smooth_stone")
    for x in range(-5, 6):
        for z in range(13, 24):
            r2 = x * x + (z - 18) ** 2
            if r2 <= 25: block(x, 80, z, "water[level=0]")
            if 20 <= r2 <= 32: block(x, 81, z, "stone_bricks")
    fill(-1, 80, 17, 1, 83, 19, "chiseled_stone_bricks")
    block(0, 84, 18, "sea_lantern")
    for x in [-9, 8]:
        fill(x, 81, 15, x, 81, 21, "oak_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]")
    for x, z in [(-27, 24), (-17, 29), (14, 28), (32, -27)]: tree(x, z)
    for x, z, color in [(-19, 17, "orange_concrete"), (-14, 23, "blue_concrete"), (13, 14, "lime_concrete"), (17, 21, "purple_concrete")]:
        crate(x, z, color, size=3)
    # Parking lot: cars supply broken lines of sight, with room on both sides.
    fill(22, 80, 9, 33, 80, 32, "black_concrete")
    for z in [10, 18, 26, 32]: fill(23, 80, z, 32, 80, z, "white_concrete")
    for z, color in [(14, "red_concrete"), (22, "yellow_concrete"), (30, "cyan_concrete")]: jeep(28, z, color)
    # North courtyard: crates, a generator and several alternative running lanes.
    for x, z in [(-30, -28), (-14, -27), (10, -28), (28, -29)]: crate(x, z, size=3)
    fill(-5, 81, -28, 4, 82, -26, "deepslate_tiles")
    fill(-3, 83, -28, 2, 83, -26, "iron_block")
    block(0, 84, -27, "sea_lantern")

    # A fully enclosed lobby is physically separate from the round arena.
    fill(-13, 78, -55, 13, 80, -37, "smooth_stone")
    shell(-13, 81, -55, 13, 88, -37, "light_blue_stained_glass")
    fill(-12, 81, -54, 12, 87, -38, "air")
    fill(-12, 80, -54, 12, 80, -38, "blue_concrete")
    for x in [-11, -5, 5, 11]:
        for z in [-53, -39]: block(x, 80, z, "sea_lantern")
    letters("DOD", -5, 82, -54, "yellow_concrete")
    for x, color in [(-10, "brown_concrete"), (-5, "lime_concrete"), (0, "purple_concrete"), (5, "red_concrete"), (10, "yellow_concrete")]:
        fill(x - 1, 81, -40, x + 1, 81, -39, "polished_blackstone")
        block(x, 82, -40, color); block(x, 83, -40, "black_concrete")
    # Spawn markers are flat, do not obstruct headroom and do not give away the basement in a round.
    for position in SPAWNS["civilians"]:
        x, y, z = [math.floor(v) for v in position]; block(x, y - 1, z, "lime_concrete")
    x, y, z = [math.floor(v) for v in SPAWNS["killer"]]; block(x, y - 1, z, "red_concrete")


def palette_entry(state):
    name, _, raw = state.partition("[")
    entry = {"Name": (8, name)}
    if raw: entry["Properties"] = (10, {k: (8, v) for k, v in (part.split("=", 1) for part in raw[:-1].split(","))})
    return entry


def pack_longs(values, bits):
    per_long = 64 // bits; output = []
    for start in range(0, len(values), per_long):
        value = 0
        for shift, entry in enumerate(values[start:start + per_long]): value |= entry << (bits * shift)
        output.append(value)
    return output


def chunk(cx, cz):
    sections = []
    for sy in range(-4, 20):
        if sy in (4, 5, 6):
            states = [BLOCKS.get((cx * 16 + x, sy * 16 + y, cz * 16 + z), AIR) for y in range(16) for z in range(16) for x in range(16)]
            names = list(dict.fromkeys(states)); lookup = {name: index for index, name in enumerate(names)}
            container = {"palette": (9, (10, [palette_entry(name) for name in names]))}
            if len(names) > 1: container["data"] = (12, pack_longs([lookup[name] for name in states], max(4, (len(names) - 1).bit_length())))
        else: container = {"palette": (9, (10, [palette_entry(AIR)]))}
        sections.append({"Y": (1, sy), "block_states": (10, container), "biomes": (10, {"palette": (9, (8, ["minecraft:plains"]))})})
    heights = []
    for z in range(16):
        for x in range(16):
            ys = [y for y in range(111, 63, -1) if BLOCKS.get((cx * 16 + x, y, cz * 16 + z), AIR) != AIR]
            heights.append((ys[0] + 1 + 64) if ys else 0)
    heightmap = pack_longs(heights, 9)
    data = {"DataVersion": (3, DATA_VERSION), "xPos": (3, cx), "zPos": (3, cz), "yPos": (3, -4),
            # Resume at lighting: the game computes correct skylight without rebuilding our terrain.
            "Status": (8, "minecraft:features"), "LastUpdate": (4, 0), "InhabitedTime": (4, 0),
            "isLightOn": (1, 0), "sections": (9, (10, sections)), "block_entities": (9, (10, [])),
            "block_ticks": (9, (10, [])), "fluid_ticks": (9, (10, [])),
            "PostProcessing": (9, (9, [(2, []) for _ in range(24)])),
            "Heightmaps": (10, {name: (12, heightmap) for name in ["WORLD_SURFACE_WG", "OCEAN_FLOOR_WG"]}),
            "structures": (10, {"starts": (10, {}), "References": (10, {})})}
    return write_nbt((10, "", data))


def level_data():
    def compound(value): return 10, value
    dimensions = {
        "minecraft:overworld": compound({"type": (8, "minecraft:overworld"), "generator": compound({
            "type": (8, "minecraft:flat"), "settings": compound({"biome": (8, "minecraft:plains"), "lakes": (1, 0),
            "features": (1, 0), "structure_overrides": (9, (8, [])), "layers": (9, (10, [
                {"height": (3, 1), "block": (8, "minecraft:bedrock")}, {"height": (3, 2), "block": (8, "minecraft:dirt")},
                {"height": (3, 1), "block": (8, "minecraft:grass_block")}]))})})}),
        "minecraft:the_nether": compound({"type": (8, "minecraft:the_nether"), "generator": compound({"type": (8, "minecraft:noise"), "settings": (8, "minecraft:nether"),
            "biome_source": compound({"type": (8, "minecraft:multi_noise"), "preset": (8, "minecraft:nether")})})}),
        "minecraft:the_end": compound({"type": (8, "minecraft:the_end"), "generator": compound({"type": (8, "minecraft:noise"), "settings": (8, "minecraft:end"),
            "biome_source": compound({"type": (8, "minecraft:the_end")})})})}
    rules = {"minecraft:" + name: (1, value) for name, value in {"advance_time": 0, "advance_weather": 0, "spawn_mobs": 0,
             "spawn_monsters": 0, "spawn_wandering_traders": 0, "spawn_phantoms": 0, "mob_griefing": 0,
             "natural_health_regeneration": 0, "keep_inventory": 1, "spectators_generate_chunks": 0, "locator_bar": 0}.items()}
    rules["minecraft:respawn_radius"] = (3, 0); rules["minecraft:fire_spread_radius_around_player"] = (3, 0)
    data = {"DataVersion": (3, DATA_VERSION), "version": (3, 19133), "LevelName": (8, "Die of Death - The Block HQ"),
            "Version": compound({"Id": (3, DATA_VERSION), "Name": (8, "1.21.11"), "Series": (8, "main"), "Snapshot": (1, 0)}),
            "GameType": (3, 2), "allowCommands": (1, 1), "Difficulty": (1, 0), "DifficultyLocked": (1, 0),
            "hardcore": (1, 0), "initialized": (1, 1), "WasModded": (1, 0), "Time": (4, 0), "DayTime": (4, 6000),
            "LastPlayed": (4, 0), "raining": (1, 0), "thundering": (1, 0), "clearWeatherTime": (3, 2147483647),
            "game_rules": compound(rules), "ScheduledEvents": (9, (10, [])),
            "spawn": compound({"pos": (11, [0, 81, -46]), "dimension": (8, "minecraft:overworld"), "yaw": (5, 0.0), "pitch": (5, 0.0)}),
            "WorldGenSettings": compound({"seed": (4, 20261202), "generate_features": (1, 0), "bonus_chest": (1, 0), "dimensions": compound(dimensions)})}
    return write_nbt((10, "", {"Data": compound(data)}))


def write_regions(world):
    grouped = collections.defaultdict(dict)
    for cz in range(-4, 3):
        for cx in range(-3, 3): grouped[(cx // 32, cz // 32)][(cx % 32, cz % 32)] = chunk(cx, cz)
    region_dir = world / "region"; region_dir.mkdir(parents=True, exist_ok=True)
    for (rx, rz), chunks in grouped.items():
        locations = bytearray(4096); timestamps = bytearray(4096); output = bytearray(8192); sector = 2
        for (x, z), raw in sorted(chunks.items()):
            encoded = zlib.compress(raw, 9); payload = struct.pack(">I", len(encoded) + 1) + b"\x02" + encoded
            sectors = (len(payload) + 4095) // 4096
            locations[4 * (x + z * 32):4 * (x + z * 32) + 4] = ((sector << 8) | sectors).to_bytes(4, "big")
            output.extend(payload); output.extend(bytes(sectors * 4096 - len(payload))); sector += sectors
        output[:4096] = locations; output[4096:8192] = timestamps
        (region_dir / f"r.{rx}.{rz}.mca").write_bytes(output)


def verify_navigation():
    def solid(state): return state != AIR and not any(s in state for s in [":water", ":barrier"])
    nodes = set()
    for (x, y, z), state in BLOCKS.items():
        if -35 <= x <= 35 and -33 <= z <= 35 and 72 <= y <= 86 and solid(state):
            if BLOCKS.get((x, y + 1, z), AIR) == AIR and BLOCKS.get((x, y + 2, z), AIR) == AIR: nodes.add((x, y + 1, z))
    start = tuple(math.floor(v) for v in SPAWNS["killer"])
    def flood(banned):
        seen = {start}; queue = collections.deque([start])
        while queue:
            x, y, z = queue.popleft()
            for dx, dz in [(1, 0), (-1, 0), (0, 1), (0, -1)]:
                for dy in [0, 1, -1]:
                    p = x + dx, y + dy, z + dz
                    if p in nodes and p not in seen and not banned(p): seen.add(p); queue.append(p)
        return seen
    for name in ["lobby", "killer"]:
        x, y, z = [math.floor(v) for v in SPAWNS[name]]
        assert BLOCKS.get((x, y - 1, z), AIR) != AIR and BLOCKS.get((x, y, z), AIR) == AIR and BLOCKS.get((x, y + 1, z), AIR) == AIR, "Blocked spawn " + name
    variants = [flood(lambda p: False), flood(lambda p: -16 <= p[0] <= -12 and -16 <= p[2] <= -9),
                flood(lambda p: -34 <= p[0] <= -27 and 9 <= p[2] <= 12)]
    for index, reachable in enumerate(variants):
        for spawn in SPAWNS["civilians"]:
            assert tuple(math.floor(v) for v in spawn) in reachable, f"Unreachable civilian spawn with staircase route {index}"
    return {"reachable_positions": len(variants[0]), "independent_basement_exits": 2, "spawn_checks": 6}


def export():
    build_geometry(); navigation = verify_navigation()
    world = OUT / WORLD_NAME; world.mkdir(parents=True, exist_ok=True)
    (world / "level.dat").write_bytes(gzip.compress(level_data(), mtime=0))
    write_regions(world)
    manifest = {"name": WORLD_NAME, "minecraft": "1.21.11", "data_version": DATA_VERSION, "spawns": SPAWNS,
                "bounds": {"min": [-36, 72, -55], "max": [36, 97, 36]}, "blocks": len(BLOCKS), "chunks": 42,
                "navigation": navigation, "created_offline": True}
    (OUT / "map-info.json").write_text(json.dumps(manifest, indent=2) + "\n")
    config = []
    def location(name, values, indent=2):
        prefix = " " * indent; x, y, z = values
        yaw = 225.0 if name == "killer" else 0.0
        return [prefix + name + ":", prefix + "  ==: org.bukkit.Location", prefix + "  world: " + WORLD_NAME,
                prefix + "  x: " + str(x), prefix + "  y: " + str(y), prefix + "  z: " + str(z), prefix + "  yaw: " + str(yaw), prefix + "  pitch: 0.0"]
    config.append("arena:"); config += location("lobby", SPAWNS["lobby"]); config += location("killer", SPAWNS["killer"])
    config.append("  civilians:")
    for index, spawn in enumerate(SPAWNS["civilians"]):
        yaw = 0.0 if index < 2 else 180.0
        x, y, z = spawn; config += ["    - ==: org.bukkit.Location", "      world: " + WORLD_NAME, "      x: " + str(x), "      y: " + str(y), "      z: " + str(z), "      yaw: " + str(yaw), "      pitch: 0.0"]
    arena = "\n".join(config) + "\n"
    (OUT / "arena-config.yml").write_text(arena)
    defaults = (ROOT / "src/main/resources/config.yml").read_text().split("\narena:\n", 1)[0]
    (OUT / "config.yml").write_text("# Config completo per DieOfDeath 1.1.0 e il mondo DieOfDeath-TheBlockHQ.\n" + defaults + "\n" + arena)
    archive_path = OUT / (WORLD_NAME + ".zip")
    with zipfile.ZipFile(archive_path, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for path in sorted(world.rglob("*")):
            if path.is_file():
                info = zipfile.ZipInfo(WORLD_NAME + "/" + path.relative_to(world).as_posix(), date_time=(2026, 12, 2, 0, 0, 0))
                info.compress_type = zipfile.ZIP_DEFLATED; archive.writestr(info, path.read_bytes())
        for filename in ["map-info.json", "arena-config.yml", "config.yml", "LEGGIMI.txt", "anteprima.png", "pianta.png"]:
            path = OUT / filename
            if path.exists(): archive.writestr(filename, path.read_bytes())
    print(json.dumps({"world_zip": str(archive_path), "bytes": archive_path.stat().st_size, "sha256": hashlib.sha256(archive_path.read_bytes()).hexdigest(), **navigation}, indent=2))


if __name__ == "__main__": export()
