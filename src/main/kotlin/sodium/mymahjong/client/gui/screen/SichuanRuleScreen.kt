package sodium.mymahjong.client.gui.screen

import net.minecraft.client.gui.DrawContext
import net.minecraft.text.Text
import sodium.mymahjong.MOD_ID
import sodium.mymahjong.blockentity.MahjongTableBlockEntity
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTableBehavior
import sodium.mymahjong.game.mahjong.sichuan.ExchangeDirectionMode
import sodium.mymahjong.game.mahjong.sichuan.PassWinMode
import sodium.mymahjong.game.mahjong.sichuan.SichuanRule
import sodium.mymahjong.network.mahjong_table.MahjongTablePayload
import sodium.mymahjong.network.sendPayloadToServer

class SichuanRuleScreen(
    private val mahjongTable: MahjongTableBlockEntity,
    rule: SichuanRule,
) : MahjongTableScreen(Text.translatable("$MOD_ID.gui.sichuan_rule.title")) {
    private val editing = rule.copy()
    private var page = 0
    private val panelWidth get() = minOf(width - 16, 346)
    private val panelHeight get() = minOf(height - 12, 205)
    private val left get() = (width - panelWidth) / 2
    private val top get() = (height - panelHeight) / 2
    private val rowHeight get() = (panelHeight - 78) / 5
    private val valueWidth get() = minOf(137, panelWidth / 2 - 17)

    private data class RuleRow(
        val label: String,
        val value: () -> Text,
        val step: (Int) -> Unit,
    )

    private fun text(key: String): Text = Text.translatable("$MOD_ID.gui.sichuan_rule.$key")
    private fun number(label: String, get: () -> Int, set: (Int) -> Unit, range: IntRange) =
        RuleRow(label, { Text.literal(get().toString()) }) { step ->
            set(Math.floorMod(get() + step - range.first, range.last - range.first + 1) + range.first)
        }

    private fun toggle(label: String, get: () -> Boolean, set: (Boolean) -> Unit) =
        RuleRow(label, { Text.translatable("$MOD_ID.game.${if (get()) "enabled" else "disabled"}") }) { set(!get()) }

    private fun <T> options(label: String, values: List<T>, get: () -> T, set: (T) -> Unit, display: (T) -> Text) =
        RuleRow(label, { display(get()) }) { step ->
            val current = values.indexOf(get())
            set(values[Math.floorMod(current + step, values.size)])
        }

    private val pages = listOf(
        listOf(
            number("base_points", { editing.basePoints }, { editing.basePoints = it }, SichuanRule.MIN_BASE_POINTS..SichuanRule.MAX_BASE_POINTS),
            number("fan_cap", { editing.fanCap }, { editing.fanCap = it }, 0..SichuanRule.MAX_FAN_CAP),
            number("an_gang_pay", { editing.anGangPay }, { editing.anGangPay = it }, 0..5),
            number("ming_gang_pay", { editing.mingGangPay }, {
                if (editing.directKanPay == null) editing.directKanPay = editing.mingGangPay
                editing.mingGangPay = it
            }, 0..5),
            number("direct_kan_pay", { editing.directKanPay ?: editing.mingGangPay }, { editing.directKanPay = it }, 0..5),
        ),
        listOf(
            options("exchange_direction", ExchangeDirectionMode.entries, { editing.exchangeDirection },
                { editing.exchangeDirection = it }, ExchangeDirectionMode::toText),
            options("discard_seconds", SichuanRule.DISCARD_SECONDS_OPTIONS, { editing.discardSeconds },
                { editing.discardSeconds = it }, { Text.literal(it.toString()) }),
            options("pass_win", PassWinMode.entries, { editing.passWinMode },
                { editing.passWinMode = it }, PassWinMode::toText),
            toggle("tian_hu", { editing.enableTianHu }, { editing.enableTianHu = it }),
            toggle("di_hu", { editing.enableDiHu }, { editing.enableDiHu = it }),
        ),
        listOf(
            options("flower_pig", listOf(0, 4, 8, 16, 32, 64), { editing.flowerPigPenalty },
                { editing.flowerPigPenalty = it }, { Text.literal(it.toString()) }),
            toggle("refund_unready", { editing.refundUnreadyKan }, { editing.refundUnreadyKan = it }),
            toggle("refund_on_ron", { editing.refundKanOnRon }, { editing.refundKanOnRon = it }),
            options("rounds", SichuanRule.ROUND_OPTIONS, { editing.rounds }, { editing.rounds = it }, { Text.literal(it.toString()) }),
        ),
    )

    override fun init() {
        val tabWidth = (panelWidth - 28) / 3
        listOf("tab_points", "tab_play", "tab_draw").forEachIndexed { index, key ->
            tableButton(text(key), left + 10 + (tabWidth + 4) * index, top + 25, tabWidth, 18, primary = page == index) {
                if (page != index) {
                    page = index
                    clearChildren()
                    init()
                }
            }
        }
        val controlRight = left + panelWidth - 12
        pages[page].forEachIndexed { index, row ->
            val y = rowTop(index)
            val prev = tableButton(Text.literal("‹"), controlRight - valueWidth, y + 1, 18, rowHeight - 4) { row.step(-1) }
            val next = tableButton(Text.literal("›"), controlRight - 18, y + 1, 18, rowHeight - 4) { row.step(1) }
            prev.setTooltip(net.minecraft.client.gui.tooltip.Tooltip.of(text(row.label)))
            next.setTooltip(net.minecraft.client.gui.tooltip.Tooltip.of(text(row.label)))
        }
        val footer = top + panelHeight - 26
        tableButton(Text.translatable("gui.cancel"), left + panelWidth - 146, footer, 62, 18) { close() }
        tableButton(text("save"), left + panelWidth - 78, footer, 66, 18, true) {
            sendPayloadToServer(MahjongTablePayload(MahjongTableBehavior.CHANGE_SICHUAN_RULE,
                mahjongTable.pos, editing.toJsonString()))
        }
    }

    override fun close() {
        client?.setScreen(MahjongTableWaitingScreen(mahjongTable))
    }

    override fun tick() {
        if (mahjongTable.playing) client?.setScreen(null)
    }

    override fun renderPanel(context: DrawContext, mouseX: Int, mouseY: Int) {
        MahjongTableUi.panel(context, left, top, panelWidth, panelHeight)
        MahjongTableUi.text(context, textRenderer, title, left + 12, top + 11, panelWidth - 24, MahjongTableUi.GOLD)
        pages[page].forEachIndexed { index, row ->
            val y = rowTop(index)
            context.fill(left + 10, y, left + panelWidth - 10, y + rowHeight - 2, MahjongTableUi.CARD)
            val textY = y + (rowHeight - textRenderer.fontHeight) / 2 - 1
            MahjongTableUi.text(context, textRenderer, text(row.label), left + 14, textY,
                panelWidth - valueWidth - 29, MahjongTableUi.TEXT)
            val value = MahjongTableUi.trim(textRenderer, row.value(), valueWidth - 42)
            val valueCenter = left + panelWidth - 12 - valueWidth / 2
            context.drawText(textRenderer, value, valueCenter - textRenderer.getWidth(value) / 2, textY,
                MahjongTableUi.JADE, false)
        }
        if (page == 0) {
            MahjongTableUi.text(context, textRenderer, Text.translatable("$MOD_ID.gui.sichuan_rule.max_base", editing.maxBaseScore),
                left + 12, top + panelHeight - 21, panelWidth - 162, MahjongTableUi.MUTED)
        }
        if (page == 2) {
            MahjongTableUi.text(context, textRenderer, text("not_ready"), left + 14, rowTop(4) + 4,
                panelWidth - 28, MahjongTableUi.MUTED)
        }
    }

    private fun rowTop(index: Int) = top + 48 + index * rowHeight
}
