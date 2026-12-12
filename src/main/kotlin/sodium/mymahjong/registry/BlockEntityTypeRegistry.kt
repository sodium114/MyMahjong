package sodium.mymahjong.registry

import sodium.mymahjong.blockentity.MahjongTableBlockEntity
import sodium.mymahjong.id
import net.minecraft.block.entity.BlockEntityType
import net.minecraft.registry.Registries
import net.minecraft.registry.Registry

object BlockEntityTypeRegistry {

    val mahjongTable: BlockEntityType<MahjongTableBlockEntity> =
        BlockEntityType.Builder.create(
            ::MahjongTableBlockEntity,
            *BlockRegistry.mahjongTables.values.toTypedArray()
        ).build(null)

    fun register() {
        Registry.register(Registries.BLOCK_ENTITY_TYPE, id("mahjong_table"), mahjongTable)
    }

}