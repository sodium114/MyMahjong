package sodium.mymahjong.game.mahjong.sichuan

import kotlin.random.Random

/** Fixed late-game positions for exercising the live client and server together. */
enum class SichuanScenario(val id: String, val instructions: String) {
    ROB_KAN("rob_kan", "房主补杠九万，座位 2 可抢杠胡。"),
    MULTI_RON("multi_ron", "房主打出九万，座位 2 和座位 3 都可胡。"),
    KAN_SHOT("kan_shot", "房主暗杠九筒，补牌后打九万，座位 2 胡牌可触发杠上炮退分。"),
    DRAW_REFUND("draw_refund", "房主暗杠九筒，补最后一张后打九万。座位 2 选择过，流局时房主未听触发退税。");

    internal data class Setup(
        val state: SichuanGameState,
        val previousDiscards: List<List<Int>>,
    )

    internal fun create(rules: SichuanSettlementRules): Setup {
        val nineWan = SichuanTiles.index(SichuanSuit.WAN, 9)
        val nineTong = SichuanTiles.index(SichuanSuit.TONG, 9)
        val eightWan = SichuanTiles.index(SichuanSuit.WAN, 8)
        val fixed = when (this) {
            ROB_KAN -> listOf("11992468m23456p", "12345678m12355p", null, "9m")
            MULTI_RON -> listOf(null, "12345678m12355p", "12345678m12355s", null)
            KAN_SHOT -> listOf("13579m13597799p", "12345678m12355p", null, null)
            DRAW_REFUND -> listOf("13579m13597799p", "12345678m12355p", null, null)
        }
        val voids = when (this) {
            MULTI_RON -> listOf(SichuanSuit.SUO, SichuanSuit.SUO, SichuanSuit.TONG, SichuanSuit.WAN)
            ROB_KAN -> listOf(SichuanSuit.SUO, SichuanSuit.SUO, SichuanSuit.WAN, SichuanSuit.SUO)
            else -> listOf(SichuanSuit.SUO, SichuanSuit.SUO, SichuanSuit.WAN, SichuanSuit.WAN)
        }
        val pool = MutableList(SichuanTiles.TOTAL) { it / 4 }
        fun take(tile: Int): Int {
            check(pool.remove(tile)) { "Scenario $id exceeds four copies of tile $tile" }
            return tile
        }
        val front = take(if (this == KAN_SHOT || this == DRAW_REFUND) nineTong else nineWan)
        val tail = if (this == KAN_SHOT || this == DRAW_REFUND) take(eightWan) else null
        val hands = fixed.map { spec ->
            (spec?.let(::parse) ?: emptyList()).map(::take).toMutableList()
        }
        hands.forEachIndexed { index, hand ->
            if (hand.size < 13) {
                val fillers = pool.filter { SichuanTiles.suitOf(it) != voids[index] }
                    .shuffled(Random(17 + index)).take(13 - hand.size)
                hand += fillers.map(::take)
            }
            check(hand.size == 13)
        }
        val state = SichuanGameState(rules, presetWall = hands.flatten() + front + pool + listOfNotNull(tail))
        state.beginScenario(voids)
        val history = List(4) { mutableListOf<Int>() }
        if (this == DRAW_REFUND) {
            pool.forEachIndexed { index, tile -> history[index % 4] += tile }
            state.discardPile.addAll(pool)
            state.wall.subList(1, state.wall.lastIndex).clear()
        }
        return Setup(state, history)
    }

    private fun parse(hand: String): List<Int> = buildList {
        val digits = mutableListOf<Int>()
        for (char in hand) {
            if (char.isDigit()) {
                digits += char.digitToInt()
            } else {
                val suit = when (char) {
                    'm' -> SichuanSuit.WAN
                    'p' -> SichuanSuit.TONG
                    's' -> SichuanSuit.SUO
                    else -> error("Unknown scenario suit $char")
                }
                digits.forEach { add(SichuanTiles.index(suit, it)) }
                digits.clear()
            }
        }
    }
}
