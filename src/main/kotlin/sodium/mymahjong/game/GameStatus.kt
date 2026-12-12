package sodium.mymahjong.game

import sodium.mymahjong.MOD_ID
import sodium.mymahjong.util.TextFormatting
import net.minecraft.text.Text


/**
 * 遊戲的狀態
 * */
enum class GameStatus : TextFormatting {
    WAITING,
    PLAYING;

    override fun toText(): Text = Text.translatable("$MOD_ID.game.status.${name.lowercase()}")
}