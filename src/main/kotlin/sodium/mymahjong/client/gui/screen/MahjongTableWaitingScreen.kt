package sodium.mymahjong.client.gui.screen

import net.minecraft.client.gui.DrawContext
import net.minecraft.client.gui.widget.ButtonWidget
import net.minecraft.text.Text
import sodium.mymahjong.MOD_ID
import sodium.mymahjong.blockentity.MahjongTableBlockEntity
import sodium.mymahjong.client.gui.widget.WMahjongTile
import sodium.mymahjong.game.GameMode
import sodium.mymahjong.game.TableSeats
import sodium.mymahjong.game.preferredSide
import java.util.UUID
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTableBehavior
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile
import sodium.mymahjong.game.mahjong.riichi.model.Wind
import sodium.mymahjong.network.mahjong_table.MahjongTablePayload
import sodium.mymahjong.network.sendPayloadToServer

class MahjongTableWaitingScreen(
    val mahjongTable: MahjongTableBlockEntity,
) : MahjongTableScreen(Text.translatable("$MOD_ID.gui.table.waiting")) {
    private val players get() = mahjongTable.players
    private val mySeat get() = players.indexOf(client?.player?.uuidAsString)
    private val host get() = mySeat == 0
    private val full get() = players.all { it.isNotEmpty() }
    private val allReady get() = full && mahjongTable.ready.all { it }
    private val panelWidth get() = minOf(width - 16, 376)
    private val panelHeight get() = minOf(height - 12, 190)
    private val left get() = (width - panelWidth) / 2
    private val top get() = (height - panelHeight) / 2
    private val rowHeight get() = (panelHeight - 62) / 4
    private val seatWidth get() = (panelWidth - 30) * 54 / 100
    private val railWidth get() = panelWidth - seatWidth - 30
    private val railX get() = left + seatWidth + 19
    private val footerY get() = top + panelHeight - 29
    private val tile = WMahjongTile(MahjongTile.S1).apply { setSize(15, 20) }
    private lateinit var joinLeave: ButtonWidget
    private lateinit var ready: ButtonWidget
    private lateinit var start: ButtonWidget
    private lateinit var addBot: ButtonWidget
    private lateinit var editRules: ButtonWidget
    private val modes = mutableMapOf<GameMode, ButtonWidget>()
    private val kick = mutableListOf<ButtonWidget>()

    override fun init() {
        kick.clear()
        modes.clear()
        val x = left + 10
        for (seat in 1..3) {
            kick += tableButton(buttonText("kick"), x + seatWidth - 43, rowTop(seat) + (rowHeight - 17) / 2,
                40, 16) { request(MahjongTableBehavior.KICK, seat.toString()) }
        }
        joinLeave = tableButton(Text.empty(), x, footerY, seatWidth, 19) {
            request(if (mySeat >= 0) MahjongTableBehavior.LEAVE else MahjongTableBehavior.JOIN)
        }
        ready = tableButton(Text.empty(), railX, footerY, railWidth, 19, true) {
            request(if (mahjongTable.ready.getOrElse(mySeat) { false }) MahjongTableBehavior.NOT_READY else MahjongTableBehavior.READY)
        }
        start = tableButton(buttonText("start"), railX, footerY, railWidth, 19, true) {
            request(MahjongTableBehavior.START)
        }
        modes[GameMode.RIICHI] = tableButton(GameMode.RIICHI.toText(), railX, rowTop(0), railWidth, rowHeight - 3) {
            request(MahjongTableBehavior.CHANGE_MODE, GameMode.RIICHI.id)
        }
        modes[GameMode.SICHUAN] = tableButton(GameMode.SICHUAN.toText(), railX, rowTop(1), railWidth, rowHeight - 3) {
            request(MahjongTableBehavior.CHANGE_MODE, GameMode.SICHUAN.id)
        }
        editRules = tableButton(buttonText("edit_rules"), railX, rowTop(2), railWidth, rowHeight - 3) {
            request(MahjongTableBehavior.OPEN_RULES_EDITOR_GUI)
        }
        addBot = tableButton(buttonText("add_bot"), railX, rowTop(3), railWidth, rowHeight - 3) {
            request(MahjongTableBehavior.ADD_BOT)
        }
        refresh()
    }

    private var preview: TableSeats? = null
    private var seatError: Text? = null
    private var errorTicks = 0

    fun showSeatError(message: String) {
        seatError = Text.literal(message)
        errorTicks = 100
    }

    private fun previewSeats(): TableSeats? {
        val world = client?.world ?: return null
        return TableSeats.plan(players.mapIndexed { i, uuid ->
            if (uuid.isEmpty() || mahjongTable.bots[i]) null else {
                val id = runCatching { UUID.fromString(uuid) }.getOrNull() ?: return null
                val player = world.getPlayerByUuid(id) ?: return null
                mahjongTable.pos.preferredSide(player)
            }
        })
    }

    override fun tick() {
        if (errorTicks > 0 && --errorTicks == 0) seatError = null
        if (mahjongTable.playing) close() else refresh()
    }

    fun refresh() {
        if (!::joinLeave.isInitialized) return
        preview = previewSeats()
        joinLeave.message = buttonText(if (mySeat >= 0) "leave" else "join")
        joinLeave.active = !mahjongTable.playing && (mySeat >= 0 || !full)
        ready.visible = mySeat > 0
        ready.active = ready.visible && !mahjongTable.playing
        ready.message = buttonText(if (mahjongTable.ready.getOrElse(mySeat) { false }) "not_ready" else "ready")
        start.visible = host
        start.active = host && allReady && !mahjongTable.playing
        editRules.visible = host
        editRules.active = host && !mahjongTable.playing
        addBot.visible = host
        addBot.active = host && !full && !mahjongTable.playing
        modes.forEach { (mode, button) ->
            button.visible = host
            val selected = mode == mahjongTable.mode
            button.active = host && !selected && !mahjongTable.playing
            button.message = if (selected) Text.literal("✓ ").append(mode.toText()) else mode.toText()
        }
        kick.forEachIndexed { index, button ->
            button.visible = host && players[index + 1].isNotEmpty()
            button.active = button.visible && !mahjongTable.playing
        }
    }

    override fun renderPanel(context: DrawContext, mouseX: Int, mouseY: Int) {
        MahjongTableUi.panel(context, left, top, panelWidth, panelHeight)
        tile.paint(context, left + 11, top + 9, mouseX, mouseY)
        val summary = Text.translatable("$MOD_ID.gui.table.room_summary", mahjongTable.mode.toText(),
            players.count { it.isNotEmpty() })
        MahjongTableUi.text(context, textRenderer, title, left + 34, top + 10, panelWidth - 44, MahjongTableUi.GOLD)
        MahjongTableUi.text(context, textRenderer, seatError ?: summary, left + 34, top + 23, panelWidth - 44,
            if (seatError == null) MahjongTableUi.MUTED else MahjongTableUi.RED)
        for (seat in players.indices) drawSeat(context, seat)
        if (!host) {
            val status = Text.translatable("$MOD_ID.gui.table.${if (allReady) "waiting_start" else "waiting_ready"}")
            MahjongTableUi.text(context, textRenderer, status, railX + 3, rowTop(0) + 7, railWidth - 6, MahjongTableUi.MUTED)
        }
    }

    private fun drawSeat(context: DrawContext, seat: Int) {
        val x = left + 10
        val y = rowTop(seat)
        val occupied = players[seat].isNotEmpty()
        val canKick = host && occupied && seat > 0
        val avatarWidth = if (occupied && !mahjongTable.bots[seat] && seatWidth >= 125 && rowHeight >= 24) 20 else 0
        val nameWidth = seatWidth - 34 - avatarWidth - if (canKick) 44 else 0
        context.fill(x, y, x + seatWidth, y + rowHeight - 3, MahjongTableUi.CARD)
        if (seat == mySeat) context.fill(x, y, x + 2, y + rowHeight - 3, MahjongTableUi.JADE)
        val index = preview?.order?.indexOf(seat)
        val wind = if (occupied && index != null) Wind.entries[index].toText() else Text.literal("–")
        MahjongTableUi.text(context, textRenderer, wind, x + 7, y + (rowHeight - 11) / 2, 18, MahjongTableUi.GOLD)

        if (avatarWidth > 0) {
            face(context, players[seat], null, x + 27, y + (rowHeight - 19) / 2)
        }
        val name = when {
            !occupied -> Text.translatable("$MOD_ID.game.empty")
            mahjongTable.bots[seat] -> Text.literal(mahjongTable.playerEntityNames[seat]).append(" · ").append(Text.translatable("entity.$MOD_ID.mahjong_bot"))
            else -> Text.literal(mahjongTable.playerEntityNames[seat])
        }
        val status = when {
            !occupied -> null
            seat == 0 -> Text.translatable("$MOD_ID.game.host")
            mahjongTable.ready[seat] -> buttonText("ready")
            else -> buttonText("not_ready")
        }
        val twoLines = status != null && rowHeight >= 24
        val singleLine = if (!twoLines && status != null) name.copy().append(" · ").append(status) else name
        MahjongTableUi.text(context, textRenderer, singleLine, x + 29 + avatarWidth,
            y + if (twoLines) 3 else (rowHeight - 11) / 2, nameWidth, MahjongTableUi.TEXT)
        if (twoLines) {
            MahjongTableUi.text(context, textRenderer, status, x + 29 + avatarWidth, y + 13, nameWidth,
                if (seat == 0 || mahjongTable.ready[seat]) MahjongTableUi.JADE else MahjongTableUi.MUTED)
        }
    }

    private fun buttonText(key: String): Text = Text.translatable("$MOD_ID.gui.button.$key")
    private fun rowTop(seat: Int): Int = top + 34 + seat * rowHeight

    private fun request(behavior: MahjongTableBehavior, extra: String = "") {
        if (!mahjongTable.playing) sendPayloadToServer(MahjongTablePayload(behavior, mahjongTable.pos, extra))
    }
}
