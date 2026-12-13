package sodium.mymahjong

import sodium.mymahjong.command.MahjongCommand
import sodium.mymahjong.event.onPlayerChangedWorld
import sodium.mymahjong.event.onPlayerDisconnect
import sodium.mymahjong.network.mahjong_game.MahjongGamePayloadListener
import sodium.mymahjong.network.mahjong_table.MahjongTablePayloadListener
import sodium.mymahjong.network.mahjong_tile_code.MahjongTileCodePayloadListener
import sodium.mymahjong.network.sichuan_game.SichuanGamePayloadListener
import sodium.mymahjong.registry.*
import sodium.mymahjong.scheduler.server.ServerScheduler
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.util.Identifier
import org.apache.logging.log4j.LogManager
import org.apache.logging.log4j.Logger

const val MOD_ID = "mymahjong"
val logger: Logger = LogManager.getLogger()  //取得 logger

fun id(path: String): Identifier = Identifier(MOD_ID, path)

object MyMahjong : ModInitializer {

    override fun onInitialize() {
        // Registry
        ItemRegistry.register()
        EntityTypeRegistry.register()
        BlockRegistry.register()
        BlockEntityTypeRegistry.register()
        SoundRegistry.register()

        // Event
        ServerTickEvents.END_SERVER_TICK.register(ServerScheduler::tick)
        ServerLifecycleEvents.SERVER_STOPPING.register(ServerScheduler::onStopping)
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register(::onPlayerChangedWorld)
        ServerPlayConnectionEvents.JOIN.register { handler, _, _ -> sodium.mymahjong.event.onPlayerReconnect(handler.player) }
        ServerPlayConnectionEvents.DISCONNECT.register { handler, _ -> onPlayerDisconnect(handler.player) }

        // Packet
        sodium.mymahjong.network.VoiceChannel.registerCommon()
        MahjongTablePayloadListener.registerCommon()
        MahjongGamePayloadListener.registerCommon()
        MahjongTileCodePayloadListener.registerCommon()
        SichuanGamePayloadListener.registerCommon()

        MahjongTablePayloadListener.registerServer()
        MahjongGamePayloadListener.registerServer()
        MahjongTileCodePayloadListener.registerServer()
        SichuanGamePayloadListener.registerServer()

        // 聊天欄指令：GUI 滑鼠點擊目前有未解決的問題，指令是不依賴 GUI 的備用入口
        MahjongCommand.register()
    }
}