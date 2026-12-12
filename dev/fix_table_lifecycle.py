from pathlib import Path
root=Path(__file__).resolve().parents[1]
p=root/'src/main/kotlin/sodium/mymahjong/network/mahjong_table/MahjongTablePayloadListener.kt'
s=p.read_text(encoding='utf-8')
s=s.replace('import sodium.mymahjong.game.GameManager','import sodium.mymahjong.game.TableGames\nimport sodium.mymahjong.game.GameManager',1)
a=s.index('            MahjongTableBehavior.CHANGE_MODE ->')
b=s.index('            MahjongTableBehavior.ENTER_ROOM ->',a)
s=s[:a]+'''            MahjongTableBehavior.CHANGE_MODE -> {
                val table = world.getBlockEntity(pos) as? MahjongTableBlockEntity ?: return
                val target = if (extraData.isBlank()) table.mode.next
                    else GameMode.entries.find { it.id == extraData } ?: return
                if (TableGames.select(table, target, player)) {
                    logger.info("Table {} mode={} players={}", pos, target.id,
                        TableGames.ensure(table).players.size)
                }
            }
            MahjongTableBehavior.SOLO_TEST -> {
                val table = world.getBlockEntity(pos) as? MahjongTableBlockEntity ?: return
                val game = TableGames.ensure(table)
                if (game.status != GameStatus.WAITING) return
                if (game.players.isEmpty()) game.join(player)
                if (!game.isHost(player)) return
                while (game.players.size < 4) TableGames.addBot(game)
                TableGames.ready(game, player, true)
                TableGames.sync(table, game)
                if (TableGames.allReady(game)) game.start()
            }
'''+s[b:]
a=s.index('            MahjongTableBehavior.START ->')
b=s.index('            MahjongTableBehavior.KICK ->',a)
s=s[:a]+'''            MahjongTableBehavior.START -> {
                val table = world.getBlockEntity(pos) as? MahjongTableBlockEntity ?: return
                val game = TableGames.ensure(table)
                if (game.status == GameStatus.WAITING && game.isHost(player) && TableGames.allReady(game)) {
                    logger.info("Table {} starting {}", pos, table.mode.id)
                    game.start()
                } else {
                    player.sendMessage(Text.literal("需要四位已准备的玩家；单人请使用单人测试按钮。"), true)
                }
            }
'''+s[b:]
a=s.index('        if (tableMode(world, pos) == GameMode.SICHUAN) {',s.index('    private fun onTable('))
b=s.index('\n    }',a)
s=s[:a]+'''        val table = world.getBlockEntity(pos) as? MahjongTableBlockEntity ?: return
        val game = TableGames.ensure(table)
        when (game) {
            is SichuanMahjongGame -> game.sichuan()
            is MahjongGame -> game.riichi()
        }
        TableGames.sync(table, game)'''+s[b:]
s=s.replace('            game.apply()','            if (GameManager.getAnyGame(game.world, game.pos) !== game) return@syncAction\n            game.apply()') if False else s
# Give queued old-game updates an explicit local-function return target.
s=s.replace('        val syncAction = {\n            game.apply()', '        val syncAction = action@{\n            if (GameManager.getAnyGame(game.world, game.pos) !== game) return@action\n            game.apply()')
s=s.replace('        with(blockEntity) {\n            game.also {','        if (GameManager.getAnyGame(game.world, game.pos) !== game) return\n        with(blockEntity) {\n            game.also {')
p.write_text(s,encoding='utf-8')
