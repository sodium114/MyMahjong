package sodium.mymahjong.block

import sodium.mymahjong.entity.SeatEntity
import sodium.mymahjong.util.boxBySize
import net.minecraft.block.Block
import net.minecraft.block.BlockState
import net.minecraft.block.ShapeContext
import net.minecraft.entity.player.PlayerEntity
import net.minecraft.item.ItemPlacementContext
import net.minecraft.server.world.ServerWorld
import net.minecraft.state.StateManager
import net.minecraft.state.property.EnumProperty
import net.minecraft.state.property.Properties
import net.minecraft.util.ActionResult
import net.minecraft.util.BlockMirror
import net.minecraft.util.BlockRotation
import net.minecraft.util.hit.BlockHitResult
import net.minecraft.util.math.BlockPos
import net.minecraft.util.math.Direction
import net.minecraft.util.shape.VoxelShape
import net.minecraft.util.shape.VoxelShapes
import net.minecraft.world.BlockView
import net.minecraft.world.World
import kotlin.math.abs

/**
 * 麻將凳。
 *
 * 有 [FACING] 屬性，靠背會朝著擺放時玩家看的方向，
 * 這樣四個方位的座位都能把靠背朝外、面向麻將桌。
 *
 * 造型由 gen_stool.py 產生，[BASE_BOXES] 必須與該腳本裡的 ELEMENTS 保持一致，
 * 否則碰撞／輪廓會跟外觀錯位。
 * */
class MahjongStool(settings: Settings) : Block(settings) {

    init {
        defaultState = stateManager.defaultState.with(FACING, Direction.SOUTH)
    }

    override fun onUse(
        state: BlockState,
        world: World,
        pos: BlockPos,
        player: PlayerEntity,
        hit: BlockHitResult,
    ): ActionResult =
        if (!world.isClient && SeatEntity.canSpawnAt(world = world as ServerWorld, pos = pos)) {
            SeatEntity.spawnAt(world = world, pos = pos, entity = player, sitOffsetY = SIT_OFFSET_Y)
            ActionResult.SUCCESS
        } else {
            ActionResult.PASS
        }

    override fun getPlacementState(ctx: ItemPlacementContext): BlockState? =
        defaultState.with(FACING, ctx.horizontalPlayerFacing)

    override fun appendProperties(builder: StateManager.Builder<Block, BlockState>) {
        builder.add(FACING)
    }

    override fun rotate(state: BlockState, rotation: BlockRotation): BlockState =
        state.with(FACING, rotation.rotate(state[FACING]))

    override fun mirror(state: BlockState, mirror: BlockMirror): BlockState =
        state.with(FACING, mirror.apply(state[FACING]))

    override fun getOutlineShape(
        state: BlockState,
        world: BlockView,
        pos: BlockPos,
        context: ShapeContext,
    ): VoxelShape = SHAPES.getValue(state[FACING])

    companion object {
        /**
         * 坐下時玩家落腳的高度 = 座板頂面（12/16 = 0.75）。
         * 原本是 0.4，比座面還低，看起來像陷在椅子裡。
         * */
        const val SIT_OFFSET_Y = 0.75

        val FACING: EnumProperty<Direction> = Properties.HORIZONTAL_FACING

        /**
         * 造型基準方塊，朝向為南（靠背在 -z 一側），座標單位同 Blockbench 的 1/16。
         * */
        private val BASE_BOXES: Array<IntArray> = arrayOf(
            // 四條腿（3x3，與座板外沿齊平）
            intArrayOf(2, 0, 2, 5, 9, 5),
            intArrayOf(11, 0, 2, 14, 9, 5),
            intArrayOf(2, 0, 11, 5, 9, 14),
            intArrayOf(11, 0, 11, 14, 9, 14),
            // 座板（12x3）
            intArrayOf(2, 9, 2, 14, 12, 14),
            // 靠背：兩根立柱 + 夾在中間的薄背板 + 頂橫桿
            intArrayOf(2, 12, 2, 5, 20, 5),
            intArrayOf(11, 12, 2, 14, 20, 5),
            intArrayOf(5, 12, 3, 11, 20, 4),
            intArrayOf(1, 20, 2, 15, 22, 5),
            // 腿間四道細橫撐
            intArrayOf(5, 3, 3, 11, 5, 4),
            intArrayOf(5, 3, 12, 11, 5, 13),
            intArrayOf(3, 3, 5, 4, 5, 11),
            intArrayOf(12, 3, 5, 13, 5, 11),
        )

        private val SHAPES: Map<Direction, VoxelShape> =
            listOf(Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST)
                .associateWith { buildShape(it) }

        /**
         * 依 [facing] 產生輪廓／碰撞形狀。
         *
         * blockstate 用 y 旋轉把模型轉到對應方向；y 的約定是
         * 0→90→180→270 對應 北→東→南→西（從原版 oak_stairs 與 furnace 交叉驗證得出），
         * 因此模型基準朝南時：南=0、西=90、北=180、東=270。
         * 這裡用同一組座標變換產生形狀，否則碰撞會跟外觀錯位。
         * */
        private fun buildShape(facing: Direction): VoxelShape {
            val parts = BASE_BOXES.map { box ->
                val (ax, az) = rotateXZ(box[0], box[2], facing)
                val (bx, bz) = rotateXZ(box[3], box[5], facing)
                boxBySize(
                    minOf(ax, bx), box[1], minOf(az, bz),
                    abs(bx - ax), box[4] - box[1], abs(bz - az),
                )
            }
            return VoxelShapes.union(parts[0], *parts.drop(1).toTypedArray())
        }

        /** blockstate y 旋轉在 xz 平面的等效座標變換 */
        private fun rotateXZ(x: Int, z: Int, facing: Direction): Pair<Int, Int> = when (facing) {
            Direction.SOUTH -> x to z
            Direction.WEST -> (16 - z) to x
            Direction.NORTH -> (16 - x) to (16 - z)
            Direction.EAST -> z to (16 - x)
            else -> x to z
        }
    }
}