package sodium.mymahjong.game.mahjong.sichuan

import sodium.mymahjong.game.mahjong.BotPolicy

import sodium.mymahjong.entity.MahjongTileEntity.Motion

import sodium.mymahjong.MOD_ID
import sodium.mymahjong.registry.SoundRegistry
import sodium.mymahjong.game.TableSeats
import sodium.mymahjong.game.botPosition
import sodium.mymahjong.game.prepareSeats
import sodium.mymahjong.game.leaveTableSeat
import sodium.mymahjong.blockentity.MahjongTableBlockEntity
import sodium.mymahjong.entity.DiceEntity
import sodium.mymahjong.entity.MahjongTileEntity
import sodium.mymahjong.util.sendTitles
import sodium.mymahjong.game.GameBase
import sodium.mymahjong.game.GameStatus
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile
import sodium.mymahjong.logger
import sodium.mymahjong.network.sendPayloadToPlayer
import sodium.mymahjong.network.sichuan_game.SichuanAwait
import sodium.mymahjong.network.sichuan_game.SichuanGameBehavior
import sodium.mymahjong.network.sichuan_game.SichuanGamePayload
import sodium.mymahjong.network.sichuan_game.SichuanView
import sodium.mymahjong.network.sichuan_game.SichuanSettlement
import sodium.mymahjong.network.sichuan_game.SichuanResultSeat
import sodium.mymahjong.entity.MahjongBotEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import net.minecraft.entity.Entity
import net.minecraft.server.MinecraftServer
import net.minecraft.server.network.ServerPlayerEntity
import net.minecraft.server.world.ServerWorld
import net.minecraft.sound.SoundEvents
import net.minecraft.text.Text
import net.minecraft.util.Formatting
import net.minecraft.util.math.BlockPos
import net.minecraft.util.math.Vec3d
import kotlin.coroutines.cancellation.CancellationException

/**
 * 四川麻將（血戰到底）。
 *
 * 規則判斷全部丟給 [SichuanGameState]（純邏輯、有單元測試），
 * 這個類別負責把它接到 Minecraft：入座、發牌、摸打循環、結算、同步。
 *
 * 真人通过桌上实体牌和聊天选项操作；机器人及操作超时使用策略。
 * */
