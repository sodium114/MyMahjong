from pathlib import Path
import re
root = Path(__file__).resolve().parents[1]
K = root / 'src/main/kotlin/sodium/mymahjong'

# ── 1. onUse：未加入 → 第一级页；已加入 → 第二级页
p = K / 'block/MahjongTable.kt'
s = p.read_text(encoding='utf-8')
s = s.replace('''                } else {  // 如果遊戲尚未開始, 先讓玩家選對局模式
                    sendPayloadToPlayer(
                        player = player,
                        payload = MahjongTablePayload(
                            behavior = MahjongTableBehavior.OPEN_MODE_SELECT_GUI,
                            pos = centerPos
                        )
                    )
                }''', '''                } else if (game.isInGame(player)) {
                    // 已經在牌局中 → 第二級頁（等待室）
                    sendPayloadToPlayer(
                        player = player,
                        payload = MahjongTablePayload(
                            behavior = MahjongTableBehavior.OPEN_TABLE_WAITING_GUI,
                            pos = centerPos
                        )
                    )
                } else {
                    // 還沒加入 → 第一級頁（只有「加入遊戲」）
                    sendPayloadToPlayer(
                        player = player,
                        payload = MahjongTablePayload(
                            behavior = MahjongTableBehavior.OPEN_JOIN_GUI,
                            pos = centerPos
                        )
                    )
                }''')
p.write_text(s, encoding='utf-8')

# ── 2. 方塊實體：移除模式頁刷新
p = K / 'blockentity/MahjongTableBlockEntity.kt'
s = p.read_text(encoding='utf-8')
s = s.replace('import sodium.mymahjong.client.gui.screen.MahjongTableModeScreen\n', '')
s = s.replace('import sodium.mymahjong.client.gui.screen.MahjongTableModeGui\n', '')
s = s.replace('''                // 模式選擇頁也要跟著刷新（房主切模式時，其他人開著的頁面要同步）
                if (screen is MahjongTableModeScreen && (screen.description as MahjongTableModeGui).mahjongTable == this) {
                    screen.refresh()
                }
''', '')
p.write_text(s, encoding='utf-8')

# ── 3. 行為列舉：移除不再使用的模式頁
p = K / 'game/mahjong/riichi/model/MahjongTableBehavior.kt'
s = p.read_text(encoding='utf-8')
s = s.replace('\n    /** 開啟模式選擇頁 */\n    OPEN_MODE_SELECT_GUI,\n', '')
p.write_text(s, encoding='utf-8')

# ── 4. 監聽器：移除模式頁處理，補上 JOIN 帶進等待室
p = K / 'network/mahjong_table/MahjongTablePayloadListener.kt'
s = p.read_text(encoding='utf-8')
a = s.index('            MahjongTableBehavior.OPEN_MODE_SELECT_GUI ->')
b = s.index('            MahjongTableBehavior.OPEN_JOIN_GUI ->')
s = s[:a] + s[b:]
s = s.replace('''            MahjongTableBehavior.JOIN -> onTable(world, pos,  //讓玩家加入遊戲
                riichi = { if (status == GameStatus.WAITING) join(player) },
                sichuan = { if (status == GameStatus.WAITING) join(player) })''',
'''            MahjongTableBehavior.JOIN -> {
                // 玩家加入後直接帶進第二級頁（等待室），少一次點擊
                val table = world.getBlockEntity(pos) as? MahjongTableBlockEntity ?: return
                val game = TableGames.ensure(table)
                if (game.status == GameStatus.WAITING) {
                    game.join(player)
                    TableGames.sync(table, game)
                }
                sendPayloadToPlayer(
                    player = player,
                    payload = MahjongTablePayload(
                        behavior = MahjongTableBehavior.OPEN_TABLE_WAITING_GUI,
                        pos = pos
                    )
                )
            }''')
p.write_text(s, encoding='utf-8')

