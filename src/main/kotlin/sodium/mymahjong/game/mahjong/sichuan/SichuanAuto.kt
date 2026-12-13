package sodium.mymahjong.game.mahjong.sichuan

import sodium.mymahjong.game.mahjong.BotPolicy

/** Shared choices for bots, temporary takeover and timeouts. */
object SichuanAuto {

    /**
     * 換三張：挑手上最少的那一門，從中取最沒用的三張。
     * 依鴿巢原理，13 張牌分三門至少有一門有 5 張，所以一定找得到三張同門。
     * */
    fun decideExchange(hand: SichuanHand): List<Int>? {
        val candidates = SichuanSuit.entries
            .filter { hand.countOfSuit(it) >= 3 }
            .sortedBy { hand.countOfSuit(it) }
        val suit = candidates.firstOrNull() ?: return null
        return suitTiles(hand, suit).sortedBy { usefulness(hand, it) }.take(3)
    }

    /**
     * 定缺：挑手上最少的那一門。
     * 可以选择自己没有的花色。
     * */
    fun decideVoid(hand: SichuanHand): SichuanSuit? =
        SichuanSuit.entries
            .minByOrNull { hand.countOfSuit(it) }

    /**
     * 出牌：打最沒用的那張。
     * 缺門牌優先打完（規則要求，否則不能和牌），再按牌值排序。
     * */
    fun decideDiscard(
        hand: SichuanHand, visible: List<Int> = emptyList(),
        rules: SichuanSettlementRules = SichuanSettlementRules(),
    ): Int {
        val ready = hand.discardPreviews(visible, rules)
        ready.maxByOrNull { (_, waits) -> waits.sumOf { it.unseen * (1 + it.fan) } }
            ?.takeIf { it.value.any { wait -> wait.unseen > 0 } }?.let { return it.key }
        var best = -1
        var bestScore = Int.MAX_VALUE
        for (kind in 0 until SichuanTiles.KINDS) {
            if (hand.counts[kind] == 0) continue
            val score = usefulness(hand, kind)
            if (score < bestScore) {
                bestScore = score
                best = kind
            }
        }
        return if (best >= 0) best else 0
    }

    /**
     * 這張牌留在手上多有用：越高越該留。
     *
     *  - 缺門牌直接給極低分，優先打掉
     *  - 對子、刻子加分
     *  - 左右鄰牌加分（有機會成順子）
     *  - 么九略扣分
     * */
    fun usefulness(hand: SichuanHand, kind: Int): Int {
        if (hand.voidSuit != null && hand.voidSuit == SichuanTiles.suitOf(kind)) return -10_000

        return BotPolicy.keepScore(hand.counts, kind)
    }

    /** 手上某門花色的所有牌（展開成一個一個的牌索引） */
    private fun suitTiles(hand: SichuanHand, suit: SichuanSuit): List<Int> {
        val from = suit.ordinal * 9
        val out = mutableListOf<Int>()
        for (i in from until from + 9) repeat(hand.counts[i]) { out += i }
        return out
    }
}