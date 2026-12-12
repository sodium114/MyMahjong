package sodium.mymahjong.game.mahjong.sichuan

/**
 * 四川麻將的番種、底分與結算。
 *
 * 底分規則（依 mahjongo 站內四川麻將規則）：
 *  - 0 番：底分 = 基數
 *  - n 番：底分 = 基數 × 2^n
 *  - 計番上限預設 3 番、基數預設 1，所以底分最高 8
 *  兩者都可以在麻將桌的四川設定頁調整（見 [SichuanRule]）。
 *
 * 番種用「相加」的方式組合，複合牌型自然成立、不必逐一枚舉：
 *  清一色(2) + 對對胡(1) = 3 → 清對
 *  七對(2) + 根(1)      = 3 → 龍七對
 * */
enum class SichuanFan(val id: String, val value: Int, val displayName: String) {
    /** 平胡：基本和牌，不加番 */
    PING_HU("ping_hu", 0, "平胡"),

    /** 對對胡：全部面子都是刻子 */
    DUI_DUI_HU("dui_dui_hu", 1, "对对胡"),

    /** 金鉤釣：四副露、單釣將 */
    JIN_GOU_DIAO("jin_gou_diao", 1, "金钩钓"),

    /** 槓上開花：槓後摸牌自摸 */
    GANG_SHANG_HUA("gang_shang_hua", 1, "杠上开花"),

    /** 槓上炮：槓後打出的牌被和 */
    GANG_SHANG_PAO("gang_shang_pao", 1, "杠上炮"),

    /** 搶槓胡：搶別人補槓的牌和 */
    QIANG_GANG_HU("qiang_gang_hu", 1, "抢杠胡"),

    /** 海底撈月：摸最後一張牌自摸 */
    HAI_DI_LAO_YUE("hai_di_lao_yue", 1, "海底捞月"),

    /** 根：四張相同的牌，每一根加一番（含槓） */
    GEN("gen", 1, "根"),

    /** 七對 */
    QI_DUI("qi_dui", 2, "七对"),

    /** 清一色：全部同一門花色 */
    QING_YI_SE("qing_yi_se", 2, "清一色"),

    /** 地胡：閒家第一巡就自摸（番數通常直接吃滿上限） */
    DI_HU("di_hu", 8, "地胡"),

    /** 天胡：莊家起手第一張就和牌（番數通常直接吃滿上限） */
    TIAN_HU("tian_hu", 8, "天胡"),
}

/**
 * 和牌的當下情境，這些是牌型之外、看不出來的番。
 * */
data class SichuanWinContext(
    /** 槓後摸牌自摸 */
    val gangShangHua: Boolean = false,
    /** 槓後打出的牌被和 */
    val gangShangPao: Boolean = false,
    /** 搶槓胡 */
    val qiangGangHu: Boolean = false,
    /** 海底撈月（摸最後一張自摸） */
    val haiDiLaoYue: Boolean = false,
    /** 天胡：莊家第一張摸牌就自摸 */
    val tianHu: Boolean = false,
    /** 地胡：閒家第一巡自摸 */
    val diHu: Boolean = false,
)

/**
 * 可調的結算參數。各地規則差異大，全部集中在這裡方便調整。
 * */
data class SichuanSettlementRules(
    /** 底分計番上限 */
    val fanCap: Int = 3,
    /** 暗槓時每家付多少 */
    val anGangPay: Int = 2,
    /** 明槓時每家付多少 */
    val mingGangPay: Int = 1,
    /** 流局時花豬賠給每位非花豬玩家多少 */
    val flowerPigPenalty: Int = 16,
    /** 底分基數：底分 = 基數 × 2^計番 */
    val basePoints: Int = 1,
    val directKanPay: Int = mingGangPay,
    val refundUnreadyKan: Boolean = true,
    val refundKanOnRon: Boolean = true,
    val passWinMode: PassWinMode = PassWinMode.HIGHER_SCORE,
)

