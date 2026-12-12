#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
麻將牌的牌背與側面貼圖生成器。

原本這兩張是平塗的亮綠（back #9CFF69、cover 側面 #D9FFC6），倒扣的牌牆整片
糊在一起，看起來很簡陋。這裡重畫：

  * 顏色加深：牌背 #336F3B、側面 #468A4E（原本是接近螢光的淺綠）
  * 織紋：沿用桌布絨面那套斜向織紋 + 高斯噪點，手法一致
  * 牌背加一道內嵌細框，遠看有「做工」而不是一片色塊

UV 分區完全照舊（見 mahjong_tile_base.json），只有像素內容換掉：
  cover 64x64 -> 128x128，1 UV = 8px
    背面 south (3,0)-(6,4)   側面 east (0,4)-(2,8) / west (2,4)-(4,8)
    頂面 up   (4,4)-(7,6)    底面 down (6,0)-(9,2)
"""
import math
import os
import random
import shutil

from PIL import Image

PROJ = os.path.dirname(os.path.abspath(__file__))
TEX = os.path.join(PROJ, "src/main/resources/assets/mymahjong/textures/item/mahjong_tile")
BAK = os.path.join(PROJ, "dev/tile_backs_original")

# 牌背與側面的底色
BACK_RGB = (0x33, 0x6F, 0x3B)     # 牌背：深竹綠（原本 #9CFF69 太淺）
SIDE_RGB = (0x46, 0x8A, 0x4E)     # 側面：略亮一階，邊緣才有立體感

COVER_PX = 128                     # 放大一倍，側面才夠細緻
BACK_PX = (96, 128)

# cover 的 UV 分區（單位 UV，1 UV = COVER_PX/16 px）
COVER_REGIONS = {
    "south_back": (3, 0, 6, 4),    # 牌的背面
    "east": (0, 4, 2, 8),          # 側面
    "west": (2, 4, 4, 8),
    "up": (4, 4, 7, 6),            # 頂面
    "down": (6, 0, 9, 2),          # 底面
}
SIDE_REGIONS = ("east", "west", "up", "down")


def clamp(v):
    return max(0, min(255, int(round(v))))


def weave_at(x, y, rng, amp=2.6, amp2=1.3, sigma=2.0):
    """和桌布絨面同一套織紋：兩組斜向正弦 + 高斯噪點"""
    v = amp * math.sin((x + y) * math.pi / 3.0)
    v += amp2 * math.sin((x - y) * math.pi / 3.0)
    return v + rng.gauss(0, sigma)


def fill_rect(img, box, color, seed, border=None):
    """把 [box] 這塊填成帶織紋的底色；border 給了就在內側畫一圈細框"""
    px = img.load()
    x0, y0, x1, y1 = box
    rng = random.Random(seed)
    r, g, b = color
    for y in range(y0, y1):
        for x in range(x0, x1):
            v = weave_at(x, y, rng)
            px[x, y] = (clamp(r + v), clamp(g + v), clamp(b + v), 255)
    if border is not None:
        bx0, by0, bx1, by1 = border
        br, bg, bb = border[4] if len(border) > 4 else color
        for y in range(y0 + by0, y0 + by1):
            for x in range(x0 + bx0, x0 + bx1):
                if x in (x0 + bx0, x0 + bx1 - 1) or y in (y0 + by0, y0 + by1 - 1):
                    v = rng.gauss(0, 1.5)
                    px[x, y] = (clamp(br + v), clamp(bg + v), clamp(bb + v), 255)


def build_back():
    """牌背：深綠織紋 + 內嵌細框"""
    w, h = BACK_PX
    img = Image.new("RGBA", (w, h))
    fill_rect(img, (0, 0, w, h), BACK_RGB, seed=20261026)

    # 內嵌細框：比自己亮一階，做出牌背的邊
    px = img.load()
    rng = random.Random(5150)
    r, g, b = BACK_RGB
    hi = (clamp(r * 1.35), clamp(g * 1.28), clamp(b * 1.35))
    inset = 7
    for y in range(inset, h - inset):
        for x in range(inset, w - inset):
            if x in (inset, w - inset - 1) or y in (inset, h - inset - 1):
                v = rng.gauss(0, 1.8)
                px[x, y] = (clamp(hi[0] + v), clamp(hi[1] + v), clamp(hi[2] + v), 255)
    return img


def build_cover():
    """牌的側面與背面。只有模型用到的分區有內容，其餘保持透明"""
    img = Image.new("RGBA", (COVER_PX, COVER_PX), (0, 0, 0, 0))
    unit = COVER_PX / 16.0
    for name, (u1, v1, u2, v2) in COVER_REGIONS.items():
        box = (int(u1 * unit), int(v1 * unit), int(u2 * unit), int(v2 * unit))
        if name == "south_back":
            # 牌的背面：底色 + 內嵌框（框比底色亮一階）
            r, g, b = BACK_RGB
            hi = (clamp(r * 1.30), clamp(g * 1.24), clamp(b * 1.30))
            bx0, by0, bx1, by1 = box
            fill_rect(img, box, BACK_RGB, seed=3120)
            px = img.load()
            rng = random.Random(9412)
            inset = 5
            for y in range(by0 + inset, by1 - inset):
                for x in range(bx0 + inset, bx1 - inset):
                    if x in (bx0 + inset, bx1 - inset - 1) or y in (by0 + inset, by1 - inset - 1):
                        v = rng.gauss(0, 1.6)
                        px[x, y] = (clamp(hi[0] + v), clamp(hi[1] + v), clamp(hi[2] + v), 255)
        else:
            fill_rect(img, box, SIDE_RGB, seed=abs(hash(name)) % 9973)
    return img


def main():
    os.makedirs(BAK, exist_ok=True)
    for fn in ("mahjong_tile_back.png", "mahjong_tile_cover.png"):
        src = os.path.join(TEX, fn)
        if os.path.exists(src):
            shutil.copy2(src, os.path.join(BAK, fn))
    print("  已備份原圖 -> %s" % os.path.relpath(BAK, PROJ))

    back = build_back()
    back.save(os.path.join(TEX, "mahjong_tile_back.png"))
    print("  back  %s  底色 #%02X%02X%02X" % (back.size, *BACK_RGB))

    cover = build_cover()
    cover.save(os.path.join(TEX, "mahjong_tile_cover.png"))
    print("  cover %s  背面 #%02X%02X%02X / 側面 #%02X%02X%02X" % (cover.size, *BACK_RGB, *SIDE_RGB))
    print("  (UV 分區與原圖一致，模型不用改)")


if __name__ == "__main__":
    main()