package sodium.mymahjong.client.gui.screen

import net.minecraft.client.gui.DrawContext
import net.minecraft.client.gui.widget.ButtonWidget
import net.minecraft.text.Text
import sodium.mymahjong.MOD_ID
import sodium.mymahjong.blockentity.MahjongTableBlockEntity
import sodium.mymahjong.client.gui.widget.WMahjongTile
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTableBehavior
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile
import sodium.mymahjong.network.mahjong_table.MahjongTablePayload
import sodium.mymahjong.network.sendPayloadToServer

/** The first screen shown on interacting with a table. */
class MahjongTableJoinScreen(
    private val mahjongTable: MahjongTableBlockEntity,
) : MahjongTableScreen(Text.translatable("$MOD_ID.game.mode.title")) {
    private val tile = WMahjongTile(MahjongTile.S1).apply { setSize(19, 26) }
    private val panelWidth get() = minOf(width - 16, 300)
    private val left get() = (width - panelWidth) / 2
    private val top get() = (height - 124) / 2
    private val seated get() = mahjongTable.players.count { it.isNotEmpty() }
    private val joined get() = client?.player?.uuidAsString in mahjongTable.players
    private lateinit var join: ButtonWidget
    private var requestRetryAt = 0L

    override fun init() {
        val buttonWidth = (panelWidth - 30) / 2
        tableButton(Text.translatable("gui.back"), left + 12, top + 92, buttonWidth, 20) { close() }
        join = tableButton(Text.empty(), left + panelWidth - buttonWidth - 12, top + 92, buttonWidth, 20, true) {
            if (System.nanoTime() >= requestRetryAt) {
                requestRetryAt = System.nanoTime() + 2_000_000_000L
                sendPayloadToServer(MahjongTablePayload(
                    if (joined) MahjongTableBehavior.ENTER_ROOM else MahjongTableBehavior.JOIN, mahjongTable.pos
                ))
                refreshButton()
            }
        }
        refreshButton()
    }

    override fun tick() = refreshButton()

    private fun refreshButton() {
        join.message = Text.translatable(if (joined) "$MOD_ID.gui.mode.enter_room" else "$MOD_ID.gui.button.join")
        join.active = System.nanoTime() >= requestRetryAt && !mahjongTable.playing && (joined || seated < 4)
    }

    override fun render(context: DrawContext, mouseX: Int, mouseY: Int, delta: Float) {
        MahjongTableUi.panel(context, left, top, panelWidth, 124)
        tile.paint(context, left + 13, top + 13, mouseX, mouseY)
        MahjongTableUi.text(context, textRenderer, title, left + 42, top + 15, panelWidth - 55, MahjongTableUi.GOLD)
        MahjongTableUi.text(context, textRenderer, mahjongTable.mode.toText(), left + 42, top + 30,
            panelWidth - 55, MahjongTableUi.TEXT)
        context.fill(left + 12, top + 48, left + panelWidth - 12, top + 82, MahjongTableUi.CARD)
        val status = when {
            mahjongTable.playing -> "playing"
            seated >= 4 && !joined -> "full"
            joined -> "joined"
            else -> "open"
        }
        MahjongTableUi.text(context, textRenderer, Text.translatable("$MOD_ID.gui.table.seats", seated),
            left + 20, top + 54, panelWidth - 40, MahjongTableUi.TEXT)
        MahjongTableUi.text(context, textRenderer, Text.translatable("$MOD_ID.gui.table.$status"),
            left + 20, top + 68, panelWidth - 40, MahjongTableUi.MUTED)
        super.render(context, mouseX, mouseY, delta)
    }
}
