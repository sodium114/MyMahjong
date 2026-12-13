package sodium.mymahjong

import sodium.mymahjong.client.ModConfig
import sodium.mymahjong.client.gui.screen.ConfigScreen
import sodium.mymahjong.client.gui.screen.MahjongTableUi
import sodium.mymahjong.client.gui.screen.MahjongGameBehaviorScreen
import sodium.mymahjong.client.gui.screen.SichuanMeldScreen
import sodium.mymahjong.client.gui.screen.SichuanVoidScreen
import sodium.mymahjong.scheduler.client.ClientCountdownTimeHandler
import sodium.mymahjong.scheduler.client.OptionalBehaviorHandler
import sodium.mymahjong.client.gui.screen.HudPositionEditorScreen
import sodium.mymahjong.client.gui.screen.MyMahjongHud
import sodium.mymahjong.client.gui.screen.yaku_overview.YakuOverviewScreen
import sodium.mymahjong.client.render.*
import sodium.mymahjong.network.mahjong_game.MahjongGamePayloadListener
import sodium.mymahjong.network.mahjong_table.MahjongTablePayloadListener
import sodium.mymahjong.network.mahjong_tile_code.MahjongTileCodePayloadListener
import sodium.mymahjong.registry.BlockEntityTypeRegistry
import sodium.mymahjong.registry.EntityTypeRegistry
import sodium.mymahjong.registry.ItemRegistry
import sodium.mymahjong.scheduler.client.ClientScheduler
import me.shedaniel.autoconfig.AutoConfig
import me.shedaniel.autoconfig.serializer.GsonConfigSerializer
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.api.EnvType
import net.fabricmc.api.Environment
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback
import net.minecraft.client.world.ClientWorld
import net.minecraft.text.Text
import sodium.mymahjong.network.sichuan_game.SichuanAwait
import sodium.mymahjong.network.sichuan_game.SichuanView
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.MinecraftClient
import net.minecraft.client.gui.screen.TitleScreen
import net.minecraft.client.item.ClampedModelPredicateProvider
import net.minecraft.client.item.ModelPredicateProviderRegistry
import net.minecraft.client.option.KeyBinding
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories
import net.minecraft.client.util.InputUtil
import net.minecraft.component.DataComponentTypes
import net.minecraft.util.Identifier
import org.lwjgl.glfw.GLFW

@Environment(EnvType.CLIENT)
object MyMahjongClient : ClientModInitializer {

    var playing = false //客戶端玩家是否在遊戲中
        set(value) {
            field = value
            hud?.refresh()
        }
    lateinit var config: ModConfig
        private set
    var hud: MyMahjongHud? = null
        private set

    private var countdownWorld: ClientWorld? = null
    private var currentView = SichuanView()
    private var countdownDeadline = 0L
    private var countdownLabel = ""
    private var selectedTileIds = emptySet<Int>()

    fun isExchangeTileSelected(entity: sodium.mymahjong.entity.MahjongTileEntity): Boolean =
        entity.world === countdownWorld && entity.id in selectedTileIds &&
            entity.ownerUUID == MinecraftClient.getInstance().player?.uuidAsString


    fun updateSichuanCountdown(world: ClientWorld, view: SichuanView) {
        countdownWorld = if (view.deadlineMs > 0) world else null
        countdownDeadline = System.nanoTime() + view.deadlineMs * 1_000_000
        currentView = view
        selectedTileIds = view.selectedTileIds.toSet()
        countdownLabel = when (view.await) {
            SichuanAwait.EXCHANGE -> "换三张 · ${selectedTileIds.size}/3"
            SichuanAwait.VOID -> "定缺"
            SichuanAwait.DISCARD -> "右键手牌出牌"
            SichuanAwait.TSUMO, SichuanAwait.RON -> "胡牌确认"
            SichuanAwait.MELD -> "碰杠确认"
            SichuanAwait.NONE -> "等待其他玩家"
        }
    }

    //KeyBinding
    private val configKey: KeyBinding = registerKeyBinding(
        translationKey = "key.$MOD_ID.open_config_gui",
        code = GLFW.GLFW_KEY_SEMICOLON,
    )
    val hudPositionEditorKey: KeyBinding = registerKeyBinding(
        translationKey = "key.$MOD_ID.open_hud_position_editor",
    )
    val yakuOverviewKey: KeyBinding = registerKeyBinding(
        translationKey = "key.$MOD_ID.open_yaku_overview",
    )

