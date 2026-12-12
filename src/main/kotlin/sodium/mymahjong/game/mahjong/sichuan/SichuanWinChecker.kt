package sodium.mymahjong.game.mahjong.sichuan

/**
 * 和牌判定。
 *
 * 四川麻將成立的牌型：
 *  - 標準型：4 組面子 + 1 對雀頭
 *  - 七對：7 個對子（必須門清）；四張相同算兩對（龍七對）
 *
 * 限制：
 *  - 定缺之後，手上（含副露）還有缺門牌就不能和
 *  - 不能吃牌，所以副露只有碰與槓，副露構成的面子必然是刻子
 * */
object SichuanWinChecker {

    /** 和牌型態 */
    enum class Shape {
        STANDARD,
        SEVEN_PAIRS,
    }

    /**
     * 一次和牌的判定結果。
     * */
    data class Result(
        val shape: Shape,
        /** 雀頭的牌索引；七對時為 -1 */
        val pairTile: Int,
        /** 是否所有面子都是刻子（搭配「副露必為刻子」即可判斷對對胡） */
        val allTriplets: Boolean,
        /** 根的數量：四張相同的牌，含槓 */
        val genCount: Int,
    )

    /**
     * 檢查是否和牌，回傳所有成立的拆法。
     * 一副牌可能同時有多種拆法（例如同時能拆成順子或刻子），番數計算會取最大的。
     * */
    fun check(hand: SichuanHand): List<Result> {
        if (hand.hasVoidSuitTiles()) return emptyList()

        val results = mutableListOf<Result>()
        val gen = genCount(hand)

        // ── 七對：門清、暗牌 14 張、每個牌種都是偶數張
        if (hand.melds.isEmpty() && hand.concealedCount == 14 && hand.counts.all { it % 2 == 0 }) {
            results += Result(Shape.SEVEN_PAIRS, -1, allTriplets = false, genCount = gen)
        }

        // ── 標準型：副露已經佔掉若干組面子
        val needSets = 4 - hand.meldSetCount
        if (needSets >= 0 && hand.concealedCount == needSets * 3 + 2) {
            val allTripletDecomposable = mutableSetOf<Int>()
            for (i in 0 until SichuanTiles.KINDS) {
                if (hand.counts[i] < 2) continue
                // 這個牌種當雀頭，剩下的能不能組成 needSets 組面子
                val work = hand.counts.copyOf()
                work[i] -= 2
                if (!canFormSets(work, needSets)) continue
                // 再單獨確認有沒有「全刻子」的拆法
                val work2 = hand.counts.copyOf()
                work2[i] -= 2
                if (canFormAllTriplets(work2, needSets)) allTripletDecomposable += i
            }
            for (i in 0 until SichuanTiles.KINDS) {
                if (hand.counts[i] < 2) continue
                val work = hand.counts.copyOf()
                work[i] -= 2
                if (!canFormSets(work, needSets)) continue
                results += Result(Shape.STANDARD, i, allTriplets = i in allTripletDecomposable, genCount = gen)
            }
        }
        return results
    }

    /** 是否和牌 */
    fun isWin(hand: SichuanHand): Boolean = check(hand).isNotEmpty()

    /** 根的數量：暗牌裡四張相同的 + 槓 */
    fun genCount(hand: SichuanHand): Int =
        hand.counts.count { it == 4 } + hand.melds.count { it.type == SichuanMeld.MeldType.KAN }

    /** 地基：把 [counts] 拆成 [need] 組面子（刻子或順子） */
    private fun canFormSets(counts: IntArray, need: Int): Boolean {
        if (need == 0) return counts.all { it == 0 }
        val i = counts.indexOfFirst { it > 0 }
        if (i < 0) return false

        // 刻子
        if (counts[i] >= 3) {
            counts[i] -= 3
            val ok = canFormSets(counts, need - 1)
            counts[i] += 3
            if (ok) return true
        }
        // 順子：同花色且點數連續，i % 9 最大到 6（0-based）
        val num = i % 9
        if (num <= 6 && counts[i + 1] > 0 && counts[i + 2] > 0) {
            counts[i]--; counts[i + 1]--; counts[i + 2]--
            val ok = canFormSets(counts, need - 1)
            counts[i]++; counts[i + 1]++; counts[i + 2]++
            if (ok) return true
        }
        return false
    }

    /** 只能拆成刻子（對對胡判定用） */
    private fun canFormAllTriplets(counts: IntArray, need: Int): Boolean {
        if (need == 0) return counts.all { it == 0 }
        val i = counts.indexOfFirst { it > 0 }
        if (i < 0 || counts[i] < 3) return false
        counts[i] -= 3
        val ok = canFormAllTriplets(counts, need - 1)
        counts[i] += 3
        return ok
    }

    /**
     * 是否聽牌：再進任一張牌就能和，而且不違反定缺。
     * 流局時用來判斷「未聽牌」的罰則。
     * */
    fun isTenpai(hand: SichuanHand): Boolean = winningWaits(hand).any()

    /** 列出所有能和牌的牌（聽哪些牌），供提示用 */
    fun waitingTiles(hand: SichuanHand): List<Int> = winningWaits(hand).toList()

    private fun winningWaits(hand: SichuanHand): Sequence<Int> {
        if (hand.hasVoidSuitTiles()) return emptySequence()
        return (0 until SichuanTiles.KINDS).asSequence().filter { tile ->
            val copies = hand.counts[tile] + hand.melds.filter { it.tile == tile }.sumOf { it.type.tileCount }
            copies < 4 && isWin(hand.copy().also { it.add(tile) })
        }
    }
}
