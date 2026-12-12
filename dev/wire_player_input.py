"""把四川对局从「全自动演示」改成「真人可操作」：
新增等待玩家输入的机制（轮询 + 超时兜底），并接上换三张 / 定缺 / 自摸 / 出牌四个决策点。"""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
p = root / 'src/main/kotlin/sodium/mymahjong/game/mahjong/sichuan/SichuanMahjongGame.kt'
s = p.read_text(encoding='utf-8')

# ── 1. 新增：等待輸入的狀態 + 方法（插在「一局的流程」之前）
anchor = '    // ─────────────────────────────────────── 一局的流程\n'
helpers = '''    // ─────────────────────────────────────── 等待玩家輸入

    /** 正在等哪個座位做決定；-1 表示沒有 */
    private var pendingSeat: Int = -1
    private var pendingKind: SichuanAwait = SichuanAwait.NONE
    private var pendingData: String? = null

    /** 真人玩家在等，機器人不用等 */
    private fun needsInput(seatIndex: Int): Boolean = seat.getOrNull(seatIndex)?.isBot == false

    /**
     * 等 [seatIndex] 送出 [kind] 這個動作；超過 [timeoutMs] 回傳 null（由呼叫端用策略代打）。
     *
     * 用輪詢而不是 await：對局協程跑在伺服器執行緒上，直接阻塞等封包會死鎖。
     * 超時一定要有，否則玩家登出或卡住會讓整局停住。
     * */
    private suspend fun awaitAction(seatIndex: Int, kind: SichuanAwait, timeoutMs: Long): String? {
        pendingSeat = seatIndex
        pendingKind = kind
        pendingData = null
        broadcastView()
        var waited = 0L
        while (pendingData == null && waited < timeoutMs) {
            delay(POLL_MS)
            waited += POLL_MS
        }
        val data = pendingData
        pendingSeat = -1
        pendingKind = SichuanAwait.NONE
        pendingData = null
        broadcastView()
        return data
    }

    /**
     * 玩家送來動作。只有「正在等這個座位做這件事」時才接受，避免舊封包亂入。
     * */
    fun submitAction(seatIndex: Int, kind: SichuanAwait, data: String): Boolean {
        if (seatIndex != pendingSeat || kind != pendingKind) return false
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
        val discards = (0..3).map { i ->
            // 牌河目前只有規則核心的總表，沒有分座位；先給總表，之後接副露時再細分
            if (i == 0) state.discardPile.toList() else emptyList()
        }
        return SichuanView(
            phase = state.phase.name,
            mySeat = seatIndex,
            hand = hand,
            voidSuit = state.hands.getOrNull(seatIndex)?.voidSuit?.ordinal ?: -1,
            currentSeat = seatIndex,
            wallCount = state.wall.size,
            activeSeats = state.activeSeats.toList().sorted(),
            winners = state.winners.toList(),
            deltas = deltas.toList(),
            awaiting = awaitingOf(seatIndex).name,
            discards = discards,
            deadlineMs = if (seatIndex == pendingSeat) PENDING_DEADLINE_HINT else 0,
            hint = if (seatIndex == pendingSeat) pendingKind.name else "",
        )
    }

    /** 把視圖送給每個真人玩家 */
    private fun broadcastView() {
        seat.forEachIndexed { index, player ->
            if (player.isBot) return@forEachIndexed
            val entity = player.entity as? ServerPlayerEntity ?: return@forEachIndexed
            sendPayloadToPlayer(
                entity,
                SichuanGamePayload(
                    behavior = SichuanGameBehavior.SYNC_VIEW,
                    pos = pos,
                    extraData = buildView(index).toJsonString()
                )
            )
        }
    }

    /** 開局時請真人玩家打開對局畫面 */
    private fun openPlayingGui() {
        seat.forEach { player ->
            if (player.isBot) return@forEach
            (player.entity as? ServerPlayerEntity)?.let {
                sendPayloadToPlayer(
                    it,
                    SichuanGamePayload(behavior = SichuanGameBehavior.OPEN_PLAYING_GUI, pos = pos)
                )
            }
        }
    }

'''
s = s.replace(anchor, helpers + anchor, 1)

