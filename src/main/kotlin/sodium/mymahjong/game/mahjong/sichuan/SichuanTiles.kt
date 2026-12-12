package sodium.mymahjong.game.mahjong.sichuan

/**
 * 四川麻將的牌與手牌模型。
 *
 * 這裡刻意不依賴任何 Minecraft 類別，理由：
 *  1. 規則邏輯可以用純 JUnit 測（見 src/test），不用開遊戲就能驗證正確性
 *  2. 之後接進方塊實體 / GUI / 網路時，只在邊界把索引轉成 [MahjongTile] 即可
 *
 * 牌用 0..26 的索引表示，index = 花色序 * 9 + (點數 - 1)。
 * */
enum class SichuanSuit {
    /** 萬 */
    WAN,
    /** 筒 */
    TONG,
    /** 索 */
    SUO;
}

object SichuanTiles {

    /** 牌的種類數：3 花色 x 9 點數 */
    const val KINDS = 27

    /** 一整副牌張數：27 種 x 4 張 */
    const val TOTAL = KINDS * 4

    fun index(suit: SichuanSuit, number: Int): Int {
        require(number in 1..9) { "點數必須是 1..9，收到 $number" }
        return suit.ordinal * 9 + (number - 1)
    }

    fun suitOf(index: Int): SichuanSuit = SichuanSuit.entries[index / 9]

    fun numberOf(index: Int): Int = index % 9 + 1

    /** 同一花色內的第幾張（供順子判斷用） */
    fun isSameSuit(a: Int, b: Int): Boolean = a / 9 == b / 9

    fun display(index: Int): String = "${numberOf(index)}${when (suitOf(index)) {
        SichuanSuit.WAN -> "萬"
        SichuanSuit.TONG -> "筒"
        SichuanSuit.SUO -> "索"
    }}"

    /**
     * 建立並洗牌一整副牌（108 張）。
     * 四川麻將只用萬、筒、索三門序數牌，不含風牌、三元牌、花牌。
     * */
    fun buildWall(random: kotlin.random.Random = kotlin.random.Random.Default): MutableList<Int> {
        val wall = ArrayList<Int>(TOTAL)
        for (i in 0 until KINDS) repeat(4) { wall += i }
        wall.shuffle(random)
        return wall
    }

    /** 把手牌索引轉成可讀字串，除錯用 */
    fun displayAll(counts: IntArray): String =
        counts.withIndex().filter { it.value > 0 }
            .joinToString(" ") { "${display(it.index)}x${it.value}" }
}

/** 副露（四川麻將不能吃，所以只有碰與槓） */
data class SichuanMeld(val type: MeldType, val tile: Int) {
    enum class MeldType(val tileCount: Int) {
        /** 碰：3 張 */
        PON(3),

        /** 槓：4 張 */
        KAN(4),
    }

    /** 這副露當作幾組面子（碰和槓都算一組） */
    val setCount: Int get() = 1

    /** 是否為刻子（碰或槓都是） */
    val isTriplet: Boolean get() = true
}

/**
 * 一位玩家的手牌：暗牌張數 + 副露 + 定缺花色。
 * */
class SichuanHand {

    /** 暗牌各牌種的張數，index 同 [SichuanTiles] */
    var counts: IntArray = IntArray(SichuanTiles.KINDS)
        private set

    val melds: MutableList<SichuanMeld> = mutableListOf()

    /** 定缺的花色；null 表示還沒定缺 */
    var voidSuit: SichuanSuit? = null

    /** 暗牌張數 */
    val concealedCount: Int get() = counts.sum()

    /** 副露佔用的牌張數 */
    val meldTileCount: Int get() = melds.sumOf { it.type.tileCount }

    /** 全部牌張數（含副露） */
    val totalTiles: Int get() = concealedCount + meldTileCount

    /**
     * 這副手牌「從牌桌上拿走的牌數」，和 [totalTiles] 同一個意思，
     * 名字比較貼近它在牌數不變量檢查裡的用途。
     * */
    val consumedTileCount: Int get() = totalTiles

    /** 已組成的面子數（副露各算一組） */
    val meldSetCount: Int get() = melds.size

    fun add(tile: Int, amount: Int = 1) {
        counts[tile] += amount
        require(counts[tile] <= 4) { "${SichuanTiles.display(tile)} 超過 4 張" }
    }

    fun remove(tile: Int, amount: Int = 1): Boolean {
        if (counts[tile] < amount) return false
        counts[tile] -= amount
        return true
    }

    fun addMeld(meld: SichuanMeld) {
        melds += meld
    }

    /** 換三張 / 定缺前檢查某花色有幾張 */
    fun countOfSuit(suit: SichuanSuit): Int {
        val from = suit.ordinal * 9
        return counts.copyOfRange(from, from + 9).sum() +
                melds.count { SichuanTiles.suitOf(it.tile) == suit } * 3
    }

    /** 手上是否還有缺門牌（含副露） */
    fun hasVoidSuitTiles(): Boolean {
        val suit = voidSuit ?: return false
        return countOfSuit(suit) > 0
    }

    fun copy(): SichuanHand {
        val h = SichuanHand()
        h.counts = counts.copyOf()
        h.melds += melds
        h.voidSuit = voidSuit
        return h
    }

    fun display(): String =
        SichuanTiles.displayAll(counts) +
                (if (melds.isEmpty()) "" else "  副露: " + melds.joinToString(" ") {
                    "${it.type.name}${SichuanTiles.display(it.tile)}"
                })
}