    override fun onInitializeClient() {
        logger.info("Initializing client")
        ClientTickEvents.END_CLIENT_TICK.register(this::tick)
        ClientLifecycleEvents.CLIENT_STOPPING.register { ClientScheduler.onStopping() }

        // Entity Renderer
        EntityRendererRegistry.register(EntityTypeRegistry.dice, ::DiceEntityRenderer)
        EntityRendererRegistry.register(EntityTypeRegistry.seat, ::SeatEntityRenderer)
        EntityRendererRegistry.register(EntityTypeRegistry.mahjongBot, ::MahjongBotEntityRenderer)
        EntityRendererRegistry.register(EntityTypeRegistry.mahjongScoringStick, ::MahjongScoringStickEntityRenderer)
        EntityRendererRegistry.register(EntityTypeRegistry.mahjongTile, ::MahjongTileEntityRenderer)

        // BlockEntity Renderer
        BlockEntityRendererFactories.register(BlockEntityTypeRegistry.mahjongTable, ::MahjongTableBlockEntityRenderer)

        // Model Predicate Provider
        val modelPredicateProvider = ClampedModelPredicateProvider { stack, _, _, _ ->
            val code = stack.get(DataComponentTypes.CUSTOM_DATA)?.copyNbt()?.getInt("code") ?: 0
            code / 100f  // 這個值必須介於 0f ~ 1f 之間，所以 MahjongTile.code 除以 100 後，會對應到材質檔案之中的 predicate.code 欄位
        }
        ModelPredicateProviderRegistry.register(
            ItemRegistry.mahjongTile,
            Identifier("code"),
            modelPredicateProvider
        )
        ModelPredicateProviderRegistry.register(
            ItemRegistry.mahjongScoringStick,
            Identifier("code"),
            modelPredicateProvider
        )

        // Packet
        sodium.mymahjong.network.VoiceChannel.registerClient()
        MahjongTablePayloadListener.registerClient()
        MahjongGamePayloadListener.registerClient()
        MahjongTileCodePayloadListener.registerClient()
        sodium.mymahjong.network.sichuan_game.SichuanGamePayloadListener.registerClient()

        // Config
        AutoConfig.register(ModConfig::class.java, ::GsonConfigSerializer)
        config = AutoConfig.getConfigHolder(ModConfig::class.java).config

        // HUD
        HudRenderCallback.EVENT.register { context, _ ->
            val client = MinecraftClient.getInstance()
            if (client.currentScreen == null && !client.options.hudHidden && config.tileHints.displayHud) {
                val target = (client.crosshairTarget as? net.minecraft.util.hit.EntityHitResult)?.entity
                if (target is sodium.mymahjong.entity.MahjongTileEntity && target.isSpawnedByGame &&
                    target.ownerUUID == client.player?.uuidAsString &&
                    target.inGameTilePosition == sodium.mymahjong.entity.TilePosition.HAND &&
                    target.mahjongTile != sodium.mymahjong.game.mahjong.riichi.model.MahjongTile.UNKNOWN) {
                    val waits = if (countdownWorld === client.world && countdownDeadline > System.nanoTime())
                        currentView.waits[target.code].orEmpty() else emptyList()
                    val preview = if (waits.isEmpty()) target.mahjongTile.toText() else Text.literal(
                        "打${target.mahjongTile.toText().string} · 最高${waits.maxOf { it.fan }}番 · 听 " +
                            waits.joinToString("  ") { "${sodium.mymahjong.game.mahjong.sichuan.SichuanTiles.display(it.tile)}×${it.unseen}" })
                    val lines = client.textRenderer.wrapLines(preview, context.scaledWindowWidth - 40)
                    val cx = context.scaledWindowWidth / 2
                    val top = context.scaledWindowHeight / 2 - 23 - lines.lastIndex * 11
                    val half = (lines.maxOfOrNull { client.textRenderer.getWidth(it) } ?: 0) / 2
                    context.fill(cx - half - 5, top - 4, cx + half + 5, top + lines.lastIndex * 11 + 13, 0xA0000000.toInt())
                    lines.forEachIndexed { i, line ->
                        context.drawCenteredTextWithShadow(client.textRenderer, line, cx, top + i * 11, -1)
                    }
                }
            }
            if (client.options.hudHidden || client.world == null) return@register
            when (client.currentScreen) {
                is SichuanMeldScreen, is SichuanVoidScreen, is MahjongGameBehaviorScreen -> return@register
            }
            val remaining = countdownDeadline - System.nanoTime()
            val message = if (countdownWorld === client.world && remaining > 0) {
                val seconds = (remaining + 999_999_999) / 1_000_000_000
                "$countdownLabel · 剩余 ${seconds} 秒"
            } else {
                val time = ClientCountdownTimeHandler.remaining ?: return@register
                val action = if (OptionalBehaviorHandler.waiting) "选择操作" else "右键手牌出牌"
                "$action · $time"
            }
            MahjongTableUi.prompt(context, message, context.scaledWindowWidth / 2, 18)
        }
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen is TitleScreen && hud == null) hud = MyMahjongHud() //在第 1 次標題畫面初始化後, 再將 hud 初始化
        }
        ScreenEvents.BEFORE_INIT.register { _, _, _, _ -> hud?.reposition() } //在畫面 resize 的時候刷新 hud, 以適配螢幕大小
    }

    fun saveConfig() = AutoConfig.getConfigHolder(ModConfig::class.java).save()

    private fun tick(client: MinecraftClient) {
        if (countdownWorld !== client.world) countdownWorld = null
        if (configKey.wasPressed()) client.setScreen(ConfigScreen.build(null))
        if (hudPositionEditorKey.wasPressed()) hud?.also { client.setScreen(HudPositionEditorScreen(it)) }
        if (yakuOverviewKey.wasPressed()) client.setScreen(YakuOverviewScreen())
        ClientScheduler.tick(client)
    }

    private fun registerKeyBinding(
        translationKey: String,
        type: InputUtil.Type = InputUtil.Type.KEYSYM,
        code: Int = InputUtil.UNKNOWN_KEY.code,
        category: String = "key.category.$MOD_ID.main",
    ): KeyBinding = KeyBindingHelper.registerKeyBinding(KeyBinding(translationKey, type, code, category))
}