package sodium.mymahjong.game.mahjong.sichuan

import sodium.mymahjong.entity.MahjongTileEntity.Motion

import sodium.mymahjong.entity.MahjongTileEntity
import sodium.mymahjong.entity.TileFacing
import sodium.mymahjong.entity.TilePosition
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile
import net.minecraft.entity.Entity
import net.minecraft.util.math.Vec3d

/**
 * 四川麻將的牌桌：負責世界裡的牌實體。
 *
 * 規則的真相在 [SichuanGameState]（純邏輯），這個類別只把狀態反映到世界：
 * 牌牆砌在哪、誰的手牌擺哪一排、棄牌堆怎麼長。
 *
 * 逻辑座位通过 physicalSide 映射到桌边（0=东、1=北、2=西、3=南），
 * 這樣同一個麻將桌、同一批凳子都對得上。
 * */
class SichuanBoard(val game: SichuanMahjongGame) {

    /** 世界裡全部的牌實體，順序與 [SichuanGameState.wall] 的初始順序一致 */
    val allTiles: MutableList<MahjongTileEntity> = mutableListOf()

    /** 還沒被摸走的牌牆（前端是下一張要摸的） */
    val wall: MutableList<MahjongTileEntity> = mutableListOf()

    /** 各座位的暗牌 */
    val hands: List<MutableList<MahjongTileEntity>> = List(4) { mutableListOf() }

    /** 各座位的棄牌（依打出順序） */
    val discards: List<MutableList<MahjongTileEntity>> = List(4) { mutableListOf() }

    private data class DisplayMeld(val tiles: MutableList<MahjongTileEntity>, val concealed: Boolean)
    private val melds = List(4) { mutableListOf<DisplayMeld>() }

    fun publicTilesFor(viewer: Int): List<Int> = buildList {
        discards.forEach { river -> river.forEach { add(it.code) } }
        hands.forEachIndexed { owner, tiles ->
            if (owner != viewer && game.seat[owner].finished) tiles.forEach { add(it.code) }
        }
        melds.forEachIndexed { owner, groups ->
            if (owner != viewer) groups.forEach { group ->
                group.tiles.filter { it.inGameTilePosition == TilePosition.OTHER }.forEach { add(it.code) }
            }
        }
    }

    private val center: Vec3d get() = game.tableCenterPos

    // ─────────────────────────────────────── 生成與清除

    /**
     * 依 [SichuanGameState] 建立整個牌桌：牌牆 + 四家暗牌。
     *
     * 規則核心在建立時就把 13x4 張發好了，所以 [SichuanGameState.wall] 只剩 56 張
     * （108 - 52）。這裡完全照著狀態建立：牌牆 56 張、每家 13 張，合計 108。
     *
     * 之前寫成「把牌牆當成全部 108 張、再另外發一次牌」，實體跟狀態對不上，
     * 等於世界裡憑空多出 52 張牌。
     * */
    fun buildFromState(state: SichuanGameState, previousDiscards: List<List<Int>> = emptyList()) {
        check(game.world.server.isOnThread) { "四川牌桌只能在伺服器主線程更新" }
        clear()
        state.wall.forEach { wall += spawnTile(it, TilePosition.WALL, TileFacing.DOWN) }
        for (seat in 0..3) {
            for (kind in 0 until SichuanTiles.KINDS) {
                repeat(state.hands[seat].counts[kind]) {
                    hands[seat] += spawnTile(kind, TilePosition.HAND, TileFacing.HORIZONTAL)
                }
            }
        }
        previousDiscards.forEachIndexed { seat, tiles ->
            tiles.forEach { discards[seat] += spawnTile(it, TilePosition.OTHER, TileFacing.UP) }
            sortDiscards(seat)
        }
        layoutWall()
        for (seat in 0..3) sortHands(seat)

        allTiles.forEach { check(game.world.spawnEntity(it)) { "四川麻將牌實體生成失敗" } }
    }

