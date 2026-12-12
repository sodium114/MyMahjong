#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
抓取 mahjongo.com 的规则页面，转成纯文本存档。

用途：实作各地区麻将玩法时的规则参考。
内容版权属 Smiling Face, Inc.，这里只作为本机研究用的离线副本，不对外散布。
"""
import html
import os
import re
import urllib.request
from html.parser import HTMLParser

PROJ = "C:/Users/34345/DeskBox/Files/MaJiang"
OUT = os.path.join(PROJ, "dev/ref/mahjongo")
BASE = "https://mahjongo.com"

PAGES = [
    ("index", "/zh"),
    ("american", "/zh/american"),
    ("chinese", "/zh/chinese"),
    ("hongkong", "/zh/hongkong"),
    ("riichi", "/zh/riichi"),
    ("sichuan", "/zh/sichuan"),
    ("taiwan", "/zh/taiwan"),
]

SKIP = {"script", "style", "noscript", "svg", "head"}


class Text(HTMLParser):
    """粗略抽取正文：丢掉 script/style，标题与段落之间补换行"""

    def __init__(self):
        super().__init__()
        self.out = []
        self.skip = 0

    def handle_starttag(self, tag, attrs):
        if tag in SKIP:
            self.skip += 1
        elif tag in ("p", "div", "br", "li", "tr", "section", "article"):
            self.out.append("\n")
        elif tag in ("h1", "h2", "h3", "h4"):
            self.out.append("\n\n" + "#" * int(tag[1]) + " ")

    def handle_endtag(self, tag):
        if tag in SKIP and self.skip:
            self.skip -= 1
        elif tag in ("h1", "h2", "h3", "h4", "p", "li"):
            self.out.append("\n")

    def handle_data(self, data):
        if not self.skip:
            self.out.append(data)


def fetch(path):
    req = urllib.request.Request(BASE + path, headers={"User-Agent": "Mozilla/5.0"})
    with urllib.request.urlopen(req, timeout=45) as r:
        return r.read().decode("utf-8", errors="replace")


def to_text(page):
    p = Text()
    p.feed(page)
    s = html.unescape("".join(p.out))
    s = re.sub(r"[ \t\u00a0]+", " ", s)
    s = re.sub(r"\n{3,}", "\n\n", s)
    # 併掉只剩單字的空行
    lines = [ln.strip() for ln in s.split("\n")]
    lines = [ln for ln in lines if ln and ln != "-"]
    return "\n".join(lines)


def main():
    os.makedirs(OUT, exist_ok=True)
    for name, path in PAGES:
        try:
            page = fetch(path)
        except Exception as e:
            print("  [失败] %-10s %s" % (name, e))
            continue
        txt = to_text(page)
        title = ""
        m = re.search(r"<title>(.*?)</title>", page, re.S)
        if m:
            title = html.unescape(m.group(1)).strip()
        with open(os.path.join(OUT, name + ".md"), "w", encoding="utf-8") as f:
            f.write("# %s\n\n" % title)
            f.write("来源: %s%s\n\n---\n\n" % (BASE, path))
            f.write(txt)
        print("  %-10s %-34s %6d 字" % (name, title[:32], len(txt)))

    # 順便看看有沒有 sitemap 可以列出全站
    for cand in ("/sitemap.xml", "/robots.txt"):
        try:
            raw = fetch(cand)
        except Exception:
            continue
        with open(os.path.join(OUT, "_" + cand.strip("/").replace(".", "_") + ".txt"), "w",
                  encoding="utf-8") as f:
            f.write(raw)
        print("  [附加] %s  %d bytes" % (cand, len(raw)))


if __name__ == "__main__":
    main()