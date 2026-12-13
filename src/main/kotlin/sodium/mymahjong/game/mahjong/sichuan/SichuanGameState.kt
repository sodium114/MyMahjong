package sodium.mymahjong.game.mahjong.sichuan

/**
 * 四川麻將的對局流程。
 *
 * 一局的順序：
 *  1. 發牌（每人 13 張）
 *  2. 換三張：每人挑同一門的三張，按本局指定方向互換
 *  3. 定缺：每人指定一門作為缺門，該門牌打完之前不能和牌
 *  4. 血戰到底：第一家胡牌後牌局繼續，直到三家胡牌或牌牆摸完
 *  5. 結算：胡牌得分；流局時算花豬與未聽牌的罰則
 * */
enum class SichuanPhase {
    /** 換三張 */
    EXCHANGE,

    /** 定缺 */
    CHOOSE_VOID,

    /** 進行中 */
    PLAYING,

    /** 結算 */
    SETTLED,
}

/**
 * 換三張的方向。由本局擲骰決定。
 * */
enum class ExchangeDirection(val id: String) {
    /** 逆時針：給下家 */
    CLOCKWISE("clockwise"),

    /** 順時針：給上家 */
    COUNTER_CLOCKWISE("counter_clockwise"),

    /** 對家：給對面 */
    OPPOSITE("opposite");

    companion object {
        // Legacy enum names are kept for saved rules. Use the recipient seat as the source of truth.
        fun fromDice(total: Int): ExchangeDirection? {
            require(total in 2..12)
            return when (total) {
                5, 9 -> null
                2, 6, 10 -> CLOCKWISE
                3, 7, 11 -> OPPOSITE
                else -> COUNTER_CLOCKWISE
            }
        }
    }

    /** [seat] 把牌交給誰 */
    fun giveTo(seat: Int): Int = when (this) {
        CLOCKWISE -> (seat + 1) % 4
        COUNTER_CLOCKWISE -> (seat + 3) % 4
        OPPOSITE -> (seat + 2) % 4
    }
}

object SichuanExchange {

    /**
     * 檢查換三張的選擇是否合法：剛好三張、同一門花色、而且手上真的有這些牌。
     * */
    fun validate(hand: SichuanHand, tiles: List<Int>): Boolean {
        if (tiles.size != 3 || tiles.any { it !in 0 until SichuanTiles.KINDS }) return false
        if (tiles.map { SichuanTiles.suitOf(it) }.distinct().size != 1) return false
        val need = IntArray(SichuanTiles.KINDS)
        tiles.forEach { need[it]++ }
        return need.withIndex().all { (i, n) -> hand.counts[i] >= n }
    }

    /**
     * 執行換牌：回傳每個座位「收到」的三張牌。
     * 四人同時交牌、同時收到，所以要用原始的 picks 計算，不能邊換邊算。
     * */
    fun execute(picks: List<List<Int>>, direction: ExchangeDirection): List<List<Int>> {
        require(picks.size == 4) { "換三張需要四家的選擇" }
        val received = MutableList(4) { emptyList<Int>() }
        for (from in 0..3) {
            val to = direction.giveTo(from)
            received[to] = picks[from]
        }
        return received
    }
}

/**
 * 一局四川麻將的狀態。
 *
 * 這裡只負責規則層面的狀態與轉移；實際的牌牆方塊、GUI、網路同步
 * 由之後接進 Minecraft 的那一層負責，兩邊用同一個狀態物件溝通。
 * */
