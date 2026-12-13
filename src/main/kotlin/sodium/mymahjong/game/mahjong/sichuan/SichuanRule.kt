package sodium.mymahjong.game.mahjong.sichuan

import sodium.mymahjong.MOD_ID
import sodium.mymahjong.util.TextFormatting
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.minecraft.text.Text

/**
 * 換三張的方向設定：隨機，或固定某一種。
 * */
enum class ExchangeDirectionMode : TextFormatting {
    /** 開局擲骰隨機決定 */
    RANDOM,

    /** 固定逆時針（給下家） */
    CLOCKWISE,

    /** 固定順時針（給上家） */
    COUNTER_CLOCKWISE,

    /** 固定對家 */
    OPPOSITE;

    override fun toText(): Text = Text.translatable("$MOD_ID.game.sichuan.exchange.${name.lowercase()}")

    /** 解析成實際的交牌方向；[RANDOM] 由呼叫端擲骰決定 */
    fun resolve(): ExchangeDirection? = when (this) {
        RANDOM -> null
        CLOCKWISE -> ExchangeDirection.CLOCKWISE
        COUNTER_CLOCKWISE -> ExchangeDirection.COUNTER_CLOCKWISE
        OPPOSITE -> ExchangeDirection.OPPOSITE
    }
}

enum class PassWinMode : TextFormatting {
    OFF, UNTIL_DRAW, HIGHER_SCORE;

    override fun toText(): Text = Text.translatable("$MOD_ID.gui.sichuan_rule.pass_win.${name.lowercase()}")
}

/**
 * 四川麻將的規則設定。
 *
 * 和立直的 [sodium.mymahjong.game.mahjong.riichi.model.MahjongRule] 一樣存在麻將桌上、
 * 寫進存檔，開局時套用到 [SichuanGameState]。
 *
 * 預設值採用常見的血戰到底規則；各地差異主要就集中在這幾個旋鈕上。
 * */
@Serializable
data class SichuanRule(
    /** 底分：每番倍增的基數，預設 1 */
    var basePoints: Int = 1,

    /** 計番上限：底分最高算到幾番，預設 3（最高底分 = basePoints × 2³） */
    var fanCap: Int = 3,

    /** 暗槓時每家付多少 */
    var anGangPay: Int = 2,

    /** 明槓時每家付多少 */
    var mingGangPay: Int = 1,

    /** 流局時花豬（手上還留著缺門牌）賠給每位非花豬多少 */
    var flowerPigPenalty: Int = 16,

    /** 換三張方向 */
    var exchangeDirection: ExchangeDirectionMode = ExchangeDirectionMode.RANDOM,

    /** 天胡：莊家起手第一張就和牌 */
    var enableTianHu: Boolean = true,

    /** 地胡：閒家第一巡自摸 */
    var enableDiHu: Boolean = true,

    var discardSeconds: Int = 20,
    var rounds: Int = 1,
    /** Null preserves the old shared amount until separately edited. */
    var directKanPay: Int? = null,
    var refundUnreadyKan: Boolean = true,
    var refundKanOnRon: Boolean = true,
    var passWinMode: PassWinMode = PassWinMode.HIGHER_SCORE,
) {

    /**
     * 轉成 [SichuanScoring] 用的結算參數
     * */
    fun toSettlementRules(): SichuanSettlementRules = SichuanSettlementRules(
        fanCap = fanCap,
        anGangPay = anGangPay,
        mingGangPay = mingGangPay,
        directKanPay = directKanPay ?: mingGangPay,
        refundUnreadyKan = refundUnreadyKan,
        refundKanOnRon = refundKanOnRon,
        passWinMode = passWinMode,
        flowerPigPenalty = flowerPigPenalty,
        basePoints = basePoints,
    )

    /**
     * 底分上限，供設定頁顯示（例如「最高 8 分」）
     * */
    val maxBaseScore: Int get() = basePoints shl fanCap.coerceIn(0, MAX_FAN_CAP)

    fun isValid(): Boolean =
        basePoints in MIN_BASE_POINTS..MAX_BASE_POINTS && fanCap in 0..MAX_FAN_CAP &&
            anGangPay >= 0 && mingGangPay >= 0 && flowerPigPenalty >= 0 &&
            (directKanPay == null || directKanPay!! >= 0) && discardSeconds in 10..60 && rounds in ROUND_OPTIONS

    fun toJsonString(): String = Json.encodeToString(serializer(), this)

    companion object {
        const val MIN_BASE_POINTS = 1
        const val MAX_BASE_POINTS = 100
        const val MAX_FAN_CAP = 6
        val ROUND_OPTIONS = listOf(1, 4, 8)
        val DISCARD_SECONDS_OPTIONS = listOf(10, 15, 20, 30, 45, 60)

        // Save files from earlier versions can still include the obsolete fixed penalty.
        private val ruleJson = Json { ignoreUnknownKeys = true }

        fun parseOrNull(jsonString: String): SichuanRule? =
            runCatching { ruleJson.decodeFromString(serializer(), jsonString) }.getOrNull()

        fun fromJsonString(jsonString: String): SichuanRule = parseOrNull(jsonString) ?: SichuanRule()
    }
}