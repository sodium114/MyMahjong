package sodium.mymahjong.network.mahjong_table

import sodium.mymahjong.MOD_ID
import sodium.mymahjong.blockentity.MahjongTableBlockEntity
import sodium.mymahjong.client.gui.screen.MahjongTableJoinScreen
import sodium.mymahjong.client.gui.screen.MahjongTableWaitingScreen
import sodium.mymahjong.client.gui.screen.RuleEditorScreen
import sodium.mymahjong.client.gui.screen.SichuanRuleScreen
import sodium.mymahjong.game.TableGames
import sodium.mymahjong.game.GameManager
import sodium.mymahjong.game.GameMode
import sodium.mymahjong.game.GameStatus
import sodium.mymahjong.game.mahjong.riichi.MahjongGame
import sodium.mymahjong.game.mahjong.riichi.model.MahjongRule
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTableBehavior
import sodium.mymahjong.game.mahjong.sichuan.SichuanMahjongGame
import sodium.mymahjong.game.mahjong.sichuan.SichuanRule
import sodium.mymahjong.game.mahjong.riichi.player.MahjongBot
import sodium.mymahjong.logger
import sodium.mymahjong.network.ChannelType
import sodium.mymahjong.network.CustomPayloadListener
import sodium.mymahjong.network.sendPayloadToPlayer
import sodium.mymahjong.scheduler.client.ClientScheduler
import sodium.mymahjong.scheduler.server.ServerScheduler
import net.fabricmc.api.EnvType
import net.fabricmc.api.Environment
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.network.RegistryByteBuf
import net.minecraft.network.codec.PacketCodec
import net.minecraft.network.packet.CustomPayload
import net.minecraft.server.world.ServerWorld
import net.minecraft.text.Text
import net.minecraft.util.Formatting
import net.minecraft.util.math.BlockPos

/**
 * 對麻將桌進行操作的
 * */
object MahjongTablePayloadListener : CustomPayloadListener<MahjongTablePayload> {

    override val id: CustomPayload.Id<MahjongTablePayload> = MahjongTablePayload.ID

    override val codec: PacketCodec<RegistryByteBuf, MahjongTablePayload> = MahjongTablePayload.CODEC

    override val channelType: ChannelType = ChannelType.Both

    @Environment(EnvType.CLIENT)
    override fun onClientReceive(
        payload: MahjongTablePayload,
        context: ClientPlayNetworking.Context,
    ) {
        val (behavior, pos, extraData) = payload
        val client = context.client()
        val world = client.world ?: return

        when (behavior) {
            MahjongTableBehavior.START -> client.execute {
                val screen = client.currentScreen as? MahjongTableWaitingScreen ?: return@execute
                if (client.world === world && screen.mahjongTable.pos == pos) screen.showSeatError(extraData)
            }
            //加入 GUI 參考自 https://github.com/CottonMC/LibGui/wiki/Getting-Started-with-GUIs
            MahjongTableBehavior.OPEN_JOIN_GUI -> {  //開啟第一級頁面（只有加入遊戲）
                val mahjongTableBlockEntity =
                    world.getBlockEntity(pos) as MahjongTableBlockEntity? ?: return
                ClientScheduler.scheduleDelayAction {
                    client.setScreen(MahjongTableJoinScreen(mahjongTable = mahjongTableBlockEntity))
                }
            }
            MahjongTableBehavior.OPEN_TABLE_WAITING_GUI -> {  //開啟麻將桌等待中的 GUI
                val mahjongTableBlockEntity =
                    world.getBlockEntity(pos) as MahjongTableBlockEntity? ?: return
                ClientScheduler.scheduleDelayAction {
                    client.setScreen(MahjongTableWaitingScreen(mahjongTable = mahjongTableBlockEntity))
                }
            }
            MahjongTableBehavior.OPEN_SICHUAN_RULE_EDITOR_GUI -> {  //開啟四川麻將規則設定頁
                val rule = SichuanRule.parseOrNull(extraData) ?: return
                ClientScheduler.scheduleDelayAction {
                    if (client.world !== world) return@scheduleDelayAction
                    val table = world.getBlockEntity(pos) as? MahjongTableBlockEntity ?: return@scheduleDelayAction
                    client.setScreen(SichuanRuleScreen(table, rule))
                }
            }
            MahjongTableBehavior.OPEN_RULES_EDITOR_GUI -> {  //開啟規則編輯器 GUI
                val mahjongTableBlockEntity =
                    world.getBlockEntity(pos) as MahjongTableBlockEntity? ?: return
                ClientScheduler.scheduleDelayAction {
                    if (client.world !== world) return@scheduleDelayAction
                    val rule = runCatching { MahjongRule.fromJsonString(extraData) }.getOrNull() ?: return@scheduleDelayAction
                    client.setScreen(RuleEditorScreen(mahjongTableBlockEntity, rule))
                }
            }
            else -> {
            }
        }
    }

