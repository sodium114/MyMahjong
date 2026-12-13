package sodium.mymahjong.event

import sodium.mymahjong.game.GameManager
import sodium.mymahjong.game.mahjong.sichuan.SichuanMahjongGame
import sodium.mymahjong.game.mahjong.riichi.MahjongGame
import sodium.mymahjong.network.mahjong_table.MahjongTablePayloadListener
import net.minecraft.entity.player.PlayerEntity
import net.minecraft.server.network.ServerPlayerEntity
import net.minecraft.server.world.ServerWorld

/**
 * 玩家切換維度(世界)事件,
 * 用來切換世界後對遊戲進行的處理
 * */
fun onPlayerChangedWorld(player: PlayerEntity, origin: ServerWorld, destination: ServerWorld) {
    if (origin == destination) return
    if (!player.world.isClient && GameManager.isInAnyGame(player as ServerPlayerEntity)) {
        when (val game = GameManager.getGameBy(player) ?: return) {
            is SichuanMahjongGame -> game.onPlayerChangedWorld(player)
            is MahjongGame -> {
                MahjongTablePayloadListener.syncBlockEntityWithGame(game = game) {
                    onPlayerChangedWorld(player)
                }
            }
        }
    }
}