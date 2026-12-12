package sodium.mymahjong.game

import sodium.mymahjong.blockentity.MahjongTableBlockEntity
import sodium.mymahjong.entity.MahjongBotEntity
import sodium.mymahjong.game.mahjong.riichi.MahjongGame
import sodium.mymahjong.game.mahjong.riichi.player.MahjongBot
import sodium.mymahjong.game.mahjong.sichuan.SichuanMahjongGame
import sodium.mymahjong.network.mahjong_table.MahjongTablePayloadListener
import net.minecraft.entity.Entity
import net.minecraft.server.network.ServerPlayerEntity
import net.minecraft.server.world.ServerWorld

/** Server-thread-only table lifecycle. No delayed destruction/recreation window. */
object TableGames {
    fun ensure(table: MahjongTableBlockEntity): GameBase<*> {
        val world = table.world as ServerWorld
        val current = GameManager.getAnyGame(world, table.pos)
        if (current != null) {
            if (current.status == GameStatus.PLAYING ||
                (table.mode == GameMode.RIICHI && current is MahjongGame) ||
                (table.mode == GameMode.SICHUAN && current is SichuanMahjongGame)) return current
            return replace(table, table.mode, current)
        }
        return create(table)
    }

    private fun create(table: MahjongTableBlockEntity): GameBase<*> {
        val world = table.world as ServerWorld
        val game = when (table.mode) {
            GameMode.RIICHI -> MahjongGame(world, table.pos, table.rule)
            GameMode.SICHUAN -> SichuanMahjongGame(world, table.pos, table.sichuanRule)
        }
        GameManager.games += game
        table.gameInitialized = true
        return game
    }

    fun select(table: MahjongTableBlockEntity, mode: GameMode, actor: ServerPlayerEntity): Boolean {
        val current = ensure(table)
        // 模式是「桌子」的設定，只要牌局還沒開始就允許任何人改。
        // 之前限制只有房主能改，結果等待室名單同步稍有出入（舊存檔殘留、
        // 換模式重建的時序差）判定就失敗，客戶端整排模式按鈕變黑像壞掉。
        if (current.status != GameStatus.WAITING) return false
        if (table.mode != mode) replace(table, mode, current)
        sync(table, ensure(table))
        return true
    }

    private fun replace(table: MahjongTableBlockEntity, mode: GameMode, old: GameBase<*>): GameBase<*> {
        check(old.status == GameStatus.WAITING)
        val humans = old.players.mapNotNull { it.entity as? ServerPlayerEntity }
        val bots = old.players.count { it.entity is MahjongBotEntity }
        // Detach before cleanup so any queued sync from the old game is rejected.
        GameManager.games.remove(old)
        old.end(sync = false)
        old.players.filter { it.entity is MahjongBotEntity }.forEach {
            it.entity.stopRiding()
            it.entity.remove(Entity.RemovalReason.DISCARDED)
        }
        old.players.clear()
        table.mode = mode
        val game = create(table)
        humans.forEach { game.join(it) }
        repeat(bots) { addBot(game) }
        sync(table, game)
        return game
    }

    fun addBot(game: GameBase<*>) {
        if (game.status != GameStatus.WAITING || game.players.size >= 4) return
        when (game) {
            is MahjongGame -> game.addBot()
            is SichuanMahjongGame -> game.addBot()
        }
    }

    fun ready(game: GameBase<*>, player: ServerPlayerEntity, ready: Boolean) {
        when (game) {
            is MahjongGame -> game.readyOrNot(player, ready)
            is SichuanMahjongGame -> game.readyOrNot(player, ready)
        }
    }

    fun allReady(game: GameBase<*>): Boolean = game.players.size == 4 && when (game) {
        is MahjongGame -> game.players.all { it.ready }
        is SichuanMahjongGame -> game.players.all { it.ready }
        else -> false
    }

    fun sync(table: MahjongTableBlockEntity, game: GameBase<*>) {
        if (GameManager.getAnyGame(game.world, game.pos) !== game) return
        when (game) {
            is MahjongGame -> MahjongTablePayloadListener.syncBlockEntityDataWithGame(table, game)
            is SichuanMahjongGame -> game.syncMahjongTable()
        }
    }
}
