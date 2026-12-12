package sodium.mymahjong.network.sichuan_game

import sodium.mymahjong.id
import net.minecraft.network.RegistryByteBuf
import net.minecraft.network.codec.PacketCodec
import net.minecraft.network.packet.CustomPayload
import net.minecraft.util.math.BlockPos
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 四川麻將對局的操作種類。
 * */
enum class SichuanGameBehavior {
    // ── s2c
    /** 更新對局視圖（extraData = [SichuanView] 的 JSON） */
    SYNC_VIEW,

    // ── c2s
    /** 換三張：extraData = 三個牌索引，逗號分隔 */
    EXCHANGE,

    /** 定缺：extraData = 花色序（0 萬 / 1 筒 / 2 索） */
    VOID,

    /** 出牌：extraData = 牌索引 */
    DISCARD,

    /** 自摸和牌 */
    TSUMO,

    /** 放棄（主動過牌；超時也會走這裡由伺服端代打） */
    PASS,

    MELD_CHOICE,
}

/**
 * 伺服端正在等玩家做什麼。
 * */
enum class SichuanAwait {
    NONE,

    /** 等換三張 */
    EXCHANGE,

    /** 等定缺 */
    VOID,

    /** 等出牌 */
    DISCARD,

    /** 等要不要自摸 */
    TSUMO,

    /** 等点炮和牌确认 */
    RON,
    MELD,
}

/**
 * 客戶端看到的一份對局快照。
 *
 * 只送「這個玩家有權看到的東西」：自己的暗牌、四家的牌河、剩餘牌數、輪到誰。
 * 別人的暗牌不在裡面。
 * */
@Serializable
data class SichuanView(
    /** 階段：EXCHANGE / CHOOSE_VOID / PLAYING / SETTLED */
    val phase: String = "PLAYING",
    /** 我坐哪個位置（0..3，對應東南西北） */
    val mySeat: Int = -1,
    /** 我的暗牌（已排序，牌索引 0..26） */
    val hand: List<Int> = emptyList(),
    /** 我的缺門花色；-1 表示還沒定 */
    val voidSuit: Int = -1,
    /** 現在輪到誰 */
    val currentSeat: Int = -1,
    /** 牌牆剩幾張 */
    val wallCount: Int = 0,
    /** 還在局裡的座位 */
    val activeSeats: List<Int> = emptyList(),
    /** 已經和牌的座位 */
    val winners: List<Int> = emptyList(),
    /** 各座位的累計分數變化 */
    val deltas: List<Int> = listOf(0, 0, 0, 0),
    /** 伺服端在等我做什麼（[SichuanAwait] 的名字） */
    val awaiting: String = "NONE",
    /** 四家的牌河 */
    val discards: List<List<Int>> = listOf(emptyList(), emptyList(), emptyList(), emptyList()),
    /** 這次操作的剩餘毫秒（超時由伺服端代打） */
    val deadlineMs: Long = 0,
    /** 提示文字 */
    val hint: String = "",
    val selectedTileIds: List<Int> = emptyList(),
    val meldToken: Long = 0,
    val meldChoices: Map<String, String> = emptyMap(),
    val waits: Map<Int, List<sodium.mymahjong.game.mahjong.sichuan.WaitPreview>> = emptyMap(),
    val settlement: SichuanSettlement? = null,
    val choiceTiles: Map<String, Int> = emptyMap(),
) {
    val await: SichuanAwait get() = SichuanAwait.entries.find { it.name == awaiting } ?: SichuanAwait.NONE

    fun toJsonString(): String = Json.encodeToString(serializer(), this)

    companion object {
        fun fromJsonString(json: String): SichuanView =
            runCatching { Json.decodeFromString(serializer(), json) }.getOrDefault(SichuanView())
    }
}

/**
 * 川麻對局的數據包。
 * */
data class SichuanGamePayload(
    val behavior: SichuanGameBehavior,
    val pos: BlockPos,
    val extraData: String = "",
) : CustomPayload {

    constructor(byteBuf: RegistryByteBuf) : this(
        behavior = byteBuf.readEnumConstant(SichuanGameBehavior::class.java),
        pos = byteBuf.readBlockPos(),
        extraData = byteBuf.readString(Short.MAX_VALUE.toInt())
    )

    fun writeByteBuf(byteBuf: RegistryByteBuf) {
        with(byteBuf) {
            writeEnumConstant(behavior)
            writeBlockPos(pos)
            writeString(extraData, Short.MAX_VALUE.toInt())
        }
    }

    override fun getId(): CustomPayload.Id<SichuanGamePayload> = ID

    companion object {
        val ID = CustomPayload.Id<SichuanGamePayload>(id("sichuan_game_payload"))
        val CODEC: PacketCodec<RegistryByteBuf, SichuanGamePayload> =
            PacketCodec.of(SichuanGamePayload::writeByteBuf, ::SichuanGamePayload)
    }
}
/** Only sent in the final private view, after all settlements are applied. */
@Serializable
data class SichuanSettlement(
    val draw: Boolean,
    val seats: List<SichuanResultSeat>,
    val details: List<String>,
    val round: Int = 1,
    val limit: Int = 1,
    val nextInSeconds: Int = 0,
) {
    val ranked get() = seats.sortedByDescending { it.total }
}

@Serializable
data class SichuanResultSeat(
    val seat: Int, val name: String, val uuid: String, val botCode: Int?,
    val points: Int, val status: String, val total: Int = points,
)
