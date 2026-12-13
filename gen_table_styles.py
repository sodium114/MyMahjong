#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
生成麻将桌的 8 种材质风格资源。

设计要点：
  * 材质取自原版方块贴图（从 remap 后的 MC jar 提取），16px/单位
  * 桌面绒布按材质配色（细噪声 + 斜向织纹），分辨率 256x256（原版同密度）
  * 模型 display.gui 的 X 旋转从 30 改为 19：
    等轴测 30 度下 3 格宽的桌面会把桌腿完全遮住，19 度才能看见立柱与底座

生成：
  textures/block/<name>.png                     256x256
  models/block/<name>.json                      含新的 gui 旋转
  models/item/<name>.json
  blockstates/<name>.json
  data/mymahjong/loot_tables/blocks/<name>.json
  data/mymahjong/recipes/<name>.json
"""
from furniture_models import table, variant, write_parent
import io
import json
import math
import os
import random
import zipfile

from PIL import Image

PROJ = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(PROJ, "src/main/resources")
ASSETS = os.path.join(RES, "assets/mymahjong")
TEX_DIR = os.path.join(ASSETS, "textures/block")
MODEL_DIR = os.path.join(ASSETS, "models/block")
ITEM_DIR = os.path.join(ASSETS, "models/item")
STATE_DIR = os.path.join(ASSETS, "blockstates")
LOOT_DIR = os.path.join(RES, "data/mymahjong/loot_tables/blocks")
RECIPE_DIR = os.path.join(RES, "data/mymahjong/recipes")

BASE_TEX = os.path.join(PROJ, "dev/table_base.png")
BASE_MODEL = os.path.join(PROJ, "dev/table_base_model.json")

WOOD_RGB = (208, 170, 113)
FELT_PX = 92                 # 256 图集里 UV 0..5.75 对应的像素边长
ATLAS = 256
GUI_ROT_X = 19               # 原为 30

# (键, 中文名, 原版贴图, 绒布配色, 合成材料)
STYLES = [
    ("quartz",       "石英",     "quartz_block_side",  (0x6E, 0x8B, 0x8B), "minecraft:quartz_block"),
    ("smooth_stone", "平滑石",   "smooth_stone",       (0x53, 0x66, 0x74), "minecraft:smooth_stone"),
    ("deepslate",    "深板岩",   "polished_deepslate", (0x2C, 0x40, 0x38), "minecraft:polished_deepslate"),
    ("oak",          "橡木",     "oak_planks",         (0x3E, 0x7A, 0x34), "minecraft:oak_planks"),
    ("spruce",       "云杉",     "spruce_planks",      (0x2E, 0x5C, 0x3A), "minecraft:spruce_planks"),
    ("dark_oak",     "深色橡木", "dark_oak_planks",    (0x22, 0x3E, 0x2A), "minecraft:dark_oak_planks"),
    ("cherry",       "樱花木",   "cherry_planks",      (0xB0, 0x78, 0x8C), "minecraft:cherry_planks"),
    ("birch",        "白桦木",   "birch_planks",       (0x7E, 0x9C, 0x6B), "minecraft:birch_planks"),
]


def find_mc_jar():
    cached = os.path.join(os.getenv("GRADLE_USER_HOME", os.path.expanduser("~/.gradle")), "caches/fabric-loom/1.20.6/minecraft-client.jar")
    if os.path.isfile(cached):
        return cached
    for root, _, files in os.walk(os.path.join(PROJ, ".gradle/caches/fabric-loom/minecraftMaven")):
        for f in files:
            if f.endswith(".jar") and "minecraft-merged" in f and "intermediary" not in f:
                return os.path.join(root, f)
    raise FileNotFoundError("找不到 remap 后的 Minecraft jar")


def clamp(v):
    return max(0, min(255, int(round(v))))


def make_felt(color, seed):
    """细密绒布：细噪声 + 斜向织纹，避免死板纯色"""
    rng = random.Random(seed * 7919 + 13)
    img = Image.new("RGBA", (FELT_PX, FELT_PX))
    px = img.load()
    r, g, b = color
    for y in range(FELT_PX):
        for x in range(FELT_PX):
            weave = 2.6 * math.sin((x + y) * math.pi / 3.0)
            weave += 1.3 * math.sin((x - y) * math.pi / 3.0)
            v = weave + rng.gauss(0, 2.0)
            px[x, y] = (clamp(r + v), clamp(g + v), clamp(b + v), 255)
    return img


def texture_file(ref):
    """把 mymahjong:block/xxx 转成磁盘路径，用于自检"""
    ns, _, path = ref.partition(":")
    return os.path.join(PROJ, "src/main/resources/assets", ns, "textures", path + ".png")


def main():
    jar = find_mc_jar()
    print("MC jar:", os.path.basename(jar))
    zf = zipfile.ZipFile(jar)
    base = Image.open(BASE_TEX).convert("RGBA")
    w, h = base.size
    base_model = json.load(open(BASE_MODEL, encoding="utf-8"))

    display = base_model["display"]
    display["gui"]["rotation"] = [GUI_ROT_X, 45, 0]
    write_parent("table", table(), display)
    for i, (key, cn, tex, felt, mat) in enumerate(STYLES):
        name = "mahjong_table_" + key
        rid = "mymahjong:" + name

        # ---- 1. 贴图：256x256，换材质 + 重画绒布 ----
        atlas = base.resize((ATLAS, ATLAS), Image.NEAREST)
        atlas.paste(make_felt(felt, i), (0, 0))
        img = zf.read("assets/minecraft/textures/block/" + tex + ".png")
        material = Image.open(io.BytesIO(img)).convert("RGBA")
        mp = material.load()
        mw, mh = material.size
        ap = atlas.load()
        for y in range(ATLAS):
            for x in range(ATLAS):
                br, bg, bb, ba = base.getpixel((x // 2, y // 2))
                if (br, bg, bb) == WOOD_RGB and ba > 0:
                    ap[x, y] = mp[x % mw, y % mh]
        atlas.save(os.path.join(TEX_DIR, name + ".png"))

        # ---- 2. 方块模型：换贴图 + 调 gui 旋转 ----
        # 注意：textures 里必须写完整路径 mymahjong:block/<name>。
        # 少了 block/ 的话 Minecraft 会去 textures/ 根目录找，导致精灵缺失（紫黑格）。
        model = variant("table", key, "white_concrete" if key == "quartz" else tex)
        with open(os.path.join(MODEL_DIR, name + ".json"), "w", encoding="utf-8") as f:
            json.dump(model, f, ensure_ascii=False, indent=2)
            f.write("\n")

        # ---- 3. 物品模型 ----
        with open(os.path.join(ITEM_DIR, name + ".json"), "w", encoding="utf-8") as f:
            json.dump({"parent": "mymahjong:block/" + name}, f, indent=2)
            f.write("\n")

        # ---- 4. 方块状态 ----
        with open(os.path.join(STATE_DIR, name + ".json"), "w", encoding="utf-8") as f:
            json.dump({"variants": {"": {"model": "mymahjong:block/" + name}}}, f, indent=2)
            f.write("\n")

        # ---- 5. 掉落表 ----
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

        # ---- 6. 合成表：材质方块 x3 + 木栅栏 + 木台阶 ----
        recipe = {
            "type": "minecraft:crafting_shaped",
            "pattern": ["LLL", " | ", " = "],
            "key": {
                "L": {"item": mat},
                "|": {"tag": "minecraft:wooden_fences"},
                "=": {"tag": "minecraft:wooden_slabs"},
            },
            "result": {"id": rid, "count": 1},
        }
        with open(os.path.join(RECIPE_DIR, name + ".json"), "w", encoding="utf-8") as f:
            json.dump(recipe, f, ensure_ascii=False, indent=2)
            f.write("\n")

        print("  %-14s %-10s felt=#%02X%02X%02X  mat=%s" % (name, cn, felt[0], felt[1], felt[2], mat))

    # ---- 自检：模型引用的贴图必须真实存在 ----
    # 曾经漏写 block/ 前缀，引用变成 textures/xxx.png，游戏里就变成紫黑格 missingno
    problems = []
    for key, cn, tex, felt, mat in STYLES:
        name = "mahjong_table_" + key
        ref = "mymahjong:block/" + name
        f = texture_file(ref)
        if not os.path.exists(f):
            problems.append("%s -> %s 不存在" % (ref, f))
        d = json.load(open(os.path.join(MODEL_DIR, name + ".json"), encoding="utf-8"))
        if d["textures"]["felt"] != ref:
            problems.append("%s 模型里的贴图是 %s" % (name, d["textures"]["felt"]))
    if problems:
        raise SystemExit("自检失败:\n  " + "\n  ".join(problems))
    print()
    print("自检通过：%d 个模型的贴图引用都能对应到实际文件" % len(STYLES))

    print()
    print("共生成 %d 种风格，每种 1 贴图 + 5 json" % len(STYLES))


if __name__ == "__main__":
    main()