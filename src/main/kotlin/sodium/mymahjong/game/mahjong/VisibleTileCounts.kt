package sodium.mymahjong.game.mahjong

import org.mahjong4j.tile.Tile
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile

internal class VisibleTileCounts {
    private val counts = IntArray(Tile.entries.size) { 4 }

    fun reset() = counts.fill(4)

    fun observe(tile: MahjongTile) {
        if (tile != MahjongTile.UNKNOWN) counts[tile.mahjong4jTile.code]--
    }

    operator fun get(code: Int) = counts[code].coerceAtLeast(0)
}
