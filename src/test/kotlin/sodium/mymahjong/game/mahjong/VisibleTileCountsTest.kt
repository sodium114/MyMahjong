package sodium.mymahjong.game.mahjong

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile.*

class VisibleTileCountsTest {
    @Test fun hiddenTilesAndRedFives() {
        val counts = VisibleTileCounts()
        counts.observe(UNKNOWN)
        assertEquals(4, counts[M1.code])
        counts.observe(M1)
        assertEquals(3, counts[M1.code])
        for ((normal, red) in listOf(M5 to M5_RED, P5 to P5_RED, S5 to S5_RED)) {
            counts.observe(normal)
            counts.observe(red)
            assertEquals(2, counts[normal.code])
        }
        counts.reset()
        assertEquals(4, counts[M1.code])
        assertEquals(4, counts[M5.code])
    }
}
