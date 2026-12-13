package sodium.mymahjong.game.mahjong

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import sodium.mymahjong.game.mahjong.sichuan.*

class BotPolicyTest {
    @Test fun `faces are unique and limited to the current ruleset`() {
        for (kinds in listOf(27, 34)) {
            val used = mutableListOf<Int>()
            repeat(kinds) {
                val code = BotPolicy.face(kinds, used)
                assertTrue(code in 0 until kinds && code !in used)
                used += code
            }
        }
    }

    @Test fun `honors and different suits never form sequences`() {
        val counts = IntArray(34) { 1 }
        assertEquals(-4, BotPolicy.keepScore(counts, 27))
        assertEquals(6, BotPolicy.keepScore(counts, 8))
        counts[27]++
        assertTrue(BotPolicy.keepScore(counts, 27) > BotPolicy.keepScore(counts, 28))
    }

    @Test fun `bot chooses live waits without looking at opponents hands`() {
        val hand = SichuanHand()
        hand.voidSuit = SichuanSuit.SUO
        listOf(0,1,2,3,4,5,9,10,11,12,13,14,7,16).forEach { hand.add(it) }
        val before = hand.counts.copyOf()
        assertEquals(7, SichuanAuto.decideDiscard(hand, listOf(7,7,7)))
        assertEquals(16, SichuanAuto.decideDiscard(hand, listOf(16,16,16)))
        assertArrayEquals(before, hand.counts)
    }
}