class SichuanMahjongGame(
    override val world: ServerWorld,
    override val pos: BlockPos,
    /** 這張桌子的川麻規則設定（存在方塊實體上，開局時套用） */
    var rule: SichuanRule = SichuanRule(),
) : GameBase<SichuanPlayer> {

    /** 給規則核心用的結算參數 */
    val rules: SichuanSettlementRules get() = rule.toSettlementRules()

    override val players: MutableList<SichuanPlayer> = mutableListOf()

    override val name: Text = Text.translatable("$MOD_ID.game.mode.sichuan")

    override var status: GameStatus = GameStatus.WAITING

    /** 等待玩家輸入的輪詢間隔與各階段超時（毫秒） */
    private val POLL_MS = 100L
    private val EXCHANGE_TIMEOUT_MS = 30_000L
    private val VOID_TIMEOUT_MS = 20_000L
    private val TSUMO_TIMEOUT_MS = 10_000L
    private var actionDeadlineNanos = 0L

    private var match = SichuanMatch(1)
    private var layout: TableSeats? = null
    fun physicalSide(index: Int) = layout?.side(index) ?: index
    fun logicalSeat(side: Int) = layout?.seat(side) ?: side

    /** 牌桌中心，牌的擺放都以這裡為基準 */
    val tableCenterPos: Vec3d = Vec3d(pos.x + 0.5, pos.y + 1.0, pos.z + 0.5)

    val board: SichuanBoard = SichuanBoard(this)

    /** 規則核心；開局時建立 */
    var state: SichuanGameState? = null
        private set

    /** 座位順序，index 就是 seatIndex */
    val seat: MutableList<SichuanPlayer> = mutableListOf()

    /** 各座位的累計分數變化 */
    private val results = Array(4) { "" }
    private val ledger = mutableListOf<String>()
    private fun wind(index: Int) = "东南西北"[index]

    val deltas: IntArray = IntArray(4)

    private var jobRound: Job? = null
    private var roundGeneration = 0L

    private val serverDispatcher = object : CoroutineDispatcher() {
        override fun isDispatchNeeded(context: CoroutineContext): Boolean = !world.server.isOnThread
        override fun dispatch(context: CoroutineContext, block: Runnable) = world.server.execute(block)
    }

    private fun onServer(action: () -> Unit) {
        if (world.server.isOnThread) action() else world.server.execute(action)
    }

    // ─────────────────────────────────────── 入座與準備

    override fun join(player: ServerPlayerEntity) = onServer {
        if (status != GameStatus.WAITING || sodium.mymahjong.game.GameManager.isInAnyGame(player) || players.any { it.entity == player }) return@onServer
        if (players.size >= 4) return@onServer
        players += SichuanPlayer(entity = player).also { it.ready = players.isEmpty() }
    }

    override fun leave(player: ServerPlayerEntity) = onServer {
        if (players.none { it.entity == player }) return@onServer
        if (status == GameStatus.PLAYING) end(sync = false)
        debugPlayers.remove(player.uuidAsString)
        players.removeIf { it.entity == player }
        restoreHost()
    }

    private fun restoreHost() {
        val host = players.firstOrNull { !it.isBot }
        if (host == null) {
            players.forEach { it.entity.remove(Entity.RemovalReason.DISCARDED) }
            players.clear()
        } else {
            players.remove(host)
            players.add(0, host)
            host.ready = true
        }
    }

    override fun isHost(player: ServerPlayerEntity): Boolean =
        players.firstOrNull()?.entity == player

    /** 加入一個機器人（使用既有的機器人實體） */
    fun addBot() = onServer {
        if (status != GameStatus.WAITING || players.size >= 4) return@onServer
        val used = players.mapNotNull { (it.entity as? MahjongBotEntity)?.code }
        players += SichuanBot(world, pos.botPosition(players.size), pos, BotPolicy.face(27, used))
    }

    fun readyOrNot(player: ServerPlayerEntity, ready: Boolean) = onServer {
        if (status == GameStatus.WAITING) players.find { it.entity == player }?.ready = ready
    }

    /** 依座位序踢人；index 從 1 開始（房主不能踢自己） */
    fun kick(index: Int) = onServer {
        if (status != GameStatus.WAITING || index <= 0) return@onServer
        val target = players.getOrNull(index) ?: return@onServer
        val entity = target.entity
        if (target is SichuanBot) {
            entity.remove(Entity.RemovalReason.DISCARDED) // 機器人實體要一起移除
        }
        players.remove(target)
    }

    /** 四家都準備好了沒 */
    val isAllReady: Boolean get() = players.size == 4 && players.all { it.ready }

    // ─────────────────────────────────────── 開始

    override fun start(sync: Boolean) = startRound(null)

    fun startScenario(scenario: SichuanScenario) = startRound(scenario)

    private fun startRound(scenario: SichuanScenario?) = onServer {
        if (status != GameStatus.WAITING || jobRound != null || players.size != 4) return@onServer
        val plan = prepareSeats() ?: return@onServer
        match = SichuanMatch(if (scenario == null) rule.rounds.takeIf { it in SichuanRule.ROUND_OPTIONS } ?: 1 else 1)
        val generation = ++roundGeneration
        status = GameStatus.PLAYING
        val round = CoroutineScope(serverDispatcher).launch(start = CoroutineStart.LAZY) {
            try {
                do {
                    val rotated = plan.rotate(match.number - 1)
                    layout = rotated
                    board.clear()
                    deltas.fill(0)
                    results.fill("")
                    ledger.clear()
                    state = null
                    turn = -1
                    seat.clear()
                    seat += rotated.order.map { players[it] }
                    seat.forEachIndexed { index, player ->
                        player.seatIndex = index
                        player.points = match.total(player.uuid)
                        player.finished = false
                    }
                    syncMahjongTable()
                    delay(600)
                    runRound(scenario)
                } while (match.advance())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn("四川麻將對局中斷", e)
            } finally {
                // A cancelled old round must never clear a newly started table.
                if (generation == roundGeneration) {
                    jobRound = null
                    cleanupRound(sync = true)
                }
            }
        }
        jobRound = round
        round.start()
    }

    // ─────────────────────────────────────── 等待玩家輸入

    /** 正在等哪個座位做決定；-1 表示沒有 */
    private var turn = -1
    // A private response window must not reveal who can claim a discard.
    private val publicTurn get() = when (pendingKind) {
        SichuanAwait.EXCHANGE, SichuanAwait.VOID -> pendingSeat
        else -> turn
    }
    private var pendingSeat: Int = -1
    private var pendingKind: SichuanAwait = SichuanAwait.NONE
    private var pendingData: String? = null
    private val debugPlayers = mutableSetOf<String>()

    fun toggleDebug(player: ServerPlayerEntity) {
        val enabled = if (debugPlayers.remove(player.uuidAsString)) false else debugPlayers.add(player.uuidAsString)
        player.sendMessage(Text.literal(if (enabled) "川麻调试已开启：显示换牌明细。" else "川麻调试已关闭。"), false)
    }

    private var selectedDiscard: MahjongTileEntity? = null
    private var actionToken = 0L
    private var choiceTiles: Map<String, Int> = emptyMap()
    private var meldChoices: Map<String, String> = emptyMap()
    private val exchangeTiles = mutableListOf<sodium.mymahjong.entity.MahjongTileEntity>()

    /** Commands are scoped to this player and a single prompt, so old chat buttons cannot act on later turns. */
    fun submitChatAction(player: ServerPlayerEntity, token: Long, data: String): Boolean {
        val index = seat.indexOfFirst { it.entity == player }
        if (token != actionToken || index < 0) return false
        return submitAction(index, pendingKind, data)
    }

    fun submitMeldChoice(player: ServerPlayerEntity, token: Long, data: String): Boolean {
        if (pendingKind !in setOf(SichuanAwait.MELD, SichuanAwait.TSUMO, SichuanAwait.RON)) return false
        if (data != "pass" && data !in meldChoices) return false
        if (data == "pass" && pendingKind != SichuanAwait.MELD) return submitChatAction(player, token, "0")
        return submitChatAction(player, token, data)
    }

    private fun promptAction(index: Int, kind: SichuanAwait, timeoutMs: Long) {
        val player = seat[index].entity as? ServerPlayerEntity ?: return
        val message = when (kind) {
            SichuanAwait.EXCHANGE -> Text.literal("换三张：右键选择三张同门手牌，再次右键可取消。")
            SichuanAwait.VOID -> return
            SichuanAwait.TSUMO, SichuanAwait.RON -> return
            SichuanAwait.DISCARD -> Text.literal("轮到你出牌：右键自己的桌上手牌，有缺门须先打缺门。")
            SichuanAwait.MELD -> return
            SichuanAwait.NONE -> return
        }
        player.sendMessage(message.append(Text.literal("（${timeoutMs / 1000}秒）")), false)
    }

    /** 真人玩家在等，機器人不用等 */
    private fun needsInput(seatIndex: Int): Boolean = seat.getOrNull(seatIndex)?.let { !it.isBot && !it.offline } == true

    /**
     * 等 [seatIndex] 送出 [kind] 這個動作；超過 [timeoutMs] 回傳 null（由呼叫端用策略代打）。
     *
     * 用輪詢而不是 await：對局協程跑在伺服器執行緒上，直接阻塞等封包會死鎖。
     * 超時一定要有，否則玩家登出或卡住會讓整局停住。
     * */
    private suspend fun awaitAction(seatIndex: Int, kind: SichuanAwait, timeoutMs: Long): String? {
        pendingSeat = seatIndex
        pendingKind = kind
        syncMahjongTable()
        pendingData = null
        exchangeTiles.clear()
        actionToken++
        promptAction(seatIndex, kind, timeoutMs)
        actionDeadlineNanos = System.nanoTime() + timeoutMs * 1_000_000L
        broadcastView()
        while (pendingData == null && needsInput(seatIndex)) {
            val remaining = remainingActionMs()
            if (remaining == 0L) break
            delay(minOf(POLL_MS, remaining))
        }
        val data = pendingData
        pendingSeat = -1
        pendingKind = SichuanAwait.NONE
        pendingData = null
        syncMahjongTable()
        broadcastView()
        return data
    }

    /**
     * 玩家送來動作。只有「正在等這個座位做這件事」時才接受，避免舊封包亂入。
     * */
    fun discardFromWorld(player: ServerPlayerEntity, tile: sodium.mymahjong.entity.MahjongTileEntity): Boolean {
        val index = seat.indexOfFirst { it.entity == player }
        if (index < 0 || tile !in board.hands[index] || tile.ownerUUID != player.uuidAsString) return false
        val kind = MahjongTile.entries.indexOfFirst { it.code == tile.code }
        if (pendingSeat == index && pendingKind == SichuanAwait.EXCHANGE && pendingData == null) {
            if (!exchangeTiles.remove(tile)) {
                if (exchangeTiles.size >= 3 || (exchangeTiles.isNotEmpty() &&
                    exchangeTiles.first().mahjongTile.ordinal / 9 != kind / 9)) return false
                exchangeTiles += tile
            }
            player.sendMessage(Text.literal("已选 ${exchangeTiles.size}/3：" +
                exchangeTiles.joinToString("、") { it.mahjongTile.toText().string }), true)
            broadcastView(onlySeat = index)
            if (exchangeTiles.size == 3) {
                return submitAction(index, SichuanAwait.EXCHANGE,
                    exchangeTiles.joinToString(",") { MahjongTile.entries.indexOf(it.mahjongTile).toString() })
            }
            return true
        }
        if (!submitAction(index, SichuanAwait.DISCARD, kind.toString())) return false
        selectedDiscard = tile
        return true
    }

    private fun canDiscard(index: Int, kind: Int): Boolean {
        val hand = state?.hands?.getOrNull(index) ?: return false
        if (kind !in 0 until SichuanTiles.KINDS || hand.counts[kind] <= 0) return false
        val missing = hand.voidSuit ?: return true
        return hand.countOfSuit(missing) == 0 || kind / 9 == missing.ordinal
    }

    private fun remainingActionMs(): Long =
        if (pendingKind == SichuanAwait.NONE) 0 else
            ((actionDeadlineNanos - System.nanoTime()).coerceAtLeast(0) + 999_999) / 1_000_000

    fun submitAction(seatIndex: Int, kind: SichuanAwait, data: String): Boolean {
        if (seatIndex != pendingSeat || kind != pendingKind) return false
        if (status != GameStatus.PLAYING || pendingData != null || remainingActionMs() == 0L) return false
        val hand = state?.hands?.getOrNull(seatIndex) ?: return false
        when (kind) {
            SichuanAwait.EXCHANGE -> {
                val tiles = data.split(",").map { it.toIntOrNull() ?: return false }
                if (!SichuanExchange.validate(hand, tiles)) return false
            }
            SichuanAwait.VOID -> {
                if ((data.toIntOrNull() ?: return false) !in SichuanSuit.entries.indices) return false
            }
            SichuanAwait.TSUMO, SichuanAwait.RON -> if (data != "0" && data != "1") return false
            SichuanAwait.MELD -> if (data != "pass" && data !in meldChoices) return false
            else -> {}
        }
        if (kind == SichuanAwait.DISCARD && !canDiscard(seatIndex, data.toIntOrNull() ?: return false)) return false
        pendingData = data
        return true
    }

    /** 目前這個座位在等什麼（給 GUI 顯示提示） */
    fun awaitingOf(seatIndex: Int): SichuanAwait =
        if (seatIndex == pendingSeat) pendingKind else SichuanAwait.NONE

    // ─────────────────────────────────────── 視圖同步

    /**
     * 組出 [seatIndex] 有權看到的對局快照：自己的暗牌 + 四家牌河 + 剩餘牌數。
     * 別人的暗牌不進去。
     * */
    fun buildView(seatIndex: Int): SichuanView {
        val state = this.state
        if (state == null) return SichuanView(mySeat = seatIndex)
        val hand = buildList {
            val counts = state.hands.getOrNull(seatIndex)?.counts
            if (counts != null) {
                for (kind in 0 until SichuanTiles.KINDS) repeat(counts[kind]) { add(kind) }
            }
        }
        val discards = board.discards.map { river ->
            river.map { tile -> MahjongTile.entries.indexOfFirst { it.code == tile.code } }
        }
        return SichuanView(
            phase = state.phase.name,
            mySeat = seatIndex,
            hand = hand,
            waits = if (awaitingOf(seatIndex) == SichuanAwait.DISCARD)
                state.hands[seatIndex].discardPreviews(board.publicTilesFor(seatIndex), rules) else emptyMap(),
            voidSuit = state.hands.getOrNull(seatIndex)?.voidSuit?.ordinal ?: -1,
            currentSeat = publicTurn,
            wallCount = state.wall.size,
            activeSeats = state.activeSeats.toList().sorted(),
            winners = state.winners.toList(),
            deltas = deltas.toList(),
            awaiting = awaitingOf(seatIndex).name,
            discards = discards,
            deadlineMs = remainingActionMs(),
            hint = if (seatIndex == pendingSeat) pendingKind.name else "",
            selectedTileIds = if (awaitingOf(seatIndex) == SichuanAwait.EXCHANGE) exchangeTiles.map { it.id } else emptyList(),
            meldToken = if (seatIndex == pendingSeat) actionToken else 0,
            meldChoices = if (seatIndex == pendingSeat) meldChoices else emptyMap(),
            choiceTiles = if (seatIndex == pendingSeat) choiceTiles else emptyMap(),
        )
    }

    /** 把視圖送給每個真人玩家 */
    private fun broadcastView(settlement: SichuanSettlement? = null, onlySeat: Int? = null) {
        seat.forEachIndexed { index, player ->
            if (onlySeat != null && index != onlySeat) return@forEachIndexed
            if (player.isBot || player.offline) return@forEachIndexed
            val entity = player.entity as? ServerPlayerEntity ?: return@forEachIndexed
            sendPayloadToPlayer(
                entity,
                SichuanGamePayload(
                    behavior = SichuanGameBehavior.SYNC_VIEW,
                    pos = pos,
                    extraData = buildView(index).copy(settlement = settlement).toJsonString()
                )
            )
        }
    }

    // ─────────────────────────────────────── 一局的流程

    private suspend fun prepareNormalRound(): SichuanGameState {
        val tiles = SichuanTiles.buildWall()
        board.showWall(tiles)
        delay(500)
        val opening = rollDice("开门") { dice ->
            val side = listOf("庄家", "下家", "对家", "上家")[dice.side]
            "$side · 右起第 ${dice.skipped + 1} 墩"
        }
        val sideName = listOf("庄家", "下家", "对家", "上家")[opening.side]
        broadcast(Text.literal("开门：${opening.first} + ${opening.second} = ${opening.total}，$sideName（${seatName(opening.side)}）右起留 ${opening.skipped} 墩，从第 ${opening.skipped + 1} 墩抓牌。").formatted(Formatting.GOLD))
        val state = SichuanGameState(rules, presetWall = tiles, opening = opening)
        board.openWall(opening)
        for ((seatIndex, count) in SichuanWall.batches) {
            board.dealBatch(seatIndex, count)
            delay(100)
        }
        check(board.wall.map { it.mahjongTile.ordinal } == state.wall)
        this.state = state
        seat.forEachIndexed { index, player -> player.hand = state.hands[index] }
        playSound(soundEvent = SoundEvents.ENTITY_ITEM_PICKUP)
        syncMahjongTable()
        val fixed = rule.exchangeDirection.resolve()
        var roll: Int
        var rolled: ExchangeDirection?
        do {
            roll = rollDice("换三张") { dice ->
                val result = ExchangeDirection.fromDice(dice.total)
                when {
                    result == null -> "重新掷骰"
                    fixed != null -> "按房主指定方向换牌"
                    result == ExchangeDirection.CLOCKWISE -> "顺换给下家"
                    result == ExchangeDirection.COUNTER_CLOCKWISE -> "反换给上家"
                    else -> "与对家交换"
                }
            }.total
            rolled = ExchangeDirection.fromDice(roll)
            if (rolled == null) broadcast(Text.literal("换三张：$roll 点，重新掷骰。").formatted(Formatting.YELLOW))
        } while (rolled == null)
        val direction = fixed ?: checkNotNull(rolled)
        val directionName = (if (fixed != null) "房主指定：" else "") + when (direction) {
            ExchangeDirection.CLOCKWISE -> "顺换给下家（逆时针）"
            ExchangeDirection.COUNTER_CLOCKWISE -> "反换给上家（顺时针）"
            ExchangeDirection.OPPOSITE -> "与对家交换"
        }
        broadcast(Text.literal("换三张：$roll 点，$directionName。").formatted(Formatting.GOLD))
        state.beginExchange(direction)
        broadcastView()
        val outgoing = MutableList<List<MahjongTileEntity>>(4) { emptyList() }
        broadcast(Text.translatable("$MOD_ID.game.sichuan.message.exchange").formatted(Formatting.YELLOW))
        for (index in 0..3) {
            val pick = if (needsInput(index)) {
                awaitAction(index, SichuanAwait.EXCHANGE, EXCHANGE_TIMEOUT_MS)
                    ?.split(",")?.mapNotNull { it.trim().toIntOrNull() }
                    ?.takeIf { SichuanExchange.validate(state.hands[index], it) }
                    ?: SichuanAuto.decideExchange(state.hands[index])   // 超時或非法 → 策略代打
            } else {
                SichuanAuto.decideExchange(state.hands[index])
            }
            val kinds = checkNotNull(pick)
            val available = board.hands[index].toMutableList()
            outgoing[index] = if (needsInput(index) && exchangeTiles.size == 3 &&
                exchangeTiles.map { it.mahjongTile.ordinal } == kinds
            ) exchangeTiles.toList() else kinds.map { kind ->
                checkNotNull(available.firstOrNull { it.mahjongTile.ordinal == kind }).also { available.remove(it) }
            }
            check(state.submitExchange(index, kinds))
        }
        exchangeTiles.clear()
        for (index in outgoing.indices) {
            outgoing[index].forEach { it.beginFlight(Motion.EXCHANGE) }
            board.hands[index].removeAll(outgoing[index].toSet())
        }
        for (index in outgoing.indices) {
            val receiver = direction.giveTo(index)
            board.hands[receiver].addAll(outgoing[index])
        }
        for (index in outgoing.indices) {
            board.sortHands(index)
            val counts = board.hands[index].groupingBy { it.mahjongTile.ordinal }.eachCount()
            check(state.hands[index].counts.withIndex().all { (kind, count) -> (counts[kind] ?: 0) == count })
            val player = seat[index].entity as? ServerPlayerEntity ?: continue
            val source = outgoing.indices.first { direction.giveTo(it) == index }
            fun display(tiles: List<MahjongTileEntity>) =
                tiles.joinToString("、") { it.mahjongTile.toText().string }
            player.sendMessage(Text.literal("换牌完成，收到：${display(outgoing[source])}"), false)
            if (player.uuidAsString in debugPlayers) {
                player.sendMessage(Text.literal("[川麻调试] $roll 点，$directionName。送出给 ${seatName(direction.giveTo(index))}：${display(outgoing[index])}。来源：${seatName(source)}。牌墙 ${state.wall.size} 张。"), false)
            }
        }
        delay(1800)
        // ── 定缺
        for (index in 0..3) {
            val suit = if (needsInput(index)) {
                awaitAction(index, SichuanAwait.VOID, VOID_TIMEOUT_MS)
                    ?.toIntOrNull()
                    ?.let { SichuanSuit.entries.getOrNull(it) }
                    ?: SichuanAuto.decideVoid(state.hands[index])
            } else {
                SichuanAuto.decideVoid(state.hands[index])
            }
            if (suit != null) state.submitVoid(index, suit)
        }
        syncMahjongTable()
        broadcast(Text.translatable("$MOD_ID.game.sichuan.message.void_chosen").formatted(Formatting.YELLOW))
        delay(600)

        return state
    }

    private fun prepareBoard(state: SichuanGameState, previousDiscards: List<List<Int>> = emptyList()) {
        this.state = state
        seat.forEachIndexed { index, player -> player.hand = state.hands[index] }
        board.buildFromState(state, previousDiscards)
    }

    private fun placeScenarioDiscard(state: SichuanGameState, index: Int, kind: Int) {
        val tile = board.hands[index].first { it.mahjongTile.ordinal == kind }
        check(state.discard(index, kind))
        board.discardTile(index, tile)
    }

    private suspend fun prepareScenario(scenario: SichuanScenario): SichuanGameState {
        val setup = scenario.create(rules)
        val state = setup.state
        prepareBoard(state, setup.previousDiscards)
        if (scenario == SichuanScenario.ROB_KAN) {
            val nine = SichuanTiles.index(SichuanSuit.WAN, 9)
            val one = SichuanTiles.index(SichuanSuit.WAN, 1)
            placeScenarioDiscard(state, 3, nine)
            check(state.claimDiscard(0, nine, SichuanMeld.MeldType.PON))
            board.moveToMeld(0, nine, 2, from = 3)
            placeScenarioDiscard(state, 0, one)
        }
        broadcast(Text.literal("[川麻测试] ${scenario.instructions}").formatted(Formatting.AQUA))
        delay(900)
        return state
    }

    private suspend fun runRound(scenario: SichuanScenario?) {
        val state = if (scenario == null) prepareNormalRound() else prepareScenario(scenario)
        // ── 摸打循環
        syncMahjongTable()
        var current = 0
        var drawNext = true
        var replacement = false
        while (state.winners.size < 3) {
            turn = current
            val player = seat[current]
            if (drawNext) {
                val tile = state.draw(current, replacement) ?: break
                checkNotNull(board.drawTo(current, tile, replacement)) { "四川牌墙不同步" }
                syncMahjongTable()
                val context = state.baseWinContext(current, rule).copy(
                    gangShangHua = replacement,
                    haiDiLaoYue = state.wall.isEmpty(),
                )
                val win = SichuanScoring.calculateBest(state.hands[current], context, rules)
                if (win != null && chooseMeld(current, mapOf("1" to "自摸 ${SichuanTiles.display(tile)}"), SichuanAwait.TSUMO, tile) == "1") {
                    val payers = state.activeSeats - current
                    applyDeltas(state.registerWin(current, win.base, fromSeat = null))
                    playSound(soundEvent = SoundRegistry.tsumo)
                    announceWin(current, "自摸", win, payers)
                    board.reveal(current)
                    player.finished = true
                    delay(700)
                    current = state.nextActiveSeat(current)
                    replacement = false
                    continue
                }

                val kans = state.ownKans(current)
                val hand = state.hands[current]
                val choices = kans.associate { kind ->
                    kind.toString() to "${if (hand.counts[kind] == 4) "暗杠" else "补杠"} ${SichuanTiles.display(kind)}"
                }
                val kan = chooseMeld(current, choices)?.toIntOrNull()
                if (kan != null) {
                    val concealed = hand.counts[kan] == 4
                    if (!concealed) {
                        val robbers = askRon(state, current, kan, SichuanWinContext(qiangGangHu = true))
                        if (robbers.isNotEmpty()) {
                            val taken = board.hands[current].first { it.mahjongTile.ordinal == kan }
                            check(state.discard(current, kan))
                            board.discardTile(current, taken)
                            settleRon(state, current, robbers, robbedKan = true)
                            current = state.nextActiveSeat(current)
                            replacement = false
                            continue
                        }
                    }
                    check(state.ownKan(current, kan))
                    board.moveToMeld(current, kan, if (concealed) 4 else 1, addToPong = !concealed)
                    announceMeld(current, kan, if (concealed) "暗杠" else "补杠",
                        state.registerKan(current, concealed))
                    replacement = true
                    continue
                }
            }

            if (!drawNext) syncMahjongTable()
            // 出牌：真人等玩家點牌，機器人用策略；超時或非法一律策略代打，不會卡住
            selectedDiscard = null
            if (!needsInput(current)) delay(500)
            val discardIndex = if (needsInput(current)) {
                awaitAction(current, SichuanAwait.DISCARD, rule.discardSeconds.coerceIn(10, 60) * 1000L)
                    ?.toIntOrNull()
                    ?.takeIf { canDiscard(current, it) }
                    ?: SichuanAuto.decideDiscard(state.hands[current], board.publicTilesFor(current), rules)
            } else {
                SichuanAuto.decideDiscard(state.hands[current], board.publicTilesFor(current), rules)
            }
            val entity = selectedDiscard ?: board.hands[current].firstOrNull {
                it.code == MahjongTile.entries[discardIndex].code
            }
            selectedDiscard = null
            checkNotNull(entity) { "四川手牌實體與規則狀態不同步" }
            check(state.discard(current, discardIndex)) { "四川出牌失敗" }
            board.discardTile(current, entity)
            delay(250)
            playSound(pos = entity.blockPos, soundEvent = SoundEvents.BLOCK_BAMBOO_PLACE)
            SoundRegistry.discardVoice(entity.mahjongTile)?.let { playSound(pos = entity.blockPos, soundEvent = it) }

            val winners = askRon(state, current, discardIndex, SichuanWinContext(gangShangPao = replacement))
            if (replacement && winners.isNotEmpty()) {
                val refunds = state.refundLastKanOnRon(current)
                refunds.forEach { payment ->
                    deltas[payment.from] -= payment.points
                    deltas[payment.to] += payment.points
                    announcePayment(payment.from, payment.to, payment.points, payment.reason)
                }
            }
            replacement = false
            drawNext = true
            if (winners.isNotEmpty()) {
                settleRon(state, current, winners)
            } else {
                val claim = askDiscardMeld(state, current, discardIndex)
                if (claim != null) {
                    val (claimant, type) = claim
                    check(state.claimDiscard(claimant, discardIndex, type))
                    board.moveToMeld(claimant, discardIndex, type.tileCount - 1, from = current)
                    replacement = type == SichuanMeld.MeldType.KAN
                    drawNext = replacement
                    val gain = if (replacement) state.registerKan(claimant, isAnGang = false, fromSeat = current) else null
                    current = claimant
                    announceMeld(current, discardIndex, if (replacement) "直杠" else "碰", gain)
                    continue
                }
            }
            if (state.isFinished) break
            syncMahjongTable()
            current = state.nextActiveSeat(current)
        }

        // ── 結算：三家胡牌就正常結束；牌牆摸完則做流局結算（花豬、未聽牌罰則）
        turn = -1
        applyDeltas(state.finishRound())
        state.drawDetails?.let { detail ->
            detail.flowerPigs.forEach { results[it] = "花猪" }
            detail.notReady.forEach { results[it] = "未听牌" }
            fun names(seats: List<Int>) = seats.joinToString("、") { seatName(it) }.ifEmpty { "无" }
            broadcast(Text.literal("流局 · 花猪：${names(detail.flowerPigs)} · 听牌：${names(detail.tenpai.keys.toList())} · 未听：${names(detail.notReady)}")
                .formatted(Formatting.YELLOW))
            detail.tenpai.forEach { (index, ready) ->
                val win = ready.win
                results[index] = "听牌 · ${win.cappedFan} 番"
                ledger += "${wind(index)} · 最大叫 ${SichuanTiles.display(ready.tile)} · ${win.display()} · ${win.cappedFan} 番 · ${win.base} 分"
                broadcast(Text.literal("${seatName(index)} 最大叫：${SichuanTiles.display(ready.tile)} · ${win.display()} · 计 ${win.cappedFan} 番 · ${win.base} 分"))
            }
            (detail.transfers + state.drawKanRefunds).forEach { payment ->
                announcePayment(payment.from, payment.to, payment.points, payment.reason)
            }
        }
        match.settle(seat.map { it.uuid }, deltas)
        seat.forEach { it.points = match.total(it.uuid) }
        val next = if (match.number < match.limit) 12 else 0
        broadcastView(SichuanSettlement(state.drawDetails != null, seat.mapIndexed { index, player ->
            SichuanResultSeat(index, player.displayName, player.uuid, (player.entity as? MahjongBotEntity)?.code,
                deltas[index], results[index].ifEmpty { "未胡牌" }, player.points)
        }, ledger.toList(), match.number, match.limit, next))
        showResult()
        syncMahjongTable()
        delay(if (next > 0) next * 1000L else 3000L)
    }

    private suspend fun chooseMeld(
        index: Int, choices: Map<String, String>, kind: SichuanAwait = SichuanAwait.MELD, tile: Int? = null,
    ): String? {
        if (choices.isEmpty()) return null
        if (!needsInput(index)) return choices.keys.first()
        meldChoices = choices
        choiceTiles = if (tile != null) choices.mapValues { tile } else
            choices.keys.mapNotNull { key -> key.toIntOrNull()?.let { key to it } }.toMap()
        return try {
            val answer = awaitAction(index, kind, TSUMO_TIMEOUT_MS)
            if (answer == null && seat[index].offline) choices.keys.first() else answer?.takeIf { it in choices }
        } finally {
            meldChoices = emptyMap()
            choiceTiles = emptyMap()
        }
    }

    private suspend fun askDiscardMeld(
        state: SichuanGameState, from: Int, tile: Int
    ): Pair<Int, SichuanMeld.MeldType>? {
        for (distance in 1..3) {
            val index = (from + distance) % 4
            val options = state.discardMelds(index, tile).associate { type ->
                type.name to "${if (type == SichuanMeld.MeldType.KAN) "明杠" else "碰"} ${SichuanTiles.display(tile)}"
            }
            val selection = chooseMeld(index, options, tile = tile) ?: continue
            return index to SichuanMeld.MeldType.valueOf(selection)
        }
        return null
    }

    private suspend fun askRon(
        state: SichuanGameState, from: Int, tile: Int, context: SichuanWinContext
    ): List<Pair<Int, SichuanFanResult>> {
        val winners = mutableListOf<Pair<Int, SichuanFanResult>>()
        for (index in state.activeSeats) {
            if (index == from || state.hands[index].counts[tile] >= 4) continue
            val probe = state.hands[index].copy()
            probe.add(tile)
            val win = SichuanScoring.calculateBest(probe, context, rules) ?: continue
            if (!state.canAcceptRon(index, win.base)) continue
            val action = if (context.qiangGangHu) "抢杠胡" else "点炮胡"
            if (chooseMeld(index, mapOf("1" to "$action ${SichuanTiles.display(tile)}"), SichuanAwait.RON, tile) == "1") {
                winners += index to win
            } else {
                state.passRon(index, win.base)
            }
        }
        return winners
    }

    private suspend fun settleRon(
        state: SichuanGameState, from: Int, winners: List<Pair<Int, SichuanFanResult>>, robbedKan: Boolean = false
    ) {
        applyDeltas(state.registerMultiWin(winners.map { (index, win) -> index to win.base }, fromSeat = from))
        playSound(soundEvent = if (robbedKan) SoundRegistry.robKan else SoundRegistry.ron)
        winners.forEach { (index, win) ->
            board.reveal(index)
            seat[index].finished = true
            announceWin(index, if (robbedKan) "抢杠胡" else "点炮胡", win, setOf(from))
        }
        delay(700)
    }

    private fun announceWin(index: Int, action: String, win: SichuanFanResult, payers: Set<Int>) {
        syncMahjongTable()
        results[index] = "$action · ${win.cappedFan} 番"
        ledger += "${wind(index)} · $action · ${win.display()} · ${win.rawFan} 番（计 ${win.cappedFan} 番）"
        broadcast(Text.literal("${seatName(index)} $action · ${win.display()} · ${win.rawFan} 番（计 ${win.cappedFan} 番）· 底分 ${win.base}")
            .formatted(Formatting.GOLD))
        payers.forEach { payer -> announcePayment(payer, index, win.base, action) }
    }

    private fun announcePayment(from: Int, to: Int, amount: Int, reason: String) {
        ledger += "${wind(from)} → ${wind(to)}    $reason    $amount 分"
        broadcast(Text.literal("${seatName(from)} → ${seatName(to)}：$amount 分（$reason）").formatted(Formatting.GRAY))
    }

    private fun announceMeld(index: Int, tile: Int, action: String, gain: IntArray? = null) {
        broadcast(Text.literal("${seatName(index)} $action ${SichuanTiles.display(tile)}").formatted(Formatting.YELLOW))
        playSound(soundEvent = if (gain == null) SoundRegistry.pon else SoundRegistry.kan)
        if (gain != null) {
            applyDeltas(gain)
            gain.forEachIndexed { payer, points -> if (points < 0) announcePayment(payer, index, -points, action) }
        }
        syncMahjongTable()
    }

    private suspend fun rollDice(stage: String, describe: (SichuanDice) -> String): SichuanDice {
        val dice = List(2) { index ->
            DiceEntity(world = world, pos = tableCenterPos.add(0.0, 0.5, 0.0), yaw = (-180 until 180).random().toFloat()).apply {
                isSpawnedByGame = true
                gameBlockPos = this@SichuanMahjongGame.pos
                val angle = yaw * 0.017453292F - 11
                val range = if (index == 0) 15..90 else -90..-15
                setVelocity(0.001 * kotlin.math.cos(angle) * range.random(), 0.03,
                    0.001 * kotlin.math.sin(angle) * range.random())
            }
        }
        try {
            dice.forEach { check(world.spawnEntity(it)) }
            delay(50)
            for (tick in 0 until 60) {
                if (dice.none { it.rolling }) break
                delay(50)
            }
            val points = dice.map { it.point.value }
            val result = SichuanDice(points[0], points[1])
            seat.mapNotNull { it.entity as? ServerPlayerEntity }.forEach { player ->
                player.networkHandler.sendPacket(net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket(0, 55, 10))
                player.sendTitles(
                    title = Text.literal("$stage · ${result.total} 点").formatted(Formatting.GOLD),
                    subtitle = Text.literal("${result.first} + ${result.second}   ${describe(result)}").formatted(Formatting.YELLOW)
                )
            }
            delay(3200)
            return result
        } finally {
            dice.forEach { it.discard() }
        }
    }

    private fun applyDeltas(delta: IntArray) {
        for (i in 0..3) {
            deltas[i] += delta[i]
            seat.getOrNull(i)?.let { it.points = match.liveScore(it.uuid, deltas[i]) }
        }
    }

    private fun seatName(index: Int): String =
        seat.getOrNull(index)?.displayName ?: "座位$index"

    private fun showResult() {
        val parts = (0..3).joinToString("  ") { index ->
            val p = seat.getOrNull(index) ?: return@joinToString ""
            "${p.displayName}: ${if (deltas[index] >= 0) "+" else ""}${deltas[index]}"
        }
        broadcast(Text.literal(parts).formatted(Formatting.AQUA))
    }

    private fun broadcast(text: Text) {
        players.forEach { p ->
            if (!p.offline) (p.entity as? ServerPlayerEntity)?.sendMessage(text, false)
        }
    }

    // ─────────────────────────────────────── 結束與清理

    override fun end(sync: Boolean) = onServer {
        ++roundGeneration
        val round = jobRound
        jobRound = null
        round?.cancel()
        cleanupRound(sync)
    }

    private fun cleanupRound(sync: Boolean) {
        status = GameStatus.WAITING
        state = null
        pendingSeat = -1
        pendingKind = SichuanAwait.NONE
        pendingData = null
        selectedDiscard = null
        exchangeTiles.clear()
        meldChoices = emptyMap()
        choiceTiles = emptyMap()
        broadcastView()
        try {
            board.clear()
        } finally {
            (seat + players).distinct().forEach { p ->
                p.finished = false
                p.seatIndex = -1
                p.hand = SichuanHand()
                p.ready = p.isBot || players.firstOrNull() === p
                (p.entity as? MahjongBotEntity)?.leaveTableSeat()
            }
            players.removeAll { it.offline }
            debugPlayers.retainAll(players.map { it.uuid }.toSet())
            restoreHost()
            seat.clear()
            layout = null
            if (sync) syncMahjongTable()
        }
    }

    override fun onBreak() = onServer {
        end(sync = false)
        players.filter { it.isBot }.forEach { it.entity.remove(Entity.RemovalReason.DISCARDED) }
        players.clear()
    }

    override fun onPlayerDisconnect(player: ServerPlayerEntity) = onServer {
        val member = getPlayer(player) ?: return@onServer
        if (status == GameStatus.PLAYING) {
            member.offline = true
            broadcast(Text.literal("${member.name} 已离线，暂由机器人托管。"))
        } else leave(player)
        syncMahjongTable()
    }

    fun reconnect(player: ServerPlayerEntity) {
        if (status != GameStatus.PLAYING || player.world !== world) return
        val member = seat.firstOrNull { it.offline && it.uuid == player.uuidAsString } ?: return
        member.entity = player
        member.offline = false
        syncMahjongTable()
        broadcastView()
        broadcast(Text.literal("${member.name} 已重连，恢复本人操作。"))
    }

    override fun onPlayerChangedWorld(player: ServerPlayerEntity) {
        leave(player)
        syncMahjongTable()
    }

    override fun onServerStopping(server: MinecraftServer) {
        end(sync = false)
    }

    /** 把遊戲狀態寫回方塊實體，供 GUI 顯示 */
    fun syncMahjongTable() = onServer {
        val blockEntity = world.getBlockEntity(pos) as? MahjongTableBlockEntity ?: return@onServer
        // 開局後顯示座位順序（seat），開局前顯示等待室名單（players）。
        // seat 只有在 start() 裡才會填，開局前拿它當來源會把等待室名單整片清空——
        // 那樣 JOIN 完名單還是空的，GUI 判定不出房主，遊戲就永遠開不起來。
        val source: List<SichuanPlayer?> =
            if (status == GameStatus.PLAYING && seat.size == 4) seat else players
        repeat(4) { i ->
            val player = source.getOrNull(i)
            blockEntity.players[i] = player?.uuid ?: ""
            blockEntity.playerEntityNames[i] = player?.name ?: ""
            blockEntity.bots[i] = player?.isBot ?: false
            blockEntity.ready[i] = player?.ready ?: false
            val logical = logicalSeat(i)
            blockEntity.seat[i] = seat.getOrNull(logical)?.uuid ?: ""
            blockEntity.points[i] = seat.getOrNull(logical)?.let { match.liveScore(it.uuid, deltas[logical]) } ?: 0
            val round = state
            val missing = round?.hands?.get(logical)?.voidSuit
            blockEntity.seatStatus[i] = when {
                round == null || missing == null || round.hands.any { it.voidSuit == null } -> ""
                logical in round.winners -> "缺${"万筒索"[missing.ordinal]} · 已胡"
                else -> "缺${"万筒索"[missing.ordinal]}"
            }
        }
        val acting = publicTurn
        blockEntity.actingSide = if (state != null && acting in 0..3) physicalSide(acting) else -1
        blockEntity.liveTiles = state?.wall?.size ?: -1
        blockEntity.handNumber = match.number
        blockEntity.handLimit = match.limit
        blockEntity.dealer = seat.firstOrNull()?.uuid ?: ""
        blockEntity.playing = status == GameStatus.PLAYING
        blockEntity.markDirty()
    }
}