package sodium.mymahjong.client.gui.screen

import sodium.mymahjong.MOD_ID
import sodium.mymahjong.MyMahjongClient
import sodium.mymahjong.client.HudAttribute
import sodium.mymahjong.client.gui.widget.WDraggablePlainPanel
import sodium.mymahjong.client.gui.widget.rootPlainPanel
import io.github.cottonmc.cotton.gui.client.BackgroundPainter
import io.github.cottonmc.cotton.gui.client.CottonClientScreen
import io.github.cottonmc.cotton.gui.client.LightweightGuiDescription
import io.github.cottonmc.cotton.gui.widget.WText
import io.github.cottonmc.cotton.gui.widget.data.Color
import io.github.cottonmc.cotton.gui.widget.data.HorizontalAlignment
import io.github.cottonmc.cotton.gui.widget.data.VerticalAlignment
import net.fabricmc.api.EnvType
import net.fabricmc.api.Environment
import net.minecraft.client.MinecraftClient
import net.minecraft.text.Text

@Environment(EnvType.CLIENT)
class HudPositionEditorScreen(hud: MyMahjongHud) : CottonClientScreen(HudPositionEditorGui(hud)) {
    override fun renderBackground(context: net.minecraft.client.gui.DrawContext, mouseX: Int, mouseY: Int, delta: Float) {
        context.fill(0, 0, width, height, 0x44000000)
    }

    override fun init() {
        super.init()
        (description as HudPositionEditorGui).reposition(width, height)
    }

    override fun close() {
        super.close()
        MyMahjongClient.hud?.reposition()
    }
}

@Environment(EnvType.CLIENT)
class HudPositionEditorGui(
    private val hud: MyMahjongHud
) : LightweightGuiDescription() {
    private val window = MinecraftClient.getInstance().window
    private val config = MyMahjongClient.config
    private val quickActionsText = createCenteredTextWidget(Text.translatable("config.$MOD_ID.quick_actions"))
    private val quickActions = WDraggablePlainPanel(color = config.quickActions.hudAttribute.backgroundColor) { x, y ->
        config.quickActions.hudAttribute.setPosition(x, y)
        MyMahjongClient.saveConfig()
    }.also { it.add(quickActionsText, 0, 0, it.width, it.height) }
    private val tileHintsText = createCenteredTextWidget(Text.translatable("config.$MOD_ID.tile_hints"))
    private val tileHints = WDraggablePlainPanel(color = config.tileHints.hudAttribute.backgroundColor) { _, y ->
        config.tileHints.hudAttribute.setPosition(0, y) //牌的提示不能調整 x 軸, 這是永遠置中的
        MyMahjongClient.saveConfig()
    }.also { it.add(tileHintsText, 0, 0, it.width, it.height) }

    init {
        fullscreen = true
        rootPlainPanel(width = 0, height = 0) { //fullscreen 可以不用輸入大小
            backgroundPainter = BackgroundPainter.createColorful((0x00_000000).toInt())
            this.add(quickActions, 0, 0)
            this.add(tileHints, 0, 0)
        }
    }

    fun reposition(screenWidth: Int, screenHeight: Int) {
        hud.quickActionsRootSize.also { (width, height) ->
            this.quickActions.setSize(width, height)
            quickActionsText.setSize(width, height)
        }
        config.quickActions.hudAttribute.also {
            this.quickActions.setLocation(
                (screenWidth * it.x).toInt(),
                (screenHeight * it.y).toInt()
            )
        }
        hud.tileHintsRootSize.also { (_, height) ->
            this.tileHints.setSize(screenWidth, height)
            tileHintsText.setSize(screenWidth, height)
        }
        config.tileHints.hudAttribute.also { this.tileHints.setLocation(0, (screenHeight * it.y).toInt()) }
    }

    private fun HudAttribute.setPosition(x: Int, y: Int) {
        this.x = x / window.scaledWidth.toDouble()
        this.y = y / window.scaledHeight.toDouble()
    }

    private fun createCenteredTextWidget(text: Text, color: Int = MahjongTableUi.TEXT): WText =
        WText(text, color).apply {
            verticalAlignment = VerticalAlignment.CENTER
            horizontalAlignment = HorizontalAlignment.CENTER
        }
}