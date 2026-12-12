package sodium.mymahjong.game.mahjong.sichuan

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.*

class SichuanPreviewTest {
    @Test fun `last void discard previews capped pure waits without mutating hand`() {
        val hand = SichuanHand()
        hand.voidSuit = SichuanSuit.SUO
        listOf(0,0,0,1,1,1,2,2,2,3,3,3,4,18).forEach { hand.add(it) }
        val original = hand.counts.copyOf()
        val options = hand.discardPreviews(listOf(4,4), SichuanSettlementRules(fanCap = 2))
        assertEquals(setOf(18), options.keys)
        assertTrue(WaitPreview(4, 1, 2) in options.getValue(18))
        assertArrayEquals(original, hand.counts)
    }

    @Test fun `discarding one of a pair does not return that tile to unseen copies`() {
        val hand = SichuanHand()
        listOf(0,0,0,1,1,1,2,2,2,3,3,3,4,4).forEach { hand.add(it) }
        val waits = hand.discardPreviews(listOf(4,4), SichuanSettlementRules()).getValue(4)
        assertEquals(0, waits.first { it.tile == 4 }.unseen)
    }
}
