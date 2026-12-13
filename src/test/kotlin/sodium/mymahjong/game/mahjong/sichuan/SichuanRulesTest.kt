package sodium.mymahjong.game.mahjong.sichuan

import sodium.mymahjong.network.sichuan_game.SichuanView
import sodium.mymahjong.network.sichuan_game.SichuanSettlement
import sodium.mymahjong.network.sichuan_game.SichuanResultSeat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/**
 * 四川麻將規則核心的測試。
 *
 * 這些全是純邏輯，不需要開遊戲：`./gradlew test`
 * */
class SichuanRulesTest {

    @Test
    fun `final scores keep tied bots and seat identities across network round trip`() {
        val scores = listOf(-12, 4, 4, 4)
        val seats = scores.mapIndexed { seat, points ->
            SichuanResultSeat(seat, "麻将机器人", "id-$seat", 0, points, if (seat == 0) "未胡牌" else "点炮胡")
        }
        val result = SichuanSettlement(false, seats, listOf("东 → 南    点炮胡    4 分"))
        val view = SichuanView(phase = "SETTLED", mySeat = 1, deltas = scores, settlement = result)
        val decoded = SichuanView.fromJsonString(view.toJsonString())
        assertEquals(result, decoded.settlement)
        assertEquals(listOf(1, 2, 3, 0), decoded.settlement!!.ranked.map { it.seat })
        assertEquals(0, decoded.settlement.ranked.sumOf { it.points })
    }

    @Test
    fun `draw details survive final view and do not carry into the next round`() {
        val details = listOf("东 · 最大叫 1万", "西 → 东    查大叫    8 分", "南 → 北    流局退税    2 分")
        val draw = SichuanSettlement(true, emptyList(), details)
        val view = SichuanView(phase = "SETTLED", settlement = draw)
        assertEquals(draw, SichuanView.fromJsonString(view.toJsonString()).settlement)
        assertNull(SichuanView.fromJsonString(SichuanView().toJsonString()).settlement)
        assertNull(SichuanView.fromJsonString("""{"phase":"SETTLED"}""").settlement)
    }

    @Test
    fun `pass win mode resets only on drawing and can allow a higher payment`() {
        for (mode in PassWinMode.entries) {
            val game = SichuanScenario.MULTI_RON.create(SichuanSettlementRules(passWinMode = mode)).state
            assertTrue(game.canAcceptRon(1, 2))
            game.passRon(1, 2)
            assertEquals(mode == PassWinMode.OFF, game.canAcceptRon(1, 2))
            assertEquals(mode != PassWinMode.UNTIL_DRAW, game.canAcceptRon(1, 4))
            game.draw(0)
            assertEquals(mode == PassWinMode.OFF, game.canAcceptRon(1, 1))
            game.draw(1)
            assertTrue(game.canAcceptRon(1, 1))
        }
    }

    @Test
    fun `fixed scenario fixtures reproduce robbing a kong and multiple wins`() {
        val nine = SichuanTiles.index(SichuanSuit.WAN, 9)
        val one = SichuanTiles.index(SichuanSuit.WAN, 1)
        val rules = SichuanSettlementRules()
        val rob = SichuanScenario.ROB_KAN.create(rules).state
        assertTrue(rob.discard(3, nine))
        assertTrue(rob.claimDiscard(0, nine, SichuanMeld.MeldType.PON))
        assertTrue(rob.discard(0, one))
        assertEquals(nine, rob.draw(0))
        assertTrue(nine in rob.ownKans(0))
        val robWin = rob.hands[1].copy().also { it.add(nine) }
        assertNotNull(SichuanScoring.calculateBest(robWin, SichuanWinContext(qiangGangHu = true)))

        val multi = SichuanScenario.MULTI_RON.create(rules).state
        assertEquals(nine, multi.draw(0))
        assertTrue(multi.discard(0, nine))
        for (seat in 1..2) {
            assertTrue(SichuanWinChecker.isWin(multi.hands[seat].copy().also { it.add(nine) }))
        }
        assertEquals(108, multi.tileTotalOnTable)
    }

    @Test
    fun `kong shot refunds only the latest kong to the original payers once`() {
        val rules = SichuanSettlementRules(directKanPay = 5, mingGangPay = 1, anGangPay = 2)
        val state = SichuanScenario.KAN_SHOT.create(rules).state
        val nine = SichuanTiles.index(SichuanSuit.WAN, 9)
        val kong = state.draw(0)!!
        assertTrue(state.ownKan(0, kong))
        assertEquals(listOf(5, 0, 0, -5), state.registerKan(0, false, fromSeat = 3).toList())
        assertEquals(listOf(6, -2, -2, -2), state.registerKan(0, true).toList())
        state.draw(0, replacement = true)
        assertTrue(state.discard(0, nine))
        assertTrue(SichuanWinChecker.isWin(state.hands[1].copy().also { it.add(nine) }))
        val refunds = state.refundLastKanOnRon(0)
        assertEquals(listOf(1, 2, 3), refunds.map { it.to })
        assertTrue(refunds.all { it.from == 0 && it.points == 2 })
        assertEquals(listOf(5, 0, 0, -5), state.deltas.toList())
        assertTrue(state.refundLastKanOnRon(0).isEmpty())
    }

    @Test
    fun `draw refunds unready kong payments only when enabled`() {
        for (refundEnabled in listOf(true, false)) {
            val rules = SichuanSettlementRules(refundUnreadyKan = refundEnabled)
            val setup = SichuanScenario.DRAW_REFUND.create(rules)
            val game = setup.state
            assertEquals(54, setup.previousDiscards.sumOf { it.size })
            assertEquals(2, game.wall.size)
            val kong = game.draw(0)!!
            assertTrue(game.ownKan(0, kong))
            game.registerKan(0, true)
            game.draw(0, replacement = true)
            val nine = SichuanTiles.index(SichuanSuit.WAN, 9)
            assertTrue(game.discard(0, nine))
            assertFalse(SichuanWinChecker.isTenpai(game.hands[0]))
            assertTrue(SichuanWinChecker.isWin(game.hands[1].copy().also { it.add(nine) }))
            game.finishRound()
            assertEquals(if (refundEnabled) listOf(1, 2, 3) else emptyList(), game.drawKanRefunds.map { it.to })
            assertEquals(0, game.deltas.sum())
            assertEquals(108, game.tileTotalOnTable)
            assertTrue(game.finishRound().all { it == 0 })
        }
    }

