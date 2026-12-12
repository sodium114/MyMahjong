#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
把模組改名：

    doublemoon.mahjongcraft -> sodium.mymahjong
    MahjongCraft*           -> MyMahjong*
    mahjongcraft            -> mymahjong   （MOD_ID、資源命名空間、語言鍵、檔名）
    doublemoon              -> sodium

**不動的地方**：
  * LICENSE —— MIT 要求保留原作者的版權聲明，這行不能刪
  * _old_majiang_20261024/ —— 上游原始碼快照，保留作為來源證明
  * build/ .gradle/ local-maven/ gradle/ —— 建置產物與外部依賴
  * dev/ref/ —— 從 mahjongo.com 抓下來的參考資料，與本模組無關
"""
import os
import re
import shutil

PROJ = "C:/Users/34345/DeskBox/Files/MaJiang"

SKIP_DIR_NAMES = {"build", ".gradle", "local-maven", "gradle", "_old_majiang_20261024",
                  ".git", "ref", "__pycache__"}
SKIP_FILES = {"LICENSE"}

TEXT_EXT = {".kt", ".kts", ".json", ".properties", ".py", ".sh", ".bat", ".md", ".mcmeta", ".yml", ".yaml"}

# 順序重要：長的先換，否則 MahjongCraft 會先被吃掉
REPLACEMENTS = [
    ("doublemoon.mahjongcraft", "sodium.mymahjong"),
    ("MahjongCraftClient", "MyMahjongClient"),
    ("MahjongCraftHud", "MyMahjongHud"),
    ("MahjongCraft", "MyMahjong"),
    ("mahjongcraft", "mymahjong"),
    ("doublemoon", "sodium"),
]

DIR_MOVES = [
    ("src/main/kotlin/doublemoon/mahjongcraft", "src/main/kotlin/sodium/mymahjong"),
    ("src/test/kotlin/doublemoon/mahjongcraft", "src/test/kotlin/sodium/mymahjong"),
    ("src/main/resources/assets/mahjongcraft", "src/main/resources/assets/mymahjong"),
    ("src/main/resources/data/mahjongcraft", "src/main/resources/data/mymahjong"),
]

changed = []
renamed = []


def walk_files(root):
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames[:] = [d for d in dirnames if d not in SKIP_DIR_NAMES]
        for fn in filenames:
            yield os.path.join(dirpath, fn)


def rename_text(path):
    try:
        with open(path, encoding="utf-8") as f:
            src = f.read()
    except (UnicodeDecodeError, OSError):
        return
    out = src
    for old, new in REPLACEMENTS:
        out = out.replace(old, new)
    if out != src:
        with open(path, "w", encoding="utf-8") as f:
            f.write(out)
        changed.append(os.path.relpath(path, PROJ))


def main():
    # 1. 搬移套件與資源目錄
    for src, dst in DIR_MOVES:
        s, d = os.path.join(PROJ, src), os.path.join(PROJ, dst)
        if not os.path.isdir(s):
            continue
        os.makedirs(os.path.dirname(d), exist_ok=True)
        if os.path.isdir(d):
            shutil.rmtree(d)
        shutil.move(s, d)
        renamed.append("%s -> %s" % (src, dst))

    # 2. 清掉空的 doublemoon 目錄
    for root in ("src/main/kotlin", "src/test/kotlin"):
        p = os.path.join(PROJ, root, "doublemoon")
        if os.path.isdir(p) and not os.listdir(p):
            os.rmdir(p)

    # 3. 改檔名
    for path in list(walk_files(os.path.join(PROJ, "src"))) + list(walk_files(os.path.join(PROJ, "dev"))):
        base = os.path.basename(path)
        new_base = base
        for old, new in REPLACEMENTS:
            new_base = new_base.replace(old, new)
        if new_base != base:
            new_path = os.path.join(os.path.dirname(path), new_base)
            os.rename(path, new_path)
            renamed.append("%s -> %s" % (base, new_base))

    # 4. 改內容（src 與專案根目錄的腳本）
    roots = [os.path.join(PROJ, "src")]
    for fn in os.listdir(PROJ):
        p = os.path.join(PROJ, fn)
        if os.path.isfile(p) and os.path.splitext(fn)[1] in TEXT_EXT and fn not in SKIP_FILES:
            roots.append(p)
    for r in roots:
        if os.path.isfile(r):
            rename_text(r)
        else:
            for path in walk_files(r):
                if os.path.splitext(path)[1] in TEXT_EXT and os.path.basename(path) not in SKIP_FILES:
                    rename_text(path)

    print("  搬移/改名 %d 項" % len(renamed))
    for r in renamed:
        print("    " + r)
    print("  改寫內容 %d 個檔案" % len(changed))


if __name__ == "__main__":
    main()