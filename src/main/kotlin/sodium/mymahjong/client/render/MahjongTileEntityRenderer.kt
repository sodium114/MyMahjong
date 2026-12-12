package sodium.mymahjong.client.render

import sodium.mymahjong.entity.MahjongTileEntity
import sodium.mymahjong.entity.MahjongTileEntity.Companion.MAHJONG_TILE_DEPTH
import sodium.mymahjong.entity.MahjongTileEntity.Companion.MAHJONG_TILE_HEIGHT
import sodium.mymahjong.entity.TileFacing
import sodium.mymahjong.entity.TilePosition
import sodium.mymahjong.MyMahjongClient
import net.minecraft.client.MinecraftClient
import net.minecraft.client.render.LightmapTextureManager
import net.minecraft.client.render.RenderLayer
import net.minecraft.client.render.WorldRenderer
import net.minecraft.util.hit.EntityHitResult
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile
import sodium.mymahjong.registry.ItemRegistry
import sodium.mymahjong.util.RenderHelper
import net.fabricmc.api.EnvType
import net.fabricmc.api.Environment
import net.minecraft.client.render.Frustum
import net.minecraft.client.render.VertexConsumerProvider
import net.minecraft.client.render.entity.EntityRenderer
import net.minecraft.client.render.entity.EntityRendererFactory
import net.minecraft.client.render.model.json.ModelTransformationMode
import net.minecraft.client.util.math.MatrixStack
import net.minecraft.component.DataComponentTypes
import net.minecraft.component.type.NbtComponent
import net.minecraft.nbt.NbtCompound
import net.minecraft.util.Identifier
import net.minecraft.util.math.RotationAxis

@Environment(EnvType.CLIENT)
class MahjongTileEntityRenderer(
    context: EntityRendererFactory.Context,
) : EntityRenderer<MahjongTileEntity>(context) {

    private val itemRenderer = context.itemRenderer

    override fun shouldRender(entity: MahjongTileEntity, frustum: Frustum, x: Double, y: Double, z: Double): Boolean {
        return !entity.isInvisible && super.shouldRender(entity, frustum, x, y, z)
    }

    override fun render(
        entity: MahjongTileEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: MatrixStack,
        vertexConsumers: VertexConsumerProvider,
        light: Int,
    ) {
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light)
        with(matrices) {
            push()
            val client = MinecraftClient.getInstance()
            val elapsed = (System.nanoTime() - entity.flightStartedAt) / 1_000_000.0
            val exchange = entity.flightOrigin.y == 1f
            val duration = if (exchange) 620.0 else 245.0
            val moving = entity.flightStartedAt != 0L && elapsed in 0.0..duration
            val received = exchange && elapsed in duration..3400.0 && entity.ownerUUID == client.player?.uuidAsString &&
                entity.inGameTilePosition == TilePosition.HAND
            if (moving) {
                val t = elapsed / duration
                val u = t * t * (3 - 2 * t)
                val arc = 4 * t * (1 - t)
                val from = entity.flightOrigin
                val tx = from.x + entity.gameBlockPos.x.toDouble() - entity.x
                val tz = from.z + entity.gameBlockPos.z.toDouble() - entity.z
                // Curve opposite transfers around the center to keep the bundles separated.
                val curve = if (exchange) arc * 0.14 else 0.0
                translate(tx * (1 - u) - tz * curve, arc * (if (exchange) 0.39 else 0.20), tz * (1 - u) + tx * curve)
            }
            val hover = !moving && client.currentScreen == null && (client.crosshairTarget as? EntityHitResult)?.entity === entity &&
                entity.isSpawnedByGame && entity.ownerUUID == client.player?.uuidAsString &&
                entity.inGameTilePosition == TilePosition.HAND && entity.mahjongTile != MahjongTile.UNKNOWN
            val selected = MyMahjongClient.isExchangeTileSelected(entity)
            // Only move the model. Keep the server hitbox and neighboring tiles untouched.
            if (!moving && (selected || hover || received))
                translate(0.0, if (selected) 0.075 else if (hover) 0.032 else 0.021, 0.0)
            multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-entity.yaw + 180))
            val facing = if (moving && exchange) TileFacing.DOWN else entity.facing
            val tilt = if (moving && !exchange) {
                val t = (elapsed / duration * 1.4).coerceIn(0.0, 1.0)
                (90 * t * t * (3 - 2 * t)).toFloat()
            } else facing.angleForDegreesQuaternionFromPositiveX
            multiply(RotationAxis.POSITIVE_X.rotationDegrees(tilt))
            if (hover || received) {
                val half = MahjongTileEntity.MAHJONG_TILE_WIDTH / 2.0
                val depth = MAHJONG_TILE_DEPTH / 2.0
                WorldRenderer.drawBox(this, vertexConsumers.getBuffer(RenderLayer.getLines()),
                    -half, 0.0, -depth, half, MAHJONG_TILE_HEIGHT.toDouble(), depth, if (hover) 1f else 0.33f, 0.9f, if (hover) 0.39f else 0.76f, 1f)
            }
            var offsetY = 0.0
            var offsetZ = 0.0
            when (facing) {  //偏移材質用
                TileFacing.HORIZONTAL -> offsetY = MAHJONG_TILE_HEIGHT / 2.0
                TileFacing.UP -> offsetZ = -MAHJONG_TILE_DEPTH / 2.0
                TileFacing.DOWN -> offsetZ = MAHJONG_TILE_DEPTH / 2.0
            }
            if (moving && !exchange) {
                val angle = Math.toRadians(tilt.toDouble())
                offsetY = kotlin.math.cos(angle) * MAHJONG_TILE_HEIGHT / 2
                offsetZ = -kotlin.math.sin(angle) * MAHJONG_TILE_DEPTH / 2
            }
            RenderHelper.renderItem(
                itemRenderer = itemRenderer,
                matrices = this,
                stack = mahjongTiles[if (moving && exchange) MahjongTile.UNKNOWN.code else entity.code],
                offsetX = 0.0,
                offsetY = offsetY,
                offsetZ = offsetZ,
                light = if (hover || selected || received) LightmapTextureManager.MAX_LIGHT_COORDINATE else light,
                vertexConsumer = vertexConsumers,
                mode = ModelTransformationMode.HEAD
            )
            pop()
        }
    }

    override fun getTexture(entity: MahjongTileEntity): Identifier? = null

    companion object {
        /**
         * 所有的麻將牌物品, 先存著渲染的時候直接用, 省下每次實例化 ItemStack 的效能
         * */
        @Environment(EnvType.CLIENT)
        val mahjongTiles = MahjongTile.entries.map { tile ->
            ItemRegistry.mahjongTile.defaultStack.also {
                val nbt = NbtCompound()
                nbt.putInt("code", tile.code)
                it.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(nbt))
            }
        }
    }
}