    @Test
    fun `discard kong is paid only by the discarder`() {
        val rules = SichuanSettlementRules(mingGangPay = 2)
        val result = SichuanScoring.settleKan(1, false, setOf(0, 1, 2, 3), rules, fromSeat = 3)
        assertEquals(listOf(0, 2, 0, -2), result.toList())
    }

    @Test
    fun `dice totals choose an exchange direction`() {
        for (total in listOf(2, 6, 10)) assertEquals(ExchangeDirection.CLOCKWISE, ExchangeDirection.fromDice(total))
        for (total in listOf(4, 8, 12)) assertEquals(ExchangeDirection.COUNTER_CLOCKWISE, ExchangeDirection.fromDice(total))
        for (total in listOf(3, 7, 11)) assertEquals(ExchangeDirection.OPPOSITE, ExchangeDirection.fromDice(total))
        for (total in listOf(5, 9)) assertNull(ExchangeDirection.fromDice(total))
    }

    @Test
    fun `exchange rejects out of range input without throwing`() {
        val hand = SichuanHand().also { it.add(0, 3) }
        assertFalse(SichuanExchange.validate(hand, listOf(-1, 0, 0)))
        assertFalse(SichuanExchange.validate(hand, listOf(27, 27, 27)))
        assertFalse(SichuanExchange.validate(hand, listOf(Int.MAX_VALUE, 0, 0)))
        assertTrue(SichuanExchange.validate(hand, listOf(0, 0, 0)))
    }

    // ─────────────────────────────────────────── 測試輔助

    /**
     * 把 "123m456p11s" 這種寫法解析成牌索引串。
     * m = 萬、p = 筒、s = 索，數字接在花色後面。
     * */
    private fun parse(spec: String): List<Int> {
        val out = mutableListOf<Int>()
        var nums = StringBuilder()
        for (ch in spec) {
            when (ch) {
                in '1'..'9' -> nums.append(ch)
                'm', 'p', 's' -> {
                    val suit = when (ch) {
                        'm' -> SichuanSuit.WAN
                        'p' -> SichuanSuit.TONG
                        else -> SichuanSuit.SUO
                    }
                    nums.forEach { out += SichuanTiles.index(suit, it - '0') }
                    nums = StringBuilder()
                }
                else -> {}
            }
        }
        return out
    }

    private fun handOf(spec: String, void: SichuanSuit? = null, melds: List<SichuanMeld> = emptyList()): SichuanHand {
        val hand = SichuanHand()
        parse(spec).forEach { hand.add(it) }
        melds.forEach { hand.addMeld(it) }
        hand.voidSuit = void
        return hand
    }

    private fun fanIds(r: SichuanFanResult): Set<String> = r.fans.map { it.id }.toSet()

    // ─────────────────────────────────────────── 牌與牌牆

    @Test
    @DisplayName("牌索引與花色點數可以往返")
    fun tileIndexRoundTrip() {
        for (suit in SichuanSuit.entries) {
            for (n in 1..9) {
                val i = SichuanTiles.index(suit, n)
                assertEquals(suit, SichuanTiles.suitOf(i))
                assertEquals(n, SichuanTiles.numberOf(i))
            }
        }
        assertEquals(27, SichuanTiles.KINDS)
        assertEquals(108, SichuanTiles.TOTAL)
    }

    @Test
    @DisplayName("牌牆共 108 張，每個牌種剛好 4 張")
    fun wallIsComplete() {
        val wall = SichuanTiles.buildWall(kotlin.random.Random(42))
        assertEquals(108, wall.size)
        val counts = IntArray(SichuanTiles.KINDS)
        wall.forEach { counts[it]++ }
        assertTrue(counts.all { it == 4 }, "每個牌種都該是 4 張")
    }

    // ─────────────────────────────────────────── 和牌判定

    @Test
    @DisplayName("標準型：四組面子加一對雀頭")
    fun standardWin() {
        assertTrue(SichuanWinChecker.isWin(handOf("123456789m123p11s")))
    }

    @Test
    @DisplayName("七對：七個對子")
    fun sevenPairs() {
        val hand = handOf("11223344556677m")
        val results = SichuanWinChecker.check(hand)
        assertTrue(results.any { it.shape == SichuanWinChecker.Shape.SEVEN_PAIRS })
    }

    @Test
    @DisplayName("牌型不成和時不誤判")
    fun notAWin() {
        // 13 張有雀頭但缺一組面子
        assertFalse(SichuanWinChecker.isWin(handOf("123456789m123p1s")))
        // 有面子但雀頭不對
        assertFalse(SichuanWinChecker.isWin(handOf("123456789m123p12s")))
    }

    @Test
    @DisplayName("對對胡：全部面子都是刻子")
    fun allTriplets() {
        val hand = handOf("111222333m444p55s")
        val r = SichuanWinChecker.check(hand).first()
        assertTrue(r.allTriplets, "這副牌應該判成對對胡")

        // 有順子時不成對對胡
        val chiitoi = handOf("123456789m123p11s").let { SichuanWinChecker.check(it).first() }
        assertFalse(chiitoi.allTriplets)
    }

    @Test
    @DisplayName("根：四張相同的牌會被算出來")
    fun genCount() {
        val hand = handOf("11112233445566m")
        val r = SichuanWinChecker.check(hand).first()
        assertEquals(1, r.genCount)
    }

    @Test
    @DisplayName("缺門限制：手上還有缺門牌就不能和")
    fun voidSuitBlocksWin() {
        val winning = "123456789m123p11s"
        assertTrue(SichuanWinChecker.isWin(handOf(winning)))
        // 定缺索，但手上有 11s
        assertFalse(SichuanWinChecker.isWin(handOf(winning, void = SichuanSuit.SUO)))
        // 定缺筒，手上有 123p
        assertFalse(SichuanWinChecker.isWin(handOf(winning, void = SichuanSuit.TONG)))
        // 定缺萬，手上沒有萬牌？這副有 123456789m，所以也不能和
        assertFalse(SichuanWinChecker.isWin(handOf(winning, void = SichuanSuit.WAN)))
    }

    @Test
    @DisplayName("副露會減少暗牌需要的面子數")
    fun meldsReduceNeededSets() {
        // 一副「碰」之後，暗牌只要 3 組面子 + 雀頭
        val hand = handOf("123456789m11s", melds = listOf(SichuanMeld(SichuanMeld.MeldType.PON, SichuanTiles.index(SichuanSuit.TONG, 5))))
        assertEquals(11, hand.concealedCount)
        assertTrue(SichuanWinChecker.isWin(hand))
    }