    override fun onServerReceive(
        payload: MahjongTablePayload,
        context: ServerPlayNetworking.Context,
    ) {
        val (behavior, pos, extraData) = payload
        val player = context.player()
        val world = player.world as ServerWorld? ?: return

        when (behavior) {
            MahjongTableBehavior.JOIN -> {
                // 玩家加入後直接帶進第二級頁（等待室），少一次點擊
                val table = world.getBlockEntity(pos) as? MahjongTableBlockEntity ?: return
                val game = TableGames.ensure(table)
                if (game.status == GameStatus.WAITING) {
                    game.join(player)
                    TableGames.sync(table, game)
                }
                sendPayloadToPlayer(
                    player = player,
                    payload = MahjongTablePayload(
                        behavior = MahjongTableBehavior.OPEN_TABLE_WAITING_GUI,
                        pos = pos
                    )
                )
            }
            MahjongTableBehavior.LEAVE -> onTable(world, pos, //讓玩家離開遊戲
                riichi = { if (status == GameStatus.WAITING) leave(player) },
                sichuan = { if (status == GameStatus.WAITING) leave(player) })
            MahjongTableBehavior.READY -> onTable(world, pos, //讓玩家準備遊戲
                riichi = { if (status == GameStatus.WAITING) readyOrNot(player, ready = true) },
                sichuan = { if (status == GameStatus.WAITING) readyOrNot(player, ready = true) })
            MahjongTableBehavior.NOT_READY -> onTable(world, pos, //讓玩家取消準備遊戲
                riichi = { if (status == GameStatus.WAITING) readyOrNot(player, ready = false) },
                sichuan = { if (status == GameStatus.WAITING) readyOrNot(player, ready = false) })
            MahjongTableBehavior.START -> {
                val table = world.getBlockEntity(pos) as? MahjongTableBlockEntity ?: return
                val game = TableGames.ensure(table)
                if (game.status == GameStatus.WAITING && game.isHost(player) && TableGames.allReady(game)) {
                    logger.info("Table {} starting {}", pos, table.mode.id)
                    game.start()
                } else {
                    player.sendMessage(Text.literal("需要四位已准备的玩家；单人请使用单人测试按钮。"), true)
                }
            }
            MahjongTableBehavior.KICK -> onTable(world, pos, //讓主持剔除玩家
                riichi = { if (isHost(player) && status == GameStatus.WAITING) kick(index = extraData.toInt()) },
                sichuan = { if (isHost(player) && status == GameStatus.WAITING) kick(index = extraData.toInt()) })
            MahjongTableBehavior.ADD_BOT -> onTable(world, pos, //新增機器人到遊戲
                riichi = { if (isHost(player) && status == GameStatus.WAITING) addBot() },
                sichuan = { if (isHost(player) && status == GameStatus.WAITING) addBot() })
            MahjongTableBehavior.OPEN_RULES_EDITOR_GUI,
            MahjongTableBehavior.OPEN_SICHUAN_RULE_EDITOR_GUI -> {
                val game = GameManager.getAnyGame(world, pos) ?: return
                if (!game.isHost(player) || game.status != GameStatus.WAITING) return
                val response = when (game) {
                    is MahjongGame -> MahjongTablePayload(
                        MahjongTableBehavior.OPEN_RULES_EDITOR_GUI, pos, game.rule.toJsonString()
                    )
                    is SichuanMahjongGame -> MahjongTablePayload(
                        MahjongTableBehavior.OPEN_SICHUAN_RULE_EDITOR_GUI, pos, game.rule.toJsonString()
                    )
                    else -> return
                }
                sendPayloadToPlayer(player, response)
            }
            MahjongTableBehavior.CHANGE_RULE -> syncBlockEntityWithGame(world = world, pos = pos) { //改變規則
                if (isHost(player) && status == GameStatus.WAITING) changeRules(MahjongRule.fromJsonString(extraData))
            }
            MahjongTableBehavior.CHANGE_SICHUAN_RULE -> { //儲存四川麻將規則設定
                val table = world.getBlockEntity(pos) as? MahjongTableBlockEntity ?: return
                val game = TableGames.ensure(table) as? SichuanMahjongGame ?: return
                if (game.status != GameStatus.WAITING || !game.isHost(player)) return
                val updated = SichuanRule.parseOrNull(extraData)
                if (updated == null || !updated.isValid()) {
                    player.sendMessage(Text.translatable("$MOD_ID.gui.sichuan_rule.invalid"), false)
                    return
                }
                table.sichuanRule = updated
                game.rule = updated
                table.markDirty()
                player.sendMessage(
                    Text.translatable("$MOD_ID.game.message.sichuan_rule_saved").formatted(Formatting.GREEN),
                    false
                )
                sendPayloadToPlayer(player, MahjongTablePayload(MahjongTableBehavior.OPEN_TABLE_WAITING_GUI, pos))
            }
            MahjongTableBehavior.CHANGE_MODE -> {
                val table = world.getBlockEntity(pos) as? MahjongTableBlockEntity ?: return
                val target = if (extraData.isBlank()) table.mode.next
                    else GameMode.entries.find { it.id == extraData } ?: return
                if (TableGames.select(table, target, player)) {
                    logger.info("Table {} mode={} players={}", pos, target.id,
                        TableGames.ensure(table).players.size)
                }
            }
            MahjongTableBehavior.SOLO_TEST -> {
                val table = world.getBlockEntity(pos) as? MahjongTableBlockEntity ?: return
                logger.info("Table {} solo_test requested by {}", pos, player.name)
                val game = TableGames.ensure(table)
                if (game.status != GameStatus.WAITING) return
                if (game.players.isEmpty()) game.join(player)
                if (!game.isHost(player)) return
                while (game.players.size < 4) TableGames.addBot(game)
                TableGames.ready(game, player, true)
                TableGames.sync(table, game)
                if (TableGames.allReady(game)) game.start()
            }
            MahjongTableBehavior.ENTER_ROOM -> { //玩家在模式選擇頁按下「進入房間」
                sendPayloadToPlayer(
                    player = player,
                    payload = MahjongTablePayload(
                        behavior = MahjongTableBehavior.OPEN_TABLE_WAITING_GUI,
                        pos = pos
                    )
                )
            }
            else -> {
            }
        }
    }

