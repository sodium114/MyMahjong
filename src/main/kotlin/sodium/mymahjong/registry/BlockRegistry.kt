package sodium.mymahjong.registry

import sodium.mymahjong.block.MahjongStool
import sodium.mymahjong.block.MahjongTable
import sodium.mymahjong.id
import net.minecraft.block.AbstractBlock
import net.minecraft.block.Blocks
import net.minecraft.block.piston.PistonBehavior
import net.minecraft.registry.Registries
import net.minecraft.registry.Registry
import net.minecraft.sound.BlockSoundGroup

object BlockRegistry {

    /**
     * 桌子與凳子共用的材質風格，列舉順序即創造模式物品欄的排列順序。
     *
     * 每種風格各持有獨立的方塊實例：
     * 桌子貼圖由 gen_table_styles.py 產生（原版方塊貼圖 + 同色系絨布，256x256）；
     * 凳子的木料則直接在模型裡引用原版方塊貼圖，所以與同款桌子必然一致，
     * 也不需要多出 8 份重複的木紋檔。
     * 兩者都不使用 tintindex / ColorProvider，方塊模型與物品圖示直接顯示正確外觀。
     * */
    enum class MaterialStyle(val id: String) {
        QUARTZ("quartz"),
        SMOOTH_STONE("smooth_stone"),
        DEEPSLATE("deepslate"),
        OAK("oak"),
        SPRUCE("spruce"),
        DARK_OAK("dark_oak"),
        CHERRY("cherry"),
        BIRCH("birch"),
        LEGACY_MODERN("modern"); // 0.5.2 save compatibility only

        /** 桌子的登錄 ID 路徑，例如 mahjong_table_dark_oak */
        val tablePath: String get() = "mahjong_table_$id"

        /** 凳子的登錄 ID 路徑，例如 mahjong_stool_dark_oak */
        val stoolPath: String get() = "mahjong_stool_$id"
    }

    /**
     * 每種風格各持有一個桌子實例。
     *
     * 桌子是由 18 格方塊組成的多方塊結構（見 [MahjongTable.peripheryPos]），
     * [MahjongTable.onBreak] 以 `blockState.block != this` 判斷是否屬於同一張桌子，
     * 因此不同風格的桌子不會互相干擾。
     * */
    val mahjongTables: Map<MaterialStyle, MahjongTable> =
        MaterialStyle.entries.associateWith { createMahjongTable() }

    /** 每種風格各持有一個凳子實例，與同款桌子配套 */
    val mahjongStools: Map<MaterialStyle, MahjongStool> =
        MaterialStyle.entries.filterNot { it == MaterialStyle.LEGACY_MODERN }.associateWith { createMahjongStool() }

    private fun createMahjongTable(): MahjongTable = MahjongTable(
        AbstractBlock.Settings.copy(Blocks.OAK_WOOD)
            .pistonBehavior(PistonBehavior.IGNORE)
            .nonOpaque()
            .strength(0.7f)
            .sounds(BlockSoundGroup.WOOL)
    )

    private fun createMahjongStool(): MahjongStool = MahjongStool(
        AbstractBlock.Settings.copy(Blocks.OAK_WOOD)
            .pistonBehavior(PistonBehavior.DESTROY)
            .nonOpaque()
            .strength(0.3f)
            .sounds(BlockSoundGroup.WOOL)
    )

    fun register() {
        mahjongTables.forEach { (style, block) ->
            Registry.register(Registries.BLOCK, id(style.tablePath), block)
        }
        mahjongStools.forEach { (style, block) ->
            Registry.register(Registries.BLOCK, id(style.stoolPath), block)
        }
    }
}