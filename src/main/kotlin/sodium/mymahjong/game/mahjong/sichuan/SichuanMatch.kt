package sodium.mymahjong.game.mahjong.sichuan

/** Totals belong to the original participants, even when the dealer changes. */
class SichuanMatch(val limit: Int) {
    private val totals = mutableMapOf<String, Int>()
    var number = 1
        private set
    private var settled = false

    init { require(limit in SichuanRule.ROUND_OPTIONS) }

    fun total(uuid: String): Int = totals[uuid] ?: 0

    fun settle(ids: List<String>, deltas: IntArray) {
        check(!settled)
        require(ids.size == 4 && ids.distinct().size == 4 && deltas.size == 4)
        require(totals.isEmpty() || totals.keys == ids.toSet())
        require(deltas.sumOf { it.toLong() } == 0L)
        val scores = ids.mapIndexed { i, id -> Math.addExact(total(id), deltas[i]) }
        ids.forEachIndexed { i, id -> totals[id] = scores[i] }
        settled = true
    }

    fun advance(): Boolean {
        check(settled)
        if (number >= limit) return false
        number++
        settled = false
        return true
    }

    fun liveScore(uuid: String, delta: Int) = total(uuid) + if (settled) 0 else delta
}
