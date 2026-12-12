package sodium.mymahjong.client.gui.screen

import sodium.mymahjong.client.gui.widget.WMahjongTile
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile
import net.minecraft.client.gui.DrawContext
import net.minecraft.text.Text
import net.minecraft.util.math.BlockPos
import sodium.mymahjong.network.sendPayloadToServer
import sodium.mymahjong.network.sichuan_game.SichuanAwait
import sodium.mymahjong.network.sichuan_game.SichuanGameBehavior
import sodium.mymahjong.network.sichuan_game.SichuanGamePayload

class SichuanMeldScreen(
    val tablePos: BlockPos,
    private val token: Long,
    private val choices: Map<String, String>,
    timeoutMs: Long,
    kind: SichuanAwait,
    choiceTiles: Map<String, Int>,
) : MahjongTableScreen(Text.literal(if (kind == SichuanAwait.MELD) "四川麻将 · 碰杠" else "四川麻将 · 胡牌")) {
    private val durationNanos = timeoutMs.coerceAtLeast(1) * 1_000_000
    private val deadline = System.nanoTime() + durationNanos
    private var submitted = false
    private val tileIcons = choiceTiles.mapNotNull { (key, tile) ->
        MahjongTile.entries.getOrNull(tile)?.let { key to WMahjongTile(it).apply { setSize(12, 16) } }
    }.toMap()
    private val buttonWidth get() = minOf(198, width - 34)
    private val panelTop get() = (height - (choices.size + 1) * 24 - 42) / 2

    fun matches(pos: BlockPos, token: Long): Boolean = tablePos == pos && this.token == token

    override fun init() {
        val options = choices.entries.map { it.key to it.value } + ("pass" to "过")
        options.forEachIndexed { index, (value, label) ->
            tableButton(Text.literal(label), (width - buttonWidth) / 2, panelTop + 40 + index * 24,
                buttonWidth, 20, primary = value != "pass") { submit(value) }
        }
    }

    override fun renderPanel(context: DrawContext, mouseX: Int, mouseY: Int) {
        val left = (width - buttonWidth) / 2
        MahjongTableUi.panel(context, left - 8, panelTop, buttonWidth + 16, 44 + (choices.size + 1) * 24)
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, panelTop + 8, MahjongTableUi.GOLD)
        val remaining = (deadline - System.nanoTime()).coerceAtLeast(0)
        val seconds = (remaining + 999_999_999) / 1_000_000_000
        val color = if (seconds <= 5) MahjongTableUi.RED else MahjongTableUi.JADE
        context.drawCenteredTextWithShadow(textRenderer, Text.literal("剩余 ${seconds} 秒"), width / 2, panelTop + 22, color)
        context.fill(left, panelTop + 34, left + buttonWidth, panelTop + 36, MahjongTableUi.BORDER)
        val progress = (buttonWidth * (remaining.toDouble() / durationNanos)).toInt()
        context.fill(left, panelTop + 34, left + progress, panelTop + 36, color)
    }

    override fun render(context: DrawContext, mouseX: Int, mouseY: Int, delta: Float) {
        super.render(context, mouseX, mouseY, delta)
        val left = (width - buttonWidth) / 2
        choices.keys.forEachIndexed { index, key ->
            tileIcons[key]?.paint(context, left + 9, panelTop + 42 + index * 24, mouseX, mouseY)
        }
    }

    override fun tick() {
        if (System.nanoTime() >= deadline) super.close()
    }

    override fun close() = submit("pass")

    private fun submit(choice: String) {
        if (submitted) return
        submitted = true
        if (System.nanoTime() < deadline) {
            sendPayloadToServer(SichuanGamePayload(SichuanGameBehavior.MELD_CHOICE, tablePos, "$token:$choice"))
        }
        super.close()
    }
}