    @Test
    @DisplayName("聽牌與聽牌張")
    fun tenpai() {
        val hand = handOf("123456789m12p11s")
        assertTrue(SichuanWinChecker.isTenpai(hand))
        assertEquals(listOf(SichuanTiles.index(SichuanSuit.TONG, 3)), SichuanWinChecker.waitingTiles(hand))
    }

    // ─────────────────────────────────────────── 番種與底分

    @Test
    @DisplayName("平胡 0 番，底分 1")
    fun pingHu() {
        val hand = handOf("123456789m123p11s")
        val r = SichuanScoring.calculateBest(hand)!!
        assertEquals(0, r.rawFan)
        assertEquals(1, r.base)
    }

    @Test
    @DisplayName("對對胡 1 番，底分 2")
    fun duiDuiHu() {
        val hand = handOf("111222333m444p55s")
        val r = SichuanScoring.calculateBest(hand)!!
        assertEquals(1, r.rawFan)
        assertEquals(2, r.base)
        assertTrue(SichuanFan.DUI_DUI_HU.id in fanIds(r))
    }

    @Test
    @DisplayName("算分要取番數最大的拆法")
    fun picksBestDecomposition() {
        // 這副牌既能拆成 123m 123m 234m 234m 55m（多個順子），
        // 也能全拆成刻子 111m 222m 333m 444m 55m。
        // 取第一個拆法會漏掉對對胡，算分必須取最大的。
        val hand = handOf("111222333m444m55m")
        val results = SichuanWinChecker.check(hand)
        assertTrue(results.size > 1, "這副牌應該有多種拆法，實際 ${results.size} 種")

        val r = SichuanScoring.calculateBest(hand)!!
        assertTrue(SichuanFan.DUI_DUI_HU.id in fanIds(r), "應該取到對對胡的拆法")
        assertTrue(SichuanFan.QING_YI_SE.id in fanIds(r))
        assertEquals(3, r.cappedFan)
        assertEquals(8, r.base)

        // 逐個拆法算，其中至少有一個不算對對胡
        assertTrue(
            results.map { SichuanScoring.calculate(hand, it) }.any { SichuanFan.DUI_DUI_HU.id !in fanIds(it) },
            "存在不含對對胡的拆法"
        )
    }

    @Test
    @DisplayName("清一色 2 番，底分 4")
    fun qingYiSe() {
        // 純萬、無四張相同的牌（避免多算「根」）
        val hand = handOf("123456789m234m99m")
        val r = SichuanScoring.calculateBest(hand)!!
        assertTrue(SichuanFan.QING_YI_SE.id in fanIds(r))
        assertEquals(2, r.rawFan)
        assertEquals(4, r.base)
    }

    @Test
    @DisplayName("清對＝清一色＋對對胡 = 3 番，底分 8")
    fun qingDui() {
        val hand = handOf("111222333m444m55m")
        val r = SichuanScoring.calculateBest(hand)!!
        assertTrue(SichuanFan.QING_YI_SE.id in fanIds(r))
        assertTrue(SichuanFan.DUI_DUI_HU.id in fanIds(r))
        assertEquals(3, r.cappedFan)
        assertEquals(8, r.base)
    }

    @Test
    @DisplayName("七對 2 番；七對加一根（龍七對）3 番")
    fun qiDuiAndLongQiDui() {
        // 混花色七對，避免混進清一色
        val plain = handOf("112233m445566p77s")
        val r1 = SichuanScoring.calculateBest(plain)!!
        assertTrue(SichuanFan.QI_DUI.id in fanIds(r1))
        assertEquals(2, r1.rawFan)
        assertEquals(4, r1.base)

        // 龍七對：七對 + 一根
        val dragon = handOf("1111m2233445566p")
        val r2 = SichuanScoring.calculateBest(dragon)!!
        assertTrue(SichuanFan.QI_DUI.id in fanIds(r2))
        assertTrue(SichuanFan.GEN.id in fanIds(r2))
        assertEquals(3, r2.cappedFan)
        assertEquals(8, r2.base)
    }

    @Test
    @DisplayName("番數上限：4 番以上底分仍是 8")
    fun fanCap() {
        assertEquals(8, SichuanScoring.baseScore(3))
        assertEquals(8, SichuanScoring.baseScore(4))
        assertEquals(8, SichuanScoring.baseScore(8))
        assertEquals(1, SichuanScoring.baseScore(0))
        assertEquals(2, SichuanScoring.baseScore(1))
        assertEquals(4, SichuanScoring.baseScore(2))
    }

    @Test
    @DisplayName("情境番：槓上開花、搶槓胡、海底撈月")
    fun contextFans() {
        val hand = handOf("123456789m123p11s")
        val r = SichuanScoring.calculateBest(
            hand,
            SichuanWinContext(gangShangHua = true, haiDiLaoYue = true)
        )!!
        assertEquals(2, r.rawFan)
        assertEquals(4, r.base)
    }

    // ─────────────────────────────────────────── 結算

    @Test
    @DisplayName("自摸：其他三家各付底分")
    fun settleTsumo() {
        val d = SichuanScoring.settleWin(winnerSeat = 0, fromSeat = null, base = 2, activeSeats = setOf(0, 1, 2, 3))
        assertEquals(6, d[0])
        assertEquals(-2, d[1])
        assertEquals(-2, d[2])
        assertEquals(-2, d[3])
        assertEquals(0, d.sum())
    }

    @Test
    @DisplayName("點炮：只有放炮那家付")
    fun settleRon() {
        val d = SichuanScoring.settleWin(winnerSeat = 0, fromSeat = 2, base = 4, activeSeats = setOf(0, 1, 2, 3))
        assertEquals(4, d[0])
        assertEquals(0, d[1])
        assertEquals(-4, d[2])
        assertEquals(0, d[3])
        assertEquals(0, d.sum())
    }

    @Test
    @DisplayName("血戰到底：已經胡牌的人不再付分")
    fun winnersDoNotPay() {
        // 座位 3 已經胡牌，所以自摸時只有 1、2 付
        val d = SichuanScoring.settleWin(winnerSeat = 0, fromSeat = null, base = 2, activeSeats = setOf(0, 1, 2))
        assertEquals(4, d[0])
        assertEquals(-2, d[1])
        assertEquals(-2, d[2])
        assertEquals(0, d[3])
    }

    @Test
    @DisplayName("一砲多響：同一張牌被多家和，各自向放炮者收")
    fun settleMultiWin() {
        val d = SichuanScoring.settleMultiWin(listOf(1 to 2, 2 to 4), fromSeat = 0, activeSeats = setOf(0, 1, 2, 3))
        assertEquals(-6, d[0])
        assertEquals(2, d[1])
        assertEquals(4, d[2])
        assertEquals(0, d[3])
        assertEquals(0, d.sum())
    }

