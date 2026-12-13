package sodium.mymahjong.client.gui.screen

import net.minecraft.client.gui.DrawContext
import net.minecraft.text.Text
import net.minecraft.util.math.BlockPos
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile
import sodium.mymahjong.network.sendPayloadToServer
import sodium.mymahjong.network.sichuan_game.*
import sodium.mymahjong.client.gui.screen.MahjongTableUi as UI

class SichuanVoidScreen(val tablePos: BlockPos, val token: Long, view: SichuanView) :
    MahjongTableScreen(Text.literal("四川麻将 · 请选择定缺")) {
    private val deadline = System.nanoTime() + view.deadlineMs * 1_000_000
    private val counts = List(3) { suit -> view.hand.count { it / 9 == suit } }
    private val column get() = minOf(88, (width - 42) / 3)
    private val left get() = (width - column * 3) / 2
    private val top get() = (height - 119) / 2
    private var sent = false

    override fun init() {
        counts.forEachIndexed { suit, count ->
            val name = listOf("万", "筒", "索")[suit]
            tableButton(Text.literal("缺$name"), left + column * suit + 3, top + 86, column - 6, 21, true) {
                if (!sent && System.nanoTime() < deadline) {
                    sent = true
                    sendPayloadToServer(SichuanGamePayload(SichuanGameBehavior.VOID, tablePos, "$token:$suit"))
                    close()
                }
            }
        }
    }

    override fun shouldCloseOnEsc() = false
    override fun tick() { if (System.nanoTime() >= deadline) close() }

    override fun renderPanel(context: DrawContext, mouseX: Int, mouseY: Int) {
        UI.panel(context, left - 7, top, column * 3 + 14, 119)
        label(context, title.string, left + 4, top + 11, column * 3 - 85, UI.GOLD)
        val seconds = (deadline - System.nanoTime()).coerceAtLeast(0).plus(999_999_999) / 1_000_000_000
        val time = "剩余 ${seconds} 秒"
        UI.prompt(context, time, left + column * 3 - 6 - textRenderer.getWidth(time) / 2, top + 11)
        counts.forEachIndexed { suit, count ->
            val x = left + column * suit
            context.fill(x + 3, top + 27, x + column - 3, top + 84, UI.CARD)
            tile(context, MahjongTile.entries[suit * 9 + 4], x + column / 2 - 11, top + 33, 22)
            val text = "手里 $count 张"
            label(context, text, x + (column - textRenderer.getWidth(text)) / 2, top + 69, column - 6, UI.TEXT)
        }
    }
}
