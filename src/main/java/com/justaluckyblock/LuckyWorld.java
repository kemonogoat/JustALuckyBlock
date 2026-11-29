package com.justaluckyblock;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Tipo de mundo "Lucky Islands": vacío, con el lobby de carreras en (0, 100, 0). Los carriles se generan desde el lobby. */
public final class LuckyWorld {
    public static final ResourceKey<Biome> BIOME = ResourceKey.create(Registries.BIOME, JustALuckyBlock.id("lucky_islands"));

    @SubscribeEvent
    public void onCreateSpawn(LevelEvent.CreateSpawnPosition e) {
        if (!(e.getLevel() instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD) return;
        if (!(l.getChunkSource().getGenerator() instanceof FlatLevelSource f) || !f.settings().getBiome().is(BIOME)) return;
        LuckyLobby.build(l);
        e.setCanceled(true);
        JustALuckyBlock.LOG.info("Lucky Islands: lobby creado");
    }
}
