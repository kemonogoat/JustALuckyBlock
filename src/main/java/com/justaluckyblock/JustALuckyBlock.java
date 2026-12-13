package com.justaluckyblock;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(JustALuckyBlock.ID)
public final class JustALuckyBlock {
    public static final String ID = "justaluckyblock";
    public static final Logger LOG = LoggerFactory.getLogger("Just a Lucky Block");

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);

    /** Se rompe a la velocidad del cristal (0,3) con la mano; no suelta nada: al romperlo pasa algo. */
    public static final DeferredBlock<LuckyBlock> LUCKY_BLOCK = BLOCKS.register("lucky_block",
            () -> new LuckyBlock(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(0.3f).sound(SoundType.STONE)));
    public static final DeferredHolder<Item, BlockItem> LUCKY_ITEM = ITEMS.registerSimpleBlockItem(LUCKY_BLOCK);

    /** Bloques flecha de los 16 colores: brillan (luz 15, caras a plena luz, valen con shaders) y la flecha avanza animada. */
    public static final java.util.List<DeferredHolder<Item, BlockItem>> ARROWS = new java.util.ArrayList<>();
    static {
        for (net.minecraft.world.item.DyeColor c : net.minecraft.world.item.DyeColor.values()) {
            DeferredBlock<Block> b = BLOCKS.register("arrow_" + c.getName(), () -> new net.minecraft.world.level.block.GlazedTerracottaBlock(
                    BlockBehaviour.Properties.of().mapColor(c).strength(1.4f).sound(SoundType.STONE).lightLevel(s -> 15)
                            .emissiveRendering((s, l, q) -> true).hasPostProcess((s, l, q) -> true)));
            ARROWS.add(ITEMS.registerSimpleBlockItem(b));
        }
    }

    public JustALuckyBlock(IEventBus modBus, ModContainer container) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(LuckyNet::register);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS || e.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS)
                e.accept(LUCKY_ITEM.get());
            if (e.getTabKey() == CreativeModeTabs.COLORED_BLOCKS || e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS)
                for (var a : ARROWS) e.accept(a.get());
        });
        NeoForge.EVENT_BUS.register(new LuckyEvents.Hooks());
        NeoForge.EVENT_BUS.register(new LuckyWorld());
        if (FMLEnvironment.dist.isClient()) com.justaluckyblock.client.ClientHooks.init(container);
    }

    public static ResourceLocation id(String p) { return ResourceLocation.fromNamespaceAndPath(ID, p); }
}
