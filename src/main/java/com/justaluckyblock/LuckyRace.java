package com.justaluckyblock;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Circuito de carreras de Lucky Islands (el lobby está en {@link LuckyLobby}, separado).
 * <p>
 * Generación determinista a partir de una semilla (así se borra regenerándolo con aire):
 * - "Espina" de 1500 bloques que gira suave; todos los carriles cambian de dirección juntos. Recta antes de cada checkpoint
 *   y 100 bloques de recta antes de la meta. Variante rara: todos los carriles suben juntos en una espiral y se desenrollan.
 * - Parejas de carriles se cruzan en espiral por arriba y por abajo.
 * - Cada carril: 9 de ancho, borde de 1 bloque y decoración propia (siempre la misma en todo el carril), 2 de grosor
 *   (arriba color, abajo bedrock). Pendientes muy suaves: pista plana con finas franjas de losa en cada medio escalón.
 * - Pruebas: loma, caída a 1 bloque de agua, caída a slime, elytra sobre un hueco, parkour (bordes rotos, cristales flotando),
 *   pasarela de 1 bloque o de paneles, hielo/magma/miel con paredes de cristal, túneles de cristal.
 * - Checkpoints cada 500 (franja recta, placas de oro y un torii). Lucky blocks centrados, la misma cantidad en cada carril.
 */
public final class LuckyRace {
    private LuckyRace() {}

    public static final int Y = 100, START_X = 44, SLOT = 14, GEN = 8;
    private static final double DS = 0.4;
    static final DyeColor[] COLORS = {DyeColor.RED, DyeColor.YELLOW, DyeColor.LIME, DyeColor.LIGHT_BLUE,
            DyeColor.PURPLE, DyeColor.ORANGE, DyeColor.CYAN, DyeColor.PINK, DyeColor.GREEN, DyeColor.BLUE, DyeColor.MAGENTA, DyeColor.BROWN};

    /** Colores de los carriles de un circuito: al azar (según la semilla), nunca repetidos. */
    static DyeColor[] colorsFor(long seed, int n) {
        List<DyeColor> c = new ArrayList<>(List.of(COLORS));
        Collections.shuffle(c, new Random(seed ^ 0x5DEECE66DL));
        return c.subList(0, Math.min(n, c.size())).toArray(new DyeColor[0]);
    }
    private static final String[] SKIES = {"sky_sunset", "sky_candy", "sky_aurora", "sky_space", "sky_golden", "sky_mint"};
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    // =====================================================================
    // Datos guardados
    // =====================================================================
    public static final class Data extends SavedData {
        long seed;
        int n, last, len = 1000, gen = GEN;
        boolean built = true;
        /** opciones elegidas en el lobby: largo, modo carrera, keep inventory */
        int optLen = 1000;
        boolean optRace, optKeep;
        /** Chunks donde hay (o hubo) circuito: al regenerar se barren enteros. */
        final LongOpenHashSet touched = new LongOpenHashSet();

        static Data get(ServerLevel l) {
            return l.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "justaluckyblock_race");
        }