    @Test
    @DisplayName("槓：暗槓每家付 2，明槓每家付 1")
    fun settleKan() {
        val an = SichuanScoring.settleKan(0, isAnGang = true, activeSeats = setOf(0, 1, 2, 3), rules = SichuanSettlementRules())
        assertEquals(6, an[0])
        assertEquals(-2, an[1])

        val ming = SichuanScoring.settleKan(0, isAnGang = false, activeSeats = setOf(0, 1, 2, 3), rules = SichuanSettlementRules())
        assertEquals(3, ming[0])
        assertEquals(-1, ming[1])
    }

    @Test
    @DisplayName("流局：花豬賠給每位非花豬")
    fun drawFlowerPig() {
        // 座位 0 定缺萬卻還留著萬牌 = 花豬；座位 1 乾淨且聽牌
        val pig = handOf("1111m4444m7777m9m", void = SichuanSuit.WAN)
        val clean = handOf("123p456p789p123s1s", void = SichuanSuit.WAN)
        val d = SichuanScoring.settleDraw(listOf(pig, clean, SichuanHand(), SichuanHand()), activeSeats = setOf(0, 1))
        assertEquals(-16, d[0])
        assertEquals(16, d[1])
        assertEquals(0, d.sum())
    }

    @Test
    @DisplayName("流局：未聽牌賠給聽牌者")
    fun drawNotReady() {
        // 刻意挑一副「再進一張也和不掉」的牌：三組刻子加零散牌，湊不成七對也補不齊面子
        val notReady = handOf("111444777m147p9p", void = SichuanSuit.SUO)
        val tenpai = handOf("123p456p789p123s1s", void = SichuanSuit.WAN)
        assertEquals(false, SichuanWinChecker.isTenpai(notReady))
        assertEquals(true, SichuanWinChecker.isTenpai(tenpai))

        val bigWait = handOf("1122334455667m", void = SichuanSuit.SUO)
        val hands = listOf(notReady, tenpai, bigWait, SichuanHand())
        val rules = SichuanSettlementRules(basePoints = 2, fanCap = 3)
        val details = SichuanScoring.drawDetails(hands, setOf(0, 1, 2), rules)
        val best = checkNotNull(details.tenpai[2])
        assertEquals(SichuanTiles.index(SichuanSuit.WAN, 7), best.tile)
        assertEquals(4, best.win.rawFan)
        assertEquals(3, best.win.cappedFan)
        assertEquals(listOf(2, 16), details.transfers.map { it.points })
        assertEquals(listOf(-18, 2, 16, 0), SichuanScoring.settleDraw(hands, setOf(0, 1, 2), rules).toList())
    }

    // ─────────────────────────────────────────── 換三張與定缺

    @Test
    @DisplayName("換三張：必須三張、同一門、而且手上真的有")
    fun exchangeValidate() {
        val hand = handOf("123456789m123p11s")
        assertTrue(SichuanExchange.validate(hand, parse("123m")))
        assertFalse(SichuanExchange.validate(hand, parse("12m")), "不是三張")
        assertFalse(SichuanExchange.validate(hand, parse("123m").subList(0, 2) + parse("1p")), "不同花色")
        assertFalse(SichuanExchange.validate(hand, parse("999m")), "手上沒有")
    }

    @Test
    @DisplayName("換三張：四人同時交牌，按方向收牌")
    fun exchangeExecute() {
        val picks = listOf(parse("111m"), parse("222p"), parse("333s"), parse("444m"))
        // 順時針：每個人的牌交給下家
        val cw = SichuanExchange.execute(picks, ExchangeDirection.CLOCKWISE)
        assertEquals(picks[3], cw[0], "座位0 收到座位3 的牌")
        assertEquals(picks[0], cw[1])
        assertEquals(picks[1], cw[2])
        assertEquals(picks[2], cw[3])

        // 逆時針：交給上家
        val ccw = SichuanExchange.execute(picks, ExchangeDirection.COUNTER_CLOCKWISE)
        assertEquals(picks[1], ccw[0])
        assertEquals(picks[2], ccw[1])
        assertEquals(picks[3], ccw[2])
        assertEquals(picks[0], ccw[3])

        // 對家
        val opp = SichuanExchange.execute(picks, ExchangeDirection.OPPOSITE)
        assertEquals(picks[2], opp[0])
        assertEquals(picks[3], opp[1])
        assertEquals(picks[0], opp[2])
        assertEquals(picks[1], opp[3])
    }

    // ─────────────────────────────────────────── 對局流程

    /** 用指定的發牌內容組出一副牌牆 */
    private fun wallFor(dealt: List<List<Int>>): List<Int> {
        val pool = MutableList(SichuanTiles.TOTAL) { it / 4 }
        val out = mutableListOf<Int>()
        dealt.forEach { hand ->
            hand.forEach { t ->
                require(pool.remove(t)) { "牌不夠：${SichuanTiles.display(t)}" }
                out += t
            }
        }
        out += pool
        return out
    }

    private fun gameWith(dealt: List<List<Int>>): SichuanGameState =
        SichuanGameState(presetWall = wallFor(dealt))

    private fun meldFixture(firstSeatVoid: SichuanSuit = SichuanSuit.SUO): SichuanGameState {
        val game = gameWith(listOf(
            parse("1112223334444m"),
            parse("1112223334446p"),
            parse("1112223334445s"),
            parse("2666777m666p666s"),
        ))
        val picks = listOf("111m", "111p", "111s", if (firstSeatVoid == SichuanSuit.TONG) "666p" else "666m")
        picks.forEachIndexed { index, tiles -> assertTrue(game.submitExchange(index, parse(tiles))) }
        listOf(firstSeatVoid, SichuanSuit.TONG, SichuanSuit.WAN, SichuanSuit.TONG)
            .forEachIndexed { index, suit -> assertTrue(game.submitVoid(index, suit)) }
        return game
    }

    @Test
    fun `players can meld other suits before clearing their void suit`() {
        val game = meldFixture(firstSeatVoid = SichuanSuit.TONG)
        val twoWan = SichuanTiles.index(SichuanSuit.WAN, 2)
        val fourWan = SichuanTiles.index(SichuanSuit.WAN, 4)
        val sixTong = SichuanTiles.index(SichuanSuit.TONG, 6)
        assertTrue(game.hands[0].hasVoidSuitTiles())
        assertTrue(game.discard(1, sixTong))
        assertTrue(game.discardMelds(0, sixTong).isEmpty())
        assertTrue(game.discard(3, twoWan))
        assertEquals(setOf(SichuanMeld.MeldType.PON, SichuanMeld.MeldType.KAN), game.discardMelds(0, twoWan).toSet())
        assertTrue(game.claimDiscard(0, twoWan, SichuanMeld.MeldType.PON))
        assertTrue(game.ownKan(0, twoWan))
        assertTrue(game.ownKan(0, fourWan))
        assertEquals(108, game.tileTotalOnTable)
    }