    /** 建立一張牌實體。規則核心的 0..26 索引與 MahjongTile 前 27 個枚舉一一對應（M1-M9 / P1-P9 / S1-S9） */
    private fun spawnTile(kind: Int, position: TilePosition, facing: TileFacing): MahjongTileEntity =
        MahjongTileEntity(
            world = game.world,
            code = MahjongTile.entries[kind].code,
            gameBlockPos = game.pos,
            isSpawnedByGame = true,
            inGameTilePosition = position,
            gamePlayers = game.players.map { it.uuid },
            canSpectate = true,
            facing = facing,
        ).also { allTiles += it }

    /** 把所有牌實體從世界移除 */
    fun clear() {
        check(game.world.server.isOnThread) { "四川牌桌只能在伺服器主線程更新" }
        allTiles.toList().forEach { if (!it.isRemoved) it.remove(Entity.RemovalReason.DISCARDED) }
        allTiles.clear()
        wall.clear()
        hands.forEach { it.clear() }
        discards.forEach { it.clear() }
        melds.forEach { it.clear() }
    }

    // ─────────────────────────────────────── 牌牆

    fun showWall(tiles: List<Int>) {
        clear()
        tiles.forEach { wall += spawnTile(it, TilePosition.WALL, TileFacing.DOWN) }
        layoutWall()
        wall.forEach { check(game.world.spawnEntity(it)) }
    }

    fun openWall(dice: SichuanDice) {
        val ordered = SichuanWall.open(wall, dice)
        wall.clear()
        wall.addAll(ordered)
    }

    fun dealBatch(seat: Int, count: Int) {
        repeat(count) { hands[seat] += wall.removeFirst().also { it.beginFlight(Motion.DRAW) } }
        sortHands(seat)
    }

    private fun layoutWall() {
        val gap = MahjongTileEntity.MAHJONG_TILE_SMALL_PADDING
        val step = MahjongTileEntity.MAHJONG_TILE_WIDTH + gap
        wall.forEachIndexed { index, tile ->
            val slot = SichuanWall.slots[index]
            val side = game.physicalSide(slot.side)
            val offset = (slot.column - (SichuanWall.stacks(slot.side) - 1) / 2.0) * step
            val height = if (slot.upper) MahjongTileEntity.MAHJONG_TILE_DEPTH + gap else 0.0
            val position = when (side) {
                0 -> center.add(1.0, height, offset)
                1 -> center.add(-offset, height, -1.0)
                2 -> center.add(-1.0, height, -offset)
                else -> center.add(offset, height, 1.0)
            }
            tile.refreshPositionAndAngles(position.x, position.y, position.z, seatTileYaw(side), 0f)
            tile.facing = TileFacing.DOWN
            tile.inGameTilePosition = TilePosition.WALL
        }
    }

    // ─────────────────────────────────────── 手牌

    /**
     * 把牌牆裡對應 [kind] 的那張實體移到 [seat] 手上。
     *
     * 摸哪張是規則核心決定的（[SichuanGameState.draw]），這裡只負責把世界反映出來，
     * 所以傳進來的是牌種而不是實體。排到手牌最右邊。
     * */
    fun drawTo(seat: Int, kind: Int, replacement: Boolean = false): MahjongTileEntity? {
        check(game.world.server.isOnThread) { "四川牌桌只能在伺服器主線程更新" }
        val tile = (if (replacement) wall.lastOrNull() else wall.firstOrNull()) ?: return null
        check(tile.mahjongTile.ordinal == kind)
        wall.remove(tile)
        // A replacement draw takes the bottom tile from the tail. Lower its partner if present.
        if (replacement) wall.lastOrNull()?.let { top ->
            if (top.x == tile.x && top.z == tile.z && top.y > tile.y) {
                top.refreshPositionAndAngles(top.x, tile.y, top.z, top.yaw, 0f)
            }
        }
        tile.beginFlight(Motion.DRAW)
        tile.inGameTilePosition = TilePosition.HAND
        hands[seat] += tile
        sortHands(seat, lastTile = tile)
        return tile
    }