/** 番數計算結果 */
data class SichuanFanResult(
    val fans: List<SichuanFan>,
    /** 未計上限的原始番數 */
    val rawFan: Int,
    /** 計入底分的番數（已套上限） */
    val cappedFan: Int,
    /** 底分 */
    val base: Int,
) {
    fun display(): String =
        if (fans.isEmpty()) "平胡" else fans.joinToString(" + ") { "${it.displayName} ${it.value}番" }
}

object SichuanScoring {

    /**
     * 算出這副和牌的番種。
     *
     * 注意：同一副牌可能有多種拆法（例如同時能拆成順子或刻子），番數會不一樣。
     * 算分要用**番數最大的那個拆法**，所以一般請用 [calculateBest]，
     * 這個方法只負責「給定一個拆法」的計番。
     * */
    fun calculate(
        hand: SichuanHand,
        result: SichuanWinChecker.Result,
        context: SichuanWinContext = SichuanWinContext(),
        rules: SichuanSettlementRules = SichuanSettlementRules(),
    ): SichuanFanResult {
        val fans = mutableListOf<SichuanFan>()

        when (result.shape) {
            SichuanWinChecker.Shape.SEVEN_PAIRS -> fans += SichuanFan.QI_DUI
            SichuanWinChecker.Shape.STANDARD -> {
                if (result.allTriplets) fans += SichuanFan.DUI_DUI_HU
                // 金鉤釣：四副露、手上只剩單釣將
                if (hand.meldSetCount == 4) fans += SichuanFan.JIN_GOU_DIAO
            }
        }

        if (isPureSuit(hand)) fans += SichuanFan.QING_YI_SE

        // 根：每一根一番
        repeat(result.genCount) { fans += SichuanFan.GEN }

        if (context.gangShangHua) fans += SichuanFan.GANG_SHANG_HUA
        if (context.gangShangPao) fans += SichuanFan.GANG_SHANG_PAO
        if (context.qiangGangHu) fans += SichuanFan.QIANG_GANG_HU
        if (context.haiDiLaoYue) fans += SichuanFan.HAI_DI_LAO_YUE
        if (context.tianHu) fans += SichuanFan.TIAN_HU
        if (context.diHu) fans += SichuanFan.DI_HU

        val raw = fans.sumOf { it.value }
        val capped = minOf(raw, rules.fanCap)
        return SichuanFanResult(fans, raw, capped, baseScore(capped, rules))
    }

    /**
     * 取所有拆法裡番數最大的那個來算分；沒和牌回傳 null。
     *
     * 這是算分的正式入口：一副牌常常有多種拆法，取最大的才符合規則
     * （例如 111222333m444m55m 既能拆出順子也能全拆成刻子，要算成對對胡）。
     * */
    fun calculateBest(
        hand: SichuanHand,
        context: SichuanWinContext = SichuanWinContext(),
        rules: SichuanSettlementRules = SichuanSettlementRules(),
    ): SichuanFanResult? =
        SichuanWinChecker.check(hand)
            .map { calculate(hand, it, context, rules) }
            .maxByOrNull { it.rawFan }

    /**
     * 底分 = 底分基數 × 2^計番，並夾在計番上限內。
     *
     * 預設基數 1、上限 3 番，所以底分最高 8——與 mahjongo 站內規則一致。
     * 基數改成 2 就是「最高 16」，依此類推。
     * */
    fun baseScore(cappedFan: Int, rules: SichuanSettlementRules = SichuanSettlementRules()): Int =
        rules.basePoints.coerceAtLeast(1) shl cappedFan.coerceIn(0, rules.fanCap)

    /** 是否清一色：暗牌與副露全部同一門 */
    fun isPureSuit(hand: SichuanHand): Boolean {
        val suits = mutableSetOf<SichuanSuit>()
        for (i in 0 until SichuanTiles.KINDS) {
            if (hand.counts[i] > 0) suits += SichuanTiles.suitOf(i)
        }
        hand.melds.forEach { suits += SichuanTiles.suitOf(it.tile) }
        return suits.size == 1
    }

