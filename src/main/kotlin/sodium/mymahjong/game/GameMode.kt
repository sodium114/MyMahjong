package sodium.mymahjong.game

import sodium.mymahjong.MOD_ID
import sodium.mymahjong.util.TextFormatting
import net.minecraft.text.Text

/**
 * 對局模式，存在麻將桌上並隨方塊實體同步給客戶端。
 *
 * [implemented] 為 false 的模式目前只開放了「入口」：麻將桌 GUI 可以選、會顯示在按鈕上、
 * 桌上的模式會被記住，但還不能開始對局。
 *
 * 之後補玩法時要做兩件事：
 *  1. 把該模式的 [implemented] 改成 true
 *  2. 在 [sodium.mymahjong.blockentity.MahjongTableBlockEntity] 建立對局的地方，
 *     依模式換成對應的 GameBase 實作（現在一律建立立直麻將的 MahjongGame）
 * */
enum class GameMode(
    /**
     * 存進 NBT 用的識別字串。
     * 不要隨意更動，否則舊存檔會讀不回原本選的模式。
     * */
    val id: String,

    /**
     * 玩法是否已經實作
     * */
    val implemented: Boolean,
) : TextFormatting {

    RIICHI("riichi", true),

    /** 四川麻將（血戰到底），實作見 game/mahjong/sichuan/ */
    SICHUAN("sichuan", true);

    override fun toText(): Text = Text.translatable("$MOD_ID.game.mode.$id")

    /**
     * 下一種模式，麻將桌 GUI 的按鈕用它輪換
     * */
    val next: GameMode
        get() = entries[(ordinal + 1) % entries.size]

    companion object {
        /**
         * 從 NBT 讀回模式。
         * 讀不到（舊存檔）或字串不認得時回傳 [RIICHI]。
         * */
        fun fromId(id: String): GameMode = entries.find { it.id == id } ?: RIICHI
    }
}