    /**
     * 將 [seat] 的手牌排成一排。幾何沿用立直 [MahjongBoard.sortHands] 的公式。
     * */
    fun sortHands(seat: Int, lastTile: MahjongTileEntity? = null) {
        check(game.world.server.isOnThread) { "四川牌桌只能在伺服器主線程更新" }
        val w = MahjongTileEntity.MAHJONG_TILE_WIDTH
        val h = MahjongTileEntity.MAHJONG_TILE_HEIGHT
        val depth = MahjongTileEntity.MAHJONG_TILE_DEPTH
        val pad = MahjongTileEntity.MAHJONG_TILE_SMALL_PADDING
        val list = hands[seat]
        if (list.isEmpty()) return

        list.sortBy { it.mahjongTile.sortOrder }

        // 排到最後一張（剛摸的）放右邊
        if (lastTile != null) {
            list.remove(lastTile)
            list += lastTile
        }
        val directionOffset = 1.0 + depth + h
        val offsets = SichuanRow(w.toDouble(), pad, melds[seat].map { it.tiles.size })
            .hand(list.size, lastTile != null)
        list.forEachIndexed { index, tile ->
            val startingPos = -offsets[index]
            val pos = when (game.physicalSide(seat)) {
                0 -> center.add(directionOffset, 0.0, startingPos)
                3 -> center.add(-startingPos, 0.0, directionOffset)
                2 -> center.add(-directionOffset, 0.0, -startingPos)
                else -> center.add(startingPos, 0.0, -directionOffset)
            }
            tile.refreshPositionAndAngles(pos.x, pos.y, pos.z, seatTileYaw(game.physicalSide(seat)), 0f)
            tile.ownerUUID = game.seat[seat].uuid
            tile.facing = TileFacing.HORIZONTAL
            tile.inGameTilePosition = TilePosition.HAND
        }
    }

    // ─────────────────────────────────────── 棄牌

    /** 把 [seat] 打出的 [tile] 放進棄牌堆並重排 */
    fun discardTile(seat: Int, tile: MahjongTileEntity) {
        check(game.world.server.isOnThread) { "四川牌桌只能在伺服器主線程更新" }
        check(hands[seat].remove(tile)) { "棄牌不在該座位手牌中" }
        discards.forEach { river -> river.lastOrNull()?.let { it.riverMark = 1 } }
        tile.riverMark = 2
        tile.beginFlight(Motion.DISCARD)
        tile.ownerUUID = ""
        tile.inGameTilePosition = TilePosition.OTHER
        discards[seat] += tile
        sortDiscards(seat)
        sortHands(seat)
    }

    /**
     * 棄牌每行 6 張，逐行往桌心外側疊。幾何沿用立直 [MahjongBoard.sortDiscardedTilesForDisplay]。
     * */
    private fun sortDiscards(seat: Int) {
        val w = MahjongTileEntity.MAHJONG_TILE_WIDTH
        val h = MahjongTileEntity.MAHJONG_TILE_HEIGHT
        val pad = MahjongTileEntity.MAHJONG_TILE_SMALL_PADDING
        val list = discards[seat]
        if (list.isEmpty()) return

        // 以牌桌邊緣為底，各行往外的偏移
        val lineStep = (h + pad).toDouble()
        val lineOffset = when (game.physicalSide(seat)) {
            0 -> Vec3d(lineStep, 0.0, 0.0)
            3 -> Vec3d(0.0, 0.0, lineStep)
            2 -> Vec3d(-lineStep, 0.0, 0.0)
            else -> Vec3d(0.0, 0.0, -lineStep)
        }
        // 同一行內往右手方向的偏移
        val tileStep = w.toDouble()
        val tileOffset = when (game.physicalSide(seat)) {
            0 -> Vec3d(0.0, 0.0, -tileStep)
            3 -> Vec3d(tileStep, 0.0, 0.0)
            2 -> Vec3d(0.0, 0.0, tileStep)
            else -> Vec3d(-tileStep, 0.0, 0.0)
        }
        // 每条牌河从桌心同侧开始，继续朝该座位方向排下一行。
        val halfRowWidth = 6 * w / 2.0
        val distanceFromCenter = halfRowWidth + h * 0.75
        val firstTileOffset = halfRowWidth - w / 2.0
        val start = when (game.physicalSide(seat)) {
            0 -> center.add(distanceFromCenter, 0.0, firstTileOffset)
            1 -> center.add(firstTileOffset, 0.0, -distanceFromCenter)
            2 -> center.add(-distanceFromCenter, 0.0, -firstTileOffset)
            else -> center.add(-firstTileOffset, 0.0, distanceFromCenter)
        }
        list.forEachIndexed { index, tile ->
            val line = index / 6
            val col = index % 6
            var pos = start
            repeat(line) { pos = pos.add(lineOffset) }
            if (col > 0) repeat(col) { pos = pos.add(tileOffset) }
            tile.refreshPositionAndAngles(pos.x, pos.y, pos.z, seatDiscardYaw(game.physicalSide(seat)), 0f)
            tile.facing = TileFacing.UP
            tile.inGameTilePosition = TilePosition.OTHER
        }
    }

