package sodium.mymahjong.network.sichuan_game

import sodium.mymahjong.game.GameManager
import sodium.mymahjong.game.mahjong.sichuan.SichuanMahjongGame
import sodium.mymahjong.network.ChannelType
import sodium.mymahjong.network.CustomPayloadListener
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.api.EnvType
import net.fabricmc.api.Environment
import sodium.mymahjong.MyMahjongClient
import sodium.mymahjong.client.gui.screen.SichuanMeldScreen
import sodium.mymahjong.client.gui.screen.SichuanVoidScreen
import sodium.mymahjong.client.gui.screen.ScoreSettlementScreen
import net.minecraft.network.RegistryByteBuf
import net.minecraft.network.codec.PacketCodec
import net.minecraft.network.packet.CustomPayload
import net.minecraft.server.world.ServerWorld

/**
 * 四川麻將對局的數據包處理。
 * */
object SichuanGamePayloadListener : CustomPayloadListener<SichuanGamePayload> {

    override val id: CustomPayload.Id<SichuanGamePayload> = SichuanGamePayload.ID

    override val codec: PacketCodec<RegistryByteBuf, SichuanGamePayload> = SichuanGamePayload.CODEC

    override val channelType: ChannelType = ChannelType.Both

    @Environment(EnvType.CLIENT)
    override fun onClientReceive(payload: SichuanGamePayload, context: ClientPlayNetworking.Context) {
        if (payload.behavior != SichuanGameBehavior.SYNC_VIEW) return
        val client = context.client()
        val world = client.world ?: return
        val view = SichuanView.fromJsonString(payload.extraData)
        client.execute {
            if (client.world !== world) return@execute
            MyMahjongClient.updateSichuanCountdown(world, view)
            view.settlement?.let { result ->
                client.setScreen(ScoreSettlementScreen(result))
                return@execute
            }
            val choosing = client.currentScreen as? SichuanVoidScreen
            if (view.await == SichuanAwait.VOID && view.deadlineMs > 0) {
                if (choosing?.tablePos != payload.pos || choosing.token != view.meldToken)
                    client.setScreen(SichuanVoidScreen(payload.pos, view.meldToken, view))
                return@execute
            }
            if (choosing?.tablePos == payload.pos) client.setScreen(null)
            val current = client.currentScreen as? SichuanMeldScreen
            if ((view.await == SichuanAwait.MELD || view.await == SichuanAwait.TSUMO || view.await == SichuanAwait.RON) && view.meldChoices.isNotEmpty() && view.deadlineMs > 0) {
                if (current?.matches(payload.pos, view.meldToken) != true) {
                    client.setScreen(SichuanMeldScreen(payload.pos, view.meldToken, view.meldChoices, view.deadlineMs, view.await, view.choiceTiles))
                }
            } else if (current?.tablePos == payload.pos) {
                client.setScreen(null)
            }
        }
    }

    override fun onServerReceive(
        payload: SichuanGamePayload,
        context: ServerPlayNetworking.Context,
    ) {
        val (behavior, pos, extraData) = payload
        val player = context.player()
        val world = player.world as ServerWorld? ?: return
        val game = GameManager.getAnyGame(world, pos) as? SichuanMahjongGame ?: return
        // 這個玩家坐哪個位置
        val seatIndex = game.seat.indexOfFirst { it.entity == player }
        if (seatIndex < 0) return

        when (behavior) {
            SichuanGameBehavior.MELD_CHOICE -> {
                val token = extraData.substringBefore(':').toLongOrNull() ?: return
                val choice = extraData.substringAfter(':', "")
                game.submitMeldChoice(player, token, choice)
            }
            SichuanGameBehavior.EXCHANGE ->
                game.submitAction(seatIndex, SichuanAwait.EXCHANGE, extraData)
            SichuanGameBehavior.VOID -> {
                val token = extraData.substringBefore(':').toLongOrNull() ?: return
                if (game.awaitingOf(seatIndex) == SichuanAwait.VOID)
                    game.submitChatAction(player, token, extraData.substringAfter(':', ""))
            }
            SichuanGameBehavior.DISCARD ->
                game.submitAction(seatIndex, SichuanAwait.DISCARD, extraData)
            SichuanGameBehavior.TSUMO ->
                game.submitAction(seatIndex, SichuanAwait.TSUMO, "1")
            SichuanGameBehavior.PASS ->
                // 明確放棄：自摸詢問時回 "0"（不和），其他階段回空字串
                game.submitAction(
                    seatIndex,
                    game.awaitingOf(seatIndex),
                    if (game.awaitingOf(seatIndex) == SichuanAwait.TSUMO) "0" else ""
                )
            else -> {}
        }
    }
}