# ── 5. 等待室：基底類別還原、移除規則文字、模式選擇欄
p = K / 'client/gui/screen/MahjongTableWaitingScreen.kt'
s = p.read_text(encoding='utf-8')
s = s.replace('import sodium.mymahjong.client.gui.GuardedClientScreen\n', '')
s = s.replace(') : GuardedClientScreen(MahjongTableGui(mahjongTable)) {', ') : CottonClientScreen(MahjongTableGui(mahjongTable)) {')

# 移除 init 裡顯示規則的滾動面板（規格：基礎資訊改放設定頁）
a = s.index('            scrollPanel(')
b = s.index('        }\n        refresh()', a)
s = s[:a] + s[b:]

# 移除 refresh 裡更新規則文字的區塊
a = s.index('        rule.toTexts(')
b = s.index('        when {\n            isHost ->', a)
s = s[:a] + s[b:]

# 模式按鈕：改成兩顆並排的選擇欄（動作冪等，被激活鍵引爆也無害）
old = s[s.index('                changeMode!!.apply {'):s.index('                repeat(3) {  //kick 按鈕只有 3 個')]
new = '''                // 模式選擇欄：兩顆按鈕各自對應一種模式，動作冪等
                // （LibGui 會在畫面開啟瞬間引爆所有按鈕，冪等動作才安全）
                if (modeRiichi == null) {
                    modeRiichi = WButton(Text.translatable("$MOD_ID.game.mode.riichi"))
                    (rootPanel as WPlainPanel).add(
                        modeRiichi,
                        editRules!!.x,
                        editRules!!.y - BUTTON_HEIGHT - BUTTON_PADDING,
                        BUTTON_WIDTH / 2 - 2,
                        BUTTON_HEIGHT
                    )
                }
                if (modeSichuan == null) {
                    modeSichuan = WButton(Text.translatable("$MOD_ID.game.mode.sichuan"))
                    (rootPanel as WPlainPanel).add(
                        modeSichuan,
                        editRules!!.x + BUTTON_WIDTH / 2 + 2,
                        editRules!!.y - BUTTON_HEIGHT - BUTTON_PADDING,
                        BUTTON_WIDTH / 2 - 2,
                        BUTTON_HEIGHT
                    )
                }
                modeRiichi!!.apply {
                    isEnabled = mahjongTable.mode != GameMode.RIICHI
                    onClick = Runnable {
                        sendPayloadToServer(
                            payload = MahjongTablePayload(
                                behavior = MahjongTableBehavior.CHANGE_MODE,
                                pos = mahjongTable.pos,
                                extraData = GameMode.RIICHI.id
                            )
                        )
                    }
                }
                modeSichuan!!.apply {
                    isEnabled = mahjongTable.mode != GameMode.SICHUAN
                    onClick = Runnable {
                        sendPayloadToServer(
                            payload = MahjongTablePayload(
                                behavior = MahjongTableBehavior.CHANGE_MODE,
                                pos = mahjongTable.pos,
                                extraData = GameMode.SICHUAN.id
                            )
                        )
                    }
                }
'''
s = s.replace(old, new)

# 欄位：changeMode → 兩顆模式按鈕
s = s.replace('    private var changeMode: WButton? = null\n',
              '    private var modeRiichi: WButton? = null\n    private var modeSichuan: WButton? = null\n')
# clearHostButtons 裡也要清掉這兩顆
s = s.replace('''        changeMode?.let { rootPanel.remove(it) }
        changeMode = null''',
'''        modeRiichi?.let { rootPanel.remove(it) }
        modeRiichi = null
        modeSichuan?.let { rootPanel.remove(it) }
        modeSichuan = null''')
# 匯入
s = s.replace('import sodium.mymahjong.game.mahjong.riichi.model.MahjongRule',
              'import sodium.mymahjong.game.GameMode\nimport sodium.mymahjong.game.mahjong.riichi.model.MahjongRule')
p.write_text(s, encoding='utf-8')

print("  onUse / 方塊實體 / 行為列舉 / 監聽器 / 等待室 已更新")