    @Test
    fun discardWindowClosesAfterDrawOrWin() {
        val tile = SichuanTiles.index(SichuanSuit.WAN, 2)
        val self = meldFixture()
        assertTrue(self.discard(0, tile))
        assertTrue(self.discardMelds(0, tile).isEmpty())
        for (ron in listOf(false, true)) {
            val game = meldFixture()
            assertTrue(game.discard(3, tile))
            assertTrue(game.discardMelds(0, tile).isNotEmpty())
            if (ron) game.registerMultiWin(listOf(1 to 1), 3) else game.draw(0)
            assertFalse(game.claimDiscard(0, tile, SichuanMeld.MeldType.PON))
            assertEquals(108, game.tileTotalOnTable)
        }
    }

    @Test
    fun firstDrawAfterPongIsNotDiHu() {
        val game = meldFixture()
        val tile = SichuanTiles.index(SichuanSuit.WAN, 2)
        assertTrue(game.discard(3, tile))
        assertTrue(game.claimDiscard(0, tile, SichuanMeld.MeldType.PON))
        game.draw(1)
        assertFalse(game.isDiHu(1, SichuanRule()))
    }

    @Test
    fun `pong consumes the discard and can be promoted to a kan`() {
        val game = meldFixture()
        val tile = SichuanTiles.index(SichuanSuit.WAN, 2)
        assertTrue(game.discard(3, tile))
        assertFalse(game.claimDiscard(1, tile, SichuanMeld.MeldType.PON))
        assertTrue(game.claimDiscard(0, tile, SichuanMeld.MeldType.PON))
        assertEquals(0, game.discardPile.size)
        assertEquals(1, game.hands[0].counts[tile])
        assertEquals(108, game.tileTotalOnTable)
        assertTrue(game.ownKan(0, tile))
        assertEquals(listOf(SichuanMeld(SichuanMeld.MeldType.KAN, tile)), game.hands[0].melds)
        assertEquals(0, game.hands[0].counts[tile])
        val tail = game.wall.last()
        assertEquals(tail, game.draw(0, replacement = true))
        assertEquals(108, game.tileTotalOnTable)
    }

    @Test
    fun `exposed and concealed kans preserve the tile count`() {
        val exposed = meldFixture()
        val two = SichuanTiles.index(SichuanSuit.WAN, 2)
        assertTrue(exposed.discard(3, two))
        assertTrue(exposed.claimDiscard(0, two, SichuanMeld.MeldType.KAN))
        assertEquals(0, exposed.hands[0].counts[two])
        assertEquals(108, exposed.tileTotalOnTable)

        val concealed = meldFixture()
        val four = SichuanTiles.index(SichuanSuit.WAN, 4)
        assertTrue(concealed.ownKan(0, four))
        assertEquals(listOf(SichuanMeld(SichuanMeld.MeldType.KAN, four)), concealed.hands[0].melds)
        assertEquals(108, concealed.tileTotalOnTable)
    }

    @Test
    @DisplayName("開局：每人 13 張，牌牆剩 56 張")
    fun initialState() {
        val game = SichuanGameState(random = kotlin.random.Random(7))
        assertEquals(4, game.hands.size)
        assertTrue(game.hands.all { it.concealedCount == 13 })
        assertEquals(108 - 52, game.wall.size)
        assertEquals(SichuanPhase.EXCHANGE, game.phase)
    }

    @Test
    @DisplayName("流程：四家送出換三張 → 進入定缺；四家定缺 → 進入對局")
    fun phaseProgression() {
        val game = gameWith(listOf(
            parse("111222333m444m5m"),   // 座位0：萬
            parse("111222333p444p5p"),   // 座位1：筒
            parse("111222333s444s5s"),   // 座位2：索
            parse("666m666p666s777m7p"), // 座位3：混合
        ))
        game.beginExchange(ExchangeDirection.CLOCKWISE)

        // 每人交出自己三張同花色的牌
        assertTrue(game.submitExchange(0, parse("111m")))
        assertTrue(game.submitExchange(1, parse("111p")))
        assertTrue(game.submitExchange(2, parse("111s")))
        assertEquals(SichuanPhase.EXCHANGE, game.phase, "還沒滿四家")
        assertTrue(game.submitExchange(3, parse("666m")))
        assertEquals(SichuanPhase.CHOOSE_VOID, game.phase)

        // 交換後每人仍是 13 張
        assertTrue(game.hands.all { it.concealedCount == 13 })

        assertTrue(game.submitVoid(0, SichuanSuit.WAN))
        assertEquals(0, game.hands[1].countOfSuit(SichuanSuit.SUO))
        assertTrue(game.submitVoid(1, SichuanSuit.SUO))
        assertEquals(SichuanSuit.SUO, game.hands[1].voidSuit)
        assertFalse(game.submitVoid(1, SichuanSuit.TONG))
        assertTrue(game.submitVoid(2, SichuanSuit.SUO))
        assertEquals(SichuanPhase.CHOOSE_VOID, game.phase)
        assertTrue(game.submitVoid(3, SichuanSuit.WAN))
        assertEquals(SichuanPhase.PLAYING, game.phase)
    }

    @Test
    @DisplayName("換三張：重複送出與非法選擇會被拒絕")
    fun exchangeRejectsInvalid() {
        val game = gameWith(listOf(
            parse("111222333m444m5m"),
            parse("111222333p444p5p"),
            parse("111222333s444s5s"),
            parse("666m666p666s777m7p"),
        ))
        game.beginExchange(ExchangeDirection.CLOCKWISE)
        assertFalse(game.submitExchange(0, parse("123p")), "手上沒有這些筒")
        assertTrue(game.submitExchange(0, parse("111m")))
        assertFalse(game.submitExchange(0, parse("222m")), "已經送過了")
    }

