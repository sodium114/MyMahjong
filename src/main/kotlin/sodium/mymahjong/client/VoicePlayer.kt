package sodium.mymahjong.client

import net.minecraft.client.MinecraftClient
import net.minecraft.client.sound.PositionedSoundInstance
import net.minecraft.sound.SoundCategory
import net.minecraft.sound.SoundEvent
import net.minecraft.util.math.random.Random
import sodium.mymahjong.MyMahjongClient
import sodium.mymahjong.id
import sodium.mymahjong.network.VoicePayload

object VoicePlayer {
    fun play(packet: VoicePayload) {
        val config = MyMahjongClient.config
        val volume = if (packet.key.startsWith("discard.")) config.discardVolume else config.callVolume
        sound(packet.key, config.mandarinVoice, volume, packet)
    }

    fun sound(key: String, mandarin: Boolean, volume: Int, source: VoicePayload? = null) {
        if (volume <= 0 || !key.matches(Regex("[a-z0-9_.]+"))) return
        val event = SoundEvent.of(id(if (mandarin) "mandarin.$key" else key))
        val level = volume.coerceAtMost(100) / 100f
        val sound = if (source == null) PositionedSoundInstance.master(event, 1f, level)
            else PositionedSoundInstance(event, SoundCategory.MASTER, level, 1f, Random.create(),
                source.x, source.y, source.z)
        MinecraftClient.getInstance().soundManager.play(sound)
    }
}