        static Data load(CompoundTag t, HolderLookup.Provider p) {
            Data d = new Data();
            d.seed = t.getLong("seed");
            d.n = t.getInt("n");
            d.last = t.getInt("last");
            d.gen = t.contains("gen") ? t.getInt("gen") : 1;
            d.len = t.contains("len") ? t.getInt("len") : 1000;
            d.built = !t.contains("built") || t.getBoolean("built");
            d.optLen = t.contains("optLen") ? t.getInt("optLen") : 1000;
            d.optRace = t.getBoolean("optRace");
            d.optKeep = t.getBoolean("optKeep");
            for (long c : t.getLongArray("touched")) d.touched.add(c);
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
            t.putLong("seed", seed);
            t.putInt("n", n);
            t.putInt("last", last);
            t.putInt("gen", gen);
            t.putInt("len", len);
            t.putBoolean("built", built);
            t.putInt("optLen", optLen);
            t.putBoolean("optRace", optRace);
            t.putBoolean("optKeep", optKeep);
            t.putLongArray("touched", touched.toLongArray());
            return t;
        }
    }

    static final class Ops {
        final LongArrayList pos = new LongArrayList();
        final List<BlockState> st = new ArrayList<>();
        final List<Consumer<ServerLevel>> post = new ArrayList<>();

        void set(int x, int y, int z, BlockState s) {
            pos.add(BlockPos.asLong(x, y, z));
            st.add(s);
        }
    }

    // =====================================================================
    // Trabajo en curso: por chunks, cargados por adelantado con tickets (nunca bloquea el tick)
    // =====================================================================
    private static final TicketType<ChunkPos> TICKET = TicketType.create("justaluckyblock_race", Comparator.comparingLong(ChunkPos::toLong));
    private static final int AHEAD = 24;
    private static Ops job;
    private static long[] chunks;
    private static List<IntArrayList> chunkOps;
    private static int ci, cj, done, jobN, requested, newChunks, newOps;
    private static ServerLevel jobL;
    private static List<Holder<Biome>> skies;
    private static Holder<Biome> plainSky;

    /** true mientras se calcula el circuito en otro hilo (antes de empezar a poner bloques). */
    private static volatile boolean pending;

    public static boolean busy() { return job != null || pending; }

    /** true mientras se construye el circuito nuevo (después solo queda borrar restos del anterior: ya se puede correr). */
    static boolean building() { return busy(); }

    public static boolean start(ServerLevel l, int n) {
        if (busy()) return false;
        Data d = Data.get(l);
        long oldSeed = d.seed, seed = new Random().nextLong();
        int oldN = d.n, oldGen = d.gen, oldLen = d.len;
        d.seed = seed;
        d.n = d.last = n;
        d.len = d.optLen;
        d.gen = GEN;
        d.built = false;
        d.setDirty();
        compute(l, oldSeed, oldN, oldGen, oldLen, seed, n, d.len);
        return true;
    }

    public static boolean clear(ServerLevel l) {
        if (busy()) return false;
        Data d = Data.get(l);
        int oldN = d.n;
        d.n = 0;
        d.built = false;
        d.setDirty();
        compute(l, d.seed, oldN, d.gen, d.len, 0, 0, 0);
        return true;
    }

    /** Si el mundo se cerró a media construcción, al abrirlo se vuelve a construir el mismo circuito. */
    public static void resume(ServerLevel l) {
        Data d = Data.get(l);
        if (d.built || busy()) return;
        if (d.n > 0 && d.gen == GEN) compute(l, 0, 0, GEN, 0, d.seed, d.n, d.len);
        else { d.built = true; d.setDirty(); }
    }

    /**
     * Calcula (en otro hilo) el circuito nuevo. Después, en el hilo del servidor: 1) se BORRA TODO en todos los chunks donde
     * hubo algún circuito (y 2 chunks alrededor), menos el lobby; 2) se construye el circuito nuevo desde la salida.
     */
    private static void compute(ServerLevel l, long oldSeed, int oldN, int oldGen, int oldLen, long seed, int n, int len) {
        pending = true;
        java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            Ops c = n > 0 ? course(seed, n, len) : new Ops();
            it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<BlockState> fin = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>(c.pos.size() * 2);
            for (int i = 0; i < c.pos.size(); i++) fin.put(c.pos.getLong(i), c.st.get(i));   // la última gana
            Ops all = new Ops();
            LongOpenHashSet seen = new LongOpenHashSet(c.pos.size());
            for (int i = 0; i < c.pos.size(); i++) {
                long p = c.pos.getLong(i);
                if (seen.add(p) && !fin.get(p).isAir()) { all.pos.add(p); all.st.add(fin.get(p)); }
            }
            all.post.addAll(c.post);
            LongOpenHashSet oldChunks = new LongOpenHashSet();   // por si el mundo no tiene guardados los chunks usados
            if (oldN > 0) {
                Ops old = course(oldSeed, oldN, oldLen);
                for (int i = 0; i < old.pos.size(); i++) { long p = old.pos.getLong(i); oldChunks.add(ChunkPos.asLong(BlockPos.getX(p) >> 4, BlockPos.getZ(p) >> 4)); }
            }
            return new Object[]{all, oldChunks};
        }, net.minecraft.Util.backgroundExecutor()).whenComplete((res, err) -> l.getServer().execute(() -> {
            pending = false;
            if (err != null) { JustALuckyBlock.LOG.error("No se pudo generar el circuito", err); return; }
            begin(l, (Ops) res[0], n, (LongOpenHashSet) res[1]);
        }));
    }

    private static net.minecraft.server.level.ServerBossEvent bar;
    private static int nSweep;
    private static long[] builtChunks;

    private static void begin(ServerLevel l, Ops ops, int n, LongOpenHashSet oldChunks) {
        bar = new net.minecraft.server.level.ServerBossEvent(Component.translatable("msg.justaluckyblock.race_bar"),
                net.minecraft.world.BossEvent.BossBarColor.YELLOW, net.minecraft.world.BossEvent.BossBarOverlay.NOTCHED_20);
        bar.setProgress(0);
        var by = new Long2ObjectLinkedOpenHashMap<IntArrayList>();
        for (int i = 0; i < ops.pos.size(); i++) {
            long p = ops.pos.getLong(i);
            by.computeIfAbsent(ChunkPos.asLong(BlockPos.getX(p) >> 4, BlockPos.getZ(p) >> 4), k -> new IntArrayList()).add(i);
        }
        Data d = Data.get(l);
        // 1) todo lo que hay que barrer: chunks de circuitos anteriores + el nuevo, con 2 chunks de margen
        LongOpenHashSet base = new LongOpenHashSet(d.touched);
        base.addAll(oldChunks);
        base.addAll(by.keySet());
        LongOpenHashSet wipe = new LongOpenHashSet();
        for (long c : base.toLongArray())
            for (int dx = -2; dx <= 2; dx++)
                for (int dz = -2; dz <= 2; dz++) wipe.add(ChunkPos.asLong(ChunkPos.getX(c) + dx, ChunkPos.getZ(c) + dz));
        long[] w = wipe.toLongArray();
        Long[] wb = new Long[w.length];
        for (int i = 0; i < w.length; i++) wb[i] = w[i];
        java.util.Arrays.sort(wb, Comparator.comparingInt((Long c) -> ChunkPos.getX(c)).thenComparingInt(c -> ChunkPos.getZ(c)));
        nSweep = wb.length;
        builtChunks = by.keySet().toLongArray();
        chunks = new long[nSweep + builtChunks.length];
        chunkOps = new ArrayList<>();
        for (int i = 0; i < nSweep; i++) { chunks[i] = wb[i]; chunkOps.add(null); }
        for (int i = 0; i < builtChunks.length; i++) { chunks[nSweep + i] = builtChunks[i]; chunkOps.add(by.get(builtChunks[i])); }
        newChunks = chunks.length;
        newOps = ops.pos.size();
        d.touched.addAll(wipe);   // si se corta a medias, la próxima vez se vuelve a barrer todo
        d.setDirty();
        job = ops;
        jobT0 = System.currentTimeMillis();
        ci = cj = done = requested = 0;
        jobN = n;
        jobL = l;
        purgeEntities(l, null);
        var reg = l.registryAccess().registryOrThrow(Registries.BIOME);
        skies = new ArrayList<>();
        for (String s : SKIES) reg.getHolder(ResourceKey.create(Registries.BIOME, JustALuckyBlock.id(s))).ifPresent(skies::add);
        plainSky = reg.getHolder(LuckyWorld.BIOME).orElse(null);
    }

    private static void ticket(int i, boolean add) {
        ChunkPos cp = new ChunkPos(chunks[i]);
        if (add) jobL.getChunkSource().addRegionTicket(TICKET, cp, 0, cp);
        else jobL.getChunkSource().removeRegionTicket(TICKET, cp, 0, cp);
    }

    /** Cielo por zonas a lo largo del circuito (cada ~260 bloques); el cliente mezcla los colores al cruzar. */
    private static Holder<Biome> skyFor(int x) {
        if (x < START_X + 100 || skies.isEmpty()) return plainSky;
        return skies.get(Math.floorMod((x - START_X - 100) / 260, skies.size()));
    }

    static void tick(MinecraftServer server) {
        if (job == null) return;
        long t0 = System.nanoTime();
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        while (requested < chunks.length && requested < ci + AHEAD) ticket(requested++, true);
        long budget = jobL.getChunkSource().getLightEngine().hasLightWork() ? 10_000_000L : 25_000_000L;
        while (ci < chunks.length && System.nanoTime() - t0 < budget) {
            ChunkPos cp = new ChunkPos(chunks[ci]);
            LevelChunk ch = jobL.getChunkSource().getChunkNow(cp.x, cp.z);
            if (ch == null) break;   // todavía cargando
            IntArrayList list = chunkOps.get(ci);
            if (list == null) {   // fase 1: borrar todo el chunk
                sweep(ch);
                if (plainSky != null) {
                    ch.fillBiomesFromNoise((qx, qy, qz, smp) -> plainSky, Climate.empty());
                    ch.setUnsaved(true);
                    jobL.getChunkSource().chunkMap.resendBiomesForChunks(List.of(ch));
                }
            } else {   // fase 2: construir
                for (int k = 0; k < 512 && cj < list.size(); k++, cj++, done++) {
                    int i = list.getInt(cj);
                    mp.set(job.pos.getLong(i));
                    BlockState st = job.st.get(i);
                    if (ch.getBlockState(mp) != st) jobL.setBlock(mp, st, FLAGS);
                }
                if (cj < list.size()) continue;
                Holder<Biome> sky = skyFor(cp.getMiddleBlockX());
                if (sky != null) {
                    ch.fillBiomesFromNoise((qx, qy, qz, smp) -> sky, Climate.empty());
                    ch.setUnsaved(true);
                    jobL.getChunkSource().chunkMap.resendBiomesForChunks(List.of(ch));
                }
            }
            ticket(ci, false);
            ci++;
            cj = 0;
            while (requested < chunks.length && requested < ci + AHEAD) ticket(requested++, true);
        }
        if (ci < chunks.length) {
            if (server.getTickCount() % 10 == 0 && bar != null) {
                boolean wiping = ci < nSweep;
                float f = wiping ? 0.35f * ci / Math.max(1, nSweep) : 0.35f + 0.65f * done / Math.max(1, newOps);
                bar.setProgress(Math.min(1f, f));
                bar.setName(Component.translatable(wiping ? "msg.justaluckyblock.race_wiping" : "msg.justaluckyblock.race_building", (int) (f * 100) + "%"));
                for (ServerPlayer p : server.getPlayerList().getPlayers()) bar.addPlayer(p);
            }
            return;
        }
        Data d = Data.get(jobL);
        d.touched.clear();
        for (long c : builtChunks) d.touched.add(c);   // lo barrido ya está limpio: solo queda el circuito nuevo
        newDone(server);
        purgeEntities(jobL, null);
        JustALuckyBlock.LOG.info("Circuito: {} bloques, {} chunks barridos ({} carriles), {} s", newOps, nSweep, jobN, (System.currentTimeMillis() - jobT0) / 1000);
        job = null;
        jobL = null;
        chunks = null;
        chunkOps = null;
    }

    private static long jobT0;

    /**
     * Deja el chunk limpio: borra todo lo que no sea del circuito nuevo (estructuras de los lucky blocks, agua, lava, fuego,
     * restos del circuito anterior, construcciones…), menos el lobby. También quita los mobs y entidades del chunk.
     */
    private static void sweep(LevelChunk ch) {
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        var secs = ch.getSections();
        int x0 = ch.getPos().getMinBlockX(), z0 = ch.getPos().getMinBlockZ();
        for (int si = 0; si < secs.length; si++) {
            if (secs[si].hasOnlyAir()) continue;
            int y0 = jobL.getSectionYFromSectionIndex(si) << 4;
            for (int y = y0 + 15; y >= y0; y--)   // de arriba abajo: el agua y la arena no llegan a moverse
                for (int dz = 0; dz < 16; dz++)
                    for (int dx = 0; dx < 16; dx++) {
                        if (secs[si].getBlockState(dx, y & 15, dz).isAir()) continue;
                        mp.set(x0 + dx, y, z0 + dz);
                        if (lobbyArea(mp)) continue;
                        jobL.setBlock(mp, air, FLAGS);
                    }
        }
        purgeEntities(jobL, new net.minecraft.world.phys.AABB(x0, jobL.getMinBuildHeight(), z0, x0 + 16, jobL.getMaxBuildHeight(), z0 + 16));
    }

    /** Zona del lobby (toda la plantilla y un margen): nunca se barre. */
    private static boolean lobbyArea(BlockPos p) { return Math.abs(p.getX()) <= 22 && Math.abs(p.getZ()) <= 22; }

    /** Quita (sin botín) todos los mobs y entidades que no sean jugadores, fuera del lobby y lejos de la sala y la arena. */
    static void purgeEntities(ServerLevel l, net.minecraft.world.phys.AABB box) {
        List<net.minecraft.world.entity.Entity> out = new ArrayList<>();
        Iterable<net.minecraft.world.entity.Entity> all = box == null ? l.getAllEntities() : l.getEntities((net.minecraft.world.entity.Entity) null, box, e -> true);
        for (var e : all) {
            if (e instanceof net.minecraft.world.entity.player.Player || lobbyArea(e.blockPosition())) continue;
            if (e.getVehicle() instanceof net.minecraft.world.entity.player.Player || e.getPassengers().stream().anyMatch(q -> q instanceof net.minecraft.world.entity.player.Player)) continue;
            if (e.getZ() < -2500) continue;   // sala de preparación y arena
            out.add(e);
        }
        for (var e : out) e.discard();
    }

    /** El circuito nuevo ya está entero (lo que queda es borrar restos del anterior, sin prisa): se puede correr. */
    private static void newDone(MinecraftServer server) {
        if (bar != null) { bar.removeAllPlayers(); bar = null; }
        Data dd = Data.get(jobL);
        if (dd.built) return;
        dd.built = true;
        dd.setDirty();
        for (Consumer<ServerLevel> c : job.post) {
            try { c.accept(jobL); } catch (Exception e) { JustALuckyBlock.LOG.warn("post: {}", e.toString()); }
        }
        Component msg = jobN > 0 ? Component.translatable("msg.justaluckyblock.race_done", jobN) : Component.translatable("msg.justaluckyblock.race_cleared");
        server.getPlayerList().broadcastSystemMessage(msg.copy().withColor(0x55FF55), false);
        JustALuckyBlock.LOG.info("Circuito nuevo {} listo en {} s", dd.seed, (System.currentTimeMillis() - jobT0) / 1000);
    }

    // =====================================================================
    // Carrera: empezar, checkpoints y meta
    // =====================================================================
    private static final Set<UUID> FINISHED = new HashSet<>();

    static BlockPos laneStart(int lane, int n) { return new BlockPos(START_X + 2, Y + 1, Mth.floor(slotOff(lane, n) + 0.5)); }

    /** Vuelve a generar el último circuito (mismo nº de jugadores, otra forma). */
    public static Component regen(ServerLevel l) {
        Data d = Data.get(l);
        if (d.last <= 0) return Component.translatable("msg.justaluckyblock.race_none");
        return start(l, d.last) ? Component.translatable("msg.justaluckyblock.race_start", d.last) : Component.translatable("msg.justaluckyblock.race_busy");
    }

    /** Reparte los carriles al azar, lleva a cada jugador al inicio del suyo y hace la cuenta atrás. Solo con el circuito al 100 %. */
    public static Component go(ServerLevel l) {
        Data d = Data.get(l);
        if (building() || LuckyGame.active()) return Component.translatable("msg.justaluckyblock.race_busy");
        if (d.n == 0) return Component.translatable("msg.justaluckyblock.race_none");
        LuckyGame.applyKeepInventory(l, d.optKeep);
        int n = d.n;
        List<ServerPlayer> ps = new ArrayList<>(l.getServer().getPlayerList().getPlayers());
        ps.removeIf(ServerPlayer::isSpectator);
        Collections.shuffle(ps);
        List<Integer> lanes = new ArrayList<>();
        for (int i = 0; i < n; i++) lanes.add(i);
        Collections.shuffle(lanes);
        FINISHED.clear();
        BlockState gate = Blocks.WHITE_STAINED_GLASS.defaultBlockState();
        for (BlockPos g : gateWall(n)) if (l.getBlockState(g).isAir()) l.setBlock(g, gate, 3);
        DyeColor[] cols = colorsFor(d.seed, n);
        Map<UUID, DyeColor> laneColor = new HashMap<>();
        for (int i = 0; i < ps.size(); i++) {
            ServerPlayer p = ps.get(i);
            int lane = lanes.get(i % n);
            laneColor.put(p.getUUID(), cols[lane]);
            BlockPos sp = laneStart(lane, n);
            p.teleportTo(l, sp.getX() + 0.5, sp.getY(), sp.getZ() + 0.5, -90f, 0f);
            p.setRespawnPosition(Level.OVERWORLD, sp, -90f, true, false);
            p.sendSystemMessage(Component.translatable("msg.justaluckyblock.your_lane", lane + 1,
                    Component.translatable("color.minecraft." + cols[lane].getName())).withColor(cols[lane].getTextColor()));
        }
        LuckyGame.begin(l, ps, laneColor, d.len, d.optKeep, d.optRace);
        for (int k = 0; k < 10; k++) {   // cuenta atrás desde 10
            int left = 10 - k;
            LuckyEvents.later(20 + k * 20, () -> title(l, Component.literal(String.valueOf(left)).withColor(left <= 3 ? 0xFF5555 : 0xFFDD55),
                    SoundEvents.NOTE_BLOCK_PLING.value(), left <= 3 ? 1.5f : 1f));
        }
        LuckyEvents.later(220, () -> {
            for (BlockPos g : gateWall(n))
                if (l.getBlockState(g).is(Blocks.WHITE_STAINED_GLASS)) l.setBlock(g, Blocks.AIR.defaultBlockState(), 3);
            title(l, Component.translatable("msg.justaluckyblock.go").withColor(0x55FF55), SoundEvents.NOTE_BLOCK_PLING.value(), 2f);
        });
        return Component.translatable("msg.justaluckyblock.race_go", ps.size());
    }

    /** Pared de cristal de la salida: de lado a lado (carriles, bordes y el vacío entre ellos) y 2 bloques más por fuera. */
    private static List<BlockPos> gateWall(int n) {
        List<BlockPos> out = new ArrayList<>();
        int z0 = laneStart(0, n).getZ() - 5 - 2, z1 = laneStart(n - 1, n).getZ() + 5 + 2;
        for (int z = z0; z <= z1; z++)
            for (int y = 0; y < 4; y++) out.add(new BlockPos(START_X + 6, Y + 1 + y, z));
        return out;
    }

    private static void title(ServerLevel l, Component c, SoundEvent snd, float pitch) {
        for (ServerPlayer p : l.getServer().getPlayerList().getPlayers()) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(0, 20, 5));
            p.connection.send(new ClientboundSetTitleTextPacket(c));
            p.playNotifySound(snd, SoundSource.MASTER, 1f, pitch);
        }
    }

    /** ¿Placa de la meta? (las de la meta están sobre los cuadros blancos y negros; las de los checkpoints, sobre cuarzo) */
    static boolean finishPlate(Level l, BlockPos at, BlockState s) {
        if (s.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE)) return true;
        BlockState b = l.getBlockState(at.below());
        return s.is(Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE) && (b.is(Blocks.BLACK_CONCRETE) || b.is(Blocks.WHITE_CONCRETE));
    }

    /** Placa de oro sobre cuarzo = checkpoint (reapareces ahí). Placa de oro sobre los cuadros = meta. */
    static void checkPlayers(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level().dimension() != Level.OVERWORLD || p.isSpectator()) continue;
            BlockPos at = p.blockPosition();
            BlockState s = p.level().getBlockState(at);
            boolean fin = finishPlate(p.level(), at, s);
            if (s.is(Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE) && !fin) {
                if (!at.equals(p.getRespawnPosition())) {
                    p.setRespawnPosition(Level.OVERWORLD, at, p.getYRot(), true, false);
                    p.displayClientMessage(Component.translatable("msg.justaluckyblock.checkpoint").withColor(0xFFD700), true);
                    p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.MASTER, 1f, 1.6f);
                }
            } else if (fin && LuckyGame.active()) {
                LuckyGame.onFinish(p);
            } else if (fin && FINISHED.add(p.getUUID())) {
                server.getPlayerList().broadcastSystemMessage(Component.translatable("msg.justaluckyblock.finished", p.getDisplayName(), FINISHED.size())
                        .withColor(0xFFD700), false);
                p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1f, 1f);
                p.setRespawnPosition(Level.OVERWORLD, null, 0f, false, false);   // la próxima vez, al lobby
            }
        }
    }

    // =====================================================================
    // Generador
    // =====================================================================
    private static final byte NORMAL = 0, GAP = 1, STONES = 2, ICE = 3, MAGMA = 4, HONEY = 5, NARROW = 6, PANES = 7, NOLUCKY = 8,
            CHECK = 9, TUNNEL = 10;
    private static final int F_WATER = 1, F_SLIME = 2, F_CHEST = 3, F_STONE = 4;
    private static final int THEMES = 8;
    /** Checkpoints (posición en la espina) del circuito que se está generando. */
    private static double[] cps = {};
    /** Dónde empiezan los grandes cruces del último circuito generado (para revisarlo). */
    static final List<Double> crossAt = java.util.Collections.synchronizedList(new ArrayList<>());

    private static int idx(double s) { return (int) Math.round(s / DS); }

    static double slotOff(int k, int n) { return (k - (n - 1) / 2.0) * SLOT; }

    private static double smooth(double t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static boolean nearCheckpoint(double a, double b, double margin) {
        for (double cp : cps) if (cp > a - margin && cp < b + margin) return true;
        return false;
    }

    static BlockState block(DyeColor c, String kind) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(c.getName() + "_" + kind)).defaultBlockState();
    }

    static Ops course(long seed, int n, int trackLen) {
        Random r = new Random(seed);
        double half = (n - 1) * SLOT / 2.0 + 6;
        // --- variante rara: espiral común que sube y se desenrolla
        boolean helix = trackLen >= 1000 && r.nextFloat() < 0.3;
        double hR = half + 16, hL = helix ? 2 * 2 * Math.PI * hR : 0, hS = 560, hRise = 32;   // 2 vueltas, 16 de subida por vuelta
        int hDir = r.nextBoolean() ? 1 : -1;
        double total = trackLen + hL;
        List<Double> cpl = new ArrayList<>();
        for (int c = 500; c < trackLen - 150; c += 500) cpl.add(c < hS ? c : c + hL);
        cps = cpl.stream().mapToDouble(Double::doubleValue).toArray();
        int m = (int) Math.ceil(total / DS) + 1;
        double[] px = new double[m], pz = new double[m], hd = new double[m], base = new double[m];

        // --- espina: giros suaves; recta antes de checkpoints, de la espiral y de la meta
        double h = 0, target = 0, nextKnot = 80;
        for (int i = 0; i < m; i++) {
            double s = i * DS;
            boolean inHelix = helix && s >= hS && s < hS + hL;
            if (s >= nextKnot) {
                target = r.nextFloat() < 0.3 ? 0 : Math.toRadians(20 + r.nextInt(36)) * (r.nextBoolean() ? 1 : -1);
                nextKnot += 140 + r.nextInt(160);
            }
            boolean straight = s > total - 260 || (helix && s > hS - 150 && s < hS + hL + 60);
            for (double cp : cps) if (s > cp - 150 && s < cp + 40) straight = true;
            if (straight && !inHelix) target = 0;
            if (inHelix) h += hDir * 4 * Math.PI * DS / hL;
            else h += Mth.clamp(target - h, -DS / 110, DS / 110);
            while (helix && s >= hS + hL && Math.abs(h) > Math.PI) h -= hDir * 2 * Math.PI;   // tras las vueltas, el mismo rumbo
            hd[i] = h;
            if (i == 0) { px[0] = START_X; pz[0] = 0.5; }   // centro en medio bloque: borde exacto de 1 bloque
            else { px[i] = px[i - 1] + Math.cos(hd[i - 1]) * DS; pz[i] = pz[i - 1] + Math.sin(hd[i - 1]) * DS; }
        }

        // --- altura común: nudos cada ~200 (checkpoints = nudos enteros: ahí es plano), pendiente <= 0,12
        List<Double> ks = new ArrayList<>(List.of(0.0, 70.0));
        double last = 70;
        List<Double> anchors = new ArrayList<>();
        for (double cp : cps) anchors.add(cp);
        anchors.add(total);
        for (double a : anchors) {
            int parts = Math.max(1, (int) Math.round((a - last) / 200));
            for (int k = 1; k <= parts; k++) ks.add(last + (a - last) * k / parts);
            last = a;
        }
        double[] kh = new double[ks.size()];
        kh[0] = kh[1] = Y;
        for (int k = 2; k < ks.size(); k++) {
            double len = ks.get(k) - ks.get(k - 1), maxD = len * 0.12 / 1.5708;
            kh[k] = Math.round(Mth.clamp(kh[k - 1] + (r.nextDouble() * 2 - 1) * maxD, 90, 120));
            if (helix && ks.get(k) > hS - 170 && ks.get(k - 1) < hS + hL + 170) kh[k] = kh[k - 1];   // plano alrededor de la espiral
        }
        for (int i = 0, k = 0; i < m; i++) {
            double s = i * DS;
            while (k < ks.size() - 2 && ks.get(k + 1) < s) k++;
            double t = (s - ks.get(k)) / (ks.get(k + 1) - ks.get(k));
            base[i] = kh[k] + (kh[k + 1] - kh[k]) * (1 - Math.cos(Mth.clamp(t, 0, 1) * Math.PI)) / 2;
        }

        terraces(base, m);
        if (helix)   // la espiral sube en rampa continua (sin escalones): cada vuelta queda entera, 16 bloques por encima de la anterior
            for (int i = 0; i < m; i++) {
                double s = i * DS;
                base[i] += hRise * (s < hS ? 0 : s > hS + hL ? 1 : (s - hS) / hL);
            }

        // --- carriles
        double[][] off = new double[n][m], lift = new double[n][m], bump = new double[n][m];
        byte[][] zone = new byte[n][m];
        List<List<int[]>> feats = new ArrayList<>();
        for (int i = 0; i < n; i++) feats.add(new ArrayList<>());
        int[] laneAt = new int[n];
        for (int k = 0; k < n; k++) laneAt[k] = k;
        double quiet0 = helix ? hS - hR - half - 20 : -1, quiet1 = helix ? hS + hL + hR + half + 20 : -1;   // sin pruebas cerca de la espiral

        double s0 = 60;
        fillSlots(off, laneAt, n, 0, idx(s0));
        boolean twist = false;
        double endAt = total - 120;
        crossAt.clear();
        while (s0 < endAt - 40) {
            if (helix && s0 >= quiet0 && s0 < quiet1) {   // tramo tranquilo con la espiral
                double to = Math.min(quiet1, endAt);
                fillSlots(off, laneAt, n, idx(s0), Math.min(m - 1, idx(to)));
                s0 = to;
                twist = false;
                continue;
            }
            double limit = helix && s0 < quiet0 ? Math.min(endAt, quiet0) : endAt;
            if (twist && n >= 2 && r.nextFloat() < 0.4) {
                // gran cruce: cada carril pasa al lado contrario de la pista (el orden se invierte). Unos suben y otros bajan
                // por escalones a alturas distintas (6 entre cada uno), cruzan por encima/debajo de los demás y vuelven.
                twist = false;
                int[] hk = new int[n];
                int maxH = 0, sg = r.nextBoolean() ? 1 : -1;
                for (int k = 0; k < n; k++) { hk[k] = (int) Math.round(sg * (k - (n - 1) / 2.0) * 6); maxH = Math.max(maxH, Math.abs(hk[k])); }
                double up = 4 * maxH + 6, lat = Math.max(120, 1.4 * (n - 1) * SLOT), len = 2 * up + lat;
                if (s0 + len > limit || nearCheckpoint(s0, s0 + len, 20)) continue;
                int i0 = idx(s0), i1 = Math.min(m - 1, idx(s0 + len));
                int[] next = new int[n];
                for (int k = 0; k < n; k++) {
                    int a = laneAt[k], hl = hk[k], ah = Math.abs(hl);
                    double o0 = slotOff(k, n), o1 = slotOff(n - 1 - k, n), sh = Math.signum(hl);
                    for (int i = i0; i <= i1; i++) {
                        double u = i * DS - s0;
                        if (u < up) { lift[a][i] = sh * stair(u, ah); off[a][i] = o0; }
                        else if (u < up + lat) { lift[a][i] = hl; off[a][i] = o0 + (o1 - o0) * smooth((u - up) / lat); }
                        else { lift[a][i] = hl - sh * stair(u - up - lat, ah); off[a][i] = o1; }
                    }
                    next[n - 1 - k] = a;
                }
                System.arraycopy(next, 0, laneAt, 0, n);
                JustALuckyBlock.LOG.debug("Gran cruce en {}", (int) s0);
                crossAt.add(s0);
                s0 += len;
                continue;
            }
            if (twist && n >= 2) {
                int turns = r.nextFloat() < 0.35 ? 2 : 1;   // 1 = cambian de lado, 2 = espiral completa
                double len = turns * (190 + r.nextInt(60));   // cruces suaves
                twist = false;
                if (s0 + len > limit || nearCheckpoint(s0, s0 + len, 20)) continue;
                int i0 = idx(s0), i1 = Math.min(m - 1, idx(s0 + len));
                fillSlots(off, laneAt, n, i0, i1);
                boolean[] used = new boolean[n];
                List<Integer> pairs = new ArrayList<>();
                for (int k = 0; k + 1 < n; k++)
                    if (!used[k] && !used[k + 1] && r.nextFloat() < 0.8) { used[k] = used[k + 1] = true; pairs.add(k); }
                if (pairs.isEmpty()) pairs.add(r.nextInt(n - 1));
                for (int k : pairs) {
                    int a = laneAt[k], b = laneAt[k + 1];
                    double dir = r.nextBoolean() ? 1 : -1, mid = (slotOff(k, n) + slotOff(k + 1, n)) / 2, rr = SLOT / 2.0;
                    for (int i = i0; i <= i1; i++) {
                        double th = Math.PI * turns * smooth((i * DS - s0) / len);
                        off[a][i] = mid - rr * Math.cos(th);
                        lift[a][i] = dir * rr * Math.sin(th);
                        off[b][i] = mid + rr * Math.cos(th);
                        lift[b][i] = -dir * rr * Math.sin(th);
                    }
                    if (turns % 2 == 1) { laneAt[k] = b; laneAt[k + 1] = a; }
                }
                s0 += len;
            } else {
                double len = Math.min(140 + r.nextInt(90), limit - s0);
                if (len < 20) {   // tramo corto hasta el límite: cada carril sigue en su sitio (sin esto se juntaban en el centro)
                    fillSlots(off, laneAt, n, idx(s0), Math.min(m - 1, idx(limit)));
                    s0 = limit;
                    continue;
                }
                fillSlots(off, laneAt, n, idx(s0), Math.min(m - 1, idx(s0 + len)));
                for (int ln = 0; ln < n; ln++) gimmicks(r, s0 + 15, s0 + len - 15, base, bump[ln], zone[ln], feats.get(ln), m);
                s0 += len;
                twist = r.nextFloat() < 0.85;
            }
        }
        fillSlots(off, laneAt, n, Math.min(m - 1, idx(s0)), m - 1);
        for (double cp : cps)   // franja segura de 5 bloques
            for (int ln = 0; ln < n; ln++)
                for (int i = idx(cp - 2.5); i <= idx(cp + 2.5); i++) zone[ln][i] = CHECK;

        // --- construir
        Ops ops = new Ops();
        int shift = r.nextInt(THEMES);
        List<Long2IntOpenHashMap> occ = new ArrayList<>();
        List<int[][]> cands = new ArrayList<>();
        for (int ln = 0; ln < n; ln++) {
            int[][] cand = new int[5][m];
            occ.add(lane(ops, seed, ln, colorsFor(seed, n)[ln], (ln + shift) % THEMES, px, pz, hd, base, off[ln], lift[ln], bump[ln], zone[ln], feats.get(ln), m, cand));
            cands.add(cand);
        }
        luckies(ops, cands, n, m);
        int bad = 0;   // comprobación: dos carriles en la misma columna deben estar a 5 o más de altura
        for (int a = 0; a < n; a++)
            for (int b = a + 1; b < n; b++)
                for (Long2IntMap.Entry e : occ.get(a).long2IntEntrySet()) {
                    int v = occ.get(b).get(e.getLongKey());
                    if (v != Integer.MIN_VALUE && Math.abs(v - e.getIntValue()) < 5) bad++;
                }
        if (bad > 0) JustALuckyBlock.LOG.warn("Circuito {}: {} columnas con carriles demasiado juntos", seed, bad);
        startArea(ops, n, colorsFor(seed, n));
        finish(ops, px, pz, hd, base, half, m);
        if (helix) JustALuckyBlock.LOG.info("Circuito {}: con espiral", seed);
        if (!crossAt.isEmpty()) JustALuckyBlock.LOG.info("Circuito {}: grandes cruces en {}", seed, crossAt);
        if (helix) {   // torre-faro en el centro de la espiral
            int ih = idx(hS);
            double nx = -Math.sin(hd[ih]) * hDir, nz = Math.cos(hd[ih]) * hDir;
            LuckyScenery.lighthouse(ops, Mth.floor(px[ih] + nx * hR), (int) base[ih] - 14, Mth.floor(pz[ih] + nz * hR), (int) (hRise + 30));
        }
        double[] helixZone = null;   // centro y radio de la espiral: ahí dentro no va decoración grande
        if (helix) {
            int ih = idx(hS);
            double nx = -Math.sin(hd[ih]) * hDir, nz = Math.cos(hd[ih]) * hDir;
            helixZone = new double[]{px[ih] + nx * hR, pz[ih] + nz * hR, hR + half + 8};
        }
        LuckyScenery.add(ops, r, px, pz, hd, base, m, DS, half, occ, helixZone);
        return ops;
    }

    /**
     * Convierte la altura común en descansos planos y escalinatas cortas (medio bloque por bloque): los cambios de nivel
     * cercanos se juntan en una sola escalera, así entre subida y subida queda suelo plano (y ahí van los lucky blocks).
     */
    private static void terraces(double[] base, int m) {
        int[] lv = new int[m];
        for (int i = 0; i < m; i++) lv[i] = (int) Math.round(base[i]);
        List<int[]> changes = new ArrayList<>();   // {índice, dirección}
        for (int i = 1; i < m; i++) if (lv[i] != lv[i - 1]) changes.add(new int[]{i, lv[i] > lv[i - 1] ? 1 : -1});
        double[] out = new double[m];
        int cur = lv[0], from = 0;
        double prevEnd = -1e9;
        int c = 0;
        while (c < changes.size()) {
            int dir = changes.get(c)[1], g0 = c;
            double s0 = changes.get(c)[0] * DS;
            while (c + 1 < changes.size() && changes.get(c + 1)[1] == dir && changes.get(c + 1)[0] * DS - s0 < 50
                    && !nearCheckpoint(s0, changes.get(c + 1)[0] * DS, 0)) c++;
            int k = c - g0 + 1;
            double mean = 0;
            for (int q = g0; q <= c; q++) mean += changes.get(q)[0] * DS;
            mean /= k;
            double len = 4.0 * k;   // escalones: 3 bloques planos + 1 de losa por nivel
            double a = Math.max(mean - len / 2, prevEnd + 8), b = a + len;   // 1 nivel cada 4 bloques
            int ia = Math.min(m - 1, Math.max(from, idx(a))), ib = Math.min(m - 1, idx(b));
            for (int i = from; i < ia; i++) out[i] = cur;
            for (int i = ia; i <= ib; i++) out[i] = cur + dir * stair(i * DS - a, k);
            cur += dir * k;
            from = ib + 1;
            prevEnd = b;
            c++;
        }
        for (int i = from; i < m; i++) out[i] = cur;
        System.arraycopy(out, 0, base, 0, m);
    }

    /**
     * Nivel entero (0..k) a "u" bloques del pie de una escalera de k niveles, 4 bloques por nivel: el carril pone una losa
     * de 1 bloque en cada cambio de nivel, así cada escalón queda de 3 bloques planos (el lucky block va en el del medio).
     */
    static double stair(double u, int k) { return Mth.clamp(Math.floor((u + 2) / 4), 0, k); }

    private static void fillSlots(double[][] off, int[] laneAt, int n, int from, int to) {
        for (int k = 0; k < n; k++) {
            double o = slotOff(k, n);
            for (int i = from; i <= to; i++) off[laneAt[k]][i] = o;
        }
    }

    /**
     * Lucky blocks: cada ~20 bloques de la espina, en todos los carriles a la vez y en el mismo índice (así quedan en la misma
     * línea, de lado a lado, también en curvas y en la espiral). En cada carril se elige, cerca de ese punto, el bloque más
     * centrado. Si una prueba (hueco, parkour…) lo impide, se pone un poco antes o después. Al final todos los carriles
     * tienen la misma cantidad.
     */
    private static void luckies(Ops ops, List<int[][]> cands, int n, int m) {
        int step = idx(20), near = idx(2.5), far = idx(9), gap = idx(12);
        List<List<int[]>> picks = new ArrayList<>();
        List<IntArrayList> missing = new ArrayList<>();
        for (int ln = 0; ln < n; ln++) { picks.add(new ArrayList<>()); missing.add(new IntArrayList()); }
        for (int t = idx(20); t < m - idx(20); t += step)
            for (int ln = 0; ln < n; ln++) {
                int j = bestNear(cands.get(ln), t, near, m, picks.get(ln), gap);
                if (j >= 0) addPick(picks.get(ln), cands.get(ln), j);
                else missing.get(ln).add(t);
            }
        for (int ln = 0; ln < n; ln++)   // los que faltaban: un poco más lejos del punto ideal
            for (int t : missing.get(ln)) {
                int j = bestNear(cands.get(ln), t, far, m, picks.get(ln), gap);
                if (j >= 0) addPick(picks.get(ln), cands.get(ln), j);
            }
        int min = Integer.MAX_VALUE;
        for (List<int[]> p : picks) min = Math.min(min, p.size());
        double maxGap = 0;
        BlockState lb = JustALuckyBlock.LUCKY_BLOCK.get().defaultBlockState();
        for (List<int[]> p : picks) {
            while (p.size() > min) {   // igualar: se quita el que está más pegado a sus vecinos
                int worst = 0, wv = Integer.MAX_VALUE;
                for (int i = 0; i < p.size(); i++) {
                    int a = i > 0 ? p.get(i)[0] - p.get(i - 1)[0] : 1_000_000, b = i + 1 < p.size() ? p.get(i + 1)[0] - p.get(i)[0] : 1_000_000;
                    int v = Math.min(a, b) * 4 + Math.max(Math.min(a, 1_000), Math.min(b, 1_000)) / 8;
                    if (v < wv) { wv = v; worst = i; }
                }
                p.remove(worst);
            }
            int mg = 0;
            for (int i = 1; i < p.size(); i++) mg = Math.max(mg, p.get(i)[0] - p.get(i - 1)[0]);
            maxGap = Math.max(maxGap, mg * DS);
            for (int[] c : p) ops.set(c[1], c[2] + 1, c[3], lb);   // directamente sobre la pista (sin cruz debajo)
        }
        JustALuckyBlock.LOG.info("Lucky blocks: {} por carril, hueco máximo {} bloques de espina", min, (int) maxGap);
    }

    /** El sitio más centrado a menos de "w" índices de t (prefiere el más cercano a t), sin quedar pegado a otro lucky block. */
    private static int bestNear(int[][] c, int t, int w, int m, List<int[]> picks, int gap) {
        int best = -1;
        double bv = Double.MAX_VALUE;
        for (int j = Math.max(0, t - w); j <= Math.min(m - 1, t + w); j++) {
            if (c[1][j] == Integer.MIN_VALUE) continue;
            boolean ok = true;
            for (int[] p : picks) if (Math.abs(p[0] - j) < gap) { ok = false; break; }
            if (!ok) continue;
            double v = c[3][j] + Math.abs(j - t) * 25.0;   // 0,1 de descentrado ~ 4 índices de distancia
            if (v < bv) { bv = v; best = j; }
        }
        return best;
    }

    private static void addPick(List<int[]> picks, int[][] c, int j) {
        int[] e = {j, c[0][j], c[1][j], c[2][j], c[4][j]};
        int k = 0;
        while (k < picks.size() && picks.get(k)[0] < j) k++;
        picks.add(k, e);
    }

    // ---------- pruebas de cada carril ----------
    private static void gimmicks(Random r, double from, double to, double[] base, double[] bump, byte[] zone, List<int[]> f, int m) {
        double g = from;
        while (g < to - 25) {
            if (r.nextFloat() < 0.6) {
                double len = gimmick(r, r.nextInt(12), g, to, base, bump, zone, f, m);
                if (len > 0) { g += len + 25 + r.nextInt(25); continue; }
            }
            g += 25 + r.nextInt(25);
        }
    }


    /** Tramo totalmente plano (a altura entera) con entrada y salida suaves. Devuelve el largo total o -1. */
    private static double flat(double g, double len, double to, double[] base, double[] bump, byte[] zone, byte z, int m) {
        int i0 = idx(g), i1 = Math.min(m - 1, idx(g + len));
        double b0 = Math.round(base[i0]), pre = 8, dl = Math.round(b0 - base[i1]), rec = Math.max(8, 4 * Math.abs(dl) + 4), total = len + rec;
        if (g - pre < 0 || g + total > to || nearCheckpoint(g - pre, g + total, 25)) return -1;
        for (int i = i0; i <= i1; i++) { zone[i] = z; bump[i] = b0 - base[i]; }
        for (int i = i1 + 1; i <= idx(g + total) && i < m; i++) bump[i] = dl - Math.signum(dl) * stair(i * DS - g - len, (int) Math.abs(dl));
        return total;
    }

    private static double gimmick(Random r, int type, double g, double to, double[] base, double[] bump, byte[] zone, List<int[]> f, int m) {
        switch (type) {
            case 0 -> {   // loma suave
                int hh = 4 + r.nextInt(5);
                double up = 4 * hh, top = 7 + r.nextInt(8), len = 2 * up + top;
                if (g + len > to || nearCheckpoint(g, g + len, 25)) return -1;
                for (int i = idx(g); i <= idx(g + len) && i < m; i++) {
                    double u = i * DS - g;
                    bump[i] = u < up ? stair(u, hh) : u < up + top ? hh : hh - stair(u - up - top, hh);
                }
                return len;
            }
            case 1, 2 -> {   // torre y caída: a 1 bloque de agua (1) o a una plataforma de slime (2)
                int d = type == 1 ? 23 + r.nextInt(5) : 14 + r.nextInt(5);
                double up = 4 * d, top = 5, len = up + top + 12;
                if (g + len > to || nearCheckpoint(g, g + len, 25)) return -1;
                for (int i = idx(g); i <= idx(g + len) && i < m; i++) {
                    double u = i * DS - g;
                    bump[i] = u < up ? stair(u, d) : u < up + top ? d : 0;
                    if (u >= up + top - 1 && u < up + top + 8) zone[i] = NOLUCKY;
                }
                f.add(new int[]{type == 1 ? F_WATER : F_SLIME, idx(g + up + top + 2.5), 0, 0});
                return len;
            }
            case 3 -> {   // elytra: torre, cofre con elytra y cohetes, gran hueco
                int d = 22 + r.nextInt(5), gap = 40 + r.nextInt(15);
                double up = 4 * d, top = 7, len = up + top + gap + 10;
                if (g + len > to || nearCheckpoint(g, g + len, 25)) return -1;
                for (int i = idx(g); i <= idx(g + len) && i < m; i++) {
                    double u = i * DS - g;
                    bump[i] = u < up ? stair(u, d) : u < up + top ? d : 0;
                    if (u >= up + top && u < up + top + gap) zone[i] = GAP;
                    else if (u >= up && u < up + top) zone[i] = NOLUCKY;
                }
                f.add(new int[]{F_CHEST, idx(g + up + top / 2), 0, 0});
                return len;
            }
            case 4 -> {   // parkour
                double len = 20 + r.nextInt(12);
                if (g + len > to || nearCheckpoint(g, g + len, 25)) return -1;
                for (int i = idx(g); i <= idx(g + len) && i < m; i++) zone[i] = STONES;
                int lat = 0, dy = 0;
                for (double u = 2; u < len - 1; u += 3) {
                    lat = Mth.clamp(lat + r.nextInt(3) - 1, -2, 2);
                    dy = u + 4 >= len ? 0 : Mth.clamp(dy + r.nextInt(3) - 1, 0, 2);
                    f.add(new int[]{F_STONE, idx(g + u), lat, dy});
                }
                return len;
            }
            case 10, 11 -> { return flat(g, 26 + r.nextInt(20), to, base, bump, zone, TUNNEL, m); }   // túnel de cristal
            default -> {   // 5 hielo, 6 magma, 7 miel, 8 pasarela de 1 bloque, 9 paneles de cristal
                byte z = (byte) (type == 5 ? ICE : type == 6 ? MAGMA : type == 7 ? HONEY : type == 8 ? NARROW : PANES);
                double len = z == NARROW || z == PANES ? 32 + r.nextInt(22) : z == ICE ? 24 + r.nextInt(12) : 14 + r.nextInt(6);
                return flat(g, len, to, base, bump, zone, z, m);
            }
        }
    }

    // ---------- un carril ----------
    private static int hash(long seed, int x, int z) {
        long v = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        v ^= v >>> 31;
        v *= 0xBF58476D1CE4E5B9L;
        return (int) ((v ^ (v >>> 29)) & 0x7fffffff);
    }

    private static boolean edgeZone(byte z) { return z == GAP || z == STONES || z == NARROW || z == PANES; }

    private static boolean hazard(byte z) { return z == ICE || z == MAGMA || z == HONEY; }

    // estilo de cada carril: borde (bloque + losa) y decoración, igual en todo el recorrido
    private static final Block[] CURB = {Blocks.SMOOTH_QUARTZ, Blocks.STONE_BRICKS, Blocks.POLISHED_ANDESITE, Blocks.SMOOTH_SANDSTONE,
            Blocks.QUARTZ_BLOCK, Blocks.POLISHED_DEEPSLATE, Blocks.MOSSY_COBBLESTONE, Blocks.PURPUR_BLOCK};
    private static final Block[] CURB_SLAB = {Blocks.SMOOTH_QUARTZ_SLAB, Blocks.STONE_BRICK_SLAB, Blocks.POLISHED_ANDESITE_SLAB,
            Blocks.SMOOTH_SANDSTONE_SLAB, Blocks.QUARTZ_SLAB, Blocks.POLISHED_DEEPSLATE_SLAB, Blocks.MOSSY_COBBLESTONE_SLAB, Blocks.PURPUR_SLAB};
    /** 0 farolas, 1 muro de piedra, 2 arbustos, 3 macetas, 4 láminas de cristal, 5 valla con farol de almas, 6 arbolitos, 7 varas del End */
    private static final boolean[] RAIL = {false, true, false, false, true, true, false, false};

    /** Devuelve las columnas ocupadas (x,z → y). Añade a "cand" los sitios buenos para lucky blocks y en lens[ln] el largo. */
    private static Long2IntOpenHashMap lane(Ops ops, long seed, int ln, DyeColor color, int theme, double[] px, double[] pz, double[] hd, double[] base,
                                           double[] off, double[] lift, double[] bump, byte[] zone, List<int[]> feats, int m,
                                           int[][] cand) {
        double[] cx = new double[m], cz = new double[m], hh = new double[m], dist = new double[m], edge = new double[m], tEdge = new double[m];
        for (int i = 0; i < m; i++) {
            cx[i] = px[i] - Math.sin(hd[i]) * off[i];
            cz[i] = pz[i] + Math.cos(hd[i]) * off[i];
            hh[i] = base[i] + lift[i] + bump[i];
            if (i > 0) dist[i] = dist[i - 1] + Math.hypot(cx[i] - cx[i - 1], cz[i] - cz[i - 1]);
        }
        // escalones: nivel entero en cada punto y una losa de 1 bloque justo en cada cambio de un nivel (nunca rampas)
        int[] lvl = new int[m];
        boolean[] halfAt = new boolean[m];
        for (int i = 0; i < m; i++) lvl[i] = (int) Math.floor(hh[i] + 0.5);
        // sin "dientes": un nivel que dura menos de 3 bloques y vuelve al de antes se aplana
        for (int i = 1; i < m; i++) {
            if (lvl[i] == lvl[i - 1]) continue;
            int j = i;
            while (j < m && lvl[j] == lvl[i] && dist[j] - dist[i] < 3) j++;
            if (j < m && lvl[j] == lvl[i - 1] && dist[j] - dist[i] < 3) for (int q = i; q < j; q++) lvl[q] = lvl[i - 1];
        }
        // dos escalones seguidos en la misma dirección: el segundo se retrasa hasta dejar 3 bloques planos en medio
        double lastPc = -1e9;
        int lastDir = 0;
        for (int i = 1; i < m; i++) {
            int dl = lvl[i] - lvl[i - 1];
            if (dl == 0) continue;
            int dir = Integer.signum(dl);
            double pc = (dist[i] + dist[i - 1]) / 2;
            if (Math.abs(dl) == 1 && dir == lastDir && pc - lastPc < 4) {
                for (int j = i; j < m && dist[j] < lastPc + 4; j++) lvl[j] = lvl[i - 1];
                continue;   // el cambio aparece más adelante y se vuelve a mirar ahí
            }
            lastPc = pc;
            lastDir = dir;
        }
        int[] lvHalf = lvl.clone();
        for (int i = 1, j0 = 0; i < m; i++) {
            if (Math.abs(lvl[i] - lvl[i - 1]) != 1) continue;
            double pc = (dist[i] + dist[i - 1]) / 2;
            int low = Math.min(lvl[i], lvl[i - 1]);
            while (j0 < m && dist[j0] < pc - 0.5) j0++;
            for (int j = j0; j < m && dist[j] < pc + 0.5; j++) { halfAt[j] = true; lvHalf[j] = low; }
        }
        for (int i = 0; i < m; i++) hh[i] = (halfAt[i] ? lvHalf[i] : lvl[i]) + 0.5;   // +0.5: el nivel cae en medio del bloque
        double e = 1e9, t = 1e9;
        for (int i = 0; i < m; i++) {
            e = edgeZone(zone[i]) ? 0 : e + DS;
            t = zone[i] != TUNNEL ? 0 : t + DS;
            edge[i] = e;
            tEdge[i] = t;
        }
        e = 1e9;
        t = 1e9;
        for (int i = m - 1; i >= 0; i--) {
            e = edgeZone(zone[i]) ? 0 : e + DS;
            t = zone[i] != TUNNEL ? 0 : t + DS;
            edge[i] = Math.min(edge[i], e);
            tEdge[i] = Math.min(tEdge[i], t);
        }

        // rasterizado por distancia a la línea central: pista d <= 4,5, borde 4,5 < d <= 5,5 (exactamente 1 bloque).
        // Cada columna puede tener varias "pasadas" (la espiral pasa por encima de sí misma): cada pasada se rasteriza
        // entera por su cuenta, así ninguna le "muerde" columnas a la otra.
        LongArrayList passKey = new LongArrayList();
        IntArrayList passIdx = new IntArrayList(), passLast = new IntArrayList();
        it.unimi.dsi.fastutil.floats.FloatArrayList passD = new it.unimi.dsi.fastutil.floats.FloatArrayList();
        Long2IntOpenHashMap lastPass = new Long2IntOpenHashMap();
        lastPass.defaultReturnValue(-1);
        int sameGap = idx(12);
        for (int i = 0; i < m; i++) {
            if (edgeZone(zone[i])) continue;
            int bx = Mth.floor(cx[i]), bz = Mth.floor(cz[i]);
            for (int dx = -6; dx <= 6; dx++)
                for (int dz = -6; dz <= 6; dz++) {
                    int x = bx + dx, z = bz + dz;
                    float d = (float) Math.hypot(x + 0.5 - cx[i], z + 0.5 - cz[i]);
                    if (d > 5.51f) continue;
                    long k = BlockPos.asLong(x, 0, z);
                    int p = lastPass.get(k);
                    if (p >= 0 && i - passLast.getInt(p) <= sameGap) {
                        passLast.set(p, i);
                        if (d < passD.getFloat(p)) { passD.set(p, d); passIdx.set(p, i); }
                    } else {
                        lastPass.put(k, passKey.size());
                        passKey.add(k);
                        passIdx.add(i);
                        passLast.add(i);
                        passD.add(d);
                    }
                }
        }
        Long2IntOpenHashMap occ = new Long2IntOpenHashMap();
        occ.defaultReturnValue(Integer.MIN_VALUE);
        BlockState bed = Blocks.BEDROCK.defaultBlockState(), top = block(color, "concrete"), stripe = block(color, "terracotta"),
                curb = CURB[theme].defaultBlockState(),
                slab = CURB_SLAB[theme].defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM),
                glass = block(color, "stained_glass"), checkTop = Blocks.SMOOTH_QUARTZ.defaultBlockState();
        LongOpenHashSet curbTop = new LongOpenHashSet();   // bordes decorables (x, y, z) (para el patrón simétrico)
        LongOpenHashSet surface = new LongOpenHashSet();   // pista entera (x, y, z), sin losa
        Map<Long, Integer> rail = new LinkedHashMap<>();  // bordes con baranda continua (muro/cristal/valla), clave (x, y, z)
        for (int pp = 0; pp < passKey.size(); pp++) {
            long k = passKey.getLong(pp);
            int i = passIdx.getInt(pp), x = BlockPos.getX(k), z = BlockPos.getZ(k);
            float d = passD.getFloat(pp);
            byte zn = zone[i];
            boolean isCurb = d > 4.51f;
            // inicio y final del carril cortados en recto (sin la punta redondeada)
            if (i == 0 && (x + 0.5 - cx[0]) * Math.cos(hd[0]) + (z + 0.5 - cz[0]) * Math.sin(hd[0]) < 0) continue;
            if (i == m - 1 && (x + 0.5 - cx[i]) * Math.cos(hd[i]) + (z + 0.5 - cz[i]) * Math.sin(hd[i]) > 0) continue;
            // bordes rotos cerca de huecos: faltan columnas al azar (nunca el centro) y quedan escombros flotando debajo
            if (edge[i] < 4 && d > 1.5f && hash(seed, x, z) % 100 < (int) ((1 - edge[i] / 4) * 75)) continue;   // borde roto
            int yb = (int) Math.floor(hh[i]);
            boolean half = zn != CHECK && halfAt[i];
            occPut(occ, x, z, yb);
            ops.set(x, yb - 1, z, bed);
            if (zn == TUNNEL) arch(ops, color, x, yb, z, d, tEdge[i] < 1.6, dist[i]);
            if (isCurb) {
                ops.set(x, yb, z, curb);
                if (half) ops.set(x, yb + 1, z, slab);
                int ct = yb + (half ? 1 : 0);
                if (hazard(zn)) {   // paredes de cristal: no se puede esquivar
                    for (int y = 1; y <= 3; y++) ops.set(x, ct + y, z, glass);
                } else if (zn != CHECK && zn != TUNNEL && edge[i] > 6) {
                    if (RAIL[theme] && !half) rail.put(BlockPos.asLong(x, yb, z), yb);
                    else if (!RAIL[theme] && !half) curbTop.add(BlockPos.asLong(x, ct, z));
                }
                continue;
            }
            BlockState s = switch (zn) {
                case ICE -> ((x + z) & 1) == 0 ? Blocks.PACKED_ICE.defaultBlockState() : Blocks.BLUE_ICE.defaultBlockState();
                case MAGMA -> Blocks.MAGMA_BLOCK.defaultBlockState();
                case HONEY -> Blocks.HONEY_BLOCK.defaultBlockState();
                case CHECK -> checkTop;
                default -> d > 3.5f ? stripe : top;
            };
            ops.set(x, yb, z, s);
            if (half) ops.set(x, yb + 1, z, hazard(zn) ? s : slab);
            else if ((zn == NORMAL || zn == TUNNEL || hazard(zn)) && d <= 3.5f) surface.add(BlockPos.asLong(x, yb, z));
            if (zn == CHECK && Math.abs(i * DS - nearestCp(i * DS)) < 1.3)   // 3 filas de placas
                ops.set(x, yb + 1, z, Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE.defaultBlockState());
        }
        rails(ops, theme, color, rail);
        // decoración del borde: patrón fijo y simétrico (a la misma distancia, en los dos lados)
        if (!RAIL[theme]) {
            double every = theme == 2 || theme == 3 || theme == 7 ? 4 : theme == 6 ? 10 : 8, nextD = every / 2;
            for (int i = 0; i < m; i++) {
                if (dist[i] < nextD) continue;
                nextD += every;
                if ((zone[i] != NORMAL && zone[i] != NOLUCKY) || edge[i] <= 6) continue;
                double nx = -Math.sin(hd[i]), nz = Math.cos(hd[i]);
                int yi = (int) Math.floor(hh[i]);
                for (int side = -1; side <= 1; side += 2)
                    found:
                    for (double w : new double[]{5.0, 5.3, 4.8, 5.45}) {
                        int x = Mth.floor(cx[i] + nx * side * w), z = Mth.floor(cz[i] + nz * side * w);
                        for (int ct : new int[]{yi, yi - 1, yi + 1})
                            if (curbTop.contains(BlockPos.asLong(x, ct, z))) { deco(ops, seed, theme, x, ct + 1, z); break found; }
                    }
            }
        }
        for (double cp : cps) torii(ops, cx, cz, hd, hh, idx(cp), m);

        // pasarelas de 1 bloque / de paneles de cristal (4-conectadas, planas)
        Map<Long, Integer> walk = new LinkedHashMap<>();
        Map<Long, Byte> walkType = new HashMap<>();
        int px0 = Integer.MIN_VALUE, pz0 = 0, py0 = 0;
        for (int i = 0; i < m; i++) {
            if (zone[i] != NARROW && zone[i] != PANES) { px0 = Integer.MIN_VALUE; continue; }
            int x = Mth.floor(cx[i]), z = Mth.floor(cz[i]), y = px0 == Integer.MIN_VALUE ? (int) Math.floor(hh[i]) : py0;
            if (px0 != Integer.MIN_VALUE && x != px0 && z != pz0) {
                walk.put(BlockPos.asLong(px0, 0, z), y);
                walkType.put(BlockPos.asLong(px0, 0, z), zone[i]);
            }
            walk.put(BlockPos.asLong(x, 0, z), y);
            walkType.put(BlockPos.asLong(x, 0, z), zone[i]);
            px0 = x;
            pz0 = z;
            py0 = y;
        }
        BlockState pane = block(color, "stained_glass_pane");
        for (Map.Entry<Long, Integer> w : walk.entrySet()) {
            long k = w.getKey();
            int x = BlockPos.getX(k), z = BlockPos.getZ(k), y = w.getValue();
            occPut(occ, x, z, y);
            if (walkType.get(k) == NARROW) {
                ops.set(x, y, z, top);
                ops.set(x, y - 1, z, bed);
            } else ops.set(x, y, z, connect(pane, walk, x, z));
        }

        // sitios para lucky blocks (por índice de la espina): el bloque entero de la pista más cercano a la línea central
        // (en cand[3] la distancia lateral en milésimas: cuanto menos, más centrado). También en curvas y pendientes.
        double total = dist[m - 1];
        int[][] cross = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int i = 0; i < m; i++) {
            cand[1][i] = Integer.MIN_VALUE;
            byte zn = zone[i];
            if ((zn != NORMAL && zn != TUNNEL && !hazard(zn)) || edge[i] < 6 || dist[i] < 20 || dist[i] > total - 25
                    || nearCheckpoint(i * DS, i * DS, 15)) continue;
            int x = Mth.floor(cx[i]), z = Mth.floor(cz[i]), y0 = (int) Math.floor(hh[i]), y = Integer.MIN_VALUE;
            for (int yy : new int[]{y0, y0 - 1, y0 + 1}) if (surface.contains(BlockPos.asLong(x, yy, z))) { y = yy; break; }
            if (y == Integer.MIN_VALUE) continue;
            double lat = (x + 0.5 - cx[i]) * -Math.sin(hd[i]) + (z + 0.5 - cz[i]) * Math.cos(hd[i]);
            // en escalones: solo en el bloque del medio (delante y detrás, suelo entero al mismo nivel)
            int ia = Math.max(0, i - 2), ib = Math.min(m - 1, i + 2);
            double tx = cx[ib] - cx[ia], tz = cz[ib] - cz[ia], tl = Math.max(1e-6, Math.hypot(tx, tz));
            tx /= tl;
            tz /= tl;
            if (!surface.contains(BlockPos.asLong(Mth.floor(x + 0.5 + tx), y, Mth.floor(z + 0.5 + tz)))
                    || !surface.contains(BlockPos.asLong(Mth.floor(x + 0.5 - tx), y, Mth.floor(z + 0.5 - tz)))) continue;
            int mask = 0;
            for (int q = 0; q < 4; q++) if (surface.contains(BlockPos.asLong(x + cross[q][0], y, z + cross[q][1]))) mask |= 1 << q;
            cand[0][i] = x;
            cand[1][i] = y;
            cand[2][i] = z;
            cand[3][i] = (int) Math.round(Math.abs(lat) * 1000);
            cand[4][i] = mask;
        }

        // pruebas
        for (int[] f : feats) {
            int i = Math.min(m - 1, f[1]);
            int x = Mth.floor(cx[i]), z = Mth.floor(cz[i]), y = (int) Math.floor(hh[i]);
            switch (f[0]) {
                case F_WATER -> ops.set(x, y, z, Blocks.WATER.defaultBlockState());
                case F_SLIME -> ops.set(x, y, z, Blocks.SLIME_BLOCK.defaultBlockState());   // un solo bloque, como el agua
                case F_CHEST -> {
                    BlockPos cp = new BlockPos(x, y + 1, z);
                    ops.set(x, y + 1, z, Blocks.CHEST.defaultBlockState());
                    ops.post.add(l -> {
                        if (l.getBlockEntity(cp) instanceof ChestBlockEntity ch) {
                            ch.setItem(12, new ItemStack(Items.ELYTRA));
                            ch.setItem(14, new ItemStack(Items.FIREWORK_ROCKET, 16));
                        }
                    });
                }
                case F_STONE -> {
                    double nx = -Math.sin(hd[i]), nz = Math.cos(hd[i]);
                    int sx = Mth.floor(cx[i] + nx * f[2]), sz = Mth.floor(cz[i] + nz * f[2]);
                    ops.set(sx, y + f[3], sz, top);
                    occPut(occ, sx, sz, y + f[3]);
                    for (int k = 0; k < 2; k++) {   // cristales flotando alrededor, lejos de la línea de saltos
                        int lat = (hash(seed, sx + k, sz) % 2 == 0 ? 1 : -1) * (4 + hash(seed, sz, sx + k) % 5);
                        int gx = Mth.floor(cx[i] + nx * lat), gz = Mth.floor(cz[i] + nz * lat), gy = y - 2 + hash(seed, gx, gz) % 7;
                        DyeColor gc = DyeColor.values()[hash(seed, gz, gx) % 16];
                        ops.set(gx, gy, gz, hash(seed, gx, gy) % 3 == 0 ? block(gc, "stained_glass") : block(gc, "stained_glass_pane"));
                    }
                }
                default -> {}
            }
        }
        return occ;
    }

    /**
     * Guarda la altura del carril en la columna (x, z). Si el carril pasa más de una vez por la misma columna a otra altura
     * (la espiral), cada pasada va en su propia ranura: claves (x, 0, z), (x, 1, z), (x, 2, z)…
     */
    static void occPut(Long2IntOpenHashMap occ, int x, int z, int y) {
        for (int slot = 0; slot < 6; slot++) {
            long k = BlockPos.asLong(x, slot, z);
            int v = occ.get(k);
            if (v == Integer.MIN_VALUE || Math.abs(v - y) < 5) { occ.put(k, y); return; }
        }
    }

    private static double nearestCp(double s) {
        double b = 0, bd = Double.MAX_VALUE;
        for (double cp : cps) if (Math.abs(cp - s) < bd) { bd = Math.abs(cp - s); b = cp; }
        return b;
    }

    /** Túnel: medio cilindro de cristal sobre la calle, con costillas del color del carril y entradas de hormigón/terracota/lana. */
    private static void arch(Ops ops, DyeColor color, int x, int yb, int z, float d, boolean entrance, double dist) {
        double rad = 5.6;
        int hi = (int) Math.floor(Math.sqrt(Math.max(0, rad * rad - d * d)));
        int lo = (int) Math.floor(Math.sqrt(Math.max(0, rad * rad - (d + 0.8) * (d + 0.8))));
        if (d > 4.51f) lo = 0;
        boolean rib = ((int) Math.floor(dist / 4)) % 3 == 0;
        for (int v = Math.max(lo, 1); v <= hi + 1; v++) {
            BlockState s;
            if (entrance) {
                String kind = switch (Math.floorMod(v + (int) d, 3)) { case 0 -> "concrete"; case 1 -> "terracotta"; default -> "wool"; };
                s = block(Math.floorMod(v, 2) == 0 ? color : DyeColor.WHITE, kind);
            } else s = rib ? block(color, "concrete") : Blocks.GLASS.defaultBlockState();
            ops.set(x, yb + v, z, s);
        }
    }

    /** Baranda continua (muro de piedra, láminas de cristal o valla) conectada a lo largo del borde, con faroles. */
    private static void rails(Ops ops, int theme, DyeColor color, Map<Long, Integer> rail) {
        if (rail.isEmpty()) return;
        BlockState baseState = switch (theme) {
            case 1 -> Blocks.STONE_BRICK_WALL.defaultBlockState();
            case 4 -> block(color, "stained_glass_pane");
            default -> Blocks.DARK_OAK_FENCE.defaultBlockState();
        };
        for (Map.Entry<Long, Integer> e : rail.entrySet()) {
            long k = e.getKey();
            int x = BlockPos.getX(k), z = BlockPos.getZ(k), y = e.getValue();
            boolean north = rail.containsKey(BlockPos.asLong(x, y, z - 1)), south = rail.containsKey(BlockPos.asLong(x, y, z + 1)),
                    west = rail.containsKey(BlockPos.asLong(x - 1, y, z)), east = rail.containsKey(BlockPos.asLong(x + 1, y, z));
            BlockState s;
            if (theme == 1) {
                boolean straight = (north && south && !east && !west) || (east && west && !north && !south);
                s = baseState.setValue(WallBlock.NORTH_WALL, north ? WallSide.LOW : WallSide.NONE).setValue(WallBlock.SOUTH_WALL, south ? WallSide.LOW : WallSide.NONE)
                        .setValue(WallBlock.WEST_WALL, west ? WallSide.LOW : WallSide.NONE).setValue(WallBlock.EAST_WALL, east ? WallSide.LOW : WallSide.NONE)
                        .setValue(WallBlock.UP, !straight);
            } else s = baseState.setValue(BlockStateProperties.NORTH, north).setValue(BlockStateProperties.SOUTH, south)
                    .setValue(BlockStateProperties.WEST, west).setValue(BlockStateProperties.EAST, east);
            ops.set(x, y + 1, z, s);
            if (theme != 4 && Math.floorMod(x * 7 + z * 13, 9) == 0)
                ops.set(x, y + 2, z, theme == 5 ? Blocks.SOUL_LANTERN.defaultBlockState() : Blocks.LANTERN.defaultBlockState());
        }
    }

    private static BlockState connect(BlockState pane, Map<Long, Integer> walk, int x, int z) {
        return pane.setValue(BlockStateProperties.NORTH, walk.containsKey(BlockPos.asLong(x, 0, z - 1)))
                .setValue(BlockStateProperties.SOUTH, walk.containsKey(BlockPos.asLong(x, 0, z + 1)))
                .setValue(BlockStateProperties.WEST, walk.containsKey(BlockPos.asLong(x - 1, 0, z)))
                .setValue(BlockStateProperties.EAST, walk.containsKey(BlockPos.asLong(x + 1, 0, z)));
    }

    /** Torii japonés sobre la franja del checkpoint: postes de madera carmesí, viga de vallas con faroles y techo con losas. */
    private static void torii(Ops ops, double[] cx, double[] cz, double[] hd, double[] hh, int i, int m) {
        if (i < 0 || i >= m) return;
        double nx = -Math.sin(hd[i]), nz = Math.cos(hd[i]);
        int y = (int) Math.floor(hh[i]);
        boolean alongZ = Math.abs(nz) > Math.abs(nx);
        BlockState post = Blocks.STRIPPED_CRIMSON_STEM.defaultBlockState(), plank = Blocks.CRIMSON_PLANKS.defaultBlockState(),
                fence = Blocks.CRIMSON_FENCE.defaultBlockState().setValue(alongZ ? BlockStateProperties.NORTH : BlockStateProperties.EAST, true)
                        .setValue(alongZ ? BlockStateProperties.SOUTH : BlockStateProperties.WEST, true),
                slabTop = Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP),
                lantern = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
        for (int w = -7; w <= 7; w++) {
            int x = Mth.floor(cx[i] + nx * w), z = Mth.floor(cz[i] + nz * w);
            int aw = Math.abs(w);
            if (aw == 5) for (int v = 1; v <= 5; v++) ops.set(x, y + v, z, post);
            if (aw < 5) ops.set(x, y + 4, z, fence);
            if (aw <= 6) ops.set(x, y + 6, z, plank);
            if (aw == 7) ops.set(x, y + 6, z, slabTop);
            if (aw == 6) ops.set(x, y + 7, z, Blocks.DARK_OAK_SLAB.defaultBlockState());
            if (aw == 2) ops.set(x, y + 3, z, lantern);
            if (w == 0) ops.set(x, y + 5, z, Blocks.GOLD_BLOCK.defaultBlockState());
        }
    }

    /** Decoración espaciada del borde (siempre la misma en cada carril). */
    private static void deco(Ops ops, long seed, int theme, int x, int y, int z) {
        int hsh = hash(seed, x, z);
        switch (theme) {
            case 0 -> {   // farola
                ops.set(x, y, z, Blocks.DARK_OAK_FENCE.defaultBlockState());
                ops.set(x, y + 1, z, Blocks.DARK_OAK_FENCE.defaultBlockState());
                ops.set(x, y + 2, z, Blocks.LANTERN.defaultBlockState());
            }
            case 2 -> ops.set(x, y, z, leaves(hsh % 3 == 0 ? Blocks.FLOWERING_AZALEA_LEAVES : Blocks.AZALEA_LEAVES));   // arbusto
            case 3 -> ops.set(x, y, z, FLOWERS[hsh % FLOWERS.length].defaultBlockState());   // maceta
            case 6 -> {   // arbolito
                ops.set(x, y, z, Blocks.OAK_LOG.defaultBlockState());
                ops.set(x, y + 1, z, leaves(Blocks.OAK_LEAVES));
                ops.set(x, y + 2, z, leaves(Blocks.OAK_LEAVES));
            }
            default -> ops.set(x, y, z, Blocks.END_ROD.defaultBlockState());   // vara del End
        }
    }

    private static final Block[] FLOWERS = {Blocks.POTTED_POPPY, Blocks.POTTED_DANDELION, Blocks.POTTED_BLUE_ORCHID, Blocks.POTTED_ALLIUM,
            Blocks.POTTED_AZURE_BLUET, Blocks.POTTED_RED_TULIP, Blocks.POTTED_OXEYE_DAISY, Blocks.POTTED_CORNFLOWER};

    private static BlockState leaves(Block b) { return b.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true); }

    /** Plataforma de salida (separada del lobby), una franja de color por carril. */
    private static void startArea(Ops ops, int n, DyeColor[] cols) {
        int w = (int) Math.ceil((n - 1) * SLOT / 2.0) + 6;
        BlockState top = Blocks.WHITE_CONCRETE.defaultBlockState(), bed = Blocks.BEDROCK.defaultBlockState();
        for (int x = START_X - 8; x <= START_X; x++)
            for (int z = -w; z <= w + 1; z++) {
                ops.set(x, Y, z, top);
                ops.set(x, Y - 1, z, bed);
            }
        for (int k = 0; k < n; k++) {
            int zc = Mth.floor(slotOff(k, n) + 0.5);
            for (int z = zc - 4; z <= zc + 4; z++) {
                for (int x = START_X - 6; x <= START_X - 2; x++) ops.set(x, Y, z, block(cols[k], "concrete"));
                for (int x = START_X + 7; x <= START_X + 8; x++)   // línea de salida a cuadros
                    ops.set(x, Y, z, ((x + z) & 1) == 0 ? Blocks.BLACK_CONCRETE.defaultBlockState() : Blocks.WHITE_CONCRETE.defaultBlockState());
            }
            ops.set(START_X - 7, Y + 1, zc - 4, Blocks.LANTERN.defaultBlockState());
            ops.set(START_X - 7, Y + 1, zc + 4, Blocks.LANTERN.defaultBlockState());
        }
    }

    /** Meta tras una recta de 100 bloques: solo una franja de 5 bloques a cuadros blancos y negros con 3 filas de placas de oro en medio. */
    private static void finish(Ops ops, double[] px, double[] pz, double[] hd, double[] base, double half, int m) {
        int e = m - 1, y = (int) Math.floor(base[e] + 0.5);
        double tx = Math.cos(hd[e]), tz = Math.sin(hd[e]), nx = -tz, nz = tx;
        BlockState bed = Blocks.BEDROCK.defaultBlockState();
        Long2IntOpenHashMap col = new Long2IntOpenHashMap();
        for (double d = 0; d < 5; d += 0.25)
            for (double w = -half; w <= half; w += 0.25) {
                int x = Mth.floor(px[e] + tx * d + nx * w), z = Mth.floor(pz[e] + tz * d + nz * w);
                long k = BlockPos.asLong(x, 0, z);
                int t = d >= 1 && d < 4 ? 1 : 0;   // 1 = con placa
                if (!col.containsKey(k) || t == 1) col.put(k, t);
            }
        for (Long2IntMap.Entry en : col.long2IntEntrySet()) {
            int x = BlockPos.getX(en.getLongKey()), z = BlockPos.getZ(en.getLongKey());
            ops.set(x, y, z, ((x + z) & 1) == 0 ? Blocks.BLACK_CONCRETE.defaultBlockState() : Blocks.WHITE_CONCRETE.defaultBlockState());
            ops.set(x, y - 1, z, bed);
            if (en.getIntValue() == 1) ops.set(x, y + 1, z, Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE.defaultBlockState());
        }
    }
}
