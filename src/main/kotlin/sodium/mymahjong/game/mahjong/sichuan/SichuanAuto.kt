package sodium.mymahjong.game.mahjong.sichuan

import kotlin.math.abs

/**
 * 川麻的簡易自動決策。
 *
 * 兩個用途：
 *  1. 機器人的出牌
 *  2. 換三張與定缺的預設值（GUI 還沒做好之前先自動決定；做好之後真人改用 GUI 選）
 *
 * 純邏輯、不碰 Minecraft，所以有單元測試。
 * */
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
    fun decideDiscard(hand: SichuanHand): Int {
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

        val counts = hand.counts
        var score = (counts[kind] - 1) * 12

        val num = kind % 9
        for (d in -2..2) {
            if (d == 0) continue
            val n = num + d
            if (n !in 0..8) continue
            if (counts[kind + d] > 0) score += if (abs(d) == 1) 6 else 3
        }
        if (num == 0 || num == 8) score -= 3
        return score
    }

    /** 手上某門花色的所有牌（展開成一個一個的牌索引） */
    private fun suitTiles(hand: SichuanHand, suit: SichuanSuit): List<Int> {
        val from = suit.ordinal * 9
        val out = mutableListOf<Int>()
        for (i in from until from + 9) repeat(hand.counts[i]) { out += i }
        return out
    }
}