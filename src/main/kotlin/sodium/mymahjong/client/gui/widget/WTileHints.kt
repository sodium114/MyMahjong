package sodium.mymahjong.client.gui.widget

import sodium.mymahjong.MOD_ID
import sodium.mymahjong.MyMahjongClient
import sodium.mymahjong.client.ModConfig
import sodium.mymahjong.entity.MahjongTileEntity
import sodium.mymahjong.entity.TileFacing
import sodium.mymahjong.game.mahjong.riichi.model.MahjongGameBehavior
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile
import sodium.mymahjong.network.mahjong_game.MahjongGamePayload
import sodium.mymahjong.network.sendPayloadToServer
import io.github.cottonmc.cotton.gui.widget.WLabel
import io.github.cottonmc.cotton.gui.widget.WPlainPanel
import io.github.cottonmc.cotton.gui.widget.data.Color
import io.github.cottonmc.cotton.gui.widget.data.HorizontalAlignment
import io.github.cottonmc.cotton.gui.widget.data.VerticalAlignment
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import net.fabricmc.api.EnvType
import net.fabricmc.api.Environment
import net.minecraft.client.MinecraftClient
import net.minecraft.client.gui.DrawContext
import net.minecraft.text.Text
import net.minecraft.util.hit.EntityHitResult
import net.minecraft.util.hit.HitResult

/**
 * 專門在 HUD 渲染牌的提示時使用的
 * */
