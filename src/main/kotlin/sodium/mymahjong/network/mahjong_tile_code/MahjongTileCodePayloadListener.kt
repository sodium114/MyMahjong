package sodium.mymahjong.network.mahjong_tile_code

import sodium.mymahjong.entity.MahjongTileEntity
import sodium.mymahjong.entity.TilePosition
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile
import net.fabricmc.fabric.api.networking.v1.PlayerLookup
import sodium.mymahjong.network.ChannelType
import sodium.mymahjong.network.CustomPayloadListener
import sodium.mymahjong.network.sendPayloadToPlayer
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.network.RegistryByteBuf
import net.minecraft.network.codec.PacketCodec
import net.minecraft.network.packet.CustomPayload

object MahjongTileCodePayloadListener : CustomPayloadListener<MahjongTileCodePayload> {

    override val id: CustomPayload.Id<MahjongTileCodePayload> = MahjongTileCodePayload.ID

    override val codec: PacketCodec<RegistryByteBuf, MahjongTileCodePayload> = MahjongTileCodePayload.CODEC

    override val channelType: ChannelType = ChannelType.Both

    override fun onClientReceive(
        payload: MahjongTileCodePayload,
        context: ClientPlayNetworking.Context,
    ) {
        val (id, code) = payload
        val world = context.client().world ?: return

        val entity = world.getEntityById(id) as? MahjongTileEntity ?: return
        if (!entity.isSpawnedByGame || entity.inGameTilePosition == TilePosition.WALL) return
        if (code in MahjongTile.entries.indices) entity.code = code
    }

    override fun onServerReceive(
        payload: MahjongTileCodePayload,
        context: ServerPlayNetworking.Context,
    ) {
        val (id, _) = payload
        val player = context.player()
        val entity = player.serverWorld.getEntityById(id) as? MahjongTileEntity ?: return
        if (!entity.isSpawnedByGame || player !in PlayerLookup.tracking(entity)) return
        sendPayloadToPlayer(player, MahjongTileCodePayload(id, entity.getCodeForPlayer(player)))
    }
}