    /**
     * 一次和牌的分數增減。
     *
     * @param activeSeats 這張牌當下還在牌局裡的座位（已和牌出局的玩家不再付分）
     * @param fromSeat 放炮的座位；null 表示自摸
     * */
    fun settleWin(
        winnerSeat: Int,
        fromSeat: Int?,
        base: Int,
        activeSeats: Set<Int>,
    ): IntArray {
        val deltas = IntArray(4)
        if (fromSeat == null) {
            // 自摸：其他還在局裡的玩家各付底分
            activeSeats.filter { it != winnerSeat }.forEach { seat ->
                deltas[seat] -= base
                deltas[winnerSeat] += base
            }
        } else {
            // 點炮：只有放炮那家付
            deltas[fromSeat] -= base
            deltas[winnerSeat] += base
        }
        return deltas
    }

    /**
     * 一砲多響：一張牌被多家和。
     * 血戰到底允許同一張打出的牌讓多人和牌，每家和各自的番、各自向放炮者收。
     * */
    fun settleMultiWin(
        winners: List<Pair<Int, Int>>,
        fromSeat: Int,
        activeSeats: Set<Int>,
    ): IntArray {
        val deltas = IntArray(4)
        winners.forEach { (seat, base) ->
            val d = settleWin(seat, fromSeat, base, activeSeats)
            for (i in 0..3) deltas[i] += d[i]
        }
        return deltas
    }

    /** 槓的分數（暗槓 / 明槓），只有還在局裡的玩家付 */
    fun settleKan(
        kanSeat: Int, isAnGang: Boolean, activeSeats: Set<Int>, rules: SichuanSettlementRules,
        fromSeat: Int? = null,
    ): IntArray {
        val deltas = IntArray(4)
        val pay = when {
            isAnGang -> rules.anGangPay
            fromSeat != null -> rules.directKanPay
            else -> rules.mingGangPay
        }
        activeSeats.filter { it != kanSeat && (fromSeat == null || it == fromSeat) }.forEach { seat ->
            deltas[seat] -= pay
            deltas[kanSeat] += pay
        }
        return deltas
    }

    /**
     * 流局結算：花豬與未聽牌的罰則。
     *
     *  - 花豬（手上還留著缺門牌）：賠給每位非花豬的還在局玩家
     *  - 未聽牌：賠給每位聽牌的還在局玩家
     *  - 花豬優先於未聽牌，不重複罰
     * */
    data class DrawTransfer(val from: Int, val to: Int, val points: Int, val reason: String)

    data class ReadyHand(val tile: Int, val win: SichuanFanResult)

    data class DrawDetails(
        val flowerPigs: List<Int>,
        val tenpai: Map<Int, ReadyHand>,
        val notReady: List<Int>,
        val transfers: List<DrawTransfer>,
    )

    fun drawDetails(hands: List<SichuanHand>, activeSeats: Set<Int>, rules: SichuanSettlementRules): DrawDetails {
        val (pigs, clean) = activeSeats.sorted().partition { hands[it].hasVoidSuitTiles() }
        val tenpai = clean.mapNotNull { seat ->
            val hand = hands[seat]
            val best = SichuanWinChecker.waitingTiles(hand).mapNotNull { tile ->
                val completed = hand.copy().also { it.add(tile) }
                calculateBest(completed, rules = rules)?.let { ReadyHand(tile, it) }
            }.maxByOrNull { it.win.rawFan }
            best?.let { seat to it }
        }.toMap()
        val notReady = clean.filterNot { it in tenpai }
        val transfers = buildList {
            if (rules.flowerPigPenalty > 0) {
                for (from in pigs) for (to in clean) add(DrawTransfer(from, to, rules.flowerPigPenalty, "查花猪"))
            }
            for (from in notReady) for ((to, ready) in tenpai) {
                add(DrawTransfer(from, to, ready.win.base, "查大叫"))
            }
        }
        return DrawDetails(pigs, tenpai, notReady, transfers)
    }

    fun settleDraw(
        hands: List<SichuanHand>,
        activeSeats: Set<Int>,
        rules: SichuanSettlementRules = SichuanSettlementRules(),
    ): IntArray {
        val deltas = IntArray(4)
        for (payment in drawDetails(hands, activeSeats, rules).transfers) {
            deltas[payment.from] -= payment.points
            deltas[payment.to] += payment.points
        }
        return deltas
    }
}