# ── 2. 換三張 / 定缺：真人等待輸入
s = s.replace('''        for (index in 0..3) {
            val pick = SichuanAuto.decideExchange(state.hands[index])
            if (pick != null) state.submitExchange(index, pick)
        }
        delay(600)''',
'''        for (index in 0..3) {
            val pick = if (needsInput(index)) {
                awaitAction(index, SichuanAwait.EXCHANGE, EXCHANGE_TIMEOUT_MS)
                    ?.split(",")?.mapNotNull { it.trim().toIntOrNull() }
                    ?.takeIf { SichuanExchange.validate(state.hands[index], it) }
                    ?: SichuanAuto.decideExchange(state.hands[index])   // 超時或非法 → 策略代打
            } else {
                SichuanAuto.decideExchange(state.hands[index])
            }
            if (pick != null) state.submitExchange(index, pick)
        }
        delay(600)''')

s = s.replace('''        for (index in 0..3) {
            val suit = SichuanAuto.decideVoid(state.hands[index])
            if (suit != null) state.submitVoid(index, suit)
        }''',
'''        for (index in 0..3) {
            val suit = if (needsInput(index)) {
                awaitAction(index, SichuanAwait.VOID, VOID_TIMEOUT_MS)
                    ?.toIntOrNull()
                    ?.let { SichuanSuit.entries.getOrNull(it) }
                    ?.takeIf { SichuanExchange.validateVoid(state.hands[index], it) }
                    ?: SichuanAuto.decideVoid(state.hands[index])
            } else {
                SichuanAuto.decideVoid(state.hands[index])
            }
            if (suit != null) state.submitVoid(index, suit)
        }''')

# ── 3. 自摸：真人可選要不要和
s = s.replace('''            if (win != null) {
                val base = win.base''',
'''            if (win != null) {
                // 真人可以選擇不和（例如想做大牌）；機器人一律和
                if (needsInput(current) && awaitAction(current, SichuanAwait.TSUMO, TSUMO_TIMEOUT_MS) == null) {
                    // 超時或選擇不和 → 當作放棄，繼續打
                } else {
                val base = win.base''')
s = s.replace('''                delay(700)
                if (state.isFinished) break
                current = state.nextActiveSeat(current)
                continue
            }

            // 出牌
            delay(if (player.isBot) 500 else 400)
            val discardIndex = SichuanAuto.decideDiscard(state.hands[current])''',
'''                delay(700)
                if (state.isFinished) break
                current = state.nextActiveSeat(current)
                continue
                }
            }

            // 出牌：真人等玩家點牌，機器人用策略；超時或非法一律策略代打，不會卡住
            val discardIndex = if (needsInput(current)) {
                awaitAction(current, SichuanAwait.DISCARD, DISCARD_TIMEOUT_MS)
                    ?.toIntOrNull()
                    ?.takeIf { it in 0 until SichuanTiles.KINDS && state.hands[current].counts[it] > 0 }
                    ?: SichuanAuto.decideDiscard(state.hands[current])
            } else {
                delay(500)
                SichuanAuto.decideDiscard(state.hands[current])
            }''')

# ── 4. 開局請真人開畫面
s = s.replace('''        // ── 換三張（先自動決定；方向依設定，設為隨機才擲骰）''',
'''        openPlayingGui()

        // ── 換三張（方向依設定，設為隨機才擲骰）''')

# ── 5. 常數與 import
s = s.replace('''    /** 牌桌中心，牌的擺放都以這裡為基準 */''',
'''    /** 等待玩家輸入的輪詢間隔與各階段超時（毫秒） */
    private val POLL_MS = 100L
    private val EXCHANGE_TIMEOUT_MS = 30_000L
    private val VOID_TIMEOUT_MS = 20_000L
    private val DISCARD_TIMEOUT_MS = 20_000L
    private val TSUMO_TIMEOUT_MS = 10_000L
    private val PENDING_DEADLINE_HINT = 20_000L

    /** 牌桌中心，牌的擺放都以這裡為基準 */''')

s = s.replace('import sodium.mymahjong.scheduler.server.ServerScheduler',
'''import sodium.mymahjong.network.sendPayloadToPlayer
import sodium.mymahjong.network.sichuan_game.SichuanAwait
import sodium.mymahjong.network.sichuan_game.SichuanGameBehavior
import sodium.mymahjong.network.sichuan_game.SichuanGamePayload
import sodium.mymahjong.network.sichuan_game.SichuanView
import sodium.mymahjong.scheduler.server.ServerScheduler''')

p.write_text(s, encoding='utf-8')
print('  服务端玩家输入流程已接入')