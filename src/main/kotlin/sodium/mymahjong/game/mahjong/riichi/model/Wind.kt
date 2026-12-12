package sodium.mymahjong.game.mahjong.riichi.model

import sodium.mymahjong.MOD_ID
import sodium.mymahjong.util.TextFormatting
import net.minecraft.text.Text
import org.mahjong4j.tile.Tile

enum class Wind(
    val tile: Tile
) : TextFormatting {
    EAST(Tile.TON),
    SOUTH(Tile.NAN),
    WEST(Tile.SHA),
    NORTH(Tile.PEI);

    override fun toText(): Text = Text.translatable("$MOD_ID.game.wind.${name.lowercase()}")
}