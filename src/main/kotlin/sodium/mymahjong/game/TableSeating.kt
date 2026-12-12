package sodium.mymahjong.game

import net.minecraft.server.network.ServerPlayerEntity
import net.minecraft.entity.player.PlayerEntity
import net.minecraft.server.world.ServerWorld
import net.minecraft.text.Text
import net.minecraft.util.math.BlockPos
import net.minecraft.util.math.Direction
import net.minecraft.util.math.Vec3d
import sodium.mymahjong.block.MahjongStool
import sodium.mymahjong.entity.MahjongBotEntity
import sodium.mymahjong.entity.SeatEntity
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTableBehavior
import sodium.mymahjong.network.mahjong_table.MahjongTablePayload
import sodium.mymahjong.network.sendPayloadToPlayer

private fun BlockPos.at(side: TableSide) = add(side.dx, 0, side.dz)

fun BlockPos.botPosition(index: Int): Vec3d =
    Vec3d.ofBottomCenter(at(TableSide.entries[index % 4]))

fun BlockPos.preferredSide(human: PlayerEntity): TableSide {
    val location = (human.vehicle as? SeatEntity)?.pos ?: human.pos
    val opposite = when (human.horizontalFacing) {
        Direction.SOUTH -> TableSide.NORTH
        Direction.NORTH -> TableSide.SOUTH
        Direction.WEST -> TableSide.EAST
        else -> TableSide.WEST
    }
    return TableSide.nearest(location.x - (x + 0.5), location.z - (z + 0.5), opposite)
}

private fun GameBase<*>.seatPlan() = TableSeats.plan(players.map {
    (it.entity as? ServerPlayerEntity)?.let { human -> pos.preferredSide(human) }
})

private fun GameBase<*>.seatingError(message: String): TableSeats? {
    players.forEach {
        val player = it.entity as? ServerPlayerEntity ?: return@forEach
        player.sendMessage(Text.literal(message), false)
        sendPayloadToPlayer(player, MahjongTablePayload(MahjongTableBehavior.START, pos, message))
    }
    return null
}

private fun ServerWorld.availableForBot(at: BlockPos, bot: MahjongBotEntity, stool: Boolean): Boolean {
    val feet = Vec3d.ofBottomCenter(at)
    val box = bot.type.dimensions.getBoxAt(feet)
    if (getOtherEntities(bot, box.stretch(0.0, 0.75, 0.0)) {
            !it.isSpectator && (it is ServerPlayerEntity || it is MahjongBotEntity && !it.isInvisible)
        }.isNotEmpty()) return false
    if (stool) return SeatEntity.canSpawnAt(this, at)
    return !getBlockState(at.down()).getCollisionShape(this, at.down()).isEmpty && isSpaceEmpty(bot, box)
}

/** Validate the whole table before making any bot visible. Never move or unseat a human. */
fun GameBase<*>.prepareSeats(): TableSeats? {
    val plan = seatPlan() ?: return seatingError("多人在同一侧，请分开站位后重试。")
    val placements = mutableListOf<Pair<MahjongBotEntity, TableSide>>()
    plan.order.forEachIndexed { seat, index ->
        val bot = players[index].entity as? MahjongBotEntity ?: return@forEachIndexed
        val side = TableSide.entries[plan.side(seat)]
        val at = pos.at(side)
        val stool = world.getBlockState(at).block is MahjongStool
        if (!world.availableForBot(at, bot, stool)) {
            return seatingError("牌桌${"东北西南"[side.ordinal]}侧受阻，请检查地面、空位或麻将椅。")
        }
        placements += bot to side
    }
    for ((bot, side) in placements) {
        if (!bot.placeAt(world, pos.at(side), side)) {
            placements.forEach { it.first.leaveTableSeat() }
            return seatingError("机器人入座失败，请检查椅子后重试。")
        }
    }
    return plan
}

private fun MahjongBotEntity.placeAt(world: ServerWorld, at: BlockPos, side: TableSide): Boolean {
    val stool = world.getBlockState(at).block is MahjongStool
    refreshPositionAndAngles(at.x + 0.5, at.y + if (stool) MahjongStool.SIT_OFFSET_Y else 0.0,
        at.z + 0.5, side.yaw, 0f)
    if (stool && !SeatEntity.spawnAt(world, at, this, MahjongStool.SIT_OFFSET_Y)) return false
    isInvisible = false
    return true
}

fun MahjongBotEntity.leaveTableSeat() {
    isInvisible = true
    val chair = vehicle as? SeatEntity ?: return
    stopRiding()
    if (!chair.hasPassengers()) chair.discard()
}
