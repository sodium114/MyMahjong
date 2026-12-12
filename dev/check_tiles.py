#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""牌面贴图数值校验：尺寸、不透明、墨迹边距、两两不重复，外加字符画预览。"""
import hashlib
import os
import sys

from PIL import Image

T = "C:/Users/34345/DeskBox/Files/MaJiang/src/main/resources/assets/mymahjong/textures/item/mahjong_tile"
NAMES = (["m%d" % i for i in range(1, 10)] + ["p%d" % i for i in range(1, 10)] +
         ["s%d" % i for i in range(1, 10)] +
         ["east", "south", "west", "north", "red_dragon", "green_dragon", "white_dragon",
          "m5_red", "p5_red", "s5_red"])


FRAME = (196, 178, 150)


def is_frame(p):
    """装饰细内框及其抗锯齿过渡色：介于象牙白与 FRAME 之间的暖灰"""
    r, g, b = p[:3]
    # 在象牙白 -> FRAME 这条线段附近（暖灰、低饱和）
    return r >= g >= b and (r - b) < 60 and r > 180


def is_ink(p):
    """非底色、非细框的像素：与象牙白差异大"""
    r, g, b = p[:3]
    if is_frame(p):
        return False
    return (255 * 3 - (r + g + b)) > 120 or abs(r - g) > 40 or abs(g - b) > 40


def ink_bbox(im):
    w, h = im.size
    xs, ys, n = [], [], 0
    for y in range(h):
        for x in range(w):
            if is_ink(im.getpixel((x, y))):
                xs.append(x); ys.append(y); n += 1
    return (min(xs), min(ys), max(xs), max(ys), n) if xs else None


def ascii_art(im, cols=24):
    w, h = im.size
    rows = int(cols * h / w / 2)
    out = []
    for r in range(rows):
        line = ""
        for c in range(cols):
            x, y = int((c + .5) * w / cols), int((r + .5) * h / rows)
            p = im.getpixel((x, y))
            if not is_ink(p):
                line += " "
            elif p[0] > p[1] + 40 and p[0] > p[2] + 40:
                line += "R"
            elif p[1] > p[0] + 25 and p[1] > p[2]:
                line += "G"
            elif p[2] > p[0] + 25:
                line += "B"
            else:
                line += "#"
        out.append(line)
    return out


def main():
    errors, hashes = [], {}
    print("%-14s %-9s %-8s %-22s %s" % ("牌", "尺寸", "不透明", "墨迹框 x0,y0-x1,y1", "墨迹px"))
    for n in NAMES:
        im = Image.open(os.path.join(T, "mahjong_tile_%s.png" % n)).convert("RGBA")
        alpha_ok = all(a == 255 for a in im.getchannel("A").getdata())
        bb = ink_bbox(im)
        h = hashlib.md5(im.tobytes()).hexdigest()
        hashes.setdefault(h, []).append(n)
        if im.size != (96, 128):
            errors.append("%s 尺寸 %s" % (n, im.size))
        if not alpha_ok:
            errors.append("%s 存在透明像素" % n)
        if bb is None or bb[4] < 150:
            errors.append("%s 墨迹太少（几乎空白）" % n)
        # 细内框在 7px 处，内容至少离边 11px（框内留 3px 呼吸空间）
        elif bb[0] < 11 or bb[1] < 11 or bb[2] > 96 - 12 or bb[3] > 128 - 12:
            errors.append("%s 内容贴边/越界 bbox=%s" % (n, bb[:4]))
        print("%-14s %-9s %-8s %-22s %s" % (n, "%dx%d" % im.size, "是" if alpha_ok else "否",
                                            "%d,%d-%d,%d" % bb[:4] if bb else "-", bb[4] if bb else 0))
    for h, ns in hashes.items():
        if len(ns) > 1:
            errors.append("重复贴图: %s" % ns)

    show = sys.argv[1:] or ["m1", "m5_red", "p1", "p5", "s1", "s8", "green_dragon", "white_dragon"]
    print()
    for n in show:
        im = Image.open(os.path.join(T, "mahjong_tile_%s.png" % n)).convert("RGBA")
        print("── %s ──" % n)
        for line in ascii_art(im):
            print("  |" + line + "|")
    print()
    print("问题: " + ("无 ✓" if not errors else ""))
    for e in errors:
        print("  ✗ " + e)
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
