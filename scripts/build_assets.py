#!/usr/bin/env python3
"""Regenerate original pack assets. Requires Pillow and ffmpeg; no downloaded game assets."""
from __future__ import annotations

import array
import json
import math
import random
import re
import shutil
import subprocess
import tempfile
import wave
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
PACK = ROOT / "resource-pack"
ASSETS = PACK / "assets/dieofdeath"
SAMPLE_RATE = 22050
ITEMS = ["adrenaline", "banana", "block", "bonus_pad", "caretaker", "cloak", "dash", "hotdog", "punch", "revolver", "taunt"]
KILLERS = {"pursuer": ["cleave", "howl", "stalk"], "badware": ["firewall_bypass", "bolt", "rift"],
           "artful": ["implement", "copywrite", "repurpose"], "killdroid": ["flight", "deploy", "detonate"],
           "harken": ["repress", "agitation", "immolate"]}
COLORS = {"pursuer": "#ad5739", "badware": "#39ff71", "artful": "#bc80ff", "killdroid": "#ff4949", "harken": "#ffcf45"}


def write_json(relative: str, data: object) -> None:
    path = PACK / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def item_model(name: str, model: dict) -> None:
    write_json(f"assets/dieofdeath/models/item/{name}.json", model)
    write_json(f"assets/dieofdeath/items/{name}.json", {"model": {"type": "minecraft:model", "model": f"dieofdeath:item/{name}"}})


def sprite(name: str, texture: str | None = None) -> None:
    item_model(name, {"parent": "minecraft:item/generated", "textures": {"layer0": "dieofdeath:item/" + (texture or name)}})


def box(start: list, end: list, texture: str = "body") -> dict:
    return {"from": start, "to": end, "faces": {face: {"texture": "#" + texture, "uv": [0, 0, 16, 16]} for face in ["north", "south", "east", "west", "up", "down"]}}


def geometry(name: str, elements: list, textures: dict, head: bool = False) -> None:
    display = {
        "gui": {"rotation": [25, 225, 0], "translation": [0, 0, 0], "scale": [.8, .8, .8]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [.35, .35, .35]},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [.65, .65, .65]},
        "thirdperson_righthand": {"rotation": [0, -90, 45], "translation": [0, 3, 0], "scale": [.7, .7, .7]},
        "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1, 2, 0], "scale": [.65, .65, .65]},
        "thirdperson_lefthand": {"rotation": [0, 90, -45], "translation": [0, 3, 0], "scale": [.7, .7, .7]},
        "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1, 2, 0], "scale": [.65, .65, .65]},
        "head": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
    }
    if head:
        display["thirdperson_righthand"] = {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [.375, .375, .375]}
    item_model(name, {"parent": "minecraft:block/block", "ambientocclusion": False,
                      "textures": {"particle": next(iter(textures.values())), **textures}, "elements": elements, "display": display})