class WTileHints(
    private val tileHints: ModConfig.TileHints,
) : WPlainPanel() {
    /**
     * 玩家指著的牌, 會顯示這張牌的一些資訊
     * */
    private var tileHintItem: TileHintItem? = null
        set(value) {
            field = value
            MyMahjongClient.hud?.reposition()
        }

    /**
     * 玩家指著的牌, 丟掉後會聽什麼
     * */
    private var machiOfTargetItems: List<TileHintItem>? = null
    private val backgroundVisible: Boolean get() = tileHintItem != null
    private var requestedAt: Long? = null
    private var hitResult: EntityHitResult? = null

    @Environment(EnvType.CLIENT)
    override fun paint(context: DrawContext, x: Int, y: Int, mouseX: Int, mouseY: Int) {
        val target =
            MinecraftClient.getInstance().crosshairTarget?.takeIf { it.type == HitResult.Type.ENTITY } as EntityHitResult?
        hitResult =
            target?.takeIf { it.entity is MahjongTileEntity && (it.entity as MahjongTileEntity).mahjongTile != MahjongTile.UNKNOWN }
        updateHints(hitResult)
        //下面是改寫 super.paint() 的部分
        if (backgroundPainter != null && backgroundVisible) backgroundPainter.paintBackground(context, x, y, this)
        children.forEach { it.paint(context, x + it.x, y + it.y, mouseX - it.x, mouseY - it.y) }
    }

    private fun updateHints(hitResult: EntityHitResult?) {
        if (hitResult == null) { //沒有看向任何麻將牌, 清除一些東西
            if (tileHintItem == null && requestedTile == null) return
            requestedAt = null
            requestedTile = null
            tileHintItem?.let { remove(it) }
            tileHintItem = null
            machiOfTargetItems?.forEach { remove(it) }
            machiOfTarget = null
            machiOfTargetItems = null
            return
        }
        val mahjongTileEntity = hitResult.entity as MahjongTileEntity
        val mahjongTile = mahjongTileEntity.mahjongTile
        if (mahjongTile == MahjongTile.UNKNOWN) return
        val mahjongTable = mahjongTileEntity.mahjongTable
        val player = MinecraftClient.getInstance().player
        val playerUuidString = player?.uuidAsString
        val remainingAmountVisible =
            playerUuidString != null && mahjongTable != null && playerUuidString in mahjongTable.players
        val remainingAmount = if (remainingAmountVisible)
            mahjongTable?.remainingTileCount(mahjongTileEntity.mahjong4jTile.code) ?: 0 else 0
        if (tileHintItem == null) {
            val hintItem = TileHintItem(
                scale = tileHints.hudAttribute.scale,
                tile = mahjongTile,
                remainingAmount = remainingAmount,
                remainingAmountVisible = remainingAmountVisible
            )
            add(hintItem, 0, 0, hintItem.width, hintItem.height)
            tileHintItem = hintItem
        }
        tileHintItem?.also {
            it.scale = tileHints.hudAttribute.scale
            val isOwner = playerUuidString != null && mahjongTileEntity.ownerUUID == playerUuidString //這張牌的主人是這個玩家
            val isFacingHorizontal = mahjongTileEntity.facing == TileFacing.HORIZONTAL

            val target = mahjongTile.takeIf {
                mahjongTable?.mode == sodium.mymahjong.game.GameMode.RIICHI && isOwner && isFacingHorizontal
            }
            if (requestedTile != target) {
                requestedAt = null
                requestedTile = target
                machiOfTargetItems?.forEach { item -> remove(item) }
                machiOfTargetItems = null
                machiOfTarget = null
            }
            val now = mahjongTileEntity.world.time
            val previous = requestedAt
            if (target != null && (previous == null || now - previous !in 0L until 20L)) {
                requestedAt = now
                sendPayloadToServer(
                    payload = MahjongGamePayload(
                        behavior = MahjongGameBehavior.MACHI,
                        extraData = Json.encodeToString(mahjongTile)
                    )
                )
            }
            it.tile = mahjongTile
            it.setRemainingTiles(
                amount = remainingAmount,
                visible = remainingAmountVisible,
                noYaku = false,
                machi = false
            )
        }
    }

    fun reposition() {
        val hitResult = hitResult ?: return
        val mahjongTileEntity = hitResult.entity as MahjongTileEntity
        val mahjongTable = mahjongTileEntity.mahjongTable
        val remainingAmount = { code: Int -> mahjongTable?.remainingTileCount(code) ?: 0 }
        machiOfTarget?.also { options ->
            machiOfTargetItems?.forEach { remove(it) }
            machiOfTargetItems = buildList {
                options.forEach { tile, (han, furiten) ->
                    val hintItem = TileHintItem(
                        scale = tileHints.hudAttribute.scale,
                        tile = tile,
                        remainingAmount = remainingAmount(tile.mahjong4jTile.code),
                        remainingAmountVisible = true,
                        noYaku = han == 0,
                        machi = true,
                        furiten = furiten
                    )
                    add(hintItem, 0, 0, hintItem.width, hintItem.height)
                    this += hintItem
                }
            }
        }
        children.forEachIndexed { index, widget ->
            val x = if (index > 0) children[index - 1].let { it.x + it.width } + INTERVAL else 0
            widget.setLocation(x, widget.y)
        }
        val rootX = children.maxOf { it.x + it.width }
        val rootY = children.maxOf { it.y + it.height }
        setSize(rootX, rootY)
    }

    companion object {
        private const val INTERVAL = 12

        /**
         * 會聽的牌跟對應的翻數
         * */
        private var requestedTile: MahjongTile? = null

        fun receiveMachi(tile: MahjongTile?, options: Map<MahjongTile, Pair<Int, Boolean>>) {
            if (requestedTile != null && (tile == null || requestedTile == tile)) machiOfTarget = options
        }

        private var machiOfTarget: Map<MahjongTile, Pair<Int, Boolean>>? = null
            set(value) {
                field = value
                MyMahjongClient.hud?.reposition()
            }
    }

    /**
     * furiten 會顯示在牌的上方, remainingAmount 或者 noYaku 會顯示在牌的下方
     *
     * @param scale 渲染的比例, 不適用於文字
     * @param tile 要渲染的牌
     * @param furiten 是否是振聽
     * @param remainingAmount 剩下的張數
     * @param remainingAmountVisible 是否要顯示剩下的張數
     * @param noYaku 無役
     * @param machi 待取
     * */
    class TileHintItem(
        var scale: Double,
        tile: MahjongTile,
        furiten: Boolean = false,
        remainingAmount: Int,
        remainingAmountVisible: Boolean,
        noYaku: Boolean = false,
        machi: Boolean = false,
    ) : WPlainPanel() {
        private val client = MinecraftClient.getInstance()
        private val furitenWidget: WLabel
        private val tileWidget: WMahjongTile
        private val remainingAmountWidget: WLabel
        private val furitenText get() = Text.translatable("$MOD_ID.game.furiten")
        private val noYakuText get() = Text.translatable("$MOD_ID.game.no_yaku")
        private val tilesLeftText = { amount: Int -> Text.translatable("$MOD_ID.game.tiles_left", amount) }

        init {
            val furitenWidth = client.textRenderer.getWidth(furitenText)
            val tileWidth = (HINT_WIDTH * scale).toInt()
            val remainingAmountWidth = client.textRenderer.getWidth(tilesLeftText(remainingAmount))
            val width = maxOf(furitenWidth, tileWidth, remainingAmountWidth) + INSET * 2 //取最大的部件寬度當作寬度
            val height = (HINT_HEIGHT * scale + MARGIN * 2 + client.textRenderer.fontHeight * 2 + INSET * 2).toInt()
            setSize(width, height)
            furitenWidget = label(
                x = 0,
                y = INSET,
                width = width,
                height = client.textRenderer.fontHeight,
                text = if (furiten) furitenText else Text.of(""),
                horizontalAlignment = HorizontalAlignment.CENTER,
                verticalAlignment = VerticalAlignment.CENTER,
                color = Color.PURPLE_DYE.toRgb()
            )
            tileWidget = mahjongTile(
                x = ((width - tileWidth) / 2.0).toInt(),
                y = furitenWidget.let { it.y + it.height } + MARGIN,
                width = tileWidth,
                height = (HINT_HEIGHT * scale).toInt(),
                mahjongTile = tile,
            )
            remainingAmountWidget = label(
                x = 0,
                y = tileWidget.let { it.y + it.height } + MARGIN,
                width = width,
                height = client.textRenderer.fontHeight + INSET,
                text = when {
                    noYaku -> noYakuText
                    remainingAmountVisible -> tilesLeftText(remainingAmount)
                    else -> Text.of("")
                },
                horizontalAlignment = HorizontalAlignment.CENTER,
                verticalAlignment = VerticalAlignment.CENTER,
                color = if (machi) Color.GREEN.toRgb() else Color.WHITE.toRgb()
            )
        }

        var tile: MahjongTile
            get() = tileWidget.mahjongTile
            set(value) {
                tileWidget.mahjongTile = value
            }

        fun setRemainingTiles(amount: Int, visible: Boolean, noYaku: Boolean, machi: Boolean) {
            remainingAmountWidget.text = when {
                noYaku -> noYakuText
                visible -> tilesLeftText(amount)
                else -> Text.of("")
            }
            remainingAmountWidget.color = if (machi) Color.GREEN.toRgb() else Color.WHITE.toRgb()
        }

        companion object {
            const val HINT_WIDTH = 24
            const val HINT_HEIGHT = 32
            const val MARGIN = 3
            const val INSET = 4
        }
    }
}