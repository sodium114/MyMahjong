package sodium.mymahjong.game.mahjong.sichuan

import kotlinx.serialization.Serializable

@Serializable
data class WaitPreview(val tile: Int, val unseen: Int, val fan: Int)

/** Count known copies before discarding: the discarded copy stays visible in the river. */
fun SichuanHand.discardPreviews(publicTiles: List<Int>, rules: SichuanSettlementRules): Map<Int, List<WaitPreview>> {
    val visible = counts.copyOf()
    melds.forEach { visible[it.tile] += it.type.tileCount }
    publicTiles.forEach { visible[it]++ }
    return buildMap {
        for (discard in counts.indices) {
            if (counts[discard] == 0 || hasVoidSuitTiles() && SichuanTiles.suitOf(discard) != voidSuit) continue
            val next = copy().also { it.remove(discard) }
            val waits = SichuanWinChecker.waitingTiles(next).mapNotNull { tile ->
                val completed = next.copy().also { it.add(tile) }
                val win = SichuanScoring.calculateBest(completed, rules = rules) ?: return@mapNotNull null
                WaitPreview(tile, (4 - visible[tile]).coerceAtLeast(0), win.cappedFan)
            }
            if (waits.isNotEmpty()) put(discard, waits)
        }
    }
}
