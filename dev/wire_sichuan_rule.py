from pathlib import Path

root = Path(__file__).resolve().parents[1]
K = root / 'src/main/kotlin/sodium/mymahjong'

# ── 1. 行為列舉
p = K / 'game/mahjong/riichi/model/MahjongTableBehavior.kt'
s = p.read_text(encoding='utf-8')
s = s.replace('    CHANGE_MODE,\n', '    CHANGE_MODE,\n\n    /** 儲存四川麻將規則設定（extraData 是規則 JSON） */\n    CHANGE_SICHUAN_RULE,\n')
s = s.replace('    OPEN_RULES_EDITOR_GUI,\n}', '    OPEN_RULES_EDITOR_GUI,\n\n    /** 開啟四川麻將規則設定頁 */\n    OPEN_SICHUAN_RULE_EDITOR_GUI,\n}')
p.write_text(s, encoding='utf-8')

# ── 2. 監聽器：客戶端開啟畫面 + 服務端儲存規則
p = K / 'network/mahjong_table/MahjongTablePayloadListener.kt'
s = p.read_text(encoding='utf-8')
s = s.replace('''            MahjongTableBehavior.OPEN_RULES_EDITOR_GUI -> {  //開啟規則編輯器 GUI''',
'''            MahjongTableBehavior.OPEN_SICHUAN_RULE_EDITOR_GUI -> {  //開啟四川麻將規則設定頁
                val mahjongTableBlockEntity =
                    world.getBlockEntity(pos) as MahjongTableBlockEntity? ?: return
                ClientScheduler.scheduleDelayAction {
                    client.setScreen(SichuanRuleScreen(mahjongTable = mahjongTableBlockEntity))
                }
            }
            MahjongTableBehavior.OPEN_RULES_EDITOR_GUI -> {  //開啟規則編輯器 GUI''')

s = s.replace('''            MahjongTableBehavior.CHANGE_RULE -> syncBlockEntityWithGame(world = world, pos = pos) { //改變規則
                if (isHost(player) && status == GameStatus.WAITING) changeRules(MahjongRule.fromJsonString(extraData))
            }''',
'''            MahjongTableBehavior.CHANGE_RULE -> syncBlockEntityWithGame(world = world, pos = pos) { //改變規則
                if (isHost(player) && status == GameStatus.WAITING) changeRules(MahjongRule.fromJsonString(extraData))
            }
            MahjongTableBehavior.CHANGE_SICHUAN_RULE -> { //儲存四川麻將規則設定
                val table = world.getBlockEntity(pos) as? MahjongTableBlockEntity ?: return
                val game = TableGames.ensure(table)
                // 規則要在開局前套用；牌局進行中不給改
                if (game.status != GameStatus.WAITING) return
                table.sichuanRule = SichuanRule.fromJsonString(extraData)
                // 規則存在遊戲物件上，改完要重建才生效（跟換模式一樣）
                GameManager.games.removeIf { g -> g.world == world && g.pos == pos }
                table.gameInitialized = false
                table.markDirty()
                player.sendMessage(
                    Text.translatable("$MOD_ID.game.message.sichuan_rule_saved").formatted(Formatting.GREEN),
                    false
                )
            }''')
s = s.replace('import sodium.mymahjong.client.gui.screen.RuleEditorScreen',
              'import sodium.mymahjong.client.gui.screen.RuleEditorScreen\nimport sodium.mymahjong.client.gui.screen.SichuanRuleScreen')
s = s.replace('import sodium.mymahjong.game.mahjong.sichuan.SichuanMahjongGame',
              'import sodium.mymahjong.game.mahjong.sichuan.SichuanMahjongGame\nimport sodium.mymahjong.game.mahjong.sichuan.SichuanRule')
p.write_text(s, encoding='utf-8')

# ── 3. 等待室：編輯規則按鈕依模式分流
p = K / 'client/gui/screen/MahjongTableWaitingScreen.kt'
s = p.read_text(encoding='utf-8')
old = s[s.index('                editRules!!.apply {'):s.index('                // 模式選擇欄')]
new = '''                editRules!!.apply {
                    // 依模式分流：立直走原本的規則編輯器，四川走川麻設定頁
                    label = if (mahjongTable.mode == GameMode.SICHUAN) {
                        Text.translatable("$MOD_ID.gui.sichuan_rule.title")
                    } else {
                        Text.translatable("$MOD_ID.gui.button.edit_rules")
                    }
                    onClick = Runnable {
                        if (mahjongTable.mode == GameMode.SICHUAN) {
                            request(MahjongTableBehavior.OPEN_SICHUAN_RULE_EDITOR_GUI)
                        } else {
                            request(MahjongTableBehavior.OPEN_RULES_EDITOR_GUI)
                        }
                    }
                }
'''
s = s.replace(old, new)
p.write_text(s, encoding='utf-8')

print('  行為列舉 / 監聽器 / 等待室按鈕 已接上')