    /** 這張桌子選的對局模式 */
    private fun tableMode(world: ServerWorld, pos: BlockPos): GameMode =
        (world.getBlockEntity(pos) as? MahjongTableBlockEntity)?.mode ?: GameMode.RIICHI

    /**
     * 依桌上選的模式，對正確的遊戲物件執行操作，並把結果同步回方塊實體。
     *
     * 四川麻將是獨立的 [SichuanMahjongGame]（立直那套規則耦合太深），
     * 其他模式沿用 [MahjongGame]。兩邊的入座/準備/踢人介面一致，所以在這裡分派。
     * */
    private fun onTable(
        world: ServerWorld,
        pos: BlockPos,
        riichi: MahjongGame.() -> Unit = {},
        sichuan: SichuanMahjongGame.() -> Unit = {},
    ) {
        val table = world.getBlockEntity(pos) as? MahjongTableBlockEntity ?: return
        val game = TableGames.ensure(table)
        when (game) {
            is SichuanMahjongGame -> game.sichuan()
            is MahjongGame -> game.riichi()
        }
        TableGames.sync(table, game)
    }

    /**
     * 對 [MahjongTableBlockEntity] 設置改變,
     * 同步伺服端與客戶端的麻將桌
     * */
    private fun syncBlockEntityWithGame(
        invokeOnNextTick: Boolean = true,
        world: ServerWorld,
        pos: BlockPos,
        apply: MahjongGame.() -> Unit = {},
    ) {
        val game = GameManager.getGame<MahjongGame>(world, pos) ?: return
        syncBlockEntityWithGame(invokeOnNextTick, game, apply)
    }

    /**
     * 對 [MahjongTableBlockEntity] 設置改變,
     * 同步伺服端與客戶端的麻將桌
     *
     * 注意:
     * - [ServerWorld.getBlockEntity] 必須在主線程上調用, 否則會為 null, 這裡 [invokeOnNextTick] 會將任務調度到下個 tick 執行
     * - 在伺服器世界中生成 Entity 時, 也要在主線程上調用, 否則可能會有小概率出錯
     * */
    fun syncBlockEntityWithGame(
        invokeOnNextTick: Boolean = true,
        game: MahjongGame,
        apply: MahjongGame.() -> Unit = {},
    ) {
        val syncAction = action@{
            if (GameManager.getAnyGame(game.world, game.pos) !== game) return@action
            game.apply()
            val world = game.world
            val pos = game.pos
            val blockEntity = world.getBlockEntity(pos) as MahjongTableBlockEntity?
            if (blockEntity != null) {
                syncBlockEntityDataWithGame(blockEntity, game)
            } else {
                logger.error("Cannot find a MahjongTableBlockEntity at (world=$world,pos=$pos)")
            }
        }
        if (invokeOnNextTick) {
            ServerScheduler.scheduleDelayAction { syncAction.invoke() }
        } else {
            syncAction.invoke()
        }
    }

    /**
     * 對 [blockEntity] 同步 [game] 的資料
     * */
    fun syncBlockEntityDataWithGame(
        blockEntity: MahjongTableBlockEntity,
        game: MahjongGame,
    ) {
        if (GameManager.getAnyGame(game.world, game.pos) !== game) return
        with(blockEntity) {
            game.also {
                repeat(4) { i ->
                    this.players[i] = it.players.getOrNull(i)?.uuid ?: ""
                    this.playerEntityNames[i] = it.players.getOrNull(i)?.entity?.name?.string ?: ""
                    this.bots[i] = it.players.getOrNull(i) is MahjongBot
                    this.ready[i] = it.players.getOrNull(i)?.ready ?: false
                    this.seatStatus[i] = ""
                    val seated = it.seat.getOrNull(it.logicalSeat(i))
                    this.seat[i] = seated?.uuid ?: ""
                    this.points[i] = seated?.points ?: 0
                }
                this.actingSide = it.actingSide
                this.liveTiles = it.liveTiles
                this.rule = it.rule
                this.playing = it.status == GameStatus.PLAYING
                this.round = it.round
                this.dealer = it.seat.getOrNull(it.round.round)?.uuid ?: ""
            }
            this.markDirty()
        }
    }
}