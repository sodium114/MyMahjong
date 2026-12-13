package sodium.mymahjong.event

import net.minecraft.server.network.ServerPlayerEntity
import sodium.mymahjong.game.GameManager
import sodium.mymahjong.game.mahjong.riichi.MahjongGame
import sodium.mymahjong.game.mahjong.sichuan.SichuanMahjongGame

fun onPlayerDisconnect(player: ServerPlayerEntity) {
    GameManager.getGameBy(player)?.onPlayerDisconnect(player)
}

fun onPlayerReconnect(player: ServerPlayerEntity) {
    if (GameManager.isInAnyGame(player)) return
    for (game in GameManager.games) {
        when (game) {
            is MahjongGame -> game.reconnect(player)
            is SichuanMahjongGame -> game.reconnect(player)
        }
        if (GameManager.isInAnyGame(player)) return
    }
}
