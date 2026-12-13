package sodium.mymahjong.registry

//名稱重複, 另寫為 RiichiMahjongTile

import sodium.mymahjong.MOD_ID
import sodium.mymahjong.game.mahjong.riichi.model.MahjongTile as RiichiMahjongTile
import sodium.mymahjong.game.mahjong.riichi.model.ScoringStick
import sodium.mymahjong.id
import sodium.mymahjong.item.Dice
import sodium.mymahjong.item.MahjongScoringStick
import sodium.mymahjong.item.MahjongTile
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup
import net.minecraft.component.DataComponentTypes
import net.minecraft.component.type.NbtComponent
import net.minecraft.item.BlockItem
import net.minecraft.item.Item
import net.minecraft.item.ItemStack
import net.minecraft.nbt.NbtCompound
import net.minecraft.registry.Registries
import net.minecraft.registry.Registry
import net.minecraft.registry.RegistryKey
import net.minecraft.registry.RegistryKeys
import net.minecraft.text.Text


//參考: https://fabricmc.net/wiki/tutorial:items_docs
object ItemRegistry {

    val dice: Dice = Dice(Item.Settings())
    val mahjongTile: MahjongTile = MahjongTile(
        Item.Settings().component(
            DataComponentTypes.CUSTOM_DATA,
            NbtComponent.of(NbtCompound().also { it.putInt("code", 0) })
        )
    )
    val mahjongScoringStick: MahjongScoringStick = MahjongScoringStick(
        Item.Settings().component(
            DataComponentTypes.CUSTOM_DATA,
            NbtComponent.of(NbtCompound().also { it.putInt("code", 0) })
        )
    )
    //考慮加入牌尺

    private val itemGroup = RegistryKey.of(RegistryKeys.ITEM_GROUP, id("group"))

    fun register() {
        // Items
        Registry.register(Registries.ITEM, id("dice"), dice)
        Registry.register(Registries.ITEM, id("mahjong_tile"), mahjongTile)
        Registry.register(Registries.ITEM, id("mahjong_scoring_stick"), mahjongScoringStick)

        // 麻將桌與麻將凳（各 8 種材質風格，凳子與桌子同款成套）
        val mahjongTableItems: Map<BlockRegistry.MaterialStyle, BlockItem> =
            BlockRegistry.mahjongTables.mapValues { (_, block) -> BlockItem(block, Item.Settings()) }
        mahjongTableItems.forEach { (style, item) ->
            Registry.register(Registries.ITEM, id(style.tablePath), item)
        }

        val mahjongStoolItems: Map<BlockRegistry.MaterialStyle, BlockItem> =
            BlockRegistry.mahjongStools.mapValues { (_, block) -> BlockItem(block, Item.Settings()) }
        mahjongStoolItems.forEach { (style, item) ->
            Registry.register(Registries.ITEM, id(style.stoolPath), item)
        }

        // ItemGroup
        // 列出全部牌面與點棒：原本只放單一物品，需右鍵循環切換外觀，創造模式除錯時不方便
        Registry.register(Registries.ITEM_GROUP, itemGroup, FabricItemGroup.builder()
            .displayName(Text.translatable("itemGroup.$MOD_ID.group"))
            .icon { mahjongTile.defaultStack }
            .entries { _, entries ->
                entries.add(dice)
                RiichiMahjongTile.entries.forEach { entries.add(withTileCode(it.code)) }
                ScoringStick.entries.forEach { entries.add(withScoringStickCode(it.code)) }
                mahjongTableItems.forEach { (style, item) ->
                    if (style != BlockRegistry.MaterialStyle.LEGACY_MODERN) entries.add(item)
                }
                mahjongStoolItems.values.forEach { entries.add(it) }
            }.build()
        )
    }

    /**
     * 以指定的牌面編號建立物品堆。
     *
     * 外觀由 NBT "code" 決定（對應物品模型裡的 predicate.code），
     * 名稱則由 [MahjongTile.getName] 依同一個 code 即時產生，
     * 兩者共用同一個來源，不會出現切換外觀後名稱沒跟著變的情況。
     * */
    fun withTileCode(code: Int): ItemStack = ItemStack(mahjongTile).also { stack ->
        stack.set(
            DataComponentTypes.CUSTOM_DATA,
            NbtComponent.of(NbtCompound().also { it.putInt("code", code) })
        )
    }

    /**
     * 以指定的點棒編號建立物品堆（0 = 100 點, 1 = 1000 點, 2 = 5000 點, 3 = 10000 點）。
     * */
    fun withScoringStickCode(code: Int): ItemStack = ItemStack(mahjongScoringStick).also { stack ->
        stack.set(
            DataComponentTypes.CUSTOM_DATA,
            NbtComponent.of(NbtCompound().also { it.putInt("code", code) })
        )
    }
}