    @Test
    @DisplayName("血戰到底：一家胡牌後牌局繼續，三家胡牌才結束")
    fun bloodBattle() {
        val game = gameWith(listOf(
            parse("111222333m444m5m"),
            parse("111222333p444p5p"),
            parse("111222333s444s5s"),
            parse("666m666p666s777m7p"),
        ))
        game.beginExchange(ExchangeDirection.CLOCKWISE)
        (0..3).forEach { game.submitExchange(it, parse(listOf("111m", "111p", "111s", "666m")[it])) }
        (0..3).forEach { game.submitVoid(it, listOf(SichuanSuit.WAN, SichuanSuit.TONG, SichuanSuit.SUO, SichuanSuit.WAN)[it]) }

        assertEquals(setOf(0, 1, 2, 3), game.activeSeats)

        game.registerWin(seat = 0, base = 2, fromSeat = null)
        assertEquals(listOf(0), game.winners)
        assertEquals(setOf(1, 2, 3), game.activeSeats, "胡牌的人退出摸打但牌局繼續")
        assertFalse(game.isFinished)

        game.registerWin(seat = 1, base = 4, fromSeat = 2)
        assertEquals(setOf(2, 3), game.activeSeats)

        game.registerWin(seat = 3, base = 1, fromSeat = null)
        assertTrue(game.isFinished, "三家胡牌即結束")
        assertEquals(SichuanPhase.SETTLED, game.phase)
        assertEquals(0, game.deltas.sum(), "分數增減總和必為零")
    }

    @Test
    @DisplayName("牌牆摸完即結束")
    fun wallExhaustion() {
        val game = SichuanGameState(presetWall = wallFor(listOf(
            parse("111222333m444m5m"),
            parse("111222333p444p5p"),
            parse("111222333s444s5s"),
            parse("666m666p666s777m7p"),
        )))
        game.beginExchange(ExchangeDirection.CLOCKWISE)
        (0..3).forEach { game.submitExchange(it, parse(listOf("111m", "111p", "111s", "666m")[it])) }
        (0..3).forEach { game.submitVoid(it, listOf(SichuanSuit.WAN, SichuanSuit.TONG, SichuanSuit.SUO, SichuanSuit.WAN)[it]) }

        var drawn = 0
        while (game.draw(0) != null) drawn++
        assertEquals(56, drawn, "牌牆剩下 56 張都能摸完")
        assertTrue(game.wall.isEmpty())
        assertTrue(game.isFinished)

        val d = game.settleDraw()
        assertEquals(SichuanPhase.SETTLED, game.phase)
        assertEquals(0, game.deltas.sum())
    }

    @Test
    @DisplayName("流局結算只生效一次，完成後不再接受胡牌或槓分")
    fun settlementIsIdempotent() {
        val game = gameWith(listOf(
            parse("111222333m444m5m"),
            parse("111222333p444p5p"),
            parse("111222333s444s5s"),
            parse("666m666p666s777m7p"),
        ))
        game.beginExchange(ExchangeDirection.CLOCKWISE)
        (0..3).forEach { game.submitExchange(it, parse(listOf("111m", "111p", "111s", "666m")[it])) }
        (0..3).forEach { game.submitVoid(it, listOf(SichuanSuit.WAN, SichuanSuit.TONG, SichuanSuit.SUO, SichuanSuit.WAN)[it]) }

        while (game.draw(0) != null) Unit
        // Keep two clean players so the first settlement has a non-zero transfer.
        game.hands[1].voidSuit = SichuanSuit.SUO
        game.hands[2].voidSuit = SichuanSuit.WAN
        val first = game.finishRound()
        val settledDeltas = game.deltas.copyOf()
        assertEquals(SichuanPhase.SETTLED, game.phase)
        assertTrue(first.any { it != 0 }, "指定牌型應產生流局罰分")

        assertTrue(game.finishRound().all { it == 0 })
        assertTrue(game.settleDraw().all { it == 0 })
        assertTrue(game.registerWin(0, base = 8, fromSeat = null).all { it == 0 })
        assertTrue(game.registerKan(1, isAnGang = false).all { it == 0 })
        assertEquals(settledDeltas.toList(), game.deltas.toList())
    }

    @Test
    @DisplayName("三家胡牌後 finishRound 不會再執行流局罰分")
    fun finishAfterThreeWinsDoesNotSettleDraw() {
        val game = gameWith(listOf(
            parse("111222333m444m5m"),
            parse("111222333p444p5p"),
            parse("111222333s444s5s"),
            parse("666m666p666s777m7p"),
        ))
        game.beginExchange(ExchangeDirection.CLOCKWISE)
        (0..3).forEach { game.submitExchange(it, parse(listOf("111m", "111p", "111s", "666m")[it])) }
        (0..3).forEach { game.submitVoid(it, listOf(SichuanSuit.WAN, SichuanSuit.TONG, SichuanSuit.SUO, SichuanSuit.WAN)[it]) }

        game.registerWin(0, base = 2, fromSeat = null)
        game.registerWin(1, base = 2, fromSeat = null)
        game.registerWin(2, base = 2, fromSeat = null)
        val settledDeltas = game.deltas.copyOf()
        assertTrue(game.finishRound().all { it == 0 })
        assertEquals(settledDeltas.toList(), game.deltas.toList())
        assertEquals(SichuanPhase.SETTLED, game.phase)
    }

    @Test
    @DisplayName("血戰到底：輪轉會跳過已經胡牌的座位")
    fun nextActiveSeatSkipsWinners() {
        val game = gameWith(listOf(
            parse("111222333m444m5m"),
            parse("111222333p444p5p"),
            parse("111222333s444s5s"),
            parse("666m666p666s777m7p"),
        ))
        // 只胡了座位 1，所以座位 1 的下家仍是 2
        game.registerWin(seat = 1, base = 1, fromSeat = null)
        assertEquals(setOf(0, 2, 3), game.activeSeats)
        assertEquals(2, game.nextActiveSeat(1))
        assertEquals(3, game.nextActiveSeat(2))

        // 座位 2 也胡了，剩下 0 和 3，輪轉要繞過已胡的座位
        game.registerWin(seat = 2, base = 1, fromSeat = null)
        assertEquals(setOf(0, 3), game.activeSeats)
        assertEquals(3, game.nextActiveSeat(0))
        assertEquals(0, game.nextActiveSeat(3), "繞一圈回到還在局裡的座位")
        assertNotNull(game)
    }

    // ─────────────────────────────────────────── 自動決策

    @Test
    @DisplayName("自動換三張：一定是三張同門、而且手上真的有")
    fun autoExchange() {
        for (seed in 1..40L) {
            val game = SichuanGameState(random = kotlin.random.Random(seed))
            for (seat in 0..3) {
                val hand = game.hands[seat]
                val pick = SichuanAuto.decideExchange(hand)
                assertNotNull(pick, "13 張分三門，一定找得到三張同門")
                assertEquals(3, pick!!.size)
                assertEquals(1, pick.map { SichuanTiles.suitOf(it) }.distinct().size, "必須同一門")
                assertTrue(SichuanExchange.validate(hand, pick), "手上真的有這些牌")
            }
        }
    }