class SichuanGameState(
    val rules: SichuanSettlementRules = SichuanSettlementRules(),
    random: kotlin.random.Random = kotlin.random.Random.Default,
    /** 測試用：指定一整副已洗好的牌牆（108 張）。不給就自動產生。 */
    presetWall: List<Int>? = null,
    opening: SichuanDice? = null,
) {

    val hands: List<SichuanHand> = List(4) { SichuanHand() }

    /** 牌牆（已洗牌） */
    val wall: MutableList<Int> =
        (presetWall ?: SichuanTiles.buildWall(random)).let {
            if (opening == null) it.toMutableList() else SichuanWall.open(it, opening).toMutableList()
        }

    var phase: SichuanPhase = SichuanPhase.EXCHANGE
        private set

    /** 本局換三張的方向 */
    var exchangeDirection: ExchangeDirection = ExchangeDirection.CLOCKWISE
        private set

    /** 已送出換三張選擇的座位 */
    private val exchangePicks = mutableMapOf<Int, List<Int>>()

    /** 各座位累計的分數變化 */
    val deltas: IntArray = IntArray(4)

    private var roundSettled = false
    private val passedRonBase = IntArray(4)
    private data class KanPayment(val owner: Int, val delta: IntArray, var refunded: Boolean = false)
    private val kanPayments = mutableListOf<KanPayment>()

    var drawDetails: SichuanScoring.DrawDetails? = null
        private set
    var drawKanRefunds: List<SichuanScoring.DrawTransfer> = emptyList()
        private set

    fun canAcceptRon(seat: Int, base: Int): Boolean = when (rules.passWinMode) {
        PassWinMode.OFF -> true
        PassWinMode.UNTIL_DRAW -> passedRonBase[seat] == 0
        PassWinMode.HIGHER_SCORE -> base > passedRonBase[seat]
    }

    fun passRon(seat: Int, base: Int) {
        passedRonBase[seat] = maxOf(base, passedRonBase[seat])
    }

    internal fun beginScenario(voidSuits: List<SichuanSuit>) {
        check(phase == SichuanPhase.EXCHANGE && voidSuits.size == hands.size)
        phase = SichuanPhase.CHOOSE_VOID
        voidSuits.forEachIndexed { seat, suit -> check(submitVoid(seat, suit)) }
    }

    /** 已經和牌的座位（血戰到底會繼續打，所以不是「出局」而是「不再摸打、不再付分」） */
    val winners: MutableList<Int> = mutableListOf()

    /** 還在牌局裡的座位（未和牌者） */
    val activeSeats: Set<Int> get() = (0..3).filterNot { it in winners }.toSet()

    /** 這一局是否結束：三家胡牌，或牌牆摸完 */
    val isFinished: Boolean get() = winners.size >= 3 || wall.isEmpty()

    init {
        // 發牌：每人 13 張
        if (opening != null) {
            for ((seat, count) in SichuanWall.batches) repeat(count) { hands[seat].add(wall.removeAt(0)) }
        } else {
            // Preset scenarios encode four consecutive hands and an explicit draw order.
            repeat(4) { seat -> repeat(13) { hands[seat].add(wall.removeAt(0)) } }
        }
    }

    /** 由擲骰決定換三張方向並開始 */
    fun beginExchange(direction: ExchangeDirection) {
        exchangeDirection = direction
        phase = SichuanPhase.EXCHANGE
    }

    /**
     * 送出換三張的選擇；四家都送出後自動執行交換並進入定缺階段。
     * 回傳是否成功送出。
     * */
    fun submitExchange(seat: Int, tiles: List<Int>): Boolean {
        if (phase != SichuanPhase.EXCHANGE) return false
        if (seat in exchangePicks) return false
        if (!SichuanExchange.validate(hands[seat], tiles)) return false
        exchangePicks[seat] = tiles
        if (exchangePicks.size == 4) applyExchange()
        return true
    }

    private fun applyExchange() {
        val picks = (0..3).map { exchangePicks.getValue(it) }
        val received = SichuanExchange.execute(picks, exchangeDirection)
        for (seat in 0..3) {
            // 先扣掉自己交出的，再收進別人給的
            picks[seat].forEach { hands[seat].remove(it) }
            received[seat].forEach { hands[seat].add(it) }
        }
        exchangePicks.clear()
        phase = SichuanPhase.CHOOSE_VOID
    }

    /**
     * 送出定缺；四家都送出後進入對局。
     * 回傳是否成功送出。
     * */
    fun submitVoid(seat: Int, suit: SichuanSuit): Boolean {
        if (phase != SichuanPhase.CHOOSE_VOID) return false
        if (hands[seat].voidSuit != null) return false
        hands[seat].voidSuit = suit
        if (hands.all { it.voidSuit != null }) phase = SichuanPhase.PLAYING
        return true
    }

    /** 從牌牆摸一張；牌牆空了回傳 null */
    fun draw(seat: Int, replacement: Boolean = false): Int? {
        if (phase != SichuanPhase.PLAYING || seat !in activeSeats) return null
        if (wall.isEmpty()) return null
        val tile = if (replacement) wall.removeLast() else wall.removeAt(0)
        hands[seat].add(tile)
        drawCounts[seat]++
        claimableFrom = null
        passedRonBase[seat] = 0
        return tile
    }

    /** 各座位已摸牌次數，用來判斷天胡／地胡 */
    private val drawCounts = IntArray(4)
    private val hasDiscarded = BooleanArray(4)
    private var claimableFrom: Int? = null

    /** 是否已經有人打過牌（判斷天胡） */
    var anyDiscardHappened: Boolean = false
        private set

    /**
     * 這次自摸算不算天胡：**莊家（座位 0）第一張摸牌**就和，而且之前沒人打過牌。
     * */
    fun isTianHu(seat: Int, rule: SichuanRule): Boolean =
        rule.enableTianHu && seat == 0 && drawCounts[0] == 1 && !anyDiscardHappened

    /**
     * 這次自摸算不算地胡：**閒家第一巡**自摸，自己未出牌且未被碰、槓或和牌打斷。
     * */
    fun isDiHu(seat: Int, rule: SichuanRule): Boolean =
        rule.enableDiHu && seat != 0 && drawCounts[seat] == 1 && !hasDiscarded[seat] &&
            winners.isEmpty() && hands.none { it.melds.isNotEmpty() }

    /**
     * 目前的和牌情境（天胡／地胡）。其餘情境（槓上開花等）由對局流程另外補。
     * */
    fun baseWinContext(seat: Int, rule: SichuanRule): SichuanWinContext =
        SichuanWinContext(tianHu = isTianHu(seat, rule), diHu = isDiHu(seat, rule))

    /** 已打出的牌（依打出順序），供牌河顯示與流局檢查用 */
    val discardPile: MutableList<Int> = mutableListOf()

    /**
     * 目前還在牌桌上的牌數：牌牆 + 四家手牌（含副露）+ 牌河。
     * 任何時候都必須是 108，這是規則狀態與世界實體一致的核心不變量。
     * */
    val tileTotalOnTable: Int
        get() = wall.size + hands.sumOf { it.totalTiles } + discardPile.size

    /** 打出一張；成功才進牌河 */
    fun discard(seat: Int, tile: Int): Boolean {
        if (phase != SichuanPhase.PLAYING || seat !in activeSeats) return false
        if (!hands[seat].remove(tile)) return false
        discardPile += tile
        hasDiscarded[seat] = true
        claimableFrom = seat
        anyDiscardHappened = true
        return true
    }

    /**
     * 登錄一次和牌（血戰到底：和牌後該家退出摸打，牌局繼續）。
     *
     * @param seat 和牌者
     * @param base 底分
     * @param fromSeat 放炮者；null 表示自摸
     * @return 這次和牌造成的分數增減
     * */
    fun registerWin(seat: Int, base: Int, fromSeat: Int?): IntArray {
        if (phase == SichuanPhase.SETTLED || roundSettled || seat !in activeSeats) return IntArray(4)
        require(fromSeat == null || (fromSeat in activeSeats && fromSeat != seat))
        val deltas = SichuanScoring.settleWin(seat, fromSeat, base, activeSeats)
        for (i in 0..3) this.deltas[i] += deltas[i]
        if (seat !in winners) winners += seat
        claimableFrom = null
        if (isFinished) phase = SichuanPhase.SETTLED
        return deltas
    }

    /**
     * 一砲多響：同一張打出的牌被多家和。
     * */
    fun registerMultiWin(winnersWithBase: List<Pair<Int, Int>>, fromSeat: Int): IntArray {
        if (phase == SichuanPhase.SETTLED || roundSettled) return IntArray(4)
        require(fromSeat in activeSeats)
        val eligible = winnersWithBase.distinctBy { it.first }.filter { it.first in activeSeats && it.first != fromSeat }
        if (eligible.isEmpty()) return IntArray(4)
        val deltas = SichuanScoring.settleMultiWin(eligible, fromSeat, activeSeats)
        for (i in 0..3) this.deltas[i] += deltas[i]
        eligible.forEach { (seat, _) -> winners += seat }
        claimableFrom = null
        if (isFinished) phase = SichuanPhase.SETTLED
        return deltas
    }

    private fun canMeld(seat: Int, tile: Int): Boolean =
        phase == SichuanPhase.PLAYING && seat in activeSeats &&
            tile in 0 until SichuanTiles.KINDS &&
            SichuanTiles.suitOf(tile) != hands[seat].voidSuit

    fun discardMelds(seat: Int, tile: Int): List<SichuanMeld.MeldType> {
        if (claimableFrom == null || claimableFrom == seat) return emptyList()
        if (!canMeld(seat, tile) || discardPile.lastOrNull() != tile || wall.isEmpty()) return emptyList()
        return buildList {
            if (hands[seat].counts[tile] >= 3) add(SichuanMeld.MeldType.KAN)
            if (hands[seat].counts[tile] >= 2) add(SichuanMeld.MeldType.PON)
        }
    }

    fun claimDiscard(seat: Int, tile: Int, type: SichuanMeld.MeldType): Boolean {
        if (type !in discardMelds(seat, tile)) return false
        check(hands[seat].remove(tile, type.tileCount - 1))
        discardPile.removeLast()
        claimableFrom = null
        hands[seat].addMeld(SichuanMeld(type, tile))
        return true
    }

    fun ownKans(seat: Int): List<Int> =
        if (wall.isEmpty()) emptyList() else (0 until SichuanTiles.KINDS).filter { tile ->
            canMeld(seat, tile) && (hands[seat].counts[tile] == 4 ||
                (hands[seat].counts[tile] == 1 && SichuanMeld(SichuanMeld.MeldType.PON, tile) in hands[seat].melds))
        }

    fun ownKan(seat: Int, tile: Int): Boolean {
        if (tile !in ownKans(seat)) return false
        val hand = hands[seat]
        val pon = SichuanMeld(SichuanMeld.MeldType.PON, tile)
        val index = hand.melds.indexOf(pon)
        val kan = SichuanMeld(SichuanMeld.MeldType.KAN, tile)
        if (index >= 0) {
            check(hand.remove(tile))
            hand.melds[index] = kan
        } else {
            check(hand.remove(tile, 4))
            hand.addMeld(kan)
        }
        return true
    }

    /** Record the original payers so a refund goes back to those same seats. */
    fun registerKan(seat: Int, isAnGang: Boolean, fromSeat: Int? = null): IntArray {
        if (phase == SichuanPhase.SETTLED || roundSettled || seat !in activeSeats) return IntArray(4)
        val gain = SichuanScoring.settleKan(seat, isAnGang, activeSeats, rules, fromSeat)
        kanPayments += KanPayment(seat, gain.copyOf())
        for (i in 0..3) deltas[i] += gain[i]
        return gain
    }

    fun refundLastKanOnRon(seat: Int): List<SichuanScoring.DrawTransfer> {
        if (!rules.refundKanOnRon || roundSettled) return emptyList()
        val payment = kanPayments.lastOrNull()?.takeIf { it.owner == seat } ?: return emptyList()
        return refundKan(payment, "杠上炮退杠分")
    }

    private fun refundKan(payment: KanPayment, reason: String): List<SichuanScoring.DrawTransfer> {
        if (payment.refunded) return emptyList()
        payment.refunded = true
        return payment.delta.indices.filter { payment.delta[it] < 0 }.map { payer ->
            val points = -payment.delta[payer]
            deltas[payment.owner] -= points
            deltas[payer] += points
            SichuanScoring.DrawTransfer(payment.owner, payer, points, reason)
        }
    }

    fun settleDraw(): IntArray {
        if (roundSettled) return IntArray(4)
        val before = deltas.copyOf()
        if (winners.size < 3) {
            val detail = SichuanScoring.drawDetails(hands, activeSeats, rules)
            drawDetails = detail
            detail.transfers.forEach { payment ->
                deltas[payment.from] -= payment.points
                deltas[payment.to] += payment.points
            }
            if (rules.refundUnreadyKan) {
                val refundSeats = (detail.notReady + detail.flowerPigs).toSet()
                drawKanRefunds = kanPayments.filter { it.owner in refundSeats }
                    .flatMap { refundKan(it, "流局退税") }
            }
        }
        roundSettled = true
        phase = SichuanPhase.SETTLED
        return IntArray(4) { deltas[it] - before[it] }
    }

    /**
     * 收掉這一局。
     *
     * 三家胡牌就是正常結束；**牌牆摸完則要做流局結算**（花豬、未聽牌罰則）。
     * 這件事不能寫成「沒結束才結算」——牌牆摸完時 [isFinished] 已經是 true，
     * 那樣流局罰則永遠不會執行，而牌牆摸完正是流局最常見的情況。
     * */
    fun finishRound(): IntArray = settleDraw()

    /** 目前輪到誰（血戰到底下一個還在局裡的座位） */
    fun nextActiveSeat(from: Int): Int {
        var seat = (from + 1) % 4
        repeat(4) {
            if (seat in activeSeats) return seat
            seat = (seat + 1) % 4
        }
        return from
    }
}