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

    /** ¿Es un mundo Lucky Islands? */
    public static boolean is(ServerLevel l) {
        return l.dimension() == Level.OVERWORLD && l.getChunkSource().getGenerator() instanceof FlatLevelSource f && f.settings().getBiome().is(BIOME);
    }

    /** La primera vez que alguien entra, aparece de pie sobre la magnetita del lobby (no en el techo de la cúpula). */
    @SubscribeEvent
    public void onLogin(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) || !is(p.server.overworld())) return;
        var tag = p.getPersistentData();
        if (tag.getBoolean("justaluckyblock_spawned")) return;
        tag.putBoolean("justaluckyblock_spawned", true);
        LuckyLobby.toSpawn(p);
    }

    /** Sin cama ni checkpoint, se reaparece en el lobby (sobre la magnetita). */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGH)
    public void onRespawn(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent e) {
        if (e.isEndConquered() || !(e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) || !is(p.server.overworld())) return;
        if (p.getRespawnPosition() == null && p.level().dimension() == Level.OVERWORLD) LuckyLobby.toSpawn(p);
    }

    @SubscribeEvent
    public void onCreateSpawn(LevelEvent.CreateSpawnPosition e) {
        if (!(e.getLevel() instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD) return;
        if (!(l.getChunkSource().getGenerator() instanceof FlatLevelSource f) || !f.settings().getBiome().is(BIOME)) return;
        LuckyLobby.build(l);
        LuckyArena.ensureRoom(l);   // la sala de preparación está ahí desde el principio
        e.setCanceled(true);
        JustALuckyBlock.LOG.info("Lucky Islands: lobby creado");
    }
}
