package sodium.mymahjong.game.mahjong.sichuan

import sodium.mymahjong.entity.MahjongBotEntity
import sodium.mymahjong.game.GamePlayer
import net.minecraft.server.network.ServerPlayerEntity
import net.minecraft.server.world.ServerWorld
import net.minecraft.util.math.BlockPos
import net.minecraft.util.math.Vec3d

/**
 * 四川麻將的玩家。
 *
 * 牌面資料（暗牌張數、副露、定缺）在 [hand] 裡，是世界無關的規則核心；
 * 世界裡的牌實體由 [SichuanBoard] 負責對應。
 * */
open class SichuanPlayer(
    override var entity: net.minecraft.entity.Entity,
) : GamePlayer {

    /**
     * 規則核心的手牌。
     * 開局時會被指向 [SichuanGameState.hands] 裡的物件，之後雙方讀寫的是同一份真相。
     * */
    var offline = false

    var hand: SichuanHand = SichuanHand()

    /** 座位序 0..3，開局時編排；-1 表示還沒入座 */
    var seatIndex: Int = -1

    var ready: Boolean = false

    /** 分數 */
    var points: Int = 0

    /** 機器人？ */
    val isBot: Boolean get() = entity is MahjongBotEntity

    /** 還在牌局裡（血戰到底：胡牌後退出摸打） */
    var finished: Boolean = false

    /**
     * 傳送到座位上。真人玩家與機器人的實體型別不同，分開處理。
     * */
    open fun teleport(targetWorld: ServerWorld, x: Double, y: Double, z: Double, yaw: Float, pitch: Float) {
        val player = entity as? ServerPlayerEntity
        if (player != null) {
            player.teleport(targetWorld, x, y, z, yaw, pitch)
        } else {
            with(entity) {
                if (world != targetWorld) moveToWorld(targetWorld)
                this.yaw = yaw
                this.pitch = pitch
                requestTeleport(x, y, z)
            }
        }
    }

    /** 這一局是否還需要摸牌打牌 */
    val isActive: Boolean get() = !finished
}

/**
 * 川麻的機器人。世界實體用既有的 [MahjongBotEntity]，外觀沿用麻將牌模型。
 * */
class SichuanBot(
    val world: ServerWorld,
    pos: Vec3d,
    gamePos: BlockPos,
    face: Int,
) : SichuanPlayer(
    entity = MahjongBotEntity(world = world).apply {
        code = face
        customName = sodium.mymahjong.game.mahjong.riichi.model.MahjongTile.entries[face].toText()
        isSpawnedByGame = true
        gameBlockPos = gamePos
        isInvisible = true
        refreshPositionAfterTeleport(pos)
        world.spawnEntity(this)
    }
) {
    init {
        // 機器人一律直接準備
        ready = true
    }
}