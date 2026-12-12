package sodium.mymahjong.command

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.context.CommandContext
import sodium.mymahjong.MOD_ID
import sodium.mymahjong.blockentity.MahjongTableBlockEntity
import sodium.mymahjong.game.GameMode
import sodium.mymahjong.game.TableGames
import sodium.mymahjong.game.GameManager
import sodium.mymahjong.game.GameStatus
import sodium.mymahjong.game.mahjong.sichuan.SichuanMahjongGame
import sodium.mymahjong.game.mahjong.sichuan.SichuanScenario
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.minecraft.server.command.CommandManager.literal
import net.minecraft.server.command.ServerCommandSource
import net.minecraft.server.network.ServerPlayerEntity
import net.minecraft.text.Text
import net.minecraft.util.Formatting
import net.minecraft.util.math.BlockPos

/**
 * 麻將桌的聊天欄指令。
 *
 * **為什麼要有這個**：GUI 目前有個未解決的問題——在這個環境裡 LibGui 的滑鼠點擊
 * 到不了控件（按鈕只會被鍵盤激活鍵觸發，而且一次引爆整排按鈕）。實測日誌證明
 * 玩家點按鈕時回呼根本沒執行，所以按了沒反應。
 *
 * 指令走 Brigadier，與 GUI 輸入完全無關，所以不受這個問題影響。
 * GUI 修好之後這裡依然有用（伺服器端 / 腳本 / 遠端操作）。
 *
 * 用法（對著要操作的麻將桌，或站在它附近 8 格內）：
 *   /mymahjong mode riichi      切換成直立麻將
 *   /mymahjong mode sichuan     切換成四川麻將
 *   /mymahjong solo             單人測試：自動加入、補齊機器人、準備、開始
 *   /mymahjong join             加入牌局
 *   /mymahjong start            開始（需要四位已準備）
 */
object MahjongCommand {

    private const val SEARCH_RADIUS = 8

