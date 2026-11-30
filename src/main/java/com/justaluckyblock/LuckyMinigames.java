package com.justaluckyblock;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.Vec3;

/**
 * Minijuegos sacados de mapas de dominio público (plantillas en data/justaluckyblock/structure/parkour y dropper,
 * datos en minigames.json; ver tools/maps_extract.py):
 * - Habitación de parkour (de "100 Rooms Parkour"): te lleva a una habitación al azar, lejos del circuito; al salir de
 *   ella (por la salida), vuelves donde estabas.
 * - Dropper (de "The Furious Dropper 2" y "Just The Beginning"): arriba de un nivel al azar; si te golpeas, vuelves arriba
 *   sin daño; al caer en el agua (o en algo seguro) del fondo, vuelves donde estabas.
 * Mientras dura no se pueden poner ni romper bloques, y ningún daño cuenta (te devuelve al inicio del minijuego).
 */
final class LuckyMinigames {
    private LuckyMinigames() {}

    private static final Random R = new Random();
    private record Room(String id, int[] start, List<int[]> seal) {}
    private record Drop(String id, int[] start, int[] size, int bottom) {}
    private static final List<Room> ROOMS = new ArrayList<>();
    private static final List<Drop> DROPS = new ArrayList<>();
    private static boolean loaded;

    private record Run(boolean dropper, int idx, BlockPos origin, Vec3 start, ResourceKey<Level> backDim, Vec3 back, float yaw, float pitch,
                       long until, int bottom) {}
    private static final Map<UUID, Run> RUNS = new HashMap<>();
    private static long ticks;

    private static void load(MinecraftServer server) {
        if (loaded) return;
        loaded = true;
        try {
            var res = server.getResourceManager().getResource(JustALuckyBlock.id("minigames.json"));
            if (res.isEmpty()) return;
            JsonObject o;
            try (var r = new InputStreamReader(res.get().open(), StandardCharsets.UTF_8)) { o = JsonParser.parseReader(r).getAsJsonObject(); }
            for (var e : o.getAsJsonArray("parkour")) {
                JsonObject p = e.getAsJsonObject();
                List<int[]> seal = new ArrayList<>();
                for (var s : p.getAsJsonArray("seal")) seal.add(ints(s.getAsJsonArray()));
                ROOMS.add(new Room(p.get("id").getAsString(), ints(p.getAsJsonArray("start")), seal));
            }
            for (var e : o.getAsJsonArray("dropper")) {
                JsonObject p = e.getAsJsonObject();
                DROPS.add(new Drop(p.get("id").getAsString(), ints(p.getAsJsonArray("start")), ints(p.getAsJsonArray("size")), p.get("bottom").getAsInt()));
            }
            JustALuckyBlock.LOG.info("Minijuegos: {} habitaciones de parkour, {} droppers", ROOMS.size(), DROPS.size());
        } catch (Exception ex) {
            JustALuckyBlock.LOG.warn("No se pudieron leer los minijuegos: {}", ex.toString());
        }
    }

    private static int[] ints(JsonArray a) {
        int[] r = new int[a.size()];
        for (int i = 0; i < r.length; i++) r[i] = a.get(i).getAsInt();
        return r;
    }

    static boolean busy(ServerPlayer p) { return RUNS.containsKey(p.getUUID()); }

    static boolean locked(net.minecraft.world.entity.player.Player p) { return RUNS.containsKey(p.getUUID()); }

