package sodium.mymahjong.client.gui.screen

import net.minecraft.client.gui.DrawContext
import net.minecraft.text.Text
import sodium.mymahjong.MOD_ID
import sodium.mymahjong.client.gui.screen.MahjongTableUi as UI
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile
import sodium.mymahjong.game.mahjong.riichi.model.YakuSettlement
import sodium.mymahjong.scheduler.client.YakuSettleHandler

class YakuSettlementScreen(private val settlements: List<YakuSettlement>) :
    MahjongTableScreen(Text.translatable("$MOD_ID.game.mode.riichi")) {
    private val w get() = minOf(width - 16, 390)
    private val h get() = minOf(height - 12, 218)
    private val x get() = (width - w) / 2
    private val y get() = (height - h) / 2
    private var selected = 0
    private var page = 0
    private val capacity get() = ((h - 128) / 15).coerceAtLeast(1) * 2
    private var entries = emptyList<Pair<String, Int>>()

    override fun init() {
        val winner = settlements.getOrNull(selected) ?: return
        val tab = (w - 65) / settlements.size
        settlements.forEachIndexed { i, player ->
            val name = if (player.isRealPlayer) player.displayName else Text.translatable("entity.$MOD_ID.mahjong_bot").string
            tableButton(Text.literal(name), x + 10 + i * tab, y + 9, tab - 3, 19, i == selected) {
                selected = i
                page = 0
                rebuild()
            }
        }
        entries = buildMap<String, Int> {
            winner.yakumanList.forEach { put(it.name.lowercase(), -1) }
            winner.doubleYakumanList.forEach { put(it.name.lowercase(), -1) }
            if (isEmpty() && winner.nagashiMangan) put("nagashi_mangan", -1)
            if (isEmpty()) {
                winner.yakuList.forEach {
                    val key = it.name.lowercase()
                    put(key, getOrDefault(key, 0) + it.han)
                }
                if (winner.redFiveCount > 0) put("red_five", winner.redFiveCount)
            }
        }.toList()
        page = minOf(page, entries.lastIndex.coerceAtLeast(0) / capacity)
        if (entries.size > capacity) {
            tableButton(Text.literal("<"), x + 10, y + h - 26, 18, 17) { page--; rebuild() }.active = page > 0
            tableButton(Text.literal(">"), x + 31, y + h - 26, 18, 17) { page++; rebuild() }.active =
                (page + 1) * capacity < entries.size
        }
        tableButton(Text.translatable("$MOD_ID.gui.button.confirm"), x + w - 70, y + h - 26, 60, 17, true) { close() }
    }

    override fun renderPanel(context: DrawContext, mouseX: Int, mouseY: Int) {
        val it = settlements.getOrNull(selected) ?: return
        UI.panel(context, x, y, w, h)
        rightLabel(context, "${YakuSettleHandler.time}s", x + w - 12, y + 14, UI.GOLD)
        face(context, it.uuid, it.botCode.takeUnless { _ -> it.isRealPlayer }, x + 12, y + 37)
        val count = it.hands.size + it.fuuroList.sumOf { group -> group.second.size } + if (it.nagashiMangan) 0 else 1
        val step = minOf(19, (w - 52 - it.fuuroList.size * 3) / count.coerceAtLeast(1))
        var tx = x + 34
        fun drawTile(t: MahjongTile) {
            tile(context, t, tx, y + 33, step - 1)
            tx += step
        }
        it.hands.forEach(::drawTile)
        it.fuuroList.forEach { (hidden, tiles) ->
            tx += 3
            tiles.forEachIndexed { i, t -> drawTile(if (hidden && (i == 0 || i == 3)) MahjongTile.UNKNOWN else t) }
        }
        if (!it.nagashiMangan) {
            tx += 5
            drawTile(it.winningTile)
            context.fill(tx - step, y + 58, tx - 1, y + 60, UI.GOLD)
        }
        fun indicators(key: String, start: Int, tiles: List<MahjongTile>) {
            label(context, Text.translatable("$MOD_ID.game.$key").string, start, y + 69, w / 2 - 92, UI.MUTED)
            repeat(5) { i -> tile(context, tiles.getOrNull(i) ?: MahjongTile.UNKNOWN, start + w / 2 - 90 + 14 * i, y + 64, 13) }
        }
        indicators("dora", x + 11, it.doraIndicators)
        if (it.riichi) indicators("ura_dora", x + w / 2 + 5, it.uraDoraIndicators)
        entries.drop(page * capacity).take(capacity).forEachIndexed { i, (key, han) ->
            val left = x + 10 + (i % 2) * (w / 2 - 8)
            val top = y + 87 + (i / 2) * 15
            val end = left + w / 2 - 12
            context.fill(left, top, end, top + 14, UI.CARD)
            label(context, Text.translatable("$MOD_ID.game.yaku.$key").string, left + 4, top + 3,
                end - left - 24, if (han < 0) UI.GOLD else UI.TEXT)
            if (han >= 0) rightLabel(context, han.toString(), end - 5, top + 3, UI.JADE)
        }
        val alias = when { //計算出分數對應的名稱, ex: 滿貫, 倍滿, 役滿
            it.nagashiMangan -> Text.translatable("$MOD_ID.game.score.mangan") //流局滿貫出現一定只有滿貫
            it.yakumanList.isNotEmpty() || it.doubleYakumanList.isNotEmpty() -> { //有役滿的役種出現
                val rate = (it.yakumanList.size * 1 + it.doubleYakumanList.size * 2).let { amount ->
                    if (amount > 6) 6 else amount //算出役滿倍率 (理論上最大應該是 六倍役滿 所以超過 六倍 一律當作 六倍役滿)
                }
                Text.translatable("$MOD_ID.game.score.yakuman_${rate}x")
            }
            it.han >= 13 -> Text.translatable("$MOD_ID.game.score.kazoe_yakuman") //大於等於 13 翻, 累計役滿
            it.han >= 11 -> Text.translatable("$MOD_ID.game.score.sanbaiman") // 12, 11 翻, 三倍滿
            it.han >= 8 -> Text.translatable("$MOD_ID.game.score.baiman") // 10, 9, 8 翻, 倍滿
            it.han >= 6 -> Text.translatable("$MOD_ID.game.score.haneman") // 7, 6 翻, 跳滿
            it.han >= 5 || (it.fu >= 40 && it.han == 4) || (it.fu >= 70 && it.han == 3) -> //滿貫
                Text.translatable("$MOD_ID.game.score.mangan")
            else -> null
        }
        val fuHan = if (it.yakumanList.isEmpty() && it.doubleYakumanList.isEmpty() && !it.nagashiMangan)
            "${it.fu} ${Text.translatable("$MOD_ID.game.fu").string}  ${it.han} ${Text.translatable("$MOD_ID.game.han").string}" else ""
        val offset = if (entries.size > capacity) 55 else 11
        label(context, "${it.score}   $fuHan   ${alias?.string.orEmpty()}", x + offset, y + h - 21, w - 75 - offset, UI.GOLD)
    }
}
