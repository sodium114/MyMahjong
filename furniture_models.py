"""Shared block model geometry for all eight finishes. Units are 1/16 of a block."""
import json
from pathlib import Path

MODELS = Path(__file__).parent / "src/main/resources/assets/mymahjong/models/block"


def box(material, x, y, z, x1, y1, z1, **overrides):
    faces = {}
    for face in ("north", "south", "east", "west", "up", "down"):
        tex = overrides.get(face, material)
        if tex is None:
            continue
        w = z1-z if face in ("east", "west") else x1-x
        h = z1-z if face in ("up", "down") else y1-y
        if tex == "felt":
            # The first 92 square pixels of the 256px table atlas contain the cloth.
            uv = [0, 0, w/8, h/8]
        else:
            uv = [0, 0, min(w, 16), min(h, 16)]
        faces[face] = {"texture": "#" + tex, "uv": uv}
    return {"from": [x,y,z], "to": [x1,y1,z1], "faces": faces}


def table():
    parts = [box("wood", -15,14,-15,31,16,31, up="felt")]
    # Stepped plinth and wide shoulder under the play surface.
    for lo,hi,radius,material in [
        (0,0.75,7,"trim"), (0.75,2.5,6.5,"wood"),
        (2.5,3.5,5,"trim"), (3.5,11,4,"wood"),
        (11,12,5,"trim"), (12,13,7,"wood"), (13,14,10,"trim")
    ]:
        parts.append(box(material,8-radius,lo,8-radius,8+radius,hi,8+radius))
    for x in (-16,31):
        parts.append(box("wood",x,14,-16,x+1,17,32))
        parts.append(box("wood",-15,14,x,31,17,x+1))
        outside = -15.25 if x < 0 else 30.25
        parts.append(box("trim",outside,13,-14,outside+1,14,30))
        parts.append(box("trim",-14,13,outside,30,14,outside+1))
    return parts


def chair():
    parts = []
    for x in (2,11):
        for z in (2,11):
            parts.extend([
                box("trim",x,0,z,x+3,2,z+3),
                box("wood",x,2,z,x+3,9,z+3),
            ])
        parts.append(box("wood",x,12,2,x+3,20,5))
        parts.append(box("trim",x+1,3,5,x+2,5,11))
    for z in (3,12):
        parts.append(box("trim",5,3,z,11,5,z+1))
    parts.extend([
        box("wood",2,9,2,14,10.5,14),
        box("trim",2,10.5,2,14,11,14),
        box("felt",2.25,11,2.25,13.75,12,13.75),
        box("wood",5,12,3,11,13,4),
        box("felt",5,13,3,11,20,4),
        box("trim",1,20,2,15,20.5,5),
        box("wood",1,20.5,2,15,22,5),
    ])
    return parts


def write_parent(kind, parts, display):
    # Omit faces completely covered by a touching neighbour.
    for part in parts:
        for i, pair in enumerate([("west","east"),("down","up"),("north","south")]):
            for face,side,other in zip(pair, ("from","to"), ("to","from")):
                if any(p[other][i] == part[side][i] and all(
                    p["from"][k] <= part["from"][k] and p["to"][k] >= part["to"][k]
                    for k in range(3) if k != i) for p in parts):
                    part["faces"].pop(face, None)
    parent = {"textures": {"trim":"minecraft:block/stripped_dark_oak_log",
                           "particle":"#wood"}, "elements":parts, "display":display}
    path = MODELS / ("mahjong_" + kind + "_base.json")
    path.write_text(json.dumps(parent, indent=2)+"\n", encoding="utf-8")


def variant(kind, style, material):
    return {"parent":"mymahjong:block/mahjong_" + kind + "_base",
            "textures":{"wood":"minecraft:block/" + material, "felt":"mymahjong:block/mahjong_table_" + style}}
