#!/usr/bin/env bash
# 安全安装麻将模组到 BakaXL 实例。
#
# 为什么需要这个：直接 `cp` 覆盖正在被 JVM 读的 jar，会「截断 + 重写」同一个文件。
# 游戏持有句柄时读到的是写了一半的内容，表现为
#   java.util.zip.ZipException: invalid stored block lengths
# 然后 LibGui 的贴图直读拿到空图，画成紫黑格 —— 看起来像「贴图损坏」。
#
# 这里改成：先拷成临时文件，再用 mv 原子替换。
# 若目标 jar 被占用，mv 会失败并报 Device or resource busy，
# 此时旧 jar 完好无损，脚本明确报错而不是静默损坏。
set -u

SRC="C:/Users/34345/DeskBox/Files/MaJiang/build/libs/mymahjong-mc1.20.6-0.5.1.jar"
MODS="D:/BakaXL/instances/mahjon/.minecraft/mods"
TGT="$MODS/$(basename "$SRC")"
TMP="$MODS/.install_tmp.jar"

[ -f "$SRC" ] || { echo "[错误] 找不到构建产物: $SRC"; exit 1; }
[ -d "$MODS" ] || { echo "[错误] 找不到 mods 目录: $MODS"; exit 1; }

# 1. 先写到临时文件（临时文件不会被游戏占用）
rm -f "$TMP"
cp "$SRC" "$TMP" || { echo "[错误] 复制到临时文件失败"; exit 1; }

# 2. 原子替换；失败说明游戏正持有该 jar
if mv -f "$TMP" "$TGT" 2>/dev/null; then
    echo "[安装成功] $(basename "$TGT")"
    sha256sum "$SRC" "$TGT" | awk '{print "  " substr($1,1,32) "  " $NF}'
else
    rm -f "$TMP"
    echo "[安装中止] 目标 jar 正被占用 —— 游戏还开着。"
    echo "           请完全退出 Minecraft（不是退回主菜单）后重新运行本脚本。"
    echo "           旧 jar 未被改动，也未损坏。"
    exit 1
fi

# 3. 清掉改名前后的旧 jar。两个一起放在 mods 里会重复载入同一个模组，
#    游戏会因重复的 mod id 直接起不来。
shopt -s nullglob
for old in "$MODS"/mahjongcraft-*.jar "$MODS"/mymahjong-*.jar; do
    [ "$old" = "$TGT" ] && continue
    if rm -f "$old" 2>/dev/null; then
        echo "[清理] 移除旧版本 $(basename "$old")"
    else
        echo "[警告] 无法移除旧版本 $(basename "$old")，请手动删除，否则会重复载入"
    fi
done