    fun reveal(seat: Int) {
        hands[seat].forEach {
            it.beginFlight(Motion.REVEAL)
            it.facing = TileFacing.UP
            it.inGameTilePosition = TilePosition.OTHER
        }
    }

    fun moveToMeld(seat: Int, kind: Int, count: Int, from: Int? = null, addToPong: Boolean = false) {
        val tiles = hands[seat].filter { it.mahjongTile.ordinal == kind }.take(count).toMutableList()
        check(tiles.size == count)
        hands[seat].removeAll(tiles.toSet())
        if (from != null) {
            val claimed = discards[from].removeLast()
            check(claimed.mahjongTile.ordinal == kind)
            tiles += claimed
        }
        tiles.forEach { it.beginFlight(Motion.MELD) }
        if (addToPong) {
            melds[seat].first { it.tiles.size == 3 && it.tiles[0].mahjongTile.ordinal == kind }.tiles += tiles
        } else {
            melds[seat] += DisplayMeld(tiles, from == null)
        }
        sortHands(seat)
        layoutMelds(seat)
    }

    private fun layoutMelds(seat: Int) {
        val width = MahjongTileEntity.MAHJONG_TILE_WIDTH.toDouble()
        val row = SichuanRow(width, MahjongTileEntity.MAHJONG_TILE_SMALL_PADDING, melds[seat].map { it.tiles.size })
        melds[seat].forEachIndexed { groupIndex, group ->
            group.tiles.forEachIndexed { index, tile ->
                val along = row.melds[groupIndex][index]
                val outward = 1.20
                val at = when (game.physicalSide(seat)) {
                    0 -> center.add(outward, 0.0, -along)
                    1 -> center.add(-along, 0.0, -outward)
                    2 -> center.add(-outward, 0.0, along)
                    else -> center.add(along, 0.0, outward)
                }
                val covered = group.concealed && (index == 0 || index == group.tiles.lastIndex)
                tile.ownerUUID = ""
                tile.inGameTilePosition = if (covered) TilePosition.WALL else TilePosition.OTHER
                tile.facing = if (covered) TileFacing.DOWN else TileFacing.UP
                tile.refreshPositionAndAngles(at.x, at.y, at.z, seatTileYaw(game.physicalSide(seat)), 0f)
            }
        }
    }

    // ─────────────────────────────────────── 座位幾何

    companion object {
        /** 站立的手牌面朝方向（朝自己） */
        fun seatTileYaw(seat: Int): Float = when (seat) {
            0 -> -90f
            1 -> 180f
            2 -> 90f
            else -> 0f
        }

        /** 平躺棄牌的面朝方向 */
        fun seatDiscardYaw(seat: Int): Float = seatTileYaw(seat)
    }
}