package sodium.mymahjong.game

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import sodium.mymahjong.game.TableSide.*

class TableSeatsTest {
    @Test fun `four sides use stool coordinates and face the center`() {
        assertEquals(listOf(2 to 0, 0 to -2, -2 to 0, 0 to 2), TableSide.entries.map { it.dx to it.dz })
        assertEquals(listOf(90f, 0f, -90f, 180f), TableSide.entries.map { it.yaw })
        for (side in TableSide.entries) {
            assertEquals(side, TableSide.nearest(side.dx.toDouble(), side.dz.toDouble(), EAST))
            assertEquals(side, TableSide.nearest(0.0, 0.0, side))
        }
    }

    @Test fun `north player facing south keeps north hand even when looking sideways`() {
        assertEquals(NORTH, TableSide.nearest(0.1, -2.0, NORTH))
        assertEquals(NORTH, TableSide.nearest(0.1, -2.0, WEST))
        assertEquals(NORTH, TableSide.nearest(2.0, -2.0, NORTH))
        assertEquals(EAST, TableSide.nearest(2.0, -2.0, EAST))
    }

    @Test fun `every seating permutation reserves human sides before filling bots`() {
        val possible = TableSide.entries + null
        for (a in TableSide.entries) for (b in possible) for (c in possible) for (d in possible) {
            val prefs = listOf(a, b, c, d)
            val plan = TableSeats.plan(prefs)
            val people = prefs.filterNotNull()
            if (people.distinct().size != people.size) {
                assertNull(plan)
                continue
            }
            requireNotNull(plan)
            assertEquals(0, plan.order.first())
            assertEquals(listOf(0, 1, 2, 3), plan.order.sorted())
            plan.order.forEachIndexed { seat, player ->
                assertEquals(seat, plan.seat(plan.side(seat)))
                prefs[player]?.let { assertEquals(it.ordinal, plan.side(seat)) }
            }
        }
    }

    @Test fun `new game can rotate without changing host or reusing old bot positions`() {
        val first = TableSeats.plan(listOf(NORTH, null, SOUTH, null))!!
        val next = TableSeats.plan(listOf(WEST, null, SOUTH, null))!!
        assertEquals(listOf(0, 1, 2, 3), first.order)
        assertEquals(listOf(0, 2, 1, 3), next.order)
        assertEquals(NORTH.ordinal, first.side(0))
        assertEquals(WEST.ordinal, next.side(0))
    }
}
