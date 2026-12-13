package sodium.mymahjong.game.mahjong.sichuan

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SichuanRowTest {
    @Test fun `all pong and kong combinations leave room for the draw and adjacent seats`() {
        for (groups in 0..4) for (mask in 0 until (1 shl groups)) {
            val sizes = List(groups) { 3 + (mask shr it and 1) }
            val row = SichuanRow(0.1125, 0.0025, sizes)
            for (count in 13..14) for (drawn in listOf(false, true)) {
                val hand = row.hand(count - 3 * groups, drawn)
                val all = (hand + row.melds.flatten()).sorted()
                assertTrue(all.first() >= -1.125 && all.last() <= 1.10)
                assertTrue(all.zipWithNext().all { (a,b) -> b - a >= 0.1125 })
                if (groups > 0) assertTrue(row.melds.last().last() - hand.last() >= 0.17)
            }
        }
    }
}
