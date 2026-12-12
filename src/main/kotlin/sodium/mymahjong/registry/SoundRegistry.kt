package sodium.mymahjong.registry

import sodium.mymahjong.id
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile
import net.minecraft.registry.Registries
import net.minecraft.registry.Registry
import net.minecraft.sound.SoundEvent

object SoundRegistry {

    val chii = SoundEvent.of(id("chii"))
    val pon = SoundEvent.of(id("pon"))
    val kan = SoundEvent.of(id("kan"))
    val riichi = SoundEvent.of(id("riichi"))
    val ron = SoundEvent.of(id("ron"))
    val tsumo = SoundEvent.of(id("tsumo"))
    val robKan = SoundEvent.of(id("rob_kan"))
    private val discardVoices = MahjongTile.entries.filter { it != MahjongTile.UNKNOWN }.associateWith {
        SoundEvent.of(id("discard.${it.name.lowercase()}"))
    }

    fun discardVoice(tile: MahjongTile): SoundEvent? = discardVoices[tile]


    fun register() {
        Registry.register(Registries.SOUND_EVENT, id("chii"), chii)
        Registry.register(Registries.SOUND_EVENT, id("pon"), pon)
        Registry.register(Registries.SOUND_EVENT, id("kan"), kan)
        Registry.register(Registries.SOUND_EVENT, id("riichi"), riichi)
        Registry.register(Registries.SOUND_EVENT, id("ron"), ron)
        Registry.register(Registries.SOUND_EVENT, id("tsumo"), tsumo)
        Registry.register(Registries.SOUND_EVENT, id("rob_kan"), robKan)
        discardVoices.forEach { (tile, sound) ->
            Registry.register(Registries.SOUND_EVENT, id("discard.${tile.name.lowercase()}"), sound)
        }
    }

}