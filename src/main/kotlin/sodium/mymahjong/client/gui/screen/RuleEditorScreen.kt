package sodium.mymahjong.client.gui.screen

import net.minecraft.client.gui.DrawContext
import net.minecraft.client.gui.widget.ButtonWidget
import net.minecraft.client.gui.widget.TextFieldWidget
import net.minecraft.text.Text
import sodium.mymahjong.MOD_ID
import sodium.mymahjong.blockentity.MahjongTableBlockEntity
import sodium.mymahjong.game.mahjong.riichi.model.MahjongRule
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTableBehavior
import sodium.mymahjong.network.mahjong_table.MahjongTablePayload
import sodium.mymahjong.network.sendPayloadToServer

class RuleEditorScreen(
    private val mahjongTable: MahjongTableBlockEntity,
    rule: MahjongRule,
) : MahjongTableScreen(Text.translatable("$MOD_ID.gui.button.edit_rules")) {
    private val editing = rule.copy()
    private var page = 0
    private var starting = editing.startingPoints.toString()
    private var minimum = editing.minPointsToWin.toString()
    private val panelWidth get() = minOf(width - 16, 346)
    private val panelHeight get() = minOf(height - 12, 205)
    private val left get() = (width - panelWidth) / 2
    private val top get() = (height - panelHeight) / 2
    private val rowHeight get() = (panelHeight - 78) / 4
    private val valueWidth get() = minOf(137, panelWidth / 2 - 17)
    private lateinit var save: ButtonWidget
    private lateinit var apply: ButtonWidget
    private val valid get() = starting.toIntOrNull()?.let { first ->
        first in MahjongRule.MIN_POINTS..MahjongRule.MAX_POINTS &&
            minimum.toIntOrNull()?.let { it in first..MahjongRule.MAX_POINTS } == true
    } == true

    private data class Row(val key: String, val value: () -> Text, val step: ((Int) -> Unit)? = null)

    private fun <T> cycle(key: String, options: List<T>, get: () -> T, set: (T) -> Unit, display: (T) -> Text) =
        Row(key, { display(get()) }) { step -> set(options[Math.floorMod(options.indexOf(get()) + step, options.size)]) }

    private fun toggle(key: String, get: () -> Boolean, set: (Boolean) -> Unit) =
        Row(key, { Text.translatable("$MOD_ID.game.${if (get()) "enabled" else "disabled"}") }) { set(!get()) }

    private val pages = listOf(listOf(
        cycle("length", MahjongRule.GameLength.entries, { editing.length }, { editing.length = it }) { it.toText() },
        cycle("thinking_time", MahjongRule.ThinkingTime.entries, { editing.thinkingTime }, { editing.thinkingTime = it }) { it.toText() },
        Row("starting_points", { Text.literal(starting) }),
        Row("min_points_to_win", { Text.literal(minimum) }),
    ), listOf(
        cycle("minimum_han", MahjongRule.MinimumHan.entries, { editing.minimumHan }, { editing.minimumHan = it }) { it.toText() },
        cycle("red_five", MahjongRule.RedFive.entries, { editing.redFive }, { editing.redFive = it }) { it.toText() },
        toggle("spectate", { editing.spectate }, { editing.spectate = it }),
        toggle("open_tanyao", { editing.openTanyao }, { editing.openTanyao = it }),
    ))

    override fun init() {
        val tabs = listOf("tab_points", "tab_play")
        val tabWidth = (panelWidth - 24) / 2
        tabs.forEachIndexed { index, key ->
            tableButton(Text.translatable("$MOD_ID.gui.sichuan_rule.$key"), left + 10 + index * (tabWidth + 4),
                top + 25, tabWidth, 18, primary = page == index) {
                if (page != index) {
                    page = index
                    clearChildren()
                    init()
                }
            }
        }
        val right = left + panelWidth - 12
        pages[page].forEachIndexed { index, row ->
            val y = rowTop(index) + 2
            val step = row.step
            if (step != null) {
                tableButton(Text.literal("‹"), right - valueWidth, y, 18, rowHeight - 6) { step(-1) }
                tableButton(Text.literal("›"), right - 18, y, 18, rowHeight - 6) { step(1) }
            } else {
                val field = TextFieldWidget(textRenderer, right - valueWidth, y, valueWidth, rowHeight - 6,
                    Text.translatable("$MOD_ID.game.${row.key}"))
                field.setMaxLength(6)
                field.setTextPredicate { value -> value.all { it in '0'..'9' } }
                field.text = if (index == 2) starting else minimum
                field.setChangedListener { value ->
                    if (index == 2) starting = value else minimum = value
                    refreshButtons()
                }
                addDrawableChild(field)
            }
        }
        val footer = top + panelHeight - 26
        val actionWidth = minOf(72, (panelWidth - 36) / 3)
        tableButton(Text.translatable("gui.cancel"), right - 3 * actionWidth - 8, footer, actionWidth, 18) { close() }
        apply = tableButton(Text.translatable("$MOD_ID.gui.button.apply"), right - 2 * actionWidth - 4,
            footer, actionWidth, 18) { saveRules(false) }
        save = tableButton(Text.translatable("$MOD_ID.gui.button.confirm"), right - actionWidth,
            footer, actionWidth, 18, true) { saveRules(true) }
        refreshButtons()
    }

    override fun close() {
        client?.setScreen(MahjongTableWaitingScreen(mahjongTable))
    }

    override fun tick() {
        if (mahjongTable.playing) client?.setScreen(null)
    }

    private fun saveRules(closeAfter: Boolean) {
        if (!valid || mahjongTable.playing) return
        editing.startingPoints = starting.toInt()
        editing.minPointsToWin = minimum.toInt()
        sendPayloadToServer(MahjongTablePayload(MahjongTableBehavior.CHANGE_RULE, mahjongTable.pos, editing.toJsonString()))
        if (closeAfter) close()
    }

    private fun refreshButtons() {
        save.active = valid
        apply.active = valid
    }

    override fun render(context: DrawContext, mouseX: Int, mouseY: Int, delta: Float) {
        MahjongTableUi.panel(context, left, top, panelWidth, panelHeight)
        val heading = title.copy().append(" · ").append(Text.translatable("$MOD_ID.game.mode.riichi"))
        MahjongTableUi.text(context, textRenderer, heading, left + 12, top + 11, panelWidth - 24, MahjongTableUi.GOLD)
        pages[page].forEachIndexed { index, row ->
            val y = rowTop(index)
            val textY = y + (rowHeight - textRenderer.fontHeight) / 2 - 1
            val right = left + panelWidth - 12
            context.fill(left + 10, y, left + panelWidth - 10, y + rowHeight - 2, MahjongTableUi.CARD)
            MahjongTableUi.text(context, textRenderer, Text.translatable("$MOD_ID.game.${row.key}"), left + 14,
                textY, panelWidth - valueWidth - 29, MahjongTableUi.TEXT)
            if (row.step != null) {
                val value = MahjongTableUi.trim(textRenderer, row.value(), valueWidth - 42)
                context.drawText(textRenderer, value, right - valueWidth / 2 - textRenderer.getWidth(value) / 2,
                    textY, MahjongTableUi.JADE, false)
            }
        }
        if (!valid) {
            MahjongTableUi.text(context, textRenderer, Text.translatable("$MOD_ID.gui.invalid_value"),
                left + 12, top + panelHeight - 39, panelWidth - 24, MahjongTableUi.RED)
        }
        super.render(context, mouseX, mouseY, delta)
    }

    private fun rowTop(index: Int) = top + 48 + index * rowHeight
}