    fun register() {
        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ -> register(dispatcher) }
    }

    private fun register(dispatcher: CommandDispatcher<ServerCommandSource>) {
        dispatcher.register(
            literal("mymahjong")
                .executes { ctx -> help(ctx) }
                .then(
                    literal("mode")
                        .then(literal("riichi").executes { ctx -> setMode(ctx, GameMode.RIICHI) })
                        .then(literal("sichuan").executes { ctx -> setMode(ctx, GameMode.SICHUAN) })
                )
                .then(literal("debug").executes { ctx ->
                    val player = ctx.source.player ?: return@executes 0
                    val game = sodium.mymahjong.game.GameManager
                        .getGame<sodium.mymahjong.game.mahjong.sichuan.SichuanMahjongGame>(player)
                    if (game == null) {
                        ctx.source.sendError(Text.literal("请先加入四川麻将桌。"))
                        return@executes 0
                    }
                    game.toggleDebug(player)
                    1
                })
                .then(literal("action").then(
                    net.minecraft.server.command.CommandManager.argument("token", com.mojang.brigadier.arguments.LongArgumentType.longArg())
                        .then(net.minecraft.server.command.CommandManager.argument("data", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                            .executes { ctx ->
                                val player = ctx.source.player
                                val game = player?.let {
                                    sodium.mymahjong.game.GameManager.getGame<sodium.mymahjong.game.mahjong.sichuan.SichuanMahjongGame>(it)
                                }
                                val ok = player != null && game?.submitChatAction(player,
                                    com.mojang.brigadier.arguments.LongArgumentType.getLong(ctx, "token"),
                                    com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "data")) == true
                                if (!ok) ctx.source.sendError(Text.literal("此操作已过期，或不符合当前规则。"))
                                if (ok) 1 else 0
                            })
                ))
                .then(literal("scenario").apply {
                    SichuanScenario.entries.forEach { scenario ->
                        then(literal(scenario.id).executes { ctx -> startScenario(ctx, scenario) })
                    }
                })
                .then(literal("solo").executes { ctx -> solo(ctx) })
                .then(literal("join").executes { ctx -> join(ctx) })
                .then(literal("start").executes { ctx -> start(ctx) })
        )
    }

    private fun startScenario(ctx: CommandContext<ServerCommandSource>, scenario: SichuanScenario): Int {
        val player = ctx.source.player ?: return 0
        val game = GameManager.getGame<SichuanMahjongGame>(player)
        if (game == null || game.status != GameStatus.WAITING || !game.isHost(player) || !TableGames.allReady(game)) {
            ctx.source.sendError(Text.literal("测试局需要四川麻将房主发起，且四个座位均已准备。"))
            return 0
        }
        game.startScenario(scenario)
        return 1
    }

    /**
     * 找出玩家附近（或腳下）的麻將桌。找不到就回傳 null。
     * */
    private fun findTable(player: ServerPlayerEntity): MahjongTableBlockEntity? {
        val world = player.serverWorld
        val origin = player.blockPos
        for (dx in -SEARCH_RADIUS..SEARCH_RADIUS) {
            for (dy in -4..4) {
                for (dz in -SEARCH_RADIUS..SEARCH_RADIUS) {
                    val pos = origin.add(dx, dy, dz)
                    val be = world.getBlockEntity(pos)
                    if (be is MahjongTableBlockEntity) return be
                }
            }
        }
        return null
    }

    private fun reply(source: ServerCommandSource, text: Text, error: Boolean = false) {
        source.sendFeedback({ text }, false)
        if (error) source.sendError(text)
    }

    private fun playerOf(ctx: CommandContext<ServerCommandSource>): ServerPlayerEntity? =
        ctx.source.player

    private fun help(ctx: CommandContext<ServerCommandSource>): Int {
        val source = ctx.source
        reply(source, Text.literal("/mymahjong mode <riichi|sichuan>  切換對局模式").formatted(Formatting.YELLOW))
        reply(source, Text.literal("/mymahjong solo                  單人測試（自動補齊機器人並開始）").formatted(Formatting.YELLOW))
        reply(source, Text.literal("/mymahjong join | start          加入 / 開始").formatted(Formatting.YELLOW))
        return 1
    }

    private fun setMode(ctx: CommandContext<ServerCommandSource>, mode: GameMode): Int {
        val player = playerOf(ctx) ?: run { reply(ctx.source, Text.literal("只有玩家能使用。"), true); return 0 }
        val table = findTable(player) ?: run {
            reply(ctx.source, Text.literal("附近 8 格內找不到麻將桌，請站到桌子旁邊。"), true); return 0
        }
        if (!TableGames.select(table, mode, player)) {
            reply(ctx.source, Text.literal("牌局進行中，無法切換模式。"), true); return 0
        }
        reply(ctx.source, Text.translatable("$MOD_ID.game.message.mode_changed", mode.toText()).formatted(Formatting.GREEN))
        return 1
    }

    private fun solo(ctx: CommandContext<ServerCommandSource>): Int {
        val player = playerOf(ctx) ?: run { reply(ctx.source, Text.literal("只有玩家能使用。"), true); return 0 }
        val table = findTable(player) ?: run {
            reply(ctx.source, Text.literal("附近 8 格內找不到麻將桌，請站到桌子旁邊。"), true); return 0
        }
        val game = TableGames.ensure(table)
        if (game.status != sodium.mymahjong.game.GameStatus.WAITING) {
            reply(ctx.source, Text.literal("牌局正在進行中。"), true); return 0
        }
        if (game.players.isEmpty()) game.join(player)
        if (!game.isHost(player)) {
            reply(ctx.source, Text.literal("你不在這張桌子的名單上（請先 /mymahjong join）。"), true); return 0
        }
        while (game.players.size < 4) TableGames.addBot(game)
        TableGames.ready(game, player, true)
        TableGames.sync(table, game)
        if (TableGames.allReady(game)) {
            reply(ctx.source, Text.translatable("$MOD_ID.game.sichuan.message.void_chosen").formatted(Formatting.GREEN))
            game.start()
        } else {
            reply(ctx.source, Text.literal("已補齊四人，準備狀態：${game.players.size} 人。"), false)
        }
        return 1
    }

    private fun join(ctx: CommandContext<ServerCommandSource>): Int {
        val player = playerOf(ctx) ?: return 0
        val table = findTable(player) ?: run {
            reply(ctx.source, Text.literal("附近 8 格內找不到麻將桌。"), true); return 0
        }
        val game = TableGames.ensure(table)
        game.join(player)
        TableGames.sync(table, game)
        reply(ctx.source, Text.literal("已加入牌局。").formatted(Formatting.GREEN))
        return 1
    }

    private fun start(ctx: CommandContext<ServerCommandSource>): Int {
        val player = playerOf(ctx) ?: return 0
        val table = findTable(player) ?: run {
            reply(ctx.source, Text.literal("附近 8 格內找不到麻將桌。"), true); return 0
        }
        val game = TableGames.ensure(table)
        if (!game.isHost(player)) {
            reply(ctx.source, Text.literal("只有房主能開始。"), true); return 0
        }
        if (!TableGames.allReady(game)) {
            reply(ctx.source, Text.literal("需要四位都已準備（可用 /mymahjong solo 自動補齊）。"), true); return 0
        }
        game.start()
        return 1
    }
}