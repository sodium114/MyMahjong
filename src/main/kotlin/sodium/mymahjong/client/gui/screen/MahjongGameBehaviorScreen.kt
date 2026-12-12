package sodium.mymahjong.client.gui.screen

import sodium.mymahjong.MOD_ID
import sodium.mymahjong.client.gui.widget.*
import sodium.mymahjong.game.mahjong.riichi.model.ClaimTarget
import sodium.mymahjong.game.mahjong.riichi.model.MahjongGameBehavior
import sodium.mymahjong.game.mahjong.riichi.model.MahjongRule
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile
import sodium.mymahjong.network.mahjong_game.MahjongGamePayload
import sodium.mymahjong.network.sendPayloadToServer
import sodium.mymahjong.scheduler.client.ClientCountdownTimeHandler
import net.minecraft.client.gui.DrawContext
import net.minecraft.client.gui.tooltip.Tooltip
import sodium.mymahjong.client.gui.screen.MahjongTableUi as UI
import io.github.cottonmc.cotton.gui.widget.WPlainPanel
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import net.fabricmc.api.EnvType
import net.fabricmc.api.Environment
import net.minecraft.text.Text
import net.minecraft.util.Formatting
import org.mahjong4j.tile.Tile

@Environment(EnvType.CLIENT)
class MahjongGameBehaviorScreen(
    private val behavior: MahjongGameBehavior,
    private val hands: List<MahjongTile>,
    private val target: ClaimTarget,
    private val data: String,
) : MahjongTableScreen(Text.translatable("$MOD_ID.game.mode.riichi")) {

    //渲染時間用
    private val basicTime: Int
        get() = ClientCountdownTimeHandler.basicAndExtraTime.first ?: 0
    private val extraTime: Int
        get() = ClientCountdownTimeHandler.basicAndExtraTime.second ?: 0
    //渲染麻將牌用
    private val alreadyDrewTile = when (behavior) { //在發送這行為過來時是否有拿牌, 目前只有下面 3 個情況有拿牌
        MahjongGameBehavior.TSUMO,
        MahjongGameBehavior.KYUUSHU_KYUUHAI,
        MahjongGameBehavior.ANKAN_OR_KAKAN,
        -> true
        else -> false
    }
    private var claimingTile: MahjongTile? = null

    /**
     * 根據 [behavior] 和 [data] 產生的選項的牌,
     * 用來渲染在畫面中央, 每個 [BehaviorItem.tiles] 的最後一個都是被鳴的牌 (加槓除外, 加槓是倒數第 2 個是原本碰被鳴的牌, 最後一張是加槓的牌)
     * ([BehaviorItem.target] 只有在 暗槓或加槓 的時候才會有特殊處理, 否則都是 [target], 加槓的對象是原本碰的對象)
     * */
    private val behaviorItemLists =
        buildList {
            when (behavior) {
                MahjongGameBehavior.CHII -> {
                    val dataList = Json.decodeFromString<List<String>>(data)
                    claimingTile = Json.decodeFromString<MahjongTile>(dataList[0])
                    val tilePairsForChii =
                        Json.decodeFromString<List<Pair<MahjongTile, MahjongTile>>>(dataList[1])
                    tilePairsForChii.forEach {
                        val tiles = it.toList().toMutableList().apply { this += claimingTile!! }
                        this += BehaviorItem(behavior, target, tiles)
                    }
                }
                MahjongGameBehavior.PON_OR_CHII -> {
                    val dataList = Json.decodeFromString<List<String>>(data)
                    claimingTile = Json.decodeFromString<MahjongTile>(dataList[0])
                    val tilePairsForChii =
                        Json.decodeFromString<List<Pair<MahjongTile, MahjongTile>>>(dataList[1])
                    val tilePairForPon = Json.decodeFromString<Pair<MahjongTile, MahjongTile>>(dataList[2])
                    this += BehaviorItem(
                        behavior = MahjongGameBehavior.PON,
                        target = target,
                        tiles = tilePairForPon.toList().toMutableList().apply { this += claimingTile!! }
                    )
                    tilePairsForChii.forEach {
                        this += BehaviorItem(
                            behavior = MahjongGameBehavior.CHII,
                            target = target,
                            tiles = it.toList().toMutableList().apply { this += claimingTile!! }
                        )
                    }
                }
                MahjongGameBehavior.PON -> {
                    val dataList = Json.decodeFromString<List<String>>(data)
                    claimingTile = Json.decodeFromString<MahjongTile>(dataList[0])
                    val tilePairForPon = Json.decodeFromString<Pair<MahjongTile, MahjongTile>>(dataList[1])
                    val tiles = tilePairForPon.toList().toMutableList().apply { this += claimingTile!! }
                    this += BehaviorItem(MahjongGameBehavior.PON, target, tiles)
                }
                MahjongGameBehavior.ANKAN_OR_KAKAN -> {
                    val dataList = Json.decodeFromString<List<String>>(data)
                    val canAnkanTiles = Json.decodeFromString<MutableSet<MahjongTile>>(dataList[0])
                    val canKakanTiles = Json.decodeFromString<MutableSet<Pair<MahjongTile, ClaimTarget>>>(dataList[1])
                    val rule = MahjongRule.fromJsonString(dataList[2])
                    val redFiveQuantity = rule.redFive.quantity
                    canAnkanTiles.distinctBy { it.mahjong4jTile.code }  // 避免赤牌重複出現槓的選項
                        .forEach { tile -> //添加暗槓顯示的牌
                            val isFiveTile = //是否是 5 的牌
                                tile.mahjong4jTile == MahjongTile.S5.mahjong4jTile || tile.mahjong4jTile == MahjongTile.P5.mahjong4jTile || tile.mahjong4jTile == MahjongTile.M5.mahjong4jTile
                            if (redFiveQuantity == 0 || !isFiveTile) { //沒有赤牌 或 不是 5 的牌
                                this += BehaviorItem(MahjongGameBehavior.ANKAN, target, List(4) { tile })
                            } else { //有赤牌,且是 5 的牌
                                val redFiveTile = getRedFiveTile(tile)
                                    ?: throw IllegalStateException("Cannot get red-five tile from $tile")
                                val notRedFiveTile = MahjongTile.entries[redFiveTile.mahjong4jTile.code]
                                val tiles = List(4) { if (it < redFiveQuantity) redFiveTile else notRedFiveTile }
                                this += BehaviorItem(MahjongGameBehavior.ANKAN, target, tiles)
                            }
                        }
                    canKakanTiles.forEach { (tile, oTarget) -> //添加加槓顯示的牌
                        val isFiveTile = //是否是 5 的牌
                            tile.mahjong4jTile == MahjongTile.S5.mahjong4jTile || tile.mahjong4jTile == MahjongTile.P5.mahjong4jTile || tile.mahjong4jTile == MahjongTile.M5.mahjong4jTile
                        if (redFiveQuantity == 0 || !isFiveTile) { //沒有赤牌 或 不是 5 的牌
                            this += BehaviorItem(MahjongGameBehavior.KAKAN, oTarget, List(4) { tile })
                        } else { //有赤牌,且是 5 的牌
                            val redFiveAmount = redFiveQuantity - if (tile.isRed) 1 else 0
                            val redFiveTile = getRedFiveTile(tile)
                                ?: throw IllegalStateException("Cannot get red-five tile from $tile")
                            val notRedFiveTile = MahjongTile.entries[redFiveTile.mahjong4jTile.code]
                            val tiles = List(4) { index ->
                                if (index < 3) {
                                    if (index < redFiveAmount) redFiveTile else notRedFiveTile  // 如果有赤牌，會將它擺在第一位
                                } else {
                                    tile //最後一張是加槓牌
                                }
                            }
                            this += BehaviorItem(MahjongGameBehavior.KAKAN, oTarget, tiles)
                        }
                    }
                }
                MahjongGameBehavior.MINKAN -> { //能出現明槓一定是同時能槓跟碰 (手上至少有 3 張能與 claimingTile 組成刻子的牌)
                    val dataList = Json.decodeFromString<MutableList<String>>(data)
                    claimingTile = Json.decodeFromString<MahjongTile>(dataList[0])
                    val rule = MahjongRule.fromJsonString(dataList[1])
                    val redFiveQuantity = rule.redFive.quantity
                    val isFiveTile = //是否是 5 的牌
                        claimingTile!!.mahjong4jTile == MahjongTile.S5.mahjong4jTile || claimingTile!!.mahjong4jTile == MahjongTile.P5.mahjong4jTile || claimingTile!!.mahjong4jTile == MahjongTile.M5.mahjong4jTile
                    if (redFiveQuantity == 0 || !isFiveTile) { //沒有赤牌 或 不是 5 的牌
                        this += BehaviorItem(MahjongGameBehavior.MINKAN, target, List(4) { claimingTile!! })
                        this += BehaviorItem(MahjongGameBehavior.PON, target, List(3) { claimingTile!! })
                    } else { //有赤牌,且是 5 的牌
                        val redFiveAmount = redFiveQuantity - if (claimingTile!!.isRed) 1 else 0
                        val redFiveTile = getRedFiveTile(claimingTile!!)
                            ?: throw IllegalStateException("Cannot get red-five tile from $claimingTile")
                        val notRedFiveTile = MahjongTile.entries[redFiveTile.mahjong4jTile.code]
                        val tilesForPon = MutableList(2) { if (it < redFiveAmount) redFiveTile else notRedFiveTile }
                        val tilesForKan = tilesForPon.toMutableList()
                        tilesForKan += notRedFiveTile
                        tilesForPon += claimingTile!! //最後一張是加槓牌
                        tilesForKan += claimingTile!!
                        this += BehaviorItem(MahjongGameBehavior.MINKAN, target, tilesForKan)
                        this += BehaviorItem(MahjongGameBehavior.PON, target, tilesForPon)
                    }
                }
                MahjongGameBehavior.RIICHI -> { //立直會顯示聽的牌
                    val tilePairsForRiichi =
                        Json.decodeFromString<MutableList<Pair<MahjongTile, MutableList<MahjongTile>>>>(data)
                    tilePairsForRiichi.forEach { (tile, _) -> //只會顯示可以丟的牌, 並且不會顯示無役跟待取以及待取剩幾張
                        this += BehaviorItem(MahjongGameBehavior.RIICHI, target, listOf(tile))
                    }
                }
                MahjongGameBehavior.KYUUSHU_KYUUHAI -> { //九種九牌會顯示手牌中所有么九牌
                    val allYaochu = hands.filter { it.mahjong4jTile.isYaochu }
                    this += BehaviorItem(behavior, target, allYaochu)
                }
                MahjongGameBehavior.RON -> {
                    claimingTile = Json.decodeFromString<MahjongTile>(data)
                    this += BehaviorItem(behavior, target, listOf(claimingTile!!))
                }
                MahjongGameBehavior.TSUMO -> { //自摸為手牌最後一張
                    this += BehaviorItem(behavior, target, listOf(hands.last()))
                }
                else -> { //剩下的結果都不會顯示牌
                }
            }
        }

    /**
     * 根據 [tile] 取得對應的 赤牌
     * */
    private fun getRedFiveTile(tile: MahjongTile): MahjongTile? = when (tile) {
        MahjongTile.M5, MahjongTile.M5_RED -> MahjongTile.M5_RED
        MahjongTile.S5, MahjongTile.S5_RED -> MahjongTile.S5_RED
        MahjongTile.P5, MahjongTile.P5_RED -> MahjongTile.P5_RED
        else -> null
    }

    /**
     * 拿來顯示手牌提示用, 僅使用 [Tile] 來比對是否為同張牌
     * */
    private val handsHintTiles: List<Tile> = buildList {
        behaviorItemLists.forEach {
            val tiles = it.tiles.toMutableList()
            when (it.behavior) {
                MahjongGameBehavior.KYUUSHU_KYUUHAI -> tiles.forEach { tile -> this += tile.mahjong4jTile }
                MahjongGameBehavior.ANKAN,
                MahjongGameBehavior.KAKAN,
                MahjongGameBehavior.MINKAN,
                MahjongGameBehavior.RIICHI,
                MahjongGameBehavior.TSUMO,
                MahjongGameBehavior.RON,
                -> this += tiles.last().mahjong4jTile //只傳入最後一張牌
                else -> { //剩下的情況傳入除了最後一張牌以外的牌
                    tiles.removeLast()
                    tiles.forEach { tile -> this += tile.mahjong4jTile }
                }
            }
        }
    }

    private val w get() = minOf(width - 16, 390)
    private val h get() = minOf(height - 12, 186)
    private val x get() = (width - w) / 2
    private val y get() = (height - h) / 2
    private val columns get() = ((w - 20) / 85).coerceAtLeast(1)
    private var page = 0
    private val visibleCount get() = minOf(columns, behaviorItemLists.size - page * columns)
    private val previews = mutableListOf<OptionItem>()

    override fun init() {
        page = page.coerceAtMost(behaviorItemLists.lastIndex.coerceAtLeast(0) / columns)
        tableButton(Text.translatable("$MOD_ID.game.behavior.skip"), x + w - 75, y + 9, 65, 19) {
            sendPayloadToServer(payload = MahjongGamePayload(behavior = MahjongGameBehavior.SKIP))
        }
        if (behaviorItemLists.size > columns) {
            tableButton(Text.literal("<"), x + w - 125, y + 9, 20, 19) { page--; rebuild() }.active = page > 0
            tableButton(Text.literal(">"), x + w - 101, y + 9, 20, 19) { page++; rebuild() }.active =
                (page + 1) * columns < behaviorItemLists.size
        }
        previews.clear()
        behaviorItemLists.drop(page * columns).take(columns).forEachIndexed { i, item ->
            val preview = OptionItem(item, data)
            previews += preview
            val center = center(i)
            val button = tableButton(preview.caption, center - 38, y + h - 71, 76, 19, true) { preview.choose() }
            if (preview.hints.isNotEmpty()) button.tooltip = Tooltip.of(Text.literal(preview.hints.joinToString("\n") { it.string }))
        }
    }

    private fun center(index: Int) = x + 10 + (2 * index + 1) * (w - 20) / (2 * visibleCount.coerceAtLeast(1))

    override fun renderPanel(context: DrawContext, mouseX: Int, mouseY: Int) {
        UI.panel(context, x, y, w, h)
        label(context, title.string, x + 11, y + 11, w / 2 - 35, UI.GOLD)
        label(context, "$basicTime + $extraTime", x + 11, y + 26, 90, if (basicTime == 0) UI.RED else UI.JADE)
        claimingTile?.let {
            val cx = x + w / 2 - 9
            tile(context, it, cx, y + 11, 18)
            when (target) {
                ClaimTarget.LEFT -> context.fill(cx - 5, y + 11, cx - 2, y + 35, UI.GOLD)
                ClaimTarget.RIGHT -> context.fill(cx + 20, y + 11, cx + 23, y + 35, UI.GOLD)
                ClaimTarget.ACROSS -> context.fill(cx, y + 6, cx + 18, y + 9, UI.GOLD)
                else -> context.fill(cx, y + 37, cx + 18, y + 40, UI.GOLD)
            }
        }
        previews.forEachIndexed { i, preview ->
            val cx = center(i)
            context.fill(cx - 40, y + 43, cx + 40, y + h - 74, UI.CARD)
            preview.paint(context, cx - OptionItem.WIDTH / 2, y + h - 74 - OptionItem.HEIGHT, 0, 0)
        }
        val step = minOf(23, (w - 26) / hands.size.coerceAtLeast(1))
        var tx = x + (w - step * hands.size - if (alreadyDrewTile) 5 else 0) / 2
        hands.forEachIndexed { i, t ->
            if (alreadyDrewTile && i == hands.lastIndex) tx += 5
            tile(context, t, tx, y + h - 43, step - 1)
            if (t.mahjong4jTile in handsHintTiles) context.fill(tx, y + h - 11, tx + step - 1, y + h - 9, UI.JADE)
            tx += step
        }
    }

    data class BehaviorItem(
        val behavior: MahjongGameBehavior,
        val target: ClaimTarget,
        val tiles: List<MahjongTile>,
    )

    /**
     * @param behaviorItem 請參考 [BehaviorItem] and [behaviorItemLists]
     * @param data 就是 [MahjongGameBehaviorScreen.data], 單純在立直的時候產生 tooltip 用
     * */
    class OptionItem(
        behaviorItem: BehaviorItem,
        data: String,
    ) : WPlainPanel() {
        private val behavior = behaviorItem.behavior
        private val target = behaviorItem.target
        private val tiles = behaviorItem.tiles

        val hints: Array<Text>
        val caption: Text

        init {
            setSize(WIDTH, HEIGHT)
            initTiles()
            hints = when (behavior) {
                MahjongGameBehavior.RIICHI ->
                    buildList<Text> {
                        this += Text.translatable("$MOD_ID.game.machi").formatted(Formatting.RED)
                            .formatted(Formatting.BOLD)
                        val tilePairsForRiichi =
                            Json.decodeFromString<MutableList<Pair<MahjongTile, MutableList<MahjongTile>>>>(data)
                        val pair = tilePairsForRiichi.find { it.first == tiles[0] }
                        val machi = pair!!.second
                            .distinctBy { tile -> tile.toText().string } //去掉重複的選項
                            .sortedBy { tile -> tile.sortOrder } //按照順序排好
                        this += machi.map { Text.of("§3 - §e${it.toText().string}") }
                    }.toTypedArray()
                MahjongGameBehavior.EXHAUSTIVE_DRAW ->
                    arrayOf(behavior.toText().formatted(Formatting.RED).formatted(Formatting.BOLD))
                else -> arrayOf() //目前剩下的暫時都沒有 tooltip
            }
            caption = when (behavior) {
                    MahjongGameBehavior.MINKAN,
                    MahjongGameBehavior.ANKAN,
                    MahjongGameBehavior.KAKAN,
                    -> MahjongGameBehavior.KAN.toText()
                    MahjongGameBehavior.KYUUSHU_KYUUHAI -> MahjongGameBehavior.EXHAUSTIVE_DRAW.toText()
                    else -> behavior.toText()
                }
        }

        fun choose() {
            when (behavior) {
                MahjongGameBehavior.CHII -> {
                    val pair = tiles[0] to tiles[1]
                    sendPayloadToServer(
                        payload = MahjongGamePayload(
                            behavior = behavior,
                            extraData = Json.encodeToString(pair)
                        )
                    )
                }
                MahjongGameBehavior.KAKAN, MahjongGameBehavior.ANKAN -> {
                    sendPayloadToServer(
                        payload = MahjongGamePayload(
                            behavior = MahjongGameBehavior.ANKAN_OR_KAKAN,
                            extraData = Json.encodeToString(tiles.last())
                        )
                    )
                }
                MahjongGameBehavior.PON, MahjongGameBehavior.MINKAN,
                MahjongGameBehavior.TSUMO, MahjongGameBehavior.RON,
                MahjongGameBehavior.KYUUSHU_KYUUHAI,
                -> {
                    sendPayloadToServer(
                        payload = MahjongGamePayload(behavior = behavior)
                    )
                }
                MahjongGameBehavior.RIICHI -> {
                    sendPayloadToServer(
                        payload = MahjongGamePayload(
                            behavior = MahjongGameBehavior.RIICHI,
                            extraData = Json.encodeToString(tiles.first())
                        )
                    )
                }
                else -> {
                }
            }
        }

        private fun initTiles() {
            if (behavior == MahjongGameBehavior.KYUUSHU_KYUUHAI) {
                val step = WIDTH / tiles.size.coerceAtLeast(1)
                tiles.forEachIndexed { i, t -> mahjongTile(i * step, 12, step, step * 4 / 3, t) }
                return
            }
            if (target == ClaimTarget.SELF || behavior == MahjongGameBehavior.RON) { //一定垂直擺放的牌->鳴牌對象是自己, 或者榮和
                val totalWidth = tiles.size * TILE_WIDTH + (tiles.size - 1) * TILE_GAP
                val x0 = (WIDTH - totalWidth) / 2 //計算這個值是為了讓牌能置中
                tiles.forEachIndexed { index, mahjongTile ->
                    val x = x0 + (TILE_WIDTH + TILE_GAP) * index
                    mahjongTile(
                        x = x,
                        y = NORMAL_TILE_Y,
                        width = TILE_WIDTH,
                        height = TILE_HEIGHT,
                        mahjongTile = mahjongTile
                    )
                }
            } else { //如果鳴牌對象不是自己 或者 榮和,一定至少有一張牌是水平
                val atLeastOneHorizontalTiles = tiles.toMutableList()
                val kakanTile = if (behavior == MahjongGameBehavior.KAKAN) { //加槓牌
                    atLeastOneHorizontalTiles.removeLast() //加槓的最後一張牌不加入寬度計算 (因為加槓的牌是往上排, 不是往右排)
                } else null
                val claimingTile = atLeastOneHorizontalTiles.removeLast() //最後一張牌為被鳴的牌, 暫時先移出列表
                atLeastOneHorizontalTiles.sortBy { it.sortOrder } //將牌順序整理一下
                val claimingTileIndex = when (target) { //計算被鳴的牌應該在的位置
                    ClaimTarget.RIGHT -> 2
                    ClaimTarget.ACROSS -> 1
                    ClaimTarget.LEFT -> 0
                    else -> throw IllegalStateException("在計算麻將動作的選項時, 不可能的情況出現") // else 情況不可能出現, 出現一定是錯誤
                }
                val claimingTileDirection = when (target) {
                    ClaimTarget.RIGHT, ClaimTarget.ACROSS -> WMahjongTile.TileDirection.RIGHT
                    ClaimTarget.LEFT -> WMahjongTile.TileDirection.LEFT
                    else -> throw IllegalStateException("在計算麻將動作的選項時, 不可能的情況出現")  // else 情況不可能出現, 出現一定是錯誤
                }
                atLeastOneHorizontalTiles.add(claimingTileIndex, claimingTile) //將被鳴的牌放入應該在的位置
                val totalWidth = ((atLeastOneHorizontalTiles.size - 1) * TILE_WIDTH //直的牌
                        + TILE_HEIGHT // 1 張橫的牌
                        + (atLeastOneHorizontalTiles.size - 1) * TILE_GAP)
                val x0 = (WIDTH - totalWidth) / 2 //計算這個值是為了讓牌能置中
                val widgets = mutableListOf<WMahjongTile>()
                atLeastOneHorizontalTiles.forEachIndexed { index, tile ->
                    val x = if (index > 0) widgets[index - 1].let { it.x + it.width + TILE_GAP } else x0
                    if (index == claimingTileIndex) { //不能用牌比對, 要用 index 比對, 因為碰跟槓的牌會有重複, 會全都一起水平或一起垂直
                        if (kakanTile != null) { //將加槓牌(即 tiles 最後一張)橫放補到被鳴的牌上面
                            mahjongTile(
                                x = x,
                                y = KAKAN_TILE_Y,
                                width = TILE_WIDTH,
                                height = TILE_HEIGHT,
                                mahjongTile = kakanTile,
                                direction = claimingTileDirection
                            )
                        }
                        widgets += mahjongTile(
                            x = x,
                            y = HORIZONTAL_TILE_Y,
                            width = TILE_WIDTH,
                            height = TILE_HEIGHT,
                            mahjongTile = tile,
                            direction = claimingTileDirection
                        )
                    } else {
                        widgets += mahjongTile(
                            x = x,
                            y = NORMAL_TILE_Y,
                            width = TILE_WIDTH,
                            height = TILE_HEIGHT,
                            mahjongTile = tile
                        )
                    }
                }
            }
        }

        companion object {
            private const val KAKAN_TILE_Y = 0
            private const val HORIZONTAL_TILE_Y = KAKAN_TILE_Y + TILE_WIDTH + TILE_GAP
            private const val NORMAL_TILE_Y = HORIZONTAL_TILE_Y + TILE_WIDTH - TILE_HEIGHT
            const val WIDTH = TILE_WIDTH * 3 + TILE_HEIGHT + TILE_GAP * 3
            const val HEIGHT = TILE_WIDTH * 2 + TILE_GAP
        }
    }

    companion object {
        private const val TILE_WIDTH = 17
        private const val TILE_HEIGHT = 22
        private const val TILE_GAP = 1
    }
}
