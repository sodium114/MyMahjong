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
    trim = "gray_concrete" if kind == "table" else "stripped_dark_oak_log"
    parent = {"textures": {"trim":"minecraft:block/" + trim,
                           "particle":"#wood"}, "elements":parts, "display":display}
    path = MODELS / ("mahjong_" + kind + "_base.json")
    path.write_text(json.dumps(parent, indent=2)+"\n", encoding="utf-8")


def variant(kind, style, material):
    return {"parent":"mymahjong:block/mahjong_" + kind + "_base",
            "textures":{"wood":"minecraft:block/" + material, "felt":"mymahjong:block/mahjong_table_" + style}}


def table():
    """Build a stepped radius on the outer shell and continuous UVs across the cloth."""
    parts = []
    for y, top, radius, material in [
        (0,1,9,"trim"), (1,2,8,"wood"), (2,3,6,"trim"),
        (3,11,4,"trim"), (11,12,6,"wood"), (12,13,9,"trim")
    ]:
        parts.append(box(material,8-radius,y,8-radius,8+radius,top,8+radius))
    for z0,z1,inset,inner in [
        (-16,-15,4,None), (-15,-14,2,5), (-14,-13,1,3),
        (-13,-12,1,2), (-12,-11,0,2), (-11,27,0,1)
    ]:
        for a,b in [(z0,z1)] if z0 == -11 else [(z0,z1),(16-z1,16-z0)]:
            left,right = -16+inset,32-inset
            parts.append(box("trim",left,13,a,right,14,b))
            if inner is None:
                parts.append(box("wood",left,14,a,right,17,b))
                continue
            l,r = -16+inner,32-inner
            parts.append(box("wood",left,14,a,l,17,b))
            parts.append(box("wood",r,14,a,right,17,b))
            cloth = box("trim",l,14,a,r,16,b,up="felt")
            cloth["faces"]["up"]["uv"] = [(v+15)/8 for v in (l,a,r,b)]
            parts.append(cloth)
    return parts
