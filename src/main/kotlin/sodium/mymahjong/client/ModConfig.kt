package sodium.mymahjong.client

import sodium.mymahjong.MOD_ID
import me.shedaniel.autoconfig.ConfigData
import me.shedaniel.autoconfig.annotation.Config

private const val DEFAULT_HUD_COLOR = 0xD923383A.toInt()

/**
 * 這個模組的設定檔
 *
 * @param displayTableLabels 是否要顯示麻將桌方塊關於麻將遊戲的標籤
 * */
@Config(name = MOD_ID)
data class ModConfig(
    var mandarinVoice: Boolean = false,
    var discardVolume: Int = 100,
    var callVolume: Int = 100,
    var displayTableLabels: Boolean = true,
    val tileHints: TileHints = TileHints(),
    val quickActions: QuickActions = QuickActions()
) : ConfigData {

    /**
     * 牌的提示
     *
     * @param displayHud 顯示 HUD
     * @param hudAttribute 這個 HUD 是與畫面寬度同寬, 置中顯示的, 所以 [HudAttribute.x] 是不能調整的
     * */
    data class TileHints(
        var displayHud: Boolean = true,
        val hudAttribute: HudAttribute = HudAttribute(0.0, 0.6, DEFAULT_HUD_COLOR)
    ) : ConfigData

    /**
     * 快捷操作
     *
     * @param displayHudWhenPlaying 在遊玩中的時候顯示 HUD
     * @param hudAttribute 一些 HUD 的屬性, 這裡不能調整 [HudAttribute.scale]
     * @param autoArrange 自動理牌
     * @param autoCallWin 自動和牌 (每回合結束時自動重置)
     * @param noChiiPonKan 不吃碰槓 (每回合結束時自動重置)
     * @param autoDrawAndDiscard 自動摸切 (每回合結束時自動重置)
     * */
    data class QuickActions(
        var displayHudWhenPlaying: Boolean = true,
        val hudAttribute: HudAttribute = HudAttribute(0.0, 0.6, DEFAULT_HUD_COLOR),
        var autoArrange: Boolean = true,
        var autoCallWin: Boolean = false,
        var noChiiPonKan: Boolean = false,
        var autoDrawAndDiscard: Boolean = false
    ) : ConfigData
}

/**
 * HUD 的一些屬性
 *
 * @param x x 軸的百分比座標 (max: 1.0, min: 0.0)
 * @param y y 軸的百分比座標 (max: 1.0, min: 0.0)
 * @param backgroundColor 背景顏色
 * @param scale HUD 的大小縮放倍率, 不適用於文字
 * */
data class HudAttribute(
    var x: Double,
    var y: Double,
    var backgroundColor: Int,
    var scale: Double = 1.0
) : ConfigData