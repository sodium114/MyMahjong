#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
麻将牌面贴图生成器。

输出 40 张 PNG，全部 96x128（原 48x64 的 2 倍，3:4 比例不变）：
  34 张标准牌面（1m-9m / 1p-9p / 1s-9s / 东南西北 / 中发白）
  3 张赤牌（m5_red / p5_red / s5_red）
  3 张非牌面（unknown / back / cover，cover 为 128x128）

设计要点：
- 牌面底色用暖象牙白而非纯白，边缘向 cover 的白色侧面过渡。
- 万子用楷体数字 + 红色「萬」字（传统牌面是繁体）。
- 筒子是同心圆环（蓝外圈 / 绿中环 / 红芯），1筒做成花纹大筒。
- 索子是带节的竹条，1索做成带叶的整株竹子。
- 赤五：万子五字变红、筒子全红、索子全红。
- 字牌：风牌黑字，中红、发绿、白用双层青框。
- 全部在 4 倍超采样下绘制再 Lanczos 缩小，避免 96x128 下笔画锯齿。

文件名与原资源一一对应，直接覆盖即可，不需要改任何模型引用
（模型里的 UV 是 0..16 归一化坐标，分辨率无关）。
"""
import math
import os

from PIL import Image, ImageDraw, ImageFilter, ImageFont

PROJ = "C:/Users/34345/DeskBox/Files/MaJiang"
OUT = os.path.join(PROJ, "src/main/resources/assets/mymahjong/textures/item/mahjong_tile")

W, H = 96, 128          # 输出尺寸
SS = 4                  # 超采样倍数
SW, SH = W * SS, H * SS

FONT = ImageFont.truetype("C:/Windows/Fonts/simkai.ttf", 10)

# 配色
IVORY_TOP = (252, 247, 236)
IVORY_BOT = (246, 240, 226)   # 不要太黄，否则和 cover 的白色侧面接缝明显
FRAME = (196, 178, 150)
INK = (34, 30, 28)
RED = (196, 42, 38)
RED_HI = (230, 92, 82)
GREEN = (46, 122, 62)
GREEN_HI = (92, 168, 96)
GREEN_DK = (28, 84, 42)
BLUE = (36, 78, 156)
BLUE_HI = (78, 122, 196)


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(len(a)))


def base():
    """象牙白渐变底 + 细内框，四角不透明（模型是不透明四边形）"""
    img = Image.new("RGBA", (SW, SH), (0, 0, 0, 255))
    px = img.load()
    for y in range(SH):
        c = lerp(IVORY_TOP, IVORY_BOT, y / (SH - 1))
        for x in range(SW):
            px[x, y] = c + (255,)
    d = ImageDraw.Draw(img)
    m = 7 * SS
    d.rounded_rectangle([m, m, SW - 1 - m, SH - 1 - m], radius=6 * SS,
                        outline=FRAME + (255,), width=SS)
    return img


def glyph(ch, size, color, stroke=0):
    """把单个字渲染成恰好包住字形的透明图，带轻微描边让小尺寸仍清晰"""
    f = FONT.font_variant(size=size)
    # getbbox 不含描边，画布留足描边余量
    box = f.getbbox(ch, stroke_width=stroke)
    pad = stroke + 2
    g = Image.new("RGBA", (box[2] - box[0] + pad * 2, box[3] - box[1] + pad * 2), (0, 0, 0, 0))
    ImageDraw.Draw(g).text((pad - box[0], pad - box[1]), ch, font=f, fill=color + (255,),
                           stroke_width=stroke, stroke_fill=color + (255,))
    bb = g.getbbox()
    return g.crop(bb)


def paste_center(dst, im, cx, cy):
    dst.alpha_composite(im, (int(cx - im.width / 2), int(cy - im.height / 2)))


def text_at(dst, ch, cx, cy, size, color, stroke=0):
    paste_center(dst, glyph(ch, int(size), color, int(stroke)), cx, cy)


# ---------------------------------------------------------------- 万子

def man(n, red=False):
    img = base()
    num_color = RED if (red and n == 5) else INK
    # 数字在上、萬字在下，字号按牌面高度取
    text_at(img, "一二三四五六七八九"[n - 1], SW / 2, SH * 0.32, 178, num_color, stroke=3)
    text_at(img, "萬", SW / 2, SH * 0.70, 200, RED, stroke=3)
    return img


# ---------------------------------------------------------------- 筒子

def circle(layer, cx, cy, r, fill):
    ImageDraw.Draw(layer).ellipse([cx - r, cy - r, cx + r, cy + r], fill=fill + (255,))


def pip(dst, cx, cy, r, color):
    """一个筒：色环套白环，中心留白点"""
    circle(dst, cx, cy, r, color)
    circle(dst, cx, cy, r * 0.62, IVORY_TOP)
    circle(dst, cx, cy, r * 0.40, color)
    circle(dst, cx, cy, r * 0.13, IVORY_TOP)


def pin_one(dst, cx, cy, r):
    """1筒：大花筒，蓝-绿-红三层环"""
    circle(dst, cx, cy, r, BLUE)
    circle(dst, cx, cy, r * 0.82, IVORY_TOP)
    circle(dst, cx, cy, r * 0.70, GREEN)
    # 绿环上的一圈小白点
    for i in range(8):
        a = math.radians(i * 45 + 22.5)
        circle(dst, cx + math.cos(a) * r * 0.56, cy + math.sin(a) * r * 0.56, r * 0.055, IVORY_TOP)
    circle(dst, cx, cy, r * 0.42, IVORY_TOP)
    circle(dst, cx, cy, r * 0.30, RED)
    circle(dst, cx, cy, r * 0.16, IVORY_TOP)
    circle(dst, cx, cy, r * 0.07, RED)


def pin(n, red=False):
    img = base()
    # 传统配色：蓝 / 绿 / 红 轮换，5筒中间一颗红
    colors = [BLUE, GREEN, RED]
    if n == 1:
        pin_one(img, SW / 2, SH / 2, 138)
        return img
    layouts = {
        2: [(0.50, 0.30), (0.50, 0.70)],
        3: [(0.50, 0.24), (0.50, 0.50), (0.50, 0.76)],
        4: [(0.32, 0.32), (0.68, 0.32), (0.32, 0.68), (0.68, 0.68)],
        5: [(0.30, 0.26), (0.70, 0.26), (0.50, 0.50), (0.30, 0.74), (0.70, 0.74)],
        6: [(0.32, 0.24), (0.68, 0.24), (0.32, 0.50), (0.68, 0.50), (0.32, 0.76), (0.68, 0.76)],
        7: [(0.50, 0.20), (0.28, 0.40), (0.72, 0.40), (0.28, 0.62), (0.72, 0.62), (0.28, 0.83), (0.72, 0.83)],
        8: [(0.32, 0.20), (0.68, 0.20), (0.32, 0.40), (0.68, 0.40),
            (0.32, 0.60), (0.68, 0.60), (0.32, 0.80), (0.68, 0.80)],
        9: [(0.26, 0.22), (0.50, 0.22), (0.74, 0.22),
            (0.26, 0.50), (0.50, 0.50), (0.74, 0.50),
            (0.26, 0.78), (0.50, 0.78), (0.74, 0.78)],
    }
    r = {2: 62, 3: 52, 4: 56, 5: 48, 6: 46, 7: 40, 8: 38, 9: 40}[n]
    for i, (fx, fy) in enumerate(layouts[n]):
        c = RED if red else (RED if (n == 5 and i == 2) else colors[i % 3])
        pip(img, fx * SW, fy * SH, r, c)
    return img


# ---------------------------------------------------------------- 索子

def stick_image(length, width, color, hi, dk):
    """一根竹条：圆头、中段一条浅色高光、正中一个竹节"""
    im = Image.new("RGBA", (width, length), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([0, 0, width - 1, length - 1], radius=width // 2, fill=color + (255,))
    # 高光条
    hw = max(2, width // 5)
    d.rounded_rectangle([width * 0.22, width * 0.5, width * 0.22 + hw, length - width * 0.5],
                        radius=hw // 2, fill=hi + (255,))
    # 竹节
    mid = length // 2
    band = max(3, width // 6)
    d.rectangle([1, mid - band // 2, width - 2, mid + band // 2], fill=dk + (255,))
    d.ellipse([width * 0.15, mid - width * 0.34, width * 0.85, mid + width * 0.34], outline=dk + (255,), width=2)
    return im


def draw_stick(dst, cx, cy, length, width, angle, color, hi, dk):
    im = stick_image(int(length), int(width), color, hi, dk)
    if angle:
        im = im.rotate(angle, expand=True, resample=Image.BICUBIC)
    paste_center(dst, im, cx, cy)


def bamboo_one(dst):
    """1索：一株竹子。主干三节，两侧各一片叶，节处点红"""
    draw_stick(dst, SW / 2, SH * 0.55, 300, 46, 0, GREEN, GREEN_HI, GREEN_DK)
    # 节上的红点
    for fy in (0.42, 0.55, 0.68):
        circle(dst, SW / 2, fy * SH, 9, RED)
    # 叶子：细长椭圆，左右对称
    for side, ang in ((-1, 50), (1, -50)):
        leaf = Image.new("RGBA", (116, 38), (0, 0, 0, 0))
        ImageDraw.Draw(leaf).ellipse([0, 0, 115, 37], fill=GREEN + (255,))
        ImageDraw.Draw(leaf).ellipse([8, 6, 107, 20], fill=GREEN_HI + (255,))
        leaf = leaf.rotate(ang, expand=True, resample=Image.BICUBIC)
        paste_center(dst, leaf, SW / 2 + side * 82, SH * 0.32)


def sou(n, red=False):
    img = base()
    if n == 1 and not red:
        bamboo_one(img)
        return img
    c = (RED, RED_HI, (140, 28, 24)) if red else (GREEN, GREEN_HI, GREEN_DK)
    rc = (RED, RED_HI, (140, 28, 24))   # 点缀用的红色竹条

    def s(fx, fy, length, width, angle, col):
        draw_stick(img, fx * SW, fy * SH, length, width, angle, *col)

    if n == 2:
        s(0.50, 0.32, 150, 40, 0, c)
        s(0.50, 0.68, 150, 40, 0, c)
    elif n == 3:
        s(0.50, 0.24, 130, 36, 0, c)
        s(0.30, 0.66, 150, 36, 0, c)
        s(0.70, 0.66, 150, 36, 0, c)
    elif n == 4:
        for fx, fy in ((0.30, 0.30), (0.70, 0.30), (0.30, 0.70), (0.70, 0.70)):
            s(fx, fy, 150, 36, 0, c)
    elif n == 5:
        for fx, fy in ((0.28, 0.26), (0.72, 0.26), (0.28, 0.74), (0.72, 0.74)):
            s(fx, fy, 130, 32, 0, c)
        s(0.50, 0.50, 150, 34, 0, rc)          # 正中一根红
    elif n == 6:
        for row in (0.26, 0.50, 0.74):
            for fx in (0.32, 0.68):
                s(fx, row, 120, 30, 0, c)
    elif n == 7:
        s(0.50, 0.21, 90, 26, 0, rc)           # 顶部一根短红
        # 7 索传统是上 1 下 6：顶部一根红，下面两排各 3 根
        for row in (0.49, 0.77):
            for fx in (0.26, 0.50, 0.74):
                s(fx, row, 110, 26, 0, c)
    elif n == 8:
        # 上排四根斜放成「W」，下排四根竖直
        for i, fx in enumerate((0.23, 0.41, 0.59, 0.77)):
            s(fx, 0.31, 118, 26, 28 if i % 2 == 0 else -28, c)
        for fx in (0.23, 0.41, 0.59, 0.77):
            s(fx, 0.72, 116, 26, 0, c)
    elif n == 9:
        for row in (0.22, 0.50, 0.78):
            for i, fx in enumerate((0.26, 0.50, 0.74)):
                s(fx, row, 110, 26, 0, rc if i == 1 else c)   # 中间一列红
    return img


# ---------------------------------------------------------------- 字牌

def honor(ch, color, frame=False):
    img = base()
    if frame:
        # 白：双层方框，不写字
        d = ImageDraw.Draw(img)
        for inset, width in ((0.20, 5 * SS), (0.30, 4 * SS)):
            x0, y0 = SW * inset, SH * (inset + 0.02)
            x1, y1 = SW * (1 - inset), SH * (1 - inset + 0.0)
            d.rounded_rectangle([x0, y0, x1, y1], radius=8 * SS, outline=color + (255,), width=width)
        return img
    text_at(img, ch, SW / 2, SH / 2, 300, color, stroke=4)
    return img


# ---------------------------------------------------------------- 非牌面

def unknown():
    """背面朝上、尚未翻开的牌：与牌背同色，居中一个问号"""
    img = Image.new("RGBA", (SW, SH), GREEN + (255,))
    text_at(img, "?", SW / 2, SH / 2, 220, IVORY_TOP, stroke=4)
    return img


def back():
    """牌背：与 cover 侧面同色的底，加回纹边框"""
    img = Image.new("RGBA", (SW, SH), GREEN + (255,))
    d = ImageDraw.Draw(img)
    for inset in (0.06, 0.13):
        d.rectangle([SW * inset, SH * inset, SW * (1 - inset), SH * (1 - inset)],
                    outline=(236, 255, 214, 255), width=2 * SS)
    # 中央一朵四瓣
    cx, cy, r = SW / 2, SH / 2, 46
    for ang in (0, 90, 180, 270):
        petal = Image.new("RGBA", (90, 150), (0, 0, 0, 0))
        ImageDraw.Draw(petal).ellipse([10, 0, 80, 110], fill=(236, 255, 214, 255))
        petal = petal.rotate(ang, expand=True, resample=Image.BICUBIC)
        paste_center(img, petal, cx, cy)
    circle(img, cx, cy, 22, GREEN)
    return img


def cover():
    """牌的侧面与顶面，128x128。顶面留白、侧面绿色，与牌背一致"""
    S = 128 * SS
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    px = img.load()
    # 顶面（上半）象牙白，侧面（下半）竹绿
    for y in range(S):
        c = lerp(IVORY_TOP, IVORY_BOT, y / (S / 2)) if y < S / 2 else GREEN
        for x in range(S):
            px[x, y] = c + (255,)
    d = ImageDraw.Draw(img)
    d.line([(0, S / 2), (S, S / 2)], fill=GREEN_DK + (255,), width=2 * SS)
    return img


def finish(img, size):
    """4 倍超采样缩小到目标尺寸"""
    return img.resize(size, Image.LANCZOS)


def main():
    tiles = {}
    for n in range(1, 10):
        tiles["m%d" % n] = man(n)
        tiles["p%d" % n] = pin(n)
        tiles["s%d" % n] = sou(n)
    tiles["m5_red"] = man(5, red=True)
    tiles["p5_red"] = pin(5, red=True)
    tiles["s5_red"] = sou(5, red=True)
    tiles["east"] = honor("東", INK)
    tiles["south"] = honor("南", INK)
    tiles["west"] = honor("西", INK)
    tiles["north"] = honor("北", INK)
    tiles["red_dragon"] = honor("中", RED)
    tiles["green_dragon"] = honor("發", GREEN)
    tiles["white_dragon"] = honor("", BLUE, frame=True)

    # 注意：cover / back / unknown 不在这里重画。
    # cover 是 64x64 的 UV 图集，牌的侧面和顶面按 mahjong_tile_base.json 里的
    # 固定 UV 区块取样，重画会让侧面错位；back / unknown 是牌背，用户只要求牌面。
    os.makedirs(OUT, exist_ok=True)
    for name, img in tiles.items():
        finish(img, (W, H)).save(os.path.join(OUT, "mahjong_tile_%s.png" % name))
    print("已生成 %d 张牌面（%dx%d）" % (len(tiles), W, H))


if __name__ == "__main__":
    main()
