# My Mahjong · 我的麻将

一个 Fabric 的《我的世界》麻将模组。在自己的世界里摆一张麻将桌、约上朋友坐下来打牌。

## 玩法

| 模式 | 规则 |
|---|---|
| **立直麻将** | 日本规则，含立直、宝牌、役种 |
| **四川麻将** | 血战到底：换三张、定缺、不能吃牌；一家和牌后牌局继续，三家胡牌或牌墙摸完才结束 |

对着麻将桌按右键 → 先在**模式选择页**选玩法 → 进等待室（可选人、准备、加机器人）→ 开始。

## 内容

- **麻将桌**：8 种材质风格（石英、平滑石、深板岩、橡木、云杉、深色橡木、樱花木、白桦木）
- **麻将凳**：与桌子同款成套的 8 种材质
- **牌面**：37 张（万/筒/索 1-9、赤五、东南西北中发白）
- **创造模式物品栏**：「我的麻将」分组，含全部牌面、点棒、桌椅，方便调试

## 依赖

- [Fabric API](https://www.curseforge.com/minecraft/mc-mods/fabric-api)
- [Fabric Language Kotlin](https://www.curseforge.com/minecraft/mc-mods/fabric-language-kotlin)
- [Cloth Config API (Fabric)](https://www.curseforge.com/minecraft/mc-mods/cloth-config)
- [Mod Menu](https://www.curseforge.com/minecraft/mc-mods/modmenu)（可选）

## 构建

```bash
export JAVA_HOME=<你的 JDK 21>
./gradlew build          # 产物在 build/libs/
./gradlew test           # 规则逻辑的单元测试
```

## 来源说明

本模组基于 **doublemoon1119** 的 [MahjongCraft](https://github.com/doublemoon1119/MahjongCraft)（MIT 协议）继续开发，
在此之上加入了四川麻将玩法、模式选择页、8 种材质的桌椅与全新的牌面。
依 MIT 协议要求，原始版权声明保留在 [LICENSE](LICENSE) 中。
## 四川麻将操作（无对局窗口）

- 轮到换三张时，右键桌上自己的三张同门手牌，选满三张自动提交；未选满时再次右键已选牌可取消。
- 定缺时按 T 打开聊天栏，点击「万 / 筒 / 索」。
- 轮到出牌时，右键桌上自己的手牌；有定缺花色时必须先打缺门。
- 可以自摸或点炮胡牌时，点击聊天栏的「胡 / 过」；超时按过处理。
- 换三张、定缺和出牌超时由策略代打；机器人自动操作。
- 聊天选项仅对当前提示有效，旧消息不能提交后续回合的操作。

当前限制：碰杠尚未接入实际对局；这些交互修改仍需编译及游戏内联机验证。
