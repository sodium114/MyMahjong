package sodium.mymahjong.game.mahjong

/** Only use the bot's hand and the public information available to a player. */
object BotPolicy {
    fun face(kinds: Int, occupied: List<Int>): Int =
        (0 until kinds).filterNot { it in occupied }.random()

    fun keepScore(counts: IntArray, tile: Int): Int {
        var score = (counts[tile] - 1) * 12
        if (tile >= 27) return score - 4
        val rank = tile % 9
        for (offset in listOf(-2, -1, 1, 2)) {
            if (rank + offset in 0..8 && counts[tile + offset] > 0)
                score += if (kotlin.math.abs(offset) == 1) 6 else 3
        }
        return if (rank == 0 || rank == 8) score - 3 else score
    }
}
