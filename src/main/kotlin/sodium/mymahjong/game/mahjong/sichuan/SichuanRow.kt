package sodium.mymahjong.game.mahjong.sichuan

/** Coordinates along the player's edge, positive to their right. */
internal class SichuanRow(private val width: Double, private val pad: Double, sizes: List<Int>) {
    private val step = width + pad
    private var cursor = 1.09
    val melds = sizes.map { size ->
        List(size) { cursor.also { cursor -= step } }.also { cursor -= 0.025 }
    }

    fun hand(count: Int, drawn: Boolean): List<Double> {
        if (count == 0) return emptyList()
        val gap = if (drawn) 0.0375 else 0.0
        val span = (count - 1) * step
        val left = minOf(-span / 2, cursor - 0.04 - span - gap)
        return List(count) { left + it * step + if (drawn && it == count - 1) gap else 0.0 }
    }
}
