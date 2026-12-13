package sodium.mymahjong.client.gui.screen

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper
import net.minecraft.client.gui.DrawContext
import net.minecraft.client.gui.screen.Screen
import net.minecraft.client.gui.tooltip.Tooltip
import net.minecraft.client.gui.widget.ButtonWidget
import net.minecraft.client.gui.widget.TextFieldWidget
import net.minecraft.client.option.KeyBinding
import net.minecraft.client.util.InputUtil
import net.minecraft.text.Text
import org.lwjgl.glfw.GLFW
import kotlin.math.roundToInt
import sodium.mymahjong.MOD_ID
import sodium.mymahjong.MyMahjongClient
import sodium.mymahjong.client.ModConfig
import sodium.mymahjong.client.gui.screen.MahjongTableUi as UI
import sodium.mymahjong.game.mahjong.riichi.model.MahjongGameBehavior
import sodium.mymahjong.network.mahjong_game.MahjongGamePayload
import sodium.mymahjong.network.sendPayloadToServer

class ConfigScreen private constructor(private val parent: Screen?) :
    MahjongTableScreen(Text.translatable("config.$MOD_ID.title")) {
    companion object {
        fun build(parent: Screen? = null): Screen = ConfigScreen(parent)
    }

    private val config = MyMahjongClient.config
    private val defaults = ModConfig()
    private val keys = listOf(MyMahjongClient.hudPositionEditorKey, MyMahjongClient.yakuOverviewKey)
    private val bindings = keys.map { KeyBindingHelper.getBoundKeyOf(it) }.toMutableList()
    private var listening = -1
    private var mandarin = config.mandarinVoice
    private var discard = config.discardVolume.coerceIn(0, 100)
    private var calls = config.callVolume.coerceIn(0, 100)
    private var general = config.displayTableLabels
    private val hints = config.tileHints.copy()
    private val quick = config.quickActions.copy()
    private var scale = (hints.hudAttribute.scale * 100).roundToInt().toString()
    private var hintsColor = "%08X".format(hints.hudAttribute.backgroundColor)
    private var quickColor = "%08X".format(quick.hudAttribute.backgroundColor)
    private var tab = 0
    private val w get() = minOf(width - 16, 370)
    private val h get() = minOf(height - 12, 202)
    private val x get() = (width - w) / 2
    private val y get() = (height - h) / 2
    private val step get() = (h - 78) / (when (tab) { 2 -> 6; 3 -> 4; else -> 3 })
    private val valueX get() = x + w - 152
    private fun row(i: Int) = y + 47 + step * i
    private fun tr(key: String) = Text.translatable("config.$MOD_ID.$key")
    private val labels = mutableListOf<Text>()
    private lateinit var confirm: ButtonWidget
    private val validHints get() = scale.toIntOrNull() in 0..500 && hintsColor.length == 8
    private val valid get() = validHints && quickColor.length == 8
    private val resetText = Text.translatable("$MOD_ID.gui.table.reset")
    private val inputBorders = mutableListOf<(DrawContext) -> Unit>()
    private val tabs = listOf(Text.translatable("$MOD_ID.gui.table.general"), tr("tile_hints"), tr("quick_actions"), tr("voice"))

    private fun resetAt(top: Int, reset: () -> Unit): ButtonWidget =
        tableButton(resetText, valueX + 104, top, 38, step - 2) {
            reset()
            rebuild()
        }

    override fun init() {
        labels.clear()
        inputBorders.clear()
        val tw = (w - 17) / tabs.size
        tabs.forEachIndexed { i, t ->
            tableButton(t, x + 10 + i * tw, y + 24, tw - 3, 18, tab == i) { tab = i; rebuild() }
        }
        val footer = y + h - 26
        tableButton(Text.translatable("gui.cancel"), x + w - 159, footer, 72, 18) { close() }
        confirm = tableButton(Text.translatable("$MOD_ID.gui.button.confirm"), x + w - 83, footer, 73, 18, true) { save() }
        confirm.active = valid
        when (tab) {
            3 -> {
                labels += tr("voice.pack")
                tableButton(tr(if (mandarin) "voice.mandarin" else "voice.original"), valueX, row(0), 100, step - 2) {
                    mandarin = !mandarin
                    rebuild()
                }
                resetAt(row(0)) { mandarin = false }.active = mandarin
                volumeRow("voice.discard", discard) { discard = it }
                volumeRow("voice.call", calls) { calls = it }
                labels += tr("voice.preview")
                tableButton(tr("voice.tile"), valueX, row(3), 69, step - 2) {
                    sodium.mymahjong.client.VoicePlayer.sound("discard.m1", mandarin, discard)
                }.active = discard > 0
                tableButton(tr("voice.pon"), valueX + 73, row(3), 69, step - 2) {
                    sodium.mymahjong.client.VoicePlayer.sound("pon", mandarin, calls)
                }.active = calls > 0
            }
            0 -> {
                toggle("display_table_labels", general, defaults.displayTableLabels) { general = it }
                keys.forEachIndexed { i, key ->
                    val top = row(labels.size)
                    labels += Text.translatable(key.translationKey)
                    resetAt(top) { bindings[i] = key.defaultKey }.active = bindings[i] != key.defaultKey
                    val text = if (i == listening) Text.literal("> ... <") else bindings[i].localizedText
                    tableButton(text, valueX, top, 100, step - 2, listening == i) { listening = i; rebuild() }
                        .tooltip = Tooltip.of(Text.translatable("config.$MOD_ID.tooltip." +
                            if (i == 0) "hud_position_editor" else "yaku_overview", bindings[i].localizedText))
                }
            }
            1 -> {
                toggle("hud.display", hints.displayHud, defaults.tileHints.displayHud) { hints.displayHud = it }
                field("hud.scale", scale, (defaults.tileHints.hudAttribute.scale * 100).roundToInt().toString(), false) { scale = it }
                field("hud.background_color", hintsColor, "%08X".format(defaults.tileHints.hudAttribute.backgroundColor), true) { hintsColor = it }
            }
            2 -> {
                toggle("hud.display_when_playing", quick.displayHudWhenPlaying, defaults.quickActions.displayHudWhenPlaying) { quick.displayHudWhenPlaying = it }
                field("hud.background_color", quickColor, "%08X".format(defaults.quickActions.hudAttribute.backgroundColor), true) { quickColor = it }
                toggle("quick_actions.auto_arrange", quick.autoArrange, defaults.quickActions.autoArrange) { quick.autoArrange = it }
                toggle("quick_actions.auto_call_win", quick.autoCallWin, defaults.quickActions.autoCallWin, true) { quick.autoCallWin = it }
                toggle("quick_actions.no_chii_pon_kan", quick.noChiiPonKan, defaults.quickActions.noChiiPonKan, true) { quick.noChiiPonKan = it }
                toggle("quick_actions.auto_draw_and_discard", quick.autoDrawAndDiscard, defaults.quickActions.autoDrawAndDiscard, true) { quick.autoDrawAndDiscard = it }
            }
        }
    }

    private fun volumeRow(key: String, value: Int, set: (Int) -> Unit) {
        val top = row(labels.size)
        labels += tr(key)
        fun change(delta: Int) {
            set((value + delta).coerceIn(0, 100))
            rebuild()
        }
        tableButton(Text.literal("-"), valueX, top, 23, step - 2) { change(-10) }.active = value > 0
        tableButton(Text.literal("$value%"), valueX + 25, top, 50, step - 2) {
            set(if (value == 0) 100 else 0)
            rebuild()
        }
        tableButton(Text.literal("+"), valueX + 77, top, 23, step - 2) { change(10) }.active = value < 100
        resetAt(top) { set(100) }.active = value != 100
    }

    private fun toggle(key: String, value: Boolean, default: Boolean, resets: Boolean = false, set: (Boolean) -> Unit) {
        val top = row(labels.size)
        labels += tr(key)
        resetAt(top) { set(default) }.active = value != default
        val caption = Text.translatable("$MOD_ID.game.${if (value) "enabled" else "disabled"}")
        val button = tableButton(caption, valueX, top, 100, step - 2, value) { set(!value); rebuild() }
        if (resets) button.tooltip = Tooltip.of(tr("tooltip.auto_reset"))
    }

    private fun field(key: String, value: String, default: String, color: Boolean, set: (String) -> Unit) {
        val top = row(labels.size)
        val caption = tr(key)
        labels += caption
        val reset = resetAt(top) { set(default) }
        val left = valueX + if (color) 21 else 22
        val boxWidth = if (color) 79 else 56
        val field = object : TextFieldWidget(textRenderer, left + 5, top + (step - 10) / 2, boxWidth - 10, 10, caption) {
            override fun isMouseOver(mouseX: Double, mouseY: Double): Boolean =
                mouseX >= left && mouseX < left + boxWidth && mouseY >= top && mouseY < top + step - 2
        }
        field.setDrawsBackground(false)
        field.setMaxLength(if (color) 8 else 3)
        field.setTextPredicate { s -> s.all { it in '0'..'9' || (color && it.lowercaseChar() in 'a'..'f') } }
        field.text = value
        val controls = if (color) emptyList() else listOf(-10, 10).map { delta ->
            tableButton(Text.literal(if (delta < 0) "−" else "+"), valueX + if (delta < 0) 0 else 81,
                top, 19, step - 2) {
                field.text = ((field.text.toIntOrNull() ?: 100) + delta).coerceIn(0, 500).toString()
            }
        }
        var ok = true
        fun update(s: String) {
            ok = if (color) s.length == 8 else s.toIntOrNull() in 0..500
            field.setEditableColor(if (ok) UI.TEXT else UI.RED)
            reset.active = !s.equals(default, ignoreCase = true)
            if (!color) {
                controls[0].active = s.toIntOrNull() != 0
                controls[1].active = s.toIntOrNull() != 500
            }
            set(s)
            confirm.active = valid
        }
        update(value)
        field.setChangedListener(::update)
        addDrawableChild(field)
        inputBorders += { ctx ->
            ctx.fill(left, top, left + boxWidth, top + step - 2, 0xFF182C30.toInt())
            val border = when {
                !ok -> UI.RED
                field.isFocused -> UI.GOLD
                else -> UI.BORDER
            }
            ctx.drawBorder(left, top, boxWidth, step - 2, border)
            if (color) {
                val cy = top + (step - 14) / 2
                for (i in 0..3) for (j in 0..2) {
                    val px = valueX + i * 4
                    val py = cy + j * 4
                    ctx.fill(px, py, px + 4, py + 4, if ((i+j) % 2 == 0) 0xFFA2B4B2.toInt() else UI.CARD)
                }
                if (ok) ctx.fill(valueX, cy, valueX + 16, cy + 12, field.text.toLong(16).toInt())
                ctx.drawBorder(valueX, cy, 16, 12, border)
            }
        }
    }

    override fun renderPanel(context: DrawContext, mouseX: Int, mouseY: Int) {
        UI.panel(context, x, y, w, h)
        label(context, title.string, x + 11, y + 10, w - 22, UI.GOLD)
        labels.forEachIndexed { i, t ->
            val top = row(i)
            context.fill(x + 10, top, valueX - 3, top + step - 2, UI.CARD)
            val suffix = when {
                tab == 1 && i == 1 -> "0–500%"
                (tab == 1 && i == 2) || (tab == 2 && i == 1) -> "AARRGGBB"
                else -> ""
            }
            val line = top + (step - 10) / 2
            if (tab == 2 && i >= 3) context.fill(x + 10, top, x + 12, top + step - 2, UI.GOLD)
            label(context, t.string, x + 15, line, w - 181 - textRenderer.getWidth(suffix))
            rightLabel(context, suffix, valueX - 9, line, UI.MUTED)
        }
        inputBorders.forEach { it(context) }
        if (tab == 2 && valid) {
            context.fill(x + 10, y + h - 21, x + 12, y + h - 12, UI.GOLD)
            label(context, tr("tooltip.auto_reset").string, x + 16, y + h - 21, w - 182, UI.MUTED)
        }
        if (!valid) {
            val invalid = if (!validHints) 1 else 2
            val hint = if (invalid == 1 && scale.toIntOrNull() !in 0..500) "0–500%" else "AARRGGBB"
            label(context, "${tabs[invalid].string} · $hint", x + 11, y + h - 21, w - 176, UI.RED)
        } else if (listening >= 0) {
            label(context, "Esc → ${InputUtil.UNKNOWN_KEY.localizedText.string}", x + 11, y + h - 21, w - 176, UI.MUTED)

        }
    }

    private fun bind(key: InputUtil.Key): Boolean {
        bindings[listening] = key
        listening = -1
        rebuild()
        return true
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean =
        if (listening >= 0) bind(if (keyCode == GLFW.GLFW_KEY_ESCAPE) InputUtil.UNKNOWN_KEY else InputUtil.fromKeyCode(keyCode, scanCode))
        else super.keyPressed(keyCode, scanCode, modifiers)

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean =
        if (listening >= 0) bind(InputUtil.Type.MOUSE.createFromCode(button)) else super.mouseClicked(mouseX, mouseY, button)

    private fun save() {
        if (!valid) return
        val arrangeChanged = config.quickActions.autoArrange != quick.autoArrange
        config.mandarinVoice = mandarin
        config.discardVolume = discard
        config.callVolume = calls
        config.displayTableLabels = general
        config.tileHints.displayHud = hints.displayHud
        config.tileHints.hudAttribute.scale = scale.toInt() / 100.0
        config.tileHints.hudAttribute.backgroundColor = hintsColor.toLong(16).toInt()
        config.quickActions.apply {
            displayHudWhenPlaying = quick.displayHudWhenPlaying
            hudAttribute.backgroundColor = quickColor.toLong(16).toInt()
            autoArrange = quick.autoArrange
            autoCallWin = quick.autoCallWin
            noChiiPonKan = quick.noChiiPonKan
            autoDrawAndDiscard = quick.autoDrawAndDiscard
        }
        if (keys.indices.any { KeyBindingHelper.getBoundKeyOf(keys[it]) != bindings[it] }) {
            keys.forEachIndexed { i, key -> key.setBoundKey(bindings[i]) }
            KeyBinding.updateKeysByCode()
            client?.options?.write()
        }
        MyMahjongClient.saveConfig()
        MyMahjongClient.hud?.refresh()
        if (arrangeChanged && client?.world != null) sendPayloadToServer(payload = MahjongGamePayload(
            behavior = MahjongGameBehavior.AUTO_ARRANGE, extraData = quick.autoArrange.toString()))
        close()
    }

    override fun close() { client?.setScreen(parent) }
}
