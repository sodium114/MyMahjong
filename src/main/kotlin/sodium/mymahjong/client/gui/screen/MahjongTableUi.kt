package sodium.mymahjong.client.gui.screen

import net.minecraft.client.MinecraftClient
import net.minecraft.client.font.TextRenderer
import net.minecraft.client.gui.DrawContext
import net.minecraft.client.gui.screen.Screen
import net.minecraft.client.gui.widget.ButtonWidget
import net.minecraft.text.Text

/** Shared visual language for the table and in-game choice screens. */
internal object MahjongTableUi {
    const val PANEL = 0xFF182427.toInt()
    const val CARD = 0xFF223134.toInt()
    const val BORDER = 0xFF405656.toInt()
    const val GOLD = 0xFFE8C88D.toInt()
    const val TEXT = 0xFFF1EDE1.toInt()
    const val MUTED = 0xFFB7C9C2.toInt()
    const val JADE = 0xFF83DBAF.toInt()
    const val RED = 0xFFF29282.toInt()

    fun panel(context: DrawContext, x: Int, y: Int, w: Int, h: Int) {
        context.fill(x + 3, y + 4, x + w + 3, y + h + 4, 0x88000000.toInt())
        context.fill(x, y, x + w, y + h, PANEL)
        context.drawBorder(x, y, w, h, BORDER)
        context.fill(x + 1, y + 1, x + w - 1, y + 3, GOLD)
    }

    fun trim(renderer: TextRenderer, text: Text, maxWidth: Int): String {
        val string = text.string
        if (maxWidth <= 0) return ""
        if (renderer.getWidth(string) <= maxWidth) return string
        return renderer.trimToWidth(string, maxWidth - renderer.getWidth("…")) + "…"
    }

    fun text(context: DrawContext, renderer: TextRenderer, text: Text, x: Int, y: Int, maxWidth: Int, color: Int) {
        context.drawText(renderer, trim(renderer, text, maxWidth), x, y, color, false)
    }
}

abstract class MahjongTableScreen(title: Text) : Screen(title) {
    override fun shouldPause(): Boolean = false

    override fun renderBackground(context: DrawContext, mouseX: Int, mouseY: Int, delta: Float) {
        context.fill(0, 0, width, height, 0x64000000)
    }

    protected fun tableButton(
        label: Text, x: Int, y: Int, width: Int, height: Int, primary: Boolean = false, action: () -> Unit,
    ): ButtonWidget = addDrawableChild(TableButton(label, x, y, width, height, primary, action))

    private class TableButton(
        label: Text, x: Int, y: Int, width: Int, height: Int, private val primary: Boolean, action: () -> Unit,
    ) : ButtonWidget(x, y, width, height, label, { action() }, DEFAULT_NARRATION_SUPPLIER) {
        override fun renderWidget(context: DrawContext, mouseX: Int, mouseY: Int, delta: Float) {
            val hovered = isHovered || isFocused
            val fill = when {
                !active -> 0xFF293334.toInt()
                primary && hovered -> 0xFF2E7763.toInt()
                primary -> 0xFF235E4E.toInt()
                hovered -> 0xFF394D50.toInt()
                else -> MahjongTableUi.CARD
            }
            val outline = if (active && hovered) MahjongTableUi.GOLD else MahjongTableUi.BORDER
            context.fill(x, y, x + width, y + height, fill)
            context.drawBorder(x, y, width, height, outline)
            val renderer = MinecraftClient.getInstance().textRenderer
            val text = MahjongTableUi.trim(renderer, message, width - 8)
            context.drawText(renderer, text, x + (width - renderer.getWidth(text)) / 2,
                y + (height - renderer.fontHeight) / 2 + 1,
                if (active) MahjongTableUi.TEXT else MahjongTableUi.MUTED, false)
        }
    }
}