    @Test
    @DisplayName("自動定缺：挑最少的一門，包含零張的花色")
    fun autoVoid() {
        val hand = handOf("123456789m123p1s")
        val suit = SichuanAuto.decideVoid(hand)
        assertEquals(SichuanSuit.SUO, suit)
        assertEquals(SichuanSuit.WAN, SichuanAuto.decideVoid(handOf("123456789p1234s")))
    }

    @Test
    @DisplayName("自動出牌：還有缺門牌時優先打缺門")
    fun autoDiscardPrefersVoidSuit() {
        val hand = handOf("111222333444m5m", void = SichuanSuit.WAN)
        val discard = SichuanAuto.decideDiscard(hand)
        assertEquals(SichuanSuit.WAN, SichuanTiles.suitOf(discard))
        assertTrue(hand.counts[discard] > 0)
    }

    @Test
    @DisplayName("自動出牌：對子比孤張值得留")
    fun autoDiscardKeepsPairs() {
        val hand = handOf("55m123456789p12s", void = SichuanSuit.TONG)
        val pair = SichuanTiles.index(SichuanSuit.WAN, 5)
        val lone = SichuanTiles.index(SichuanSuit.SUO, 1)
        assertTrue(
            SichuanAuto.usefulness(hand, pair) > SichuanAuto.usefulness(hand, lone),
            "對子 5m 應該比孤張 1s 有用"
        )
        val discard = SichuanAuto.decideDiscard(hand)
        assertNotEquals(pair, discard, "不該先把對子打掉")
        assertTrue(hand.counts[discard] > 0, "打出的牌手上要有")
    }

    // ─────────────────────────────────────────── 整局模擬（自測）

    /**
     * 跑完整一局：換三張 → 定缺 → 摸打循環 → 結算。
     *
     * 這個測試盯的是 [SichuanGameState.tileTotalOnTable]——牌牆 + 四家手牌 + 牌河
     * 任何時候都必須是 108 張。先前世界實體那段 bug（把牌牆當成全部 108 張、
     * 又另外發一次牌）就是違反這個不變量。
     * */
    @Test
    @DisplayName("完整跑一局：牌數恆為 108、分數總和為零、能走到結算")
    fun fullRoundSimulation() {
        for (seed in 1..60L) {
            val game = SichuanGameState(random = kotlin.random.Random(seed))
            game.beginExchange(ExchangeDirection.entries[(seed % 3).toInt()])
            for (s in 0..3) SichuanAuto.decideExchange(game.hands[s])?.let { game.submitExchange(s, it) }
            assertEquals(SichuanPhase.CHOOSE_VOID, game.phase, "seed=$seed 換三張後應進定缺")
            for (s in 0..3) SichuanAuto.decideVoid(game.hands[s])?.let { game.submitVoid(s, it) }
            assertEquals(SichuanPhase.PLAYING, game.phase, "seed=$seed 定缺後應進對局")

            var current = 0
            var turns = 0
            while (!game.isFinished && turns < 300) {
                turns++
                assertEquals(
                    SichuanTiles.TOTAL, game.tileTotalOnTable,
                    "牌牆+手牌+牌河必須一直是 108（seed=$seed turn=$turns）"
                )
                if (current !in game.activeSeats) {
                    current = game.nextActiveSeat(current)
                    continue
                }

                val drawn = game.draw(current) ?: break
                assertTrue(drawn in 0 until SichuanTiles.KINDS, "摸到的牌要在 0..26")

                val win = SichuanScoring.calculateBest(game.hands[current])
                if (win != null) {
                    game.registerWin(current, win.base, fromSeat = null)
                    if (game.isFinished) break
                    current = game.nextActiveSeat(current)
                    continue
                }

                val discard = SichuanAuto.decideDiscard(game.hands[current])
                assertTrue(game.discard(current, discard), "打出的牌手上要有（seed=$seed）")

                // 點炮判定：其他家能不能和這張
                val ron = mutableListOf<Pair<Int, Int>>()
                for (other in 0..3) {
                    if (other == current || other !in game.activeSeats) continue
                    if (game.hands[other].counts[discard] >= 4) continue // 四張都在手，不可能再和
                    val probe = game.hands[other].copy()
                    probe.add(discard)
                    SichuanScoring.calculateBest(probe)?.let { ron += other to it.base }
                }
                if (ron.isNotEmpty()) {
                    game.registerMultiWin(ron, fromSeat = current)
                    if (game.isFinished) break
                }
                current = game.nextActiveSeat(current)
            }

            game.finishRound()
            assertEquals(SichuanPhase.SETTLED, game.phase, "seed=$seed 最後應該進結算")
            assertEquals(0, game.deltas.sum(), "分數增減總和必為零（seed=$seed）")
            assertEquals(SichuanTiles.TOTAL, game.tileTotalOnTable, "結算後牌數仍是 108（seed=$seed）")
        }
    }

    // ─────────────────────────────────────────── 川麻規則設定（桌面上可調）

    @Test
    @DisplayName("設定：底分基數會改變底分")
    fun ruleBasePoints() {
        val hand = handOf("123456789m123p11s")   // 平胡 0 番
        val normal = SichuanScoring.calculateBest(hand, SichuanWinContext(), SichuanRule().toSettlementRules())!!
        assertEquals(1, normal.base, "預設基數 1、0 番 → 底分 1")

        // 基數 4：0 番也應該是 4
        val quad = SichuanRule(basePoints = 4).toSettlementRules()
        assertEquals(4, SichuanScoring.calculateBest(hand, SichuanWinContext(), quad)!!.base)
    }

    @Test
    @DisplayName("設定：計番上限會夾住底分")
    fun ruleFanCap() {
        val cap1 = SichuanRule(fanCap = 1).toSettlementRules()
        val cap5 = SichuanRule(fanCap = 5).toSettlementRules()
        assertEquals(2, SichuanScoring.baseScore(3, cap1), "上限 1 番 → 最高 2")
        assertEquals(8, SichuanScoring.baseScore(3, cap5), "上限 5 番、3 番 → 8")
        assertEquals(32, SichuanScoring.baseScore(5, cap5), "上限 5 番、5 番 → 32")
    }

    @Test
    @DisplayName("設定：底分上限顯示值與實際一致")
    fun ruleMaxBaseScore() {
        val rule = SichuanRule(basePoints = 2, fanCap = 3)
        assertEquals(16, rule.maxBaseScore, "基數 2、上限 3 番 → 上限 16")
        assertEquals(rule.maxBaseScore, SichuanScoring.baseScore(3, rule.toSettlementRules()))
    }

