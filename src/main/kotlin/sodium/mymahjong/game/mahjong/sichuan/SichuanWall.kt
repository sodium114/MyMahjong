package sodium.mymahjong.game.mahjong.sichuan

data class SichuanDice(val first: Int, val second: Int) {
    init { require(first in 1..6 && second in 1..6) }
    val total = first + second
    val side = (total - 1) % 4
    val skipped = minOf(first, second)
    val start = SichuanWall.slots.indexOfFirst { it.side == side && it.column == skipped }
}

object SichuanWall {
    // Side relative to dealer. From each player's right to left the wall continues at the previous seat.
    data class Slot(val side: Int, val column: Int, val upper: Boolean)
    fun stacks(side: Int) = if (side % 2 == 0) 14 else 13
    val slots = buildList {
        for (side in listOf(0, 3, 2, 1)) repeat(stacks(side)) { column ->
            add(Slot(side, column, true))
            add(Slot(side, column, false))
        }
    }

    fun <T> open(wall: List<T>, dice: SichuanDice): List<T> {
        require(wall.size == slots.size)
        return wall.drop(dice.start) + wall.take(dice.start)
    }

    // Three passes of four tiles per seat followed by one tile each.
    val batches = buildList {
        repeat(3) { for (seat in 0..3) add(seat to 4) }
        for (seat in 0..3) add(seat to 1)
    }
}
