package sodium.mymahjong.event

import sodium.mymahjong.game.GameManager
import sodium.mymahjong.game.mahjong.riichi.MahjongGame
import sodium.mymahjong.network.mahjong_table.MahjongTablePayloadListener
import net.minecraft.server.network.ServerPlayerEntity

/**
 * 玩家登出事件,
 * 用來控制登出後對遊戲進行的處理
 * */
fun onPlayerDisconnect(player: ServerPlayerEntity) {
    if (!player.world.isClient && GameManager.isInAnyGame(player)) {
        when (val game = GameManager.getGameBy(player) ?: return) {
            is MahjongGame -> {
                MahjongTablePayloadListener.syncBlockEntityWithGame(game = game) {
                    onPlayerDisconnect(player)
                }
            }
        }
    }
}