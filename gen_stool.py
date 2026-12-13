#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成与八款麻将桌配套的带软垫靠背椅。"""
from furniture_models import chair, variant, write_parent
import json
import os

PROJ = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(PROJ, "src/main/resources")
ASSETS = os.path.join(RES, "assets/mymahjong")
MODEL_DIR = os.path.join(ASSETS, "models/block")
ITEM_DIR = os.path.join(ASSETS, "models/item")
STATE_DIR = os.path.join(ASSETS, "blockstates")
TEX_DIR = os.path.join(ASSETS, "textures/block")
LOOT_DIR = os.path.join(RES, "data/mymahjong/loot_tables/blocks")
RECIPE_DIR = os.path.join(RES, "data/mymahjong/recipes")

# 8 種材質：(id, 原版木料貼圖)
STOOLS = [
    ("quartz",       "minecraft:block/quartz_block_side"),
    ("smooth_stone", "minecraft:block/smooth_stone"),
    ("deepslate",    "minecraft:block/polished_deepslate"),
    ("oak",          "minecraft:block/oak_planks"),
    ("spruce",       "minecraft:block/spruce_planks"),
    ("dark_oak",     "minecraft:block/dark_oak_planks"),
    ("cherry",       "minecraft:block/cherry_planks"),
    ("birch",        "minecraft:block/birch_planks"),
]

# 合成材料（與木料貼圖對應的方塊）
RECIPE_ITEM = {
    "quartz": "minecraft:quartz_block",
    "smooth_stone": "minecraft:smooth_stone",
    "deepslate": "minecraft:polished_deepslate",
    "oak": "minecraft:oak_planks",
    "spruce": "minecraft:spruce_planks",
    "dark_oak": "minecraft:dark_oak_planks",
    "cherry": "minecraft:cherry_planks",
    "birch": "minecraft:birch_planks",
}

ITEM_DISPLAY = {
    "thirdperson_righthand": {"translation": [0, 2.25, -3], "scale": [0.6, 0.6, 0.6]},
    "thirdperson_lefthand": {"translation": [0, 3.25, 0], "scale": [0.6, 0.6, 0.6]},
    "firstperson_righthand": {"scale": [0.8, 0.8, 0.8]},
    "firstperson_lefthand": {"scale": [0.8, 0.8, 0.8]},
    "ground": {"translation": [0, 4, 0], "scale": [0.8, 0.8, 0.8]},
    "gui": {"rotation": [24, 35, 0], "translation": [0, -1.5, 0], "scale": [0.55, 0.55, 0.55]},
}


def main():
    write_parent("stool", chair(), ITEM_DISPLAY)
    for sid, wood in STOOLS:
        name = "mahjong_stool_" + sid
        rid = "mymahjong:" + name

        with open(os.path.join(MODEL_DIR, name + ".json"), "w", encoding="utf-8") as f:
            json.dump(variant("stool", sid, wood.split("/")[-1]), f, ensure_ascii=False, indent=2)
            f.write("\n")

        with open(os.path.join(ITEM_DIR, name + ".json"), "w", encoding="utf-8") as f:
            json.dump({"parent": "mymahjong:block/" + name}, f, indent=2)
            f.write("\n")

        variants = {
            "facing=south": {"model": "mymahjong:block/" + name, "y": 0},
            "facing=west": {"model": "mymahjong:block/" + name, "y": 90},
            "facing=north": {"model": "mymahjong:block/" + name, "y": 180},
            "facing=east": {"model": "mymahjong:block/" + name, "y": 270},
        }
        with open(os.path.join(STATE_DIR, name + ".json"), "w", encoding="utf-8") as f:
            json.dump({"variants": variants}, f, indent=2)
            f.write("\n")

        loot = {
            "type": "minecraft:block",
            "pools": [{
                "rolls": 1,
                "entries": [{"type": "minecraft:item", "name": rid}],
                "conditions": [{"condition": "minecraft:survives_explosion"}],
            }],
        }
        with open(os.path.join(LOOT_DIR, name + ".json"), "w", encoding="utf-8") as f:
            json.dump(loot, f, indent=2)
            f.write("\n")

        recipe = {
            "type": "minecraft:crafting_shaped",
            "pattern": ["==", "||"],
            "key": {
                "=": {"item": RECIPE_ITEM[sid]},
                "|": {"item": "minecraft:stick"},
            },
            "result": {"id": rid, "count": 1},
        }
        with open(os.path.join(RECIPE_DIR, name + ".json"), "w", encoding="utf-8") as f:
            json.dump(recipe, f, ensure_ascii=False, indent=2)
            f.write("\n")

        print("  %-24s wood=%s" % (name, wood))
    print()
    print("共 %d 種凳子，每種 1 模型 + 4 json" % len(STOOLS))


if __name__ == "__main__":
    main()