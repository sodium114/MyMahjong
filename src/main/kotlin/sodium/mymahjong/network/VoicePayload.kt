package sodium.mymahjong.network

import net.fabricmc.api.EnvType
import net.fabricmc.api.Environment
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.minecraft.network.RegistryByteBuf
import net.minecraft.network.codec.PacketCodec
import net.minecraft.network.packet.CustomPayload
import net.minecraft.server.world.ServerWorld
import net.minecraft.sound.SoundEvent

data class VoicePayload(val key: String, val x: Double, val y: Double, val z: Double) : CustomPayload {
    override fun getId() = VoiceChannel.id
    constructor(buf: RegistryByteBuf) : this(buf.readString(64), buf.readDouble(), buf.readDouble(), buf.readDouble())
    fun write(buf: RegistryByteBuf) {
        buf.writeString(key, 64)
        buf.writeDouble(x)
        buf.writeDouble(y)
        buf.writeDouble(z)
    }
}

object VoiceChannel : CustomPayloadListener<VoicePayload> {
    override val id = CustomPayload.Id<VoicePayload>(sodium.mymahjong.id("voice"))
    override val codec: PacketCodec<RegistryByteBuf, VoicePayload> = PacketCodec.of(VoicePayload::write, ::VoicePayload)
    override val channelType = ChannelType.S2C

    fun play(world: ServerWorld, event: SoundEvent, x: Double, y: Double, z: Double) {
        val packet = VoicePayload(event.id.path, x, y, z)
        world.server.execute {
            world.players.filter { it.squaredDistanceTo(x,y,z) <= 256.0 }.forEach { sendPayloadToPlayer(it, packet) }
        }
    }

    @Environment(EnvType.CLIENT)
    override fun onClientReceive(payload: VoicePayload, context: ClientPlayNetworking.Context) {
        context.client().execute { sodium.mymahjong.client.VoicePlayer.play(payload) }
    }
}