    // ---------- empezar ----------
    static boolean parkour(ServerLevel l, ServerPlayer pl) {
        load(l.getServer());
        if (ROOMS.isEmpty() || busy(pl)) return false;
        int i = R.nextInt(ROOMS.size());
        Room room = ROOMS.get(i);
        var tpl = l.getStructureManager().get(JustALuckyBlock.id("parkour/" + room.id()));
        if (tpl.isEmpty()) return false;
        BlockPos o = new BlockPos(-9000 + (i % 10) * 24, 100, -9000 + (i / 10) * 24);
        tpl.get().placeInWorld(l, o, o, new StructurePlaceSettings(), l.random, 2);
        BlockState barrier = Blocks.BARRIER.defaultBlockState(), glass = Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
        for (int x = -4; x <= 15; x++)
            for (int z = -4; z <= 15; z++) {
                boolean inside = x >= 0 && x <= 11 && z >= 0 && z <= 11;
                if (!inside) l.setBlock(o.offset(x, 0, z), glass, 2);   // plataforma alrededor: la salida (por donde sea) cae ahí
                if (x >= 0 && x <= 11 && z >= 0 && z <= 11) l.setBlock(o.offset(x, 15, z), barrier, 2);   // techo invisible
            }
        for (int[] s : room.seal()) l.setBlock(o.offset(s[0], s[1], s[2]), barrier, 2);   // la puerta de entrada, cerrada
        Vec3 st = Vec3.atBottomCenterOf(o.offset(room.start()[0], room.start()[1], room.start()[2]));
        begin(pl, new Run(false, i, o, st, pl.level().dimension(), pl.position(), pl.getYRot(), pl.getXRot(), ticks + 20 * 60 * 4, 0), l);
        title(pl, Component.literal("PARKOUR").withColor(0x55FF55), Component.translatable("msg.justaluckyblock.parkour_sub", i + 1));
        return true;
    }

