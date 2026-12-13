package sodium.mymahjong.game.mahjong.sichuan

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import sodium.mymahjong.game.TableSeats
import sodium.mymahjong.game.TableSide
import sodium.mymahjong.network.sichuan_game.*

class SichuanMatchTest {
    @Test fun invalidRoundCannotChangeTotals() {
        val match = SichuanMatch(8)
        val ids = listOf("a", "b", "c", "d")
        val points = intArrayOf(3, -1, -1, -1)
        match.settle(ids, points)
        assertTrue(match.advance())
        assertThrows(IllegalArgumentException::class.java) {
            match.settle(ids, intArrayOf(3, 0, -1, -1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            match.settle(ids.drop(1) + "e", points)
        }
        assertEquals(3, match.total("a"))
        match.settle(ids.reversed(), points)
        assertEquals(2, match.total("a"))
    }

    @Test fun `two dealer cycles keep physical seats and count scores once`() {
        val plan = TableSeats(TableSide.WEST, listOf(0, 2, 3, 1))
        val match = SichuanMatch(8)
        val delta = intArrayOf(3, -1, -1, -1)
        val totals = IntArray(4)
        repeat(8) { round ->
            assertEquals(round + 1, match.number)
            val hand = plan.rotate(round)
            assertEquals(plan.order[round % 4], hand.order.first())
            val ids = hand.order.map { "user$it" }
            hand.order.forEachIndexed { i, player ->
                assertEquals(plan.side(plan.order.indexOf(player)), hand.side(i))
                totals[player] += delta[i]
                assertEquals(totals[player], match.liveScore(ids[i], delta[i]))
            }
            match.settle(ids, delta)
            assertThrows(IllegalStateException::class.java) { match.settle(ids, delta) }
            hand.order.forEachIndexed { i, player ->
                assertEquals(totals[player], match.liveScore(ids[i], delta[i]))
            }
            assertEquals(round < 7, match.advance())
        }
    }

    @Test fun `old rules default to one hand and round options are validated`() {
        assertEquals(1, SichuanRule.fromJsonString("{}").rounds)
        assertFalse(SichuanRule(rounds = 2).isValid())
        val rules = SichuanRule(rounds = 4)
        assertEquals(rules, SichuanRule.fromJsonString(rules.toJsonString()))
    }

    @Test fun `views preserve waits and rank by match totals`() {
        val seats = listOf(
            SichuanResultSeat(0, "A", "a", null, 2, "", -4),
            SichuanResultSeat(1, "B", "b", null, -2, "", 4)
        )
        val result = SichuanSettlement(false, seats, emptyList(), 2, 4, 12)
        val view = SichuanView(phase = "SETTLED", settlement = result,
            waits = mapOf(4 to listOf(WaitPreview(3, 2, 1))))
        val decoded = SichuanView.fromJsonString(view.toJsonString())
        assertEquals(view, decoded)
        assertEquals("b", decoded.settlement!!.ranked.first().uuid)
    }
}
