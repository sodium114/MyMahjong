package sodium.mymahjong.client.gui.screen.yaku_overview

import net.minecraft.client.gui.DrawContext
import net.minecraft.client.gui.tooltip.Tooltip
import net.minecraft.text.Text
import sodium.mymahjong.MOD_ID
import sodium.mymahjong.client.gui.screen.MahjongTableScreen
import sodium.mymahjong.client.gui.screen.MahjongTableUi as UI

class YakuOverviewScreen : MahjongTableScreen(Text.translatable("$MOD_ID.game.mode.riichi")) {
    private val w get() = minOf(width - 16, 420)
    private val h get() = minOf(height - 12, 220)
    private val x get() = (width - w) / 2
    private val y get() = (height - h) / 2
    private var tab = OverviewTab.Han1
    private var index = 0
    private var scroll = 0
    private val item get() = tab.items[index]
    private val bodyHeight get() = h - 134
    private var lines = emptyList<net.minecraft.text.OrderedText>()
    private val maxScroll get() = (lines.size * 11 - bodyHeight).coerceAtLeast(0)

    override fun init() {
        val columns = (OverviewTab.entries.size + 1) / 2
        val step = (w - 17) / columns
        OverviewTab.entries.forEachIndexed { i, option ->
            tableButton(option.title, x + 10 + i % columns * step, y + 9 + i / columns * 20, step - 3, 18, option == tab) {
                tab = option
                index = 0
                scroll = 0
                rebuild()
            }.tooltip = Tooltip.of(option.title)
        }
        lines = textRenderer.wrapLines(item.subtitle.text.copy().append("  ").append(item.description), w - 38)
        scroll = scroll.coerceIn(0, maxScroll)
        tableButton(Text.literal("<"), x + 10, y + h - 27, 22, 18) { select(-1) }.active = index > 0
        tableButton(Text.literal(">"), x + 91, y + h - 27, 22, 18) { select(1) }.active = index < tab.items.lastIndex
        tableButton(Text.translatable("$MOD_ID.gui.button.confirm"), x + w - 78, y + h - 27, 68, 18, true) { close() }
    }

    private fun select(delta: Int) {
        index += delta
        scroll = 0
        rebuild()
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontalAmount: Double, verticalAmount: Double): Boolean {
        scroll = (scroll - (verticalAmount * 15).toInt()).coerceIn(0, maxScroll)
        return true
    }

    override fun renderPanel(context: DrawContext, mouseX: Int, mouseY: Int) {
        UI.panel(context, x, y, w, h)
        context.fill(x + 10, y + 51, x + w - 10, y + h - 33, UI.CARD)
        label(context, item.title.string, x + 17, y + 57, w - 34, UI.GOLD)
        val top = y + 72
        context.enableScissor(x + 15, top, x + w - 14, top + bodyHeight)
        lines.forEachIndexed { i, line -> context.drawText(textRenderer, line, x + 17, top + 11 * i - scroll, UI.TEXT, false) }
        context.disableScissor()
        if (maxScroll > 0) {
            val start = top + scroll * (bodyHeight - 10) / maxScroll
            context.fill(x + w - 15, start, x + w - 13, start + 10, UI.JADE)
        }
        val groups = item.tiles
        val count = groups.sumOf { it.size }
        val step = minOf(17, (w - 34 - groups.size * 3) / count.coerceAtLeast(1))
        var tx = x + (w - count * step - (groups.size - 1) * 3) / 2
        groups.forEach { group ->
            group.forEach { tile(context, it, tx, y + h - 59, step - 1); tx += step }
            tx += 3
        }
        val counter = "${index + 1} / ${tab.items.size}"
        label(context, counter, x + 61 - textRenderer.getWidth(counter) / 2, y + h - 22, 54, UI.MUTED)
    }
}