    static boolean dropper(ServerLevel l, ServerPlayer pl) {
        load(l.getServer());
        if (DROPS.isEmpty() || busy(pl)) return false;
        int i = R.nextInt(DROPS.size());
        Drop d = DROPS.get(i);
        var tpl = l.getStructureManager().get(JustALuckyBlock.id("dropper/" + d.id()));
        if (tpl.isEmpty()) return false;
        BlockPos o = new BlockPos(-12000 + i * 100, -60, -12000);
        BlockPos below = o.offset(d.start()[0], d.start()[1] - 1, d.start()[2]);
        if (l.getBlockState(below).isAir()) tpl.get().placeInWorld(l, o, o, new StructurePlaceSettings(), l.random, 2);   // solo la primera vez
        if (l.getBlockState(below).isAir()) l.setBlock(below, Blocks.GLASS.defaultBlockState(), 2);
        Vec3 st = Vec3.atBottomCenterOf(o.offset(d.start()[0], d.start()[1], d.start()[2]));
        begin(pl, new Run(true, i, o, st, pl.level().dimension(), pl.position(), pl.getYRot(), pl.getXRot(), ticks + 20 * 60 * 4, d.bottom()), l);
        pl.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 20 * 60 * 4, 0, false, false));
        title(pl, Component.literal("DROPPER").withColor(0x55FFFF), Component.translatable("msg.justaluckyblock.dropper_sub"));
        return true;
    }

    private static void begin(ServerPlayer pl, Run run, ServerLevel l) {
        RUNS.put(pl.getUUID(), run);
        pl.stopRiding();
        pl.teleportTo(l, run.start().x, run.start().y, run.start().z, pl.getYRot(), 0f);
        pl.fallDistance = 0;
        pl.setDeltaMovement(Vec3.ZERO);
        l.playSound(null, BlockPos.containing(run.start()), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1f, 1f);
    }

    private static void toStart(ServerPlayer pl, Run run) {
        pl.teleportTo(run.start().x, run.start().y, run.start().z);
        pl.fallDistance = 0;
        pl.setDeltaMovement(Vec3.ZERO);
        pl.playNotifySound(SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.MASTER, 1f, 0.6f);
    }

    private static void end(ServerPlayer pl, Run run, boolean won) {
        RUNS.remove(pl.getUUID());
        ServerLevel back = pl.server.getLevel(run.backDim());
        if (back == null) back = pl.server.overworld();
        pl.teleportTo(back, run.back().x, run.back().y, run.back().z, run.yaw(), run.pitch());
        pl.fallDistance = 0;
        pl.setDeltaMovement(Vec3.ZERO);
        if (run.dropper()) pl.removeEffect(MobEffects.NIGHT_VISION);
        if (won) {
            title(pl, Component.translatable("msg.justaluckyblock.minigame_won").withColor(0xFFD700), Component.empty());
            pl.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.MASTER, 1f, 1.2f);
            if (!pl.getInventory().add(new ItemStack(JustALuckyBlock.LUCKY_BLOCK.get())))
                pl.drop(new ItemStack(JustALuckyBlock.LUCKY_BLOCK.get()), false);
        } else title(pl, Component.translatable("msg.justaluckyblock.minigame_timeout").withColor(0xFF5555), Component.empty());
    }

    private static void title(ServerPlayer p, Component t, Component sub) {
        p.connection.send(new ClientboundSetTitlesAnimationPacket(5, 40, 10));
        p.connection.send(new ClientboundSetSubtitleTextPacket(sub));
        p.connection.send(new ClientboundSetTitleTextPacket(t));
    }

    // ---------- daño: nunca cuenta; en el dropper, aterrizar en algo seguro del fondo = ganar ----------
    /** true = cancelar el daño. */
    static boolean onDamage(ServerPlayer p, DamageSource src) {
        Run run = RUNS.get(p.getUUID());
        if (run == null) return false;
        if (run.dropper() && src.is(DamageTypeTags.IS_FALL)) {
            BlockState under = p.level().getBlockState(p.blockPosition().below());
            BlockState at = p.level().getBlockState(p.blockPosition());
            if (safe(under) || safe(at) || p.getY() < run.origin().getY() + run.bottom()) {
                LuckyEvents.later(1, () -> { if (RUNS.get(p.getUUID()) == run) end(p, run, true); });
                return true;
            }
        }
        LuckyEvents.later(1, () -> { if (RUNS.get(p.getUUID()) == run) toStart(p, run); });
        return true;
    }

    private static boolean safe(BlockState s) {
        return s.is(Blocks.WATER) || s.is(Blocks.SLIME_BLOCK) || s.is(Blocks.HONEY_BLOCK) || s.is(Blocks.HAY_BLOCK) || s.is(Blocks.POWDER_SNOW)
                || s.is(Blocks.COBWEB) || s.is(Blocks.SCAFFOLDING) || s.is(net.minecraft.tags.BlockTags.BEDS);
    }

    // ---------- tick ----------
    static void tick(MinecraftServer server) {
        ticks++;
        if (RUNS.isEmpty() || ticks % 2 != 0) return;
        for (Iterator<Map.Entry<UUID, Run>> it = RUNS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Run run = e.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) { it.remove(); continue; }
            if (p.distanceToSqr(run.start()) > 400 * 400) { it.remove(); continue; }   // la partida lo llevó a otra parte
            if (ticks > run.until()) { LuckyEvents.later(1, () -> { if (RUNS.get(p.getUUID()) == run) end(p, run, false); }); continue; }
            BlockPos o = run.origin();
            if (!run.dropper()) {   // salió de la habitación (por la salida o por arriba de una pared)
                double x = p.getX() - o.getX(), z = p.getZ() - o.getZ();
                if (x < 0.7 || x > 11.3 || z < 0.7 || z > 11.3) LuckyEvents.later(1, () -> { if (RUNS.get(p.getUUID()) == run) end(p, run, true); });
                else if (p.getY() < o.getY() - 3) LuckyEvents.later(1, () -> { if (RUNS.get(p.getUUID()) == run) toStart(p, run); });
            } else {
                if (p.isInWater() || (p.onGround() && p.getY() < o.getY() + run.bottom()))
                    LuckyEvents.later(1, () -> { if (RUNS.get(p.getUUID()) == run) end(p, run, true); });
                else if (p.getY() < o.getY() - 5) LuckyEvents.later(1, () -> { if (RUNS.get(p.getUUID()) == run) toStart(p, run); });
            }
        }
    }

    static void clear() { RUNS.clear(); loaded = false; ROOMS.clear(); DROPS.clear(); }
}