def graphics() -> None:
    atlas = Image.open(ROOT / "art/source/items-atlas.png").convert("RGBA")
    names = ITEMS + list(KILLERS)
    texture_dir = ASSETS / "textures/item"
    texture_dir.mkdir(parents=True, exist_ok=True)
    for i, name in enumerate(names):
        col, row = i % 4, i // 4
        image = atlas.crop((round(col * atlas.width / 4), round(row * atlas.height / 4), round((col + 1) * atlas.width / 4), round((row + 1) * atlas.height / 4)))
        bounds = image.getbbox()
        if not bounds:
            raise RuntimeError(f"Empty atlas cell: {name}")
        image = image.crop(bounds)
        image.thumbnail((112, 112), Image.Resampling.LANCZOS)
        canvas = Image.new("RGBA", (128, 128))
        canvas.alpha_composite(image, ((128 - image.width) // 2, (128 - image.height) // 2))
        canvas.save(texture_dir / f"{name}.png")
        if name in ITEMS: sprite("ability/" + name, name)
    for killer in KILLERS:
        for directory in [ASSETS / "items/ability", ASSETS / "models/item/ability"]:
            (directory / (killer + ".json")).unlink(missing_ok=True)

    # Editable, code-native pixel materials for cube models. All textures use the item atlas.
    materials = {"metal": "#434855", "bone": "#d8c6a4", "rust": "#83503b", "wood": "#533e3d", "ivory": "#e4d8c4",
                 "black": "#1c1c28", "screen": "#063d23", "red": "#e53746", "gold": "#dba72e", "blue": "#158eda", "green": "#32d46f", "violet": "#a35bea"}
    (texture_dir / "materials").mkdir(exist_ok=True)
    for name, color in materials.items():
        im = Image.new("RGBA", (16, 16), color); draw = ImageDraw.Draw(im)
        draw.line((0, 0, 15, 0), fill="#b7b9c9", width=1)
        draw.line((0, 0, 0, 15), fill="#888ca1", width=1)
        draw.line((0, 15, 15, 15), fill="#191b28", width=1)
        draw.line((15, 0, 15, 15), fill="#191b28", width=1)
        for y in range(3, 14, 4):
            for x in range(2 + y % 3, 14, 5): draw.point((x, y), fill="#555464")
        if name == "screen":
            draw.rectangle((2, 2, 13, 13), fill="#03180d")
            for y, length in [(4, 9), (7, 6), (10, 8)]: draw.rectangle((3, y, length, y + 1), fill="#63ff79")
        im.save(texture_dir / "materials" / f"{name}.png")

    def mats(body: str, accent: str = "red") -> dict:
        return {key: "dieofdeath:item/materials/" + value for key, value in {"body": body, "accent": accent, "metal": "metal", "dark": "black", "screen": "screen", "ivory": "ivory"}.items()}

    # Weapons remain one controller item; a visible rune changes with the selected special.
    weapons = {
        "pursuer": ([box([7, 0, 7], [9, 15, 9]), box([2, 10, 6], [8, 15, 10], "metal"), box([9, 11, 6], [13, 14, 10], "ivory"), box([6, 8, 6], [10, 10, 10], "accent")], "wood"),
        "badware": ([box([3, 4, 5], [13, 13, 11]), box([4, 5, 4], [12, 12, 5], "screen"), box([2, 2, 4], [14, 4, 12], "dark"), box([6, 0, 6], [10, 2, 10], "accent")], "metal"),
        "artful": ([box([7, 1, 7], [9, 15, 9]), box([7, 12, 7], [9, 16, 9], "ivory"), box([5, 7, 6], [11, 9, 10], "accent")], "black"),
        "killdroid": ([box([4, 3, 3], [12, 11, 13]), box([3, 7, 1], [6, 13, 15], "dark"), box([10, 7, 1], [13, 13, 15], "dark"), box([6, 7, 0], [10, 10, 3], "accent"), box([6, 1, 8], [10, 4, 12], "metal")], "metal"),
        "harken": ([box([7, 0, 7], [9, 13, 9]), box([6, 12, 6], [10, 16, 10]), box([3, 11, 7], [13, 13, 9]), box([6, 10, 5], [10, 14, 6], "accent")], "gold"),
    }
    for killer, specials in KILLERS.items():
        elements, body = weapons[killer]
        sprite("killer/" + killer + "_icon", killer)
        for index, ability in enumerate(specials):
            accent = ["red", "blue", "violet"][index] if killer != "badware" else ["green", "gold", "violet"][index]
            geometry(f"killer/{killer}_{ability}", elements, mats(body, accent))
            sprite("ability/" + ability, killer)
    sprite("ability/swing", "pursuer"); sprite("ability/eject", "killdroid")

    for name in ("stab", "pummel", "light_piercer", "tangle"):
        sprite("ability/" + name, "harken")

    # Barrel runs along the viewing axis so the first-person model shows the breech.
    geometry("ability/revolver", [
        box([6, 3, 10], [10, 9, 14], "body"),
        box([5, 8, 7], [11, 12, 12], "metal"),
        box([7, 9, 0], [9, 12, 8], "metal"),
        box([7, 10, 11], [9, 13, 13], "dark"),
    ], mats("wood"))
    revolver_path = ASSETS / "models/item/ability/revolver.json"
    revolver = json.loads(revolver_path.read_text())
    for hand, side in (("righthand", 1), ("lefthand", -1)):
        revolver["display"]["firstperson_" + hand] = {
            "rotation": [0, 0, 0], "translation": [side, 2, 0], "scale": [.75, .75, .75],
        }
    write_json("assets/dieofdeath/models/item/ability/revolver.json", revolver)

    utilities = {
        "banana": ([box([3, 0, 6], [13, 1, 10], "accent"), box([6, 0, 3], [10, 2, 13], "accent"), box([7, 1, 7], [9, 5, 9], "accent")], mats("gold", "gold")),
        "pad": ([box([0, 0, 0], [16, 2, 16]), box([2, 2, 2], [14, 3, 14], "accent"), box([1, 2, 1], [3, 4, 3], "ivory"), box([13, 2, 13], [15, 4, 15], "ivory")], mats("metal", "blue")),
        "care_pad": ([box([0, 0, 0], [16, 2, 16]), box([3, 2, 6], [13, 3, 10], "ivory"), box([6, 2, 3], [10, 3, 13], "ivory")], mats("green", "green")),
        "computer": ([
            box([1, 6, 2], [15, 8, 14], "body"),
            *[box([x, 0, z], [x + 2, 6, z + 2], "dark") for x in (2, 12) for z in (3, 11)],
            box([4, 9, 6], [12, 16, 13], "metal"), box([5, 10, 5], [11, 15, 6], "screen"),
            box([6, 8, 8], [10, 9, 12], "dark"), box([3, 8, 3], [12, 9, 5], "accent"),
        ], mats("wood", "green")),
        "wall": ([box([0, 0, 5], [16, 16, 11]), box([0, 0, 4], [2, 16, 12], "accent"), box([14, 0, 4], [16, 16, 12], "accent"), box([2, 7, 4], [14, 9, 12], "accent")], mats("black", "violet")),
        "music": ([box([2, 0, 2], [14, 9, 14]), box([1, 9, 1], [15, 11, 15], "accent"), box([5, 11, 5], [11, 14, 11], "ivory"), box([6, 3, 1], [10, 7, 2], "ivory")], mats("wood", "violet")),
        "bot": ([box([3, 2, 3], [13, 11, 13]), box([4, 6, 2], [12, 9, 3], "accent"), box([1, 0, 4], [5, 3, 12], "dark"), box([11, 0, 4], [15, 3, 12], "dark"), box([7, 11, 7], [9, 15, 9], "accent")], mats("metal", "red")),
        "puppet": ([box([4, 9, 4], [12, 16, 12], "ivory"), box([4, 2, 5], [12, 9, 11]), box([1, 3, 6], [4, 9, 10]), box([12, 3, 6], [15, 9, 10]), box([4, 0, 5], [7, 3, 11], "dark"), box([9, 0, 5], [12, 3, 11], "dark")], mats("violet", "violet")),
    }
    for name, (elements, textures) in utilities.items():
        geometry("utility/" + name, elements, textures)

    for killer in KILLERS:
        face = Image.new("RGBA", (16, 16), {"pursuer": "#cec8e8", "badware": "#94582f", "artful": "#fae4a8", "killdroid": "#395378", "harken": "#707c87"}[killer]); draw = ImageDraw.Draw(face)
        if killer == "harken":
            draw.polygon([(2, 8), (7, 4), (13, 8), (7, 12)], fill="#fff2bd"); draw.rectangle((6, 6, 9, 10), fill="#b4162c"); draw.rectangle((7, 6, 8, 10), fill="#160c20")
        elif killer == "badware":
            draw.rectangle((1, 2, 14, 13), fill="#052714"); draw.rectangle((3, 5, 5, 7), fill="#4dff61"); draw.rectangle((10, 5, 12, 7), fill="#4dff61"); draw.line((4, 10, 11, 10), fill="#4dff61", width=2)
        elif killer == "killdroid":
            draw.rectangle((1, 4, 14, 9), fill="#161622"); draw.rectangle((2, 6, 13, 7), fill="#ff2a42"); draw.rectangle((4, 11, 11, 12), fill="#1d202d")
        else:
            draw.rectangle((3, 4, 6, 7), fill="#17131c"); draw.rectangle((10, 4, 13, 7), fill="#17131c")
            draw.line((4, 11, 12, 11), fill="#17131c", width=2)
            if killer == "artful": draw.rectangle((2, 8, 4, 9), fill="#ac3948"); draw.rectangle((12, 8, 14, 9), fill="#ac3948")
        # Original pixel accents for the Minecraft outfits.
        accents = {"pursuer": "#4c2b64", "badware": "#e0a357", "artful": "#6a3915",
                   "killdroid": "#7ad7f3", "harken": "#e6b15d"}
        draw.line((1, 1, 14, 1), fill=accents[killer])
        draw.point([(1, 13), (2, 14), (13, 14), (14, 13)], fill=accents[killer])
        face.save(texture_dir / f"face_{killer}.png")
        textures = mats("bone" if killer == "pursuer" else "black" if killer == "artful" else "gold" if killer == "harken" else "metal")
        textures["face"] = "dieofdeath:item/face_" + killer
        cube = box([0, 0, 0], [16, 16, 16]); cube["faces"]["north"]["texture"] = "#face"
        elements = [cube]
        if killer == "artful": elements += [box([-1, 15, -1], [17, 16, 17], "dark"), box([2, 16, 2], [14, 23, 14], "dark"), box([2, 17, 2], [14, 19, 14], "ivory")]
        geometry("head/" + killer, elements, textures, head=True)

    # Humanoid equipment layout uses Minecraft's 64×32 body, sleeves and legs UV regions.
    outfits = {
        "pursuer": ("#4c2b64", "#b8a2dc"),
        "badware": ("#94582f", "#e0a357"),
        "artful": ("#6a3915", "#f7daa3"),
        "killdroid": ("#395378", "#7ad7f3"),
        "harken": ("#707c87", "#e6b15d"),
    }
    for killer, (base, trim) in outfits.items():
        layers = {}
        for layer in ("humanoid", "humanoid_leggings"):
            path = ASSETS / "textures/entity/equipment" / layer / (killer + ".png")
            path.parent.mkdir(parents=True, exist_ok=True)
            texture = Image.new("RGBA", (64, 32), base)
            draw = ImageDraw.Draw(texture)
            if layer == "humanoid":
                draw.rectangle((20, 20, 27, 21), fill=trim)
                draw.line((21, 22, 26, 27), fill=trim, width=2)
                draw.rectangle((40, 23, 55, 24), fill=trim)
                draw.rectangle((0, 29, 15, 30), fill=trim)
            else:
                draw.rectangle((16, 20, 39, 21), fill=trim)
                draw.rectangle((0, 25, 15, 25), fill=trim)
            texture.save(path)
            layers[layer] = [{"texture": "dieofdeath:" + killer}]
        write_json(f"assets/dieofdeath/equipment/{killer}.json", {"layers": layers})

    # The three deck cards use a shared back with a different pip count.
    for number in range(1, 4):
        card = Image.new("RGBA", (64, 64)); draw = ImageDraw.Draw(card)
        draw.rounded_rectangle((10, 2, 54, 62), radius=4, fill="#191724", outline="#d9bc72", width=2)
        draw.rectangle((14, 7, 50, 57), outline="#785563", width=1)
        draw.polygon([(32, 14), (44, 31), (32, 46), (20, 31)], fill="#ac294c")
        for i in range(number): draw.rectangle((24 + i * 7 - (number - 1) * 3, 50, 27 + i * 7 - (number - 1) * 3, 53), fill="#f7e6a8")
        card.save(texture_dir / f"card_{number}.png"); sprite(f"card/{number}", f"card_{number}")

    icon = Image.new("RGBA", (128, 128), "#13121e"); draw = ImageDraw.Draw(icon)
    draw.rounded_rectangle((3, 3, 124, 124), radius=16, outline="#dbbd72", width=4)
    draw.polygon([(64, 14), (113, 64), (64, 114), (15, 64)], fill="#9c2047")
    spear = Image.open(texture_dir / "harken.png"); spear.thumbnail((104, 104), Image.Resampling.LANCZOS)
    icon.alpha_composite(spear, ((128 - spear.width) // 2, (128 - spear.height) // 2)); icon.save(PACK / "pack.png")

    # Namespaced tooltip frame: vanilla inventories outside the minigame are untouched.
    tooltip_dir = ASSETS / "textures/gui/sprites/tooltip"; tooltip_dir.mkdir(parents=True, exist_ok=True)
    for part in ["background", "frame"]:
        im = Image.new("RGBA", (16, 16), (18, 14, 26, 245) if part == "background" else (0, 0, 0, 0)); draw = ImageDraw.Draw(im)
        if part == "frame": draw.rectangle((0, 0, 15, 15), outline="#cfaf72", width=1); draw.rectangle((1, 1, 14, 14), outline="#66304f", width=1)
        im.save(tooltip_dir / f"dieofdeath_{part}.png")
        write_json(f"assets/dieofdeath/textures/gui/sprites/tooltip/dieofdeath_{part}.png.mcmeta",
                   {"gui": {"scaling": {"type": "nine_slice", "width": 16, "height": 16, "border": 2}}})


def save_audio(name: str, samples: list[float], music: bool = False) -> None:
    path = ASSETS / "sounds" / ("music" if music else "fx") / (name + ".ogg"); path.parent.mkdir(parents=True, exist_ok=True)
    peak = max(.001, max(abs(value) for value in samples))
    values = array.array("h", (int(max(-1, min(1, value / peak * .78)) * 32767) for value in samples))
    with tempfile.TemporaryDirectory(prefix="dod-audio-") as temp:
        wav = Path(temp) / "source.wav"
        with wave.open(str(wav), "wb") as out:
            out.setnchannels(1); out.setsampwidth(2); out.setframerate(SAMPLE_RATE); out.writeframes(values.tobytes())
        subprocess.run(["ffmpeg", "-nostdin", "-loglevel", "error", "-y", "-i", str(wav), "-map_metadata", "-1",
                        "-fflags", "+bitexact", "-flags:a", "+bitexact", "-c:a", "libvorbis", "-q:a", "4", str(path)], check=True)


def sound_effect(name: str, index: int) -> list[float]:
    seed = random.Random(300 + index)
    duration = 1.3 if name in ["howl", "repress", "immolate", "detonate", "rift"] else .48
    result = []
    noisy = name in ["swing", "cleave", "punch", "eject", "revolver", "explosion", "hit", "dash", "flight"]
    low = name in ["howl", "immolate", "repress", "stalk", "detonate", "explosion"]
    phase = 0.0
    for i in range(int(SAMPLE_RATE * duration)):
        t = i / SAMPLE_RATE; progress = t / duration
        frequency = (75 if low else 280 + index * 19) * (1.7 - progress) if noisy or low else (280 + index * 31) * (1 + .3 * progress)
        phase += math.tau * frequency / SAMPLE_RATE
        envelope = min(1, t / .008) * (1 - progress) ** (1.2 if low else 2.0)
        noise = seed.uniform(-1, 1)
        signal = .55 * math.sin(phase) + .2 * math.sin(phase * 2.01) + noise * (.65 if noisy else .06)
        if name in ["taunt", "banana"]: signal = .55 * math.sin(phase + 2.5 * math.sin(math.tau * 6 * t)) + .2 * math.sin(phase * 1.5)
        if name in ["caretaker", "bonus_pad", "heal"]: signal = math.sin(phase) * .5 + math.sin(phase * 1.5) * .25 + math.sin(phase * 2) * .12
        if name in ["firewall_bypass", "rift", "bolt", "eject", "deploy"]: signal *= .6 + .4 * (1 if math.sin(math.tau * 24 * t) > 0 else 0)
        result.append(signal * envelope)
    return result


def music(name: str, index: int) -> list[float]:
    duration = 12.0; count = int(duration * SAMPLE_RATE); out = [0.0] * count
    bass = [45, 45, 48, 43, 41, 41, 43, 40] if name != "lobby" else [48, 52, 55, 59, 57, 55, 52, 50]
    melody = [0, 7, 10, 12, 7, 3, 10, 5, 12, 7, 15, 10, 5, 3, 7, 0]
    tempo = .375 # 32 eighth notes, seamless 12-second composition.
    for step in range(32):
        note = bass[(step // 4) % len(bass)] + (index % 3) * 2
        frequency = 440 * 2 ** ((note - 69) / 12)
        start = int(step * tempo * SAMPLE_RATE)
        for j in range(int(tempo * SAMPLE_RATE)):
            t = j / SAMPLE_RATE; pos = start + j
            if pos >= count: break
            amp = min(1, t / .01) * math.exp(-t * 6)
            tone = math.sin(math.tau * frequency * t) * .22
            if step % 2 == 0: tone += math.sin(math.tau * (65 * math.exp(-t * 18) + 35) * t) * math.exp(-t * 22) * .24
            lead_freq = frequency * 2 ** ((12 + melody[step % 16]) / 12)
            lead = (math.sin(math.tau * lead_freq * t) + .2 * math.sin(math.tau * lead_freq * 2 * t)) * .07
            if name == "pursuer": tone += math.sin(math.tau * frequency * 3 * t) * .06; lead *= .45
            if name == "badware": lead = (.085 if math.sin(math.tau * lead_freq * t) > 0 else -.085) * math.exp(-t * 8)
            if name == "killdroid": tone += math.sin(math.tau * (170 + 400 * math.exp(-t * 30)) * t) * math.exp(-t * 22) * .13
            if name == "harken": lead = (math.sin(math.tau * lead_freq * .5 * t) + math.sin(math.tau * lead_freq * .503 * t)) * .075
            if name == "last_man": tone += math.sin(math.tau * frequency * .5 * t) * .14
            if name in ["artful", "lobby"]: lead *= 1.8 * math.exp(-t * 10)
            if name in ["ambient", "draft"]: tone *= .5; lead *= .4
            out[pos] += (tone + lead) * amp
    # Equal very short end ramps avoid clicks, while preserving the original compositions.
    fade = int(.008 * SAMPLE_RATE)
    for i in range(fade): out[i] *= i / fade; out[-i - 1] *= i / fade
    return out


def audio() -> None:
    ability_ids = ITEMS + ["swing", "eject", "stab", "pummel", "light_piercer", "tangle"] + [a for abilities in KILLERS.values() for a in abilities]
    extras = ["cycle", "reload", "hit", "heal", "stun", "block_success", "bot_beep", "explosion", "enrage",
              "round_draft", "round_start", "round_end", "last_man", "red_light", "green_light", "eliminated"]
    registry = {}; english = {}; italian = {}
    for index, name in enumerate(ability_ids + extras):
        sound_effect_samples = sound_effect(name, index)
        save_audio(name, sound_effect_samples)
        event = ("ability." if name in ability_ids else "event.") + name
        subtitle = "subtitles.dieofdeath." + name
        registry[event] = {"subtitle": subtitle, "sounds": [{"name": "dieofdeath:fx/" + name}]}
        english[subtitle] = "Die of Death: " + name.replace("_", " ").title()
        italian[subtitle] = english[subtitle]
    tracks = ["lobby", "draft", "ambient", "last_man"] + list(KILLERS)
    for index, name in enumerate(tracks):
        save_audio(name, music(name, index), music=True)
        registry["music." + name] = {"sounds": [{"name": "dieofdeath:music/" + name, "stream": True}]}
    write_json("assets/dieofdeath/sounds.json", registry)
    write_json("assets/dieofdeath/lang/en_us.json", english); write_json("assets/dieofdeath/lang/it_it.json", italian)


def selectors() -> None:
    routes = {}
    def route(material: str, model: str) -> None:
        routes.setdefault(material.lower(), {})["dieofdeath:" + model] = {"type": "minecraft:model", "model": "dieofdeath:item/" + model}
    ability_source = (ROOT / "src/main/java/dev/dieofdeath/paper/Ability.java").read_text()
    for name, material in re.findall(r'^    ([A-Z_]+)\("[^"\n]+", Material\.([A-Z_]+)', ability_source, re.MULTILINE):
        route(material, "ability/" + name.lower())
    killer_materials = {"pursuer": "iron_axe", "badware": "observer", "artful": "blaze_rod", "killdroid": "fire_charge", "harken": "echo_shard"}
    for killer, specials in KILLERS.items():
        material = killer_materials[killer]
        route(material, "killer/" + killer + "_icon")
        for ability in specials: route(material, "killer/" + killer + "_" + ability)
        route("carved_pumpkin", "head/" + killer)
    for name, material in {"banana": "yellow_dye", "pad": "yellow_concrete", "care_pad": "lime_concrete", "computer": "observer", "wall": "bricks", "music": "jukebox", "bot": "dispenser", "puppet": "player_head"}.items():
        route(material, "utility/" + name)
    for i in range(1, 4): route("paper", "card/" + str(i))
    fallbacks = json.loads((ROOT / "art/source/vanilla-item-fallbacks.json").read_text())
    for material, cases in routes.items():
        original = dict(fallbacks[material])
        original["model"] = {"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": 0,
                             "cases": [{"when": key, "model": model} for key, model in cases.items()], "fallback": original["model"]}
        write_json(f"assets/minecraft/items/{material}.json", original)


def main() -> None:
    if not shutil.which("ffmpeg"): raise SystemExit("Install ffmpeg to generate Ogg Vorbis audio.")
    PACK.mkdir(exist_ok=True)
    write_json("pack.mcmeta", {"pack": {"min_format": [75, 0], "max_format": [75, 0],
                                       "description": "Die of Death • Original items, killer masks, utilities & audio • Minecraft 1.21.11"}})
    graphics(); selectors()
    import sys
    if "--graphics-only" not in sys.argv: audio()
    print(f"Generated {len(list(PACK.rglob('*.png')))} textures, {len(list(PACK.rglob('*.ogg')))} sounds and {len(list((ASSETS / 'items').rglob('*.json')))} item definitions.")


if __name__ == "__main__": main()
