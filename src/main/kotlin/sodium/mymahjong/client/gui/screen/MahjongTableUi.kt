package sodium.mymahjong.client.gui.screen

import net.minecraft.client.MinecraftClient
import net.minecraft.client.gui.PlayerSkinDrawer
import net.minecraft.client.util.DefaultSkinHelper
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile
import java.util.UUID
import net.minecraft.client.font.TextRenderer
import net.minecraft.client.gui.DrawContext
import net.minecraft.client.gui.screen.Screen
import net.minecraft.client.gui.widget.ButtonWidget
import net.minecraft.text.Text

/** Shared visual language for the table and in-game choice screens. */
internal object MahjongTableUi {
    const val PANEL = 0xFF23383A.toInt()
    const val CARD = 0xFF324C4E.toInt()
    const val BORDER = 0xFF608280.toInt()
    const val GOLD = 0xFFE8C88D.toInt()
    const val TEXT = 0xFFF1EDE1.toInt()
    const val MUTED = 0xFFB7C9C2.toInt()
    const val JADE = 0xFF83DBAF.toInt()
    const val RED = 0xFFF29282.toInt()

    /** Coordinates refer to the horizontal center and top of the text. */
    fun prompt(context: DrawContext, text: String, cx: Int, y: Int) {
        val font = MinecraftClient.getInstance().textRenderer
        val half = (font.getWidth(text) + 1) / 2
        context.fill(cx - half - 5, y - 4, cx + half + 5, y + 13, 0xA0000000.toInt())
        context.drawCenteredTextWithShadow(font, text, cx, y, 0xFFFFFFFF.toInt())
    }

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

    // Screen.render draws the background before its widgets. Keep dimming behind the panel.
    final override fun renderBackground(context: DrawContext, mouseX: Int, mouseY: Int, delta: Float) {
        context.fill(0, 0, width, height, 0x64000000)
        renderPanel(context, mouseX, mouseY)
    }

    protected abstract fun renderPanel(context: DrawContext, mouseX: Int, mouseY: Int)

    protected fun tableButton(
        label: Text, x: Int, y: Int, width: Int, height: Int, primary: Boolean = false, action: () -> Unit,
    ): ButtonWidget = addDrawableChild(TableButton(label, x, y, width, height, primary, action))

    protected fun label(ctx: DrawContext, value: String, x: Int, y: Int, limit: Int, color: Int = MahjongTableUi.TEXT) =
        MahjongTableUi.text(ctx, textRenderer, Text.literal(value), x, y, limit, color)

    protected fun rightLabel(ctx: DrawContext, value: String, right: Int, y: Int, color: Int) {
        ctx.drawText(textRenderer, value, right - textRenderer.getWidth(value), y, color, false)
    }

    protected fun face(ctx: DrawContext, uuid: String, bot: Int?, x: Int, y: Int) {
        if (bot != null) {
            tile(ctx, MahjongTile.entries.getOrNull(bot) ?: MahjongTile.S1, x + 2, y, 12)
        } else {
            val id = runCatching { UUID.fromString(uuid) }.getOrNull() ?: return
            val skin = client?.networkHandler?.getPlayerListEntry(id)?.skinTextures ?: DefaultSkinHelper.getSkinTextures(id)
            PlayerSkinDrawer.draw(ctx, skin.texture(), x, y, 16, true, false)
        }
    }

    protected fun tile(ctx: DrawContext, tile: MahjongTile, x: Int, y: Int, w: Int) {
        if (tile == MahjongTile.UNKNOWN) ctx.fill(x, y, x + w, y + w * 4 / 3, MahjongTableUi.JADE)
        else io.github.cottonmc.cotton.gui.client.ScreenDrawing.texturedRect(
            ctx, x, y, w, w * 4 / 3, tile.surfaceIdentifier, -1
        )
    }

    protected fun rebuild() {
        clearChildren()
        init()
    }

    private class TableButton(
        label: Text, x: Int, y: Int, width: Int, height: Int, private val primary: Boolean, action: () -> Unit,
    ) : ButtonWidget(x, y, width, height, label, { action() }, DEFAULT_NARRATION_SUPPLIER) {
        override fun renderWidget(context: DrawContext, mouseX: Int, mouseY: Int, delta: Float) {
            val hovered = isHovered || isFocused
            val fill = when {
                !active -> 0xFF2A3E40.toInt()
                primary && hovered -> 0xFF258465.toInt()
                primary -> 0xFF196F56.toInt()
                hovered -> 0xFF406061.toInt()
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
