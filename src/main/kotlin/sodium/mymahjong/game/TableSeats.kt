package sodium.mymahjong.game

import kotlin.math.abs

/** Physical order used by both boards. Wind order starts at the host. */
enum class TableSide(val dx: Int, val dz: Int, val yaw: Float) {
    EAST(2, 0, 90f), NORTH(0, -2, 0f), WEST(-2, 0, -90f), SOUTH(0, 2, 180f);

    companion object {
        fun nearest(x: Double, z: Double, facing: TableSide): TableSide {
            if (abs(x) == abs(z)) {
                if (x == 0.0 || x * facing.dx + z * facing.dz > 0) return facing
            }
            return if (abs(x) > abs(z)) {
                if (x > 0) EAST else WEST
            } else if (z > 0) SOUTH else NORTH
        }
    }
}

data class TableSeats(val first: TableSide, val order: List<Int>) {
    fun rotate(roundIndex: Int) = TableSeats(TableSide.entries[side(roundIndex)],
        List(4) { order[(it + roundIndex) % 4] })

    fun side(seat: Int) = (first.ordinal + seat) % 4
    fun seat(side: Int) = (side - first.ordinal + 4) % 4

    companion object {
        /** A null preference represents a bot. Keep the lobby list unchanged. */
        fun plan(preferences: List<TableSide?>): TableSeats? {
            if (preferences.size != 4) return null
            val first = preferences.first() ?: TableSide.EAST
            val occupants = IntArray(4) { -1 }
            preferences.forEachIndexed { index, side ->
                if (side != null) {
                    if (occupants[side.ordinal] >= 0) return null
                    occupants[side.ordinal] = index
                }
            }
            val bots = preferences.indices.filter { preferences[it] == null }.iterator()
            return TableSeats(first, List(4) { seat ->
                val index = occupants[(first.ordinal + seat) % 4]
                if (index >= 0) index else bots.next()
            })
        }
    }
}
