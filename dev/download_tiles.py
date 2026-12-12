#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
下载 mahjongo.com 的麻将牌图。

路径规律从站内 tools 页的 JS 逆出来（chunk 3677）：
    <CDN>/images/tools/<gametype>/<code>.png
      gametype : riichi / chinese / american ...
      code     : <num><suit>，num 1-9（0 表示赤五），suit m=万 s=索 p=筒 z=字 f=花
      CDN      : https://png.mahjongo.com

需经由代理（png.mahjongo.com 在 Vercel，本机直连不可达）。
"""
import os
import urllib.request

PROXY = "http://127.0.0.1:7897"
CDN = "https://png.mahjongo.com/images/tools"
OUT = "C:/Users/34345/DeskBox/Files/MaJiang/dev/ref/mahjongo/tiles"

# 各玩法的牌组（对岸站内 JS 里的牌集字串）
SETS = {
    "riichi": ([f"{n}m" for n in range(1, 10)] + [f"{n}s" for n in range(1, 10)] +
               [f"{n}p" for n in range(1, 10)] + [f"{n}z" for n in range(1, 8)] +
               ["0m", "0s", "0p"]),
    "chinese": ([f"{n}m" for n in range(1, 10)] + [f"{n}s" for n in range(1, 10)] +
                [f"{n}p" for n in range(1, 10)] + ["0z"] + [f"{n}z" for n in range(1, 8)] +
                [f"{n}f" for n in range(1, 9)]),
    "american": ([f"{n}m" for n in range(1, 10)] + [f"{n}s" for n in range(1, 10)] +
                 [f"{n}p" for n in range(1, 10)] + ["0z"] + [f"{n}z" for n in range(1, 8)] +
                 [f"{n}f" for n in range(1, 9)]),
}

opener = urllib.request.build_opener(
    urllib.request.ProxyHandler({"http": PROXY, "https": PROXY}))


def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    with opener.open(req, timeout=30) as r:
        return r.read()


def main():
    for gametype, codes in SETS.items():
        d = os.path.join(OUT, gametype)
        os.makedirs(d, exist_ok=True)
        ok = fail = 0
        for c in codes:
            try:
                data = get(f"{CDN}/{gametype}/{c}.png")
            except Exception:
                fail += 1
                continue
            with open(os.path.join(d, c + ".png"), "wb") as f:
                f.write(data)
            ok += 1
        print("  %-10s 成功 %2d / 失败 %d" % (gametype, ok, fail))


if __name__ == "__main__":
    main()