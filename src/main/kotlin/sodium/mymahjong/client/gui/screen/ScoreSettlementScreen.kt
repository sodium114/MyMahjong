package sodium.mymahjong.client.gui.screen

import net.minecraft.client.gui.DrawContext
import net.minecraft.text.Text
import sodium.mymahjong.MOD_ID
import sodium.mymahjong.game.mahjong.riichi.model.ScoreSettlement
import sodium.mymahjong.game.mahjong.riichi.model.Wind
import sodium.mymahjong.network.sichuan_game.SichuanSettlement
import sodium.mymahjong.scheduler.client.ScoreSettleHandler
import sodium.mymahjong.client.gui.screen.MahjongTableUi as UI

class ScoreSettlementScreen private constructor(
    title: Text, private val rows: List<Row>, private val details: List<String>?,
    private val match: SichuanSettlement? = null,
) : MahjongTableScreen(title) {
    private data class Row(val name: String, val uuid: String, val bot: Int?, val points: Int,
                           val change: String, val arrow: String, val seat: Int = -1, val status: String = "")

    constructor(settlement: ScoreSettlement) : this(
        Text.translatable(settlement.titleTranslateKey),
        settlement.rankedScoreList.map { rank ->
            val p = rank.scoreItem
            Row(p.displayName, p.stringUUID, p.botCode.takeUnless { p.isRealPlayer }, rank.scoreTotal,
                rank.scoreChangeText.string, rank.rankFloatText.string)
        }, null
    )

    constructor(result: SichuanSettlement) : this(
        Text.translatable("$MOD_ID.game.mode.sichuan").append(" · ").append(
            Text.translatable(if (result.draw) "$MOD_ID.game.exhaustive_draw.normal" else "$MOD_ID.game.game_over")),
        result.ranked.map { Row(it.name, it.uuid, it.botCode, it.total, it.points.toString(), "", it.seat, it.status) },
        result.details, result
    )

    private val multi = (match?.limit ?: 1) > 1
    private val nextAt = match?.nextInSeconds?.takeIf { it > 0 }?.let { System.nanoTime() + it * 1_000_000_000L }
    override fun tick() {
        if (nextAt != null && System.nanoTime() >= nextAt) close()
    }

    private val w get() = minOf(width - 16, 366)
    private val h get() = minOf(height - 12, 202)
    private val x get() = (width - w) / 2
    private val y get() = (height - h) / 2
    private val perPage get() = ((h - 62) / 14).coerceAtLeast(1)
    private var lines = emptyList<net.minecraft.text.OrderedText>()
    private var page = -1
    private fun tr(key: String) = Text.translatable("$MOD_ID.gui.table.$key")

    override fun init() {
        val footer = y + h - 27
        tableButton(Text.translatable("$MOD_ID.gui.button.confirm"), x + w - 88, footer, 78, 18, true) { close() }
        if (details.isNullOrEmpty()) return
        lines = details.flatMap { textRenderer.wrapLines(Text.literal(it), w - 36) }
        page = minOf(page, lines.lastIndex / perPage)
        tableButton(tr(if (page < 0) "details" else "ranking"), x + 10, footer, 83, 18) {
            page = if (page < 0) 0 else -1
            rebuild()
        }
        if (page >= 0) {
            tableButton(Text.literal("<"), x + w / 2 - 47, footer, 20, 18) { page--; rebuild() }.active = page > 0
            tableButton(Text.literal(">"), x + w / 2 + 27, footer, 20, 18) { page++; rebuild() }.active =
                (page + 1) * perPage < lines.size
        }
    }

    override fun renderPanel(context: DrawContext, mouseX: Int, mouseY: Int) {
        UI.panel(context, x, y, w, h)
        val right = x + w - 16
        val heading = if (multi && match != null) {
            val next = nextAt?.let { ((it - System.nanoTime()).coerceAtLeast(0) + 999_999_999) / 1_000_000_000 }
            val phase = if (match.draw) "流局" else "结算"
            "第 ${match.round}/${match.limit} 局 · $phase" + if (next != null) " · $next 秒后轮庄" else " · 最终"
        } else title.string
        label(context, heading, x + 12, y + 12, w - if (multi) 113 else 153, UI.GOLD)
        if (page >= 0) {
            rightLabel(context, tr("details").string, right, y + 12, UI.JADE)
            lines.drop(page * perPage).take(perPage).forEachIndexed { i, line ->
                val top = y + 28 + i * 14
                if (i % 2 == 0) context.fill(x + 10, top, right + 6, top + 14, UI.CARD)
                context.drawText(textRenderer, line, x + 16, top + 3, UI.TEXT, false)
            }
            val counter = "${page + 1}/${lines.lastIndex / perPage + 1}"
            label(context, counter, x + (w - textRenderer.getWidth(counter)) / 2, y + h - 22, 52)
            return
        }
        if (details == null) {
            rightLabel(context, Text.translatable("$MOD_ID.game.score").string, right - 73, y + 12, UI.MUTED)
            rightLabel(context, tr("change").string, right - 13, y + 12, UI.MUTED)
            label(context, "${ScoreSettleHandler.time}s", x + 13, y + h - 22, 65, UI.GOLD)
        } else if (multi) {
            rightLabel(context, "本局", right - 48, y + 12, UI.MUTED)
            rightLabel(context, "累计", right, y + 12, UI.GOLD)
        } else rightLabel(context, tr("net").string, right, y + 12, UI.MUTED)
        val step = (h - 57) / 4
        rows.forEachIndexed { i, row ->
            val top = y + 27 + i * step
            val mid = top + (step - 3) / 2
            val me = row.uuid == client?.player?.uuidAsString
            context.fill(x + 10, top, right + 6, top + step - 3, UI.CARD)
            if (me) context.fill(x + 10, top, x + 12, top + step - 3, UI.JADE)
            label(context, "${i + 1}.", x + 17, mid - 4, 15, if (i == 0) UI.GOLD else UI.MUTED)
            face(context, row.uuid, row.bot, x + 34, mid - 8)
            val name = if (row.bot == null) row.name else Text.translatable("entity.$MOD_ID.mahjong_bot").string
            val color = when ((if (details == null) row.change.toIntOrNull() ?: 0 else row.points).compareTo(0)) {
                1 -> UI.JADE
                -1 -> UI.RED
                else -> UI.MUTED
            }
            if (details != null) {
                label(context, Wind.entries.getOrNull(row.seat)?.toText()?.string.orEmpty(), x + 56, mid - 4, 17, UI.GOLD)
                val space = w - if (multi) 190 else 148
                label(context, name, x + 75, mid - 10, space, if (me) UI.JADE else UI.TEXT)
                label(context, row.status, x + 75, mid + 1, space, UI.MUTED)
                if (multi) {
                    val delta = row.change.toInt()
                    rightLabel(context, (if (delta > 0) "+" else "") + delta, right - 48, mid - 4,
                        if (delta > 0) UI.JADE else if (delta < 0) UI.RED else UI.MUTED)
                }
                rightLabel(context, (if (row.points > 0) "+" else "") + row.points, right, mid - 4, color)
            } else {
                label(context, name, x + 57, mid - 4, w - 201, if (me) UI.JADE else UI.TEXT)
                rightLabel(context, row.points.toString(), right - 73, mid - 4, UI.TEXT)
                rightLabel(context, row.change.ifEmpty { "0" }, right - 13, mid - 4, color)
                rightLabel(context, row.arrow, right, mid - 4, if (row.arrow == "↑") UI.JADE else UI.RED)
            }
        }
    }
}