    @Test
    @DisplayName("設定：天胡／地胡可以開關，開了會加番")
    fun ruleTianHuDiHu() {
        val hand = handOf("123456789m123p11s")
        val noExceptional = SichuanScoring.calculateBest(hand, SichuanWinContext(), SichuanRule().toSettlementRules())!!
        assertEquals(0, noExceptional.rawFan)

        val tianHu = SichuanScoring.calculateBest(
            hand, SichuanWinContext(tianHu = true), SichuanRule().toSettlementRules()
        )!!
        assertTrue(SichuanFan.TIAN_HU.id in fanIds(tianHu))
        assertTrue(tianHu.rawFan >= 3, "天胡番數應該吃滿上限以上")

        val diHu = SichuanScoring.calculateBest(
            hand, SichuanWinContext(diHu = true), SichuanRule().toSettlementRules()
        )!!
        assertTrue(SichuanFan.DI_HU.id in fanIds(diHu))
    }

    @Test
    @DisplayName("設定：存檔往返（JSON）保持內容")
    fun ruleJsonRoundTrip() {
        val rule = SichuanRule(
            basePoints = 3, fanCap = 4, anGangPay = 4, mingGangPay = 2,
            flowerPigPenalty = 32,
            exchangeDirection = ExchangeDirectionMode.OPPOSITE,
            enableTianHu = false, enableDiHu = true,
        )
        val restored = SichuanRule.fromJsonString(rule.toJsonString())
        assertEquals(rule, restored, "存檔往返必須完全相同")

        val legacy = rule.toJsonString().replaceFirst("{", "{\"notReadyPenalty\":16,")
        assertEquals(rule, SichuanRule.fromJsonString(legacy))

        // 壞資料要能安全退回預設值
        assertEquals(SichuanRule(), SichuanRule.fromJsonString("{ 這不是合法 json"))
        assertEquals(SichuanRule(), SichuanRule.fromJsonString(""))
    }

    @Test
    @DisplayName("設定：換三張方向可以固定，也可以隨機")
    fun ruleExchangeDirection() {
        assertEquals(ExchangeDirection.CLOCKWISE, ExchangeDirectionMode.CLOCKWISE.resolve())
        assertEquals(ExchangeDirection.COUNTER_CLOCKWISE, ExchangeDirectionMode.COUNTER_CLOCKWISE.resolve())
        assertEquals(ExchangeDirection.OPPOSITE, ExchangeDirectionMode.OPPOSITE.resolve())
        assertNull(ExchangeDirectionMode.RANDOM.resolve(), "隨機由呼叫端擲骰決定")
    }

    @Test
    @DisplayName("天胡／地胡判定：莊家第一張 vs 閒家第一巡，打過牌就不算")
    fun tianHuDiHuDetection() {
        val rule = SichuanRule()
        val game = SichuanGameState(random = kotlin.random.Random(11))
        game.beginExchange(ExchangeDirection.CLOCKWISE)
        (0..3).forEach { game.submitExchange(it, SichuanAuto.decideExchange(game.hands[it])!!) }
        (0..3).forEach { game.submitVoid(it, SichuanAuto.decideVoid(game.hands[it])!!) }

        // 還沒人摸牌：莊家第一次摸牌算天胡、閒家第一次摸牌算地胡
        game.draw(0)
        assertTrue(game.isTianHu(0, rule), "莊家第一張摸牌 → 天胡")
        assertFalse(game.isDiHu(0, rule), "莊家不算地胡")
        assertTrue(game.discard(0, game.hands[0].counts.indexOfFirst { it > 0 }))
        game.draw(1)
        assertTrue(game.isDiHu(1, rule), "閒家第一巡自摸 → 地胡")
        assertFalse(game.isTianHu(1, rule), "閒家不算天胡")

        // 自己打過牌後不再算地胡，下一位閒家仍可在第一摸和牌
        val anyTile = (0 until SichuanTiles.KINDS).first { game.hands[1].counts[it] > 0 }
        game.discard(1, anyTile)
        assertFalse(game.isTianHu(0, rule), "有人打過牌 → 不再算天胡")
        assertFalse(game.isDiHu(1, rule))
        assertFalse(game.isDiHu(2, rule))
        game.draw(2)
        assertTrue(game.isDiHu(2, rule))
        assertFalse(game.isDiHu(2, SichuanRule(enableDiHu = false)))
        game.registerWin(2, 1, null)
        game.draw(3)
        assertFalse(game.isDiHu(3, rule))

        // 關掉開關就不算
        val off = SichuanRule(enableTianHu = false, enableDiHu = false)
        val g2 = SichuanGameState(random = kotlin.random.Random(12))
        g2.beginExchange(ExchangeDirection.CLOCKWISE)
        (0..3).forEach { g2.submitExchange(it, SichuanAuto.decideExchange(g2.hands[it])!!) }
        (0..3).forEach { g2.submitVoid(it, SichuanAuto.decideVoid(g2.hands[it])!!) }
        g2.draw(0)
        assertFalse(g2.isTianHu(0, off), "設定關掉就不算天胡")
    }

    // ─────────────────────────────────────────── 對局視圖（封包內容）

    @Test
    @DisplayName("視圖：JSON 往返保持內容，壞資料安全退回")
    fun viewJsonRoundTrip() {
        val view = sodium.mymahjong.network.sichuan_game.SichuanView(
            phase = "PLAYING",
            mySeat = 2,
            hand = listOf(0, 0, 1, 5, 9, 9, 18),
            voidSuit = 1,
            currentSeat = 3,
            wallCount = 42,
            activeSeats = listOf(0, 1, 3),
            winners = listOf(2),
            deltas = listOf(4, -4, 8, -8),
            awaiting = "DISCARD",
            discards = listOf(listOf(0, 1), emptyList(), listOf(9), emptyList()),
            deadlineMs = 15000,
        )
        val restored = sodium.mymahjong.network.sichuan_game.SichuanView.fromJsonString(view.toJsonString())
        assertEquals(view, restored)
        assertEquals(
            sodium.mymahjong.network.sichuan_game.SichuanAwait.DISCARD,
            restored.await,
            "awaiting 字串要能還原成列舉"
        )

        val fallback = sodium.mymahjong.network.sichuan_game.SichuanView.fromJsonString("不是 json")
        assertEquals(-1, fallback.mySeat)
        assertEquals(sodium.mymahjong.network.sichuan_game.SichuanAwait.NONE, fallback.await)
    }
}
