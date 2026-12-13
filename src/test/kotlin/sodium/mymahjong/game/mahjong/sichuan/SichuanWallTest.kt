package sodium.mymahjong.game.mahjong.sichuan

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.random.Random

class SichuanWallTest {
    @Test fun `physical wall has 54 paired stacks from right to left`() {
        val slots = SichuanWall.slots
        assertEquals(108, slots.distinct().size)
        assertEquals(listOf(28, 26, 28, 26), (0..3).map { side -> slots.count { it.side == side } })
        slots.chunked(2).forEach { (top, bottom) ->
            assertTrue(top.upper)
            assertEquals(top.copy(upper = false), bottom)
        }
        assertEquals(listOf(0, 3, 2, 1), slots.map { it.side }.distinct())
    }

    @Test fun `all rolls open and deal from the next stack without losing tiles`() {
        val wall = SichuanTiles.buildWall(Random(11))
        for (a in 1..6) for (b in 1..6) {
            val dice = SichuanDice(a, b)
            val side = when (a + b) {
                5, 9 -> 0
                2, 6, 10 -> 1
                3, 7, 11 -> 2
                else -> 3
            }
            val start = listOf(0, 82, 54, 28)[side] + 2 * minOf(a, b)
            assertEquals(start, dice.start)
            assertEquals(SichuanWall.Slot(side, minOf(a,b), true), SichuanWall.slots[start])
            val expected = List(108) { wall[(start + it) % 108] }
            val game = SichuanGameState(presetWall = wall, opening = dice)
            for (seat in 0..3) {
                val counts = IntArray(27)
                repeat(3) { pass -> repeat(4) { counts[expected[pass * 16 + seat * 4 + it]]++ } }
                counts[expected[48 + seat]]++
                assertArrayEquals(counts, game.hands[seat].counts)
                val recipient = ExchangeDirection.fromDice(a + b)?.giveTo(seat)
                if (side == 0) assertNull(recipient) else assertEquals((seat + side) % 4, recipient)
            }
            assertEquals(expected.drop(52), game.wall)
        }
    }
}
