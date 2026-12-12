#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
把 mahjongo.com 抓下来的牌图转成模组用的牌面贴图。

源图是「立体牌」渲染，236x350：
    y   0-  8  透明（圆角）
    y   8- 20  牌身上沿（一条绿色带）
    y  20- 48  顶面过渡/高光
    y  48-345  牌面
    y 345-350  底部圆角

所以裁掉牌身只取牌面：CROP = (7, 48, 230, 345) → 223x297
223/297 = 0.7508，和 192/256 = 0.75 几乎一致 → 缩放零变形。

输出 192x256（原 96x128 的 2 倍，清晰度更高），RGBA 全不透明
（裁切后已无透明像素，避免模型面出现镂空）。
"""
import os
import shutil
from PIL import Image

PROJ = "C:/Users/34345/DeskBox/Files/MaJiang"
SRC = os.path.join(PROJ, "dev/ref/mahjongo/tiles/riichi")
DST = os.path.join(PROJ, "src/main/resources/assets/mymahjong/textures/item/mahjong_tile")
BAK = os.path.join(PROJ, "dev/tile_textures_generated")   # 备份先前自制的牌面

CROP = (7, 48, 230, 345)
OUT_SIZE = (192, 256)

# 目标贴图名 -> 源牌码
PAIRS = []
for i in range(1, 10):
    PAIRS += [("m%d" % i, "%dm" % i), ("s%d" % i, "%ds" % i), ("p%d" % i, "%dp" % i)]
PAIRS += [
    ("m5_red", "0m"), ("s5_red", "0s"), ("p5_red", "0p"),
    ("east", "1z"), ("south", "2z"), ("west", "3z"), ("north", "4z"),
    ("white_dragon", "5z"), ("green_dragon", "6z"), ("red_dragon", "7z"),
]


def main():
    # 1. 先备份现有牌面（自制的那套），方便回滚
    os.makedirs(BAK, exist_ok=True)
    n = 0
    for name, _ in PAIRS:
        f = os.path.join(DST, "mahjong_tile_%s.png" % name)
        if os.path.exists(f):
            shutil.copy2(f, os.path.join(BAK, os.path.basename(f)))
            n += 1
    print("  已备份现有牌面 %d 张 -> %s" % (n, os.path.relpath(BAK, PROJ)))

    # 2. 转换
    print()
    dst_w, dst_h = OUT_SIZE
    ok = 0
    for name, code in PAIRS:
        src = os.path.join(SRC, code + ".png")
        if not os.path.exists(src):
            print("  [缺源图] %-14s <- %s" % (name, code))
            continue
        im = Image.open(src).convert("RGBA").crop(CROP)
        # 裁切後若還有殘留透明（理論上不該有），用該圖主要底色補滿
        if im.getchannel("A").getextrema()[0] < 255:
            op = [p for p in im.getdata() if p[3] > 200]
            bg = tuple(sorted(c[i] for c in op for i in range(3))[len(op) * 3 // 2] for i in range(3))
            flat = Image.new("RGBA", im.size, bg + (255,))
            flat.alpha_composite(im)
            im = flat
        im = im.resize(OUT_SIZE, Image.LANCZOS)
        im.convert("RGBA").save(os.path.join(DST, "mahjong_tile_%s.png" % name))
        ok += 1
    print("  已转换 %d 张 -> %dx%d" % (ok, dst_w, dst_h))


if __name__ == "__main__":
    main()