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
import net.minecraft.core.Direction;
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

    public static final int Y = 100, START_X = 1500, SLOT = 14, GEN = 12;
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
        int optLen = 1000, optN;   // optN: jugadores elegidos en el lobby (0 = ninguno aún)
        boolean optRace, optKeep;
        /** Chunks donde hay (o hubo) circuito: al regenerar se barren enteros. */
        final LongOpenHashSet touched = new LongOpenHashSet();
        /** Lucky blocks de cada carril del circuito actual. */
        final List<long[]> lucky = new ArrayList<>();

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
            d.optN = t.getInt("optN");
            for (long c : t.getLongArray("touched")) d.touched.add(c);
            for (int k = 0; t.contains("lucky" + k); k++) d.lucky.add(t.getLongArray("lucky" + k));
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
            t.putInt("optN", optN);
            t.putLongArray("touched", touched.toLongArray());
            for (int k = 0; k < lucky.size(); k++) t.putLongArray("lucky" + k, lucky.get(k));
            return t;
        }
    }

    static final class Ops {
        final LongArrayList pos = new LongArrayList();
        final List<BlockState> st = new ArrayList<>();
        final List<Consumer<ServerLevel>> post = new ArrayList<>();
        /** Lucky blocks de cada carril (para la estrella de romperlos todos). */
        final List<long[]> lucky = new ArrayList<>();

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
            all.lucky.addAll(c.lucky);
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
        Data dl = Data.get(l);   // lucky blocks de cada carril (estrella por romperlos todos)
        dl.lucky.clear();
        dl.lucky.addAll(ops.lucky);
        dl.setDirty();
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
                // barra de colores: morada al borrar; al construir pasa de rojo a naranja, amarillo, verde y azul
                var col = wiping ? net.minecraft.world.BossEvent.BossBarColor.PURPLE : f < 0.5f ? net.minecraft.world.BossEvent.BossBarColor.RED
                        : f < 0.7f ? net.minecraft.world.BossEvent.BossBarColor.YELLOW : f < 0.9f ? net.minecraft.world.BossEvent.BossBarColor.GREEN
                        : net.minecraft.world.BossEvent.BossBarColor.BLUE;
                bar.setColor(col);
                int pc = Math.min(100, (int) (f * 100));
                int[] rgb = {0xFF5555, 0xFFAA00, 0xFFFF55, 0x55FF55, 0x55FFFF, 0x5555FF, 0xFF55FF};
                net.minecraft.network.chat.MutableComponent pct = Component.literal("");
                String num = pc + "%";
                for (int q = 0; q < num.length(); q++)
                    pct.append(Component.literal(String.valueOf(num.charAt(q))).withColor(rgb[(q + server.getTickCount() / 10) % rgb.length]));
                bar.setName(Component.translatable(wiping ? "msg.justaluckyblock.race_wiping" : "msg.justaluckyblock.race_building", pct)
                        .withColor(wiping ? 0xDD88FF : 0xFFD700));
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
                        if (lobbyArea(mp) || LuckyArena.inRoom(mp)) continue;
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
            if (e.getZ() < -2500 || LuckyArena.inRoom(e.blockPosition())) continue;   // sala de preparación y arena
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
        Data d = Data.get(l);   // con todo lo marcado en el lobby: jugadores, largo y opciones
        int n = d.optN > 0 ? d.optN : d.last;
        if (n <= 0) return Component.translatable("msg.justaluckyblock.race_none");
        return start(l, n) ? Component.translatable("msg.justaluckyblock.race_start", n) : Component.translatable("msg.justaluckyblock.race_busy");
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
        clearGate(l);   // ya no hay pared de cristal: se quitan las que hayan quedado de antes
        FROZEN.clear();
        DyeColor[] cols = colorsFor(d.seed, n);
        Map<UUID, DyeColor> laneColor = new HashMap<>();
        Map<UUID, Integer> laneIdx = new HashMap<>();
        for (int i = 0; i < ps.size(); i++) {
            ServerPlayer p = ps.get(i);
            int lane = lanes.get(i % n);
            laneColor.put(p.getUUID(), cols[lane]);
            laneIdx.put(p.getUUID(), lane);
            BlockPos sp = laneStart(lane, n);
            p.teleportTo(l, sp.getX() + 0.5, sp.getY(), sp.getZ() + 0.5, -90f, 0f);
            freeze(p, new net.minecraft.world.phys.Vec3(sp.getX() + 0.5, sp.getY(), sp.getZ() + 0.5));
            p.setRespawnPosition(Level.OVERWORLD, sp, -90f, true, false);
            p.sendSystemMessage(Component.translatable("msg.justaluckyblock.your_lane", lane + 1,
                    Component.translatable("color.minecraft." + cols[lane].getName())).withColor(cols[lane].getTextColor()));
        }
        LuckyGame.begin(l, ps, laneColor, laneIdx, d.lucky, d.len, d.optKeep, d.optRace);
        for (int k = 0; k < 5; k++) {   // cuenta atrás desde 5
            int left = 5 - k;
            LuckyEvents.later(20 + k * 20, () -> title(l, Component.literal(String.valueOf(left)).withColor(left <= 3 ? 0xFF5555 : 0xFFDD55),
                    SoundEvents.NOTE_BLOCK_PLING.value(), left <= 3 ? 1.5f : 1f));
        }
        LuckyEvents.later(120, () -> {
            unfreezeAll(l.getServer());   // ¡0! ya se pueden mover
            title(l, Component.translatable("msg.justaluckyblock.go").withColor(0x55FF55), SoundEvents.NOTE_BLOCK_PLING.value(), 2f);
        });
        return Component.translatable("msg.justaluckyblock.race_go", ps.size());
    }

    // ---------- salida: quietos durante la cuenta atrás (pueden mirar y saltar, no moverse) ----------
    private static final Map<UUID, net.minecraft.world.phys.Vec3> FROZEN = new HashMap<>();
    private static final ResourceLocation FREEZE_ID = JustALuckyBlock.id("start_freeze");

    private static void freeze(ServerPlayer p, net.minecraft.world.phys.Vec3 at) {
        FROZEN.put(p.getUUID(), at);
        var a = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        if (a != null) a.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(FREEZE_ID, -1.0,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    private static void unfreezeAll(MinecraftServer server) {
        for (UUID u : FROZEN.keySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(u);
            if (p == null) continue;
            var a = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
            if (a != null) a.removeModifier(FREEZE_ID);
        }
        FROZEN.clear();
    }

    /** Cada tick: si alguien congelado se desplazó (salto con impulso, empujón…), vuelve a su sitio sin tocar la cámara ni la altura. */
    private static void holdFrozen(MinecraftServer server) {
        if (FROZEN.isEmpty()) return;
        for (var e : FROZEN.entrySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) continue;
            var at = e.getValue();
            if (Math.abs(p.getX() - at.x) > 0.15 || Math.abs(p.getZ() - at.z) > 0.15) {
                p.setDeltaMovement(0, p.getDeltaMovement().y, 0);
                p.teleportTo(at.x, p.getY(), at.z);
            }
            p.setSprinting(false);
        }
    }

    /** Quita todo el cristal blanco de la salida (de cualquier pared anterior, sea del nº de carriles que sea). */
    static void clearGate(ServerLevel l) {
        int z0 = laneStart(0, 8).getZ() - 12, z1 = laneStart(7, 8).getZ() + 12;
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int x = START_X + 4; x <= START_X + 8; x++)
            for (int z = z0; z <= z1; z++)
                for (int y = Y - 1; y <= Y + 7; y++)
                    if (l.getBlockState(mp.set(x, y, z)).is(Blocks.WHITE_STAINED_GLASS)) l.setBlock(mp, Blocks.AIR.defaultBlockState(), 3);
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

    private static final Map<UUID, net.minecraft.world.phys.Vec3> LAST_POS = new HashMap<>();

    /**
     * Placa de oro sobre cuarzo = checkpoint (reapareces ahí). Placa de oro sobre los cuadros = meta: quien la toque va directo
     * a la sala de preparación. Se mira cada tick y todo el tramo recorrido desde el tick anterior (corriendo no se salta ninguna placa).
     */
    static void checkPlayers(MinecraftServer server) {
        holdFrozen(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            net.minecraft.world.phys.Vec3 now = p.position(), prev = LAST_POS.put(p.getUUID(), now);
            if (p.level().dimension() != Level.OVERWORLD || p.isSpectator()) continue;
            if (prev == null || prev.distanceToSqr(now) > 64) prev = now;   // teletransporte: solo donde está
            int steps = Math.max(1, (int) Math.ceil(prev.distanceTo(now) / 0.3));
            BlockPos cp = null;
            boolean fin = false;
            for (int k = 0; k <= steps && !fin; k++) {
                BlockPos at = BlockPos.containing(prev.lerp(now, k / (double) steps).add(0, 0.01, 0));
                BlockState s = p.level().getBlockState(at);
                if (finishPlate(p.level(), at, s)) fin = true;
                else if (s.is(Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE)) cp = at;
            }
            if (fin) {
                if (LuckyGame.active()) LuckyGame.onFinish(p);
                else if (FINISHED.add(p.getUUID())) {
                    server.getPlayerList().broadcastSystemMessage(Component.translatable("msg.justaluckyblock.finished", p.getDisplayName(), FINISHED.size())
                            .withColor(0xFFD700), false);
                    p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1f, 1f);
                }
                if (!LuckyArena.inRoom(p.blockPosition())) {   // siempre, esté o no en una partida
                    if (!LuckyGame.active()) p.setRespawnPosition(Level.OVERWORLD, null, 0f, false, false);
                    LuckyArena.sendToRoom(p);
                }
                LAST_POS.put(p.getUUID(), p.position());
            } else if (cp != null && !cp.equals(p.getRespawnPosition())) {
                p.setRespawnPosition(Level.OVERWORLD, cp, p.getYRot(), true, false);
                p.displayClientMessage(Component.translatable("msg.justaluckyblock.checkpoint").withColor(0xFFD700), true);
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.MASTER, 1f, 1.6f);
            }
        }
    }

    // =====================================================================
    // Generador
    // =====================================================================
    private static final byte NORMAL = 0, GAP = 1, STONES = 2, ICE = 3, MAGMA = 4, HONEY = 5, NARROW = 6, PANES = 7, NOLUCKY = 8,
            CHECK = 9, TUNNEL = 10;
    private static final int F_WATER = 1, F_SLIME = 2, F_CHEST = 3, F_STONE = 4, F_GEYSER = 5, F_SPIN = 6, F_BELT = 7, F_EJECT = 8;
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

    // ---------- trazado: rectas alineadas a los ejes unidas por curvas de 90° ----------
    /** Tramo de la espina. kind: 0 normal, 1 espiral. */
    private record Seg(boolean arc, double s0, double len, double x0, double z0, double h0, int turn, double rad, int kind) {}

    private static final class Path {
        final List<Seg> segs = new ArrayList<>();
        final List<double[]> helixCenters = new ArrayList<>();
        double x, z, h, s;

        void straight(double len, int kind) {
            if (len <= 0) return;
            segs.add(new Seg(false, s, len, x, z, h, 0, 0, kind));
            x = half2(x + Math.cos(h) * len);
            z = half2(z + Math.sin(h) * len);
            s += len;
        }

        /** Curva de 90°; antes alarga la recta anterior medio bloque si hace falta para que el centro quede en medio bloque. */
        void arc(int turn, double rad, int kind) {
            double[] e = arcEnd(x, z, h, turn, rad);
            boolean ns = Math.abs(Math.sin(h + turn * Math.PI / 2)) > 0.5;   // nueva dirección N/S: el eje lateral es x
            double lat = ns ? e[0] : e[1];
            if (Math.abs(lat - Math.floor(lat) - 0.5) > 0.01 && !segs.isEmpty() && !segs.get(segs.size() - 1).arc()) {
                Seg last = segs.remove(segs.size() - 1);
                x = last.x0();
                z = last.z0();
                s = last.s0();
                straight(last.len() + 0.5, last.kind());
            }
            double nx = -Math.sin(h) * turn, nz = Math.cos(h) * turn;
            if (kind == 1) helixCenters.add(new double[]{x + nx * rad, z + nz * rad});
            segs.add(new Seg(true, s, rad * Math.PI / 2, x, z, h, turn, rad, kind));
            e = arcEnd(x, z, h, turn, rad);
            x = e[0];
            z = e[1];
            h += turn * Math.PI / 2;
            s += rad * Math.PI / 2;
        }

        static double half2(double v) { return Math.round(v * 2) / 2.0; }

        static double[] arcEnd(double x, double z, double h, int turn, double rad) {
            double nx = -Math.sin(h) * turn, nz = Math.cos(h) * turn, cx = x + nx * rad, cz = z + nz * rad;
            double h1 = h + turn * Math.PI / 2, mx = -Math.sin(h1) * turn, mz = Math.cos(h1) * turn;
            return new double[]{half2(cx - mx * rad), half2(cz - mz * rad)};
        }

        /** Posición y rumbo en s. */
        void at(double ss, double[] out, int[] hint) {
            int k = hint[0];
            while (k < segs.size() - 1 && ss >= segs.get(k).s0() + segs.get(k).len()) k++;
            hint[0] = k;
            Seg g = segs.get(k);
            double u = Mth.clamp(ss - g.s0(), 0, g.len());
            if (!g.arc()) {
                out[0] = g.x0() + Math.cos(g.h0()) * u;
                out[1] = g.z0() + Math.sin(g.h0()) * u;
                out[2] = g.h0();
            } else {
                double nx = -Math.sin(g.h0()) * g.turn(), nz = Math.cos(g.h0()) * g.turn();
                double cx = g.x0() + nx * g.rad(), cz = g.z0() + nz * g.rad(), hh = g.h0() + g.turn() * u / g.rad();
                out[0] = cx + Math.sin(hh) * g.turn() * g.rad();
                out[1] = cz - Math.cos(hh) * g.turn() * g.rad();
                out[2] = hh;
            }
        }
    }

    /** Intervalo libre de una recta (para cruces y pruebas). */
    private record Free(double a, double b) {}

    /** Largo libre de la cadena entre s0 y s1 (solo cuenta lo que está dentro de los trozos libres). */
    private static double freeLen(List<Free> ch, double s0, double s1) {
        double u = 0;
        for (Free f : ch) {
            double a = Math.max(f.a(), s0), b = Math.min(f.b(), s1);
            if (b > a) u += b - a;
        }
        return u;
    }

    /** Posición s donde, desde s0, se llevan recorridos "len" bloques libres. */
    private static double freeAt(List<Free> ch, double s0, double len) {
        double left = len;
        for (Free f : ch) {
            double a = Math.max(f.a(), s0);
            if (f.b() <= a) continue;
            if (f.b() - a >= left) return a + left;
            left -= f.b() - a;
        }
        return ch.get(ch.size() - 1).b();
    }

    /**
     * A dónde va cada carril en un cruce: 0 todo al revés, 1 los extremos se cambian (por encima y por debajo de todos),
     * 2 todos se corren un sitio y el último cruza a la otra punta, 3 mezcla al azar, 4 parejas vecinas que se cambian.
     */
    private static int[] crossPattern(Random r, int n, int type) {
        int[] d = new int[n];
        for (int k = 0; k < n; k++) d[k] = k;
        switch (n == 2 ? 0 : type) {
            case 0 -> { for (int k = 0; k < n; k++) d[k] = n - 1 - k; }
            case 1 -> { d[0] = n - 1; d[n - 1] = 0; }
            case 2 -> {
                boolean right = r.nextBoolean();
                for (int k = 0; k < n; k++) d[k] = Math.floorMod(k + (right ? 1 : -1), n);
            }
            case 3 -> {
                do {
                    for (int k = n - 1; k > 0; k--) { int q = r.nextInt(k + 1), t = d[k]; d[k] = d[q]; d[q] = t; }
                } while (isIdentity(d));
            }
            default -> {
                int forced = r.nextInt(n - 1);
                for (int k = 0; k + 1 < n; k++)
                    if (d[k] == k && d[k + 1] == k + 1 && (r.nextFloat() < 0.8 || k == forced)) { d[k] = k + 1; d[k + 1] = k; }
            }
        }
        return d;
    }

    private static boolean isIdentity(int[] d) {
        for (int k = 0; k < d.length; k++) if (d[k] != k) return false;
        return true;
    }

    /**
     * Altura de cada carril durante el cruce: dos carriles cuyos caminos se cortan quedan siempre a 6 o más de distancia.
     * Se reparten en "pisos" donde nadie se cruza (cada piso, en orden creciente de destino); los que no cruzan a nadie, a 0.
     */
    private static int[] crossHeights(int[] dst, int n, int sign) {
        int[] cls = new int[n];
        List<Integer> lastDst = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            int c = 0;
            while (c < lastDst.size() && lastDst.get(c) > dst[k]) c++;
            if (c == lastDst.size()) lastDst.add(dst[k]); else lastDst.set(c, dst[k]);
            cls[k] = c;
        }
        int nc = lastDst.size();
        int[] h = new int[n];
        for (int k = 0; k < n; k++) {
            boolean crosses = false;
            for (int q = 0; q < n && !crosses; q++) if (q != k && (q < k) != (dst[q] < dst[k])) crosses = true;
            h[k] = crosses ? (int) Math.round(sign * (cls[k] - (nc - 1) / 2.0) * 6) : 0;
        }
        return h;
    }

    /**
     * Plan del cruce desde c0: subir/bajar a su altura (solo en trozos libres de recta), cambiar de lado (también por las
     * curvas) y volver al nivel. Devuelve {subida, lateral, fin de la subida, fin del lateral, fin}, o null si no cabe.
     */
    private static double[] crossPlan(List<Free> ch, List<Free> latIv, double c0, int[] dst, int[] hk, int n, double chEnd) {
        int maxH = 0, maxD = 0;
        for (int k = 0; k < n; k++) { maxH = Math.max(maxH, Math.abs(hk[k])); maxD = Math.max(maxD, Math.abs(dst[k] - k)); }
        if (maxH == 0) return null;
        double up = 4 * maxH + 6, lat = Math.max(60, 1.2 * maxD * SLOT);
        double sUp = freeAt(ch, c0, up);
        if (freeLen(ch, c0, sUp) < up - 0.01) return null;
        double sLat = freeAt(latIv, sUp, lat);
        if (freeLen(latIv, sUp, sLat) < lat - 0.01) return null;
        double sEnd = freeAt(ch, sLat, up);
        if (freeLen(ch, sLat, sEnd) < up - 0.01 || sEnd > chEnd) return null;
        return new double[]{up, lat, sUp, sLat, sEnd};
    }

    static Ops course(long seed, int n, int trackLen) {
        Random r = new Random(seed);
        double half = (n - 1) * SLOT / 2.0 + 6;
        boolean helix = trackLen >= 1000 && r.nextFloat() < 0.3;
        int hDir = r.nextBoolean() ? 1 : -1;
        int rc = (int) Math.ceil(half + 9);   // radio de las curvas: el carril de dentro gira con radio >= 9
        Path path = new Path();
        path.x = START_X;
        path.z = 0.5;   // centro en medio bloque: carriles simétricos
        path.straight(70 + r.nextInt(31), 0);   // ninguna recta pasa de 100 bloques: siempre se gira
        double hS = -1, hL = 0, hSide = 0;
        double plain = 0;   // largo recorrido sin contar la espiral
        int forceT = 0;
        while (plain < trackLen - 230) {
            double before = path.s;
            if (helix && hS < 0 && plain > 380) {   // espiral cuadrada: 2 vueltas, 4 lados por vuelta, 4 escalones por lado
                hS = path.s;
                hSide = 40 + r.nextInt(10);
                for (int k = 0; k < 8; k++) { path.arc(hDir, rc, 1); path.straight(hSide, 1); }
                hL = path.s - hS;
                forceT = -hDir;   // al salir, nunca hacia dentro de la espiral
                continue;
            }
            // desvío al norte o al sur y vuelta al este (x siempre avanza: nunca se pisa)
            int t = forceT != 0 ? forceT : path.z > 80 ? -1 : path.z < -80 ? 1 : r.nextBoolean() ? 1 : -1;
            forceT = 0;
            path.arc(t, rc + r.nextInt(12), 0);
            path.straight(40 + r.nextInt(61), 0);
            path.arc(-t, rc + r.nextInt(12), 0);
            path.straight(70 + r.nextInt(31), 0);
            plain += path.s - before;
        }
        {   // último desvío y la recta final con la meta
            int t = forceT != 0 ? forceT : path.z > 80 ? -1 : path.z < -80 ? 1 : r.nextBoolean() ? 1 : -1;
            path.arc(t, rc + r.nextInt(12), 0);
            path.straight(Mth.clamp(trackLen - plain - 160, 40, 100), 0);
            path.arc(-t, rc + r.nextInt(12), 0);
            path.straight(100, 0);
        }
        double total = path.s;
        int m = (int) Math.ceil(total / DS) + 1;
        double[] px = new double[m], pz = new double[m], hd = new double[m], base = new double[m];
        int[] segOf = new int[m];
        double[] tmp = new double[3];
        int[] hint = {0};
        for (int i = 0; i < m; i++) {
            path.at(Math.min(i * DS, total), tmp, hint);
            px[i] = tmp[0];
            pz[i] = tmp[1];
            hd[i] = tmp[2];
            segOf[i] = hint[0];
        }

        // --- checkpoints: cada ~500 (sin contar la espiral), siempre en una recta normal con 30 de margen a cada lado
        List<Double> cpl = new ArrayList<>();
        for (int c = 500; c < trackLen - 150; c += 500) {
            double want = hS >= 0 && c >= hS ? c + hL : c, best = -1;
            for (Seg g : path.segs) {
                if (g.arc() || g.kind() != 0 || g.len() < 70) continue;
                double lo = g.s0() + 35, hi = g.s0() + g.len() - 35, cand = Mth.clamp(want, lo, hi);
                if (cand > total - 150) continue;
                if (best < 0 || Math.abs(cand - want) < Math.abs(best - want)) best = cand;
            }
            boolean far = true;
            for (double q : cpl) if (Math.abs(q - best) < 200) far = false;
            if (best >= 0 && far) cpl.add(Math.floor(best));
        }
        cps = cpl.stream().mapToDouble(Double::doubleValue).toArray();

        // --- alturas: escalones solo en rectas (4 bloques por nivel: 3 planos + 1 losa), nunca en curvas
        List<double[]> stairs = new ArrayList<>();   // {inicio, nivel de partida, cambio}
        List<Free> free = new ArrayList<>();
        int cur = Y;
        for (Seg g : path.segs) {
            if (g.arc()) continue;
            if (g.kind() == 1) {   // lado de la espiral: 4 niveles en medio del lado
                double a0 = g.s0() + g.len() / 2 - 8;
                stairs.add(new double[]{a0, cur, 4});
                cur += 4;
                continue;
            }
            // trozos de la recta lejos de las curvas y de los checkpoints
            List<double[]> parts = new ArrayList<>(List.of(new double[]{g.s0() + 8, g.s0() + g.len() - 8}));
            for (double cp : cps) {
                List<double[]> nx = new ArrayList<>();
                for (double[] q : parts) {
                    if (cp + 30 <= q[0] || cp - 30 >= q[1]) { nx.add(q); continue; }
                    if (cp - 30 > q[0]) nx.add(new double[]{q[0], cp - 30});
                    if (cp + 30 < q[1]) nx.add(new double[]{cp + 30, q[1]});
                }
                parts = nx;
            }
            for (double[] q : parts) q[1] = Math.min(q[1], total - 140);   // la recta final antes de la meta, tranquila
            for (double[] q : parts) q[0] = Math.max(q[0], 40);   // la salida, tranquila
            for (double[] q : parts) {
                double len = q[1] - q[0];
                if (len < 20) continue;
                int k = 0;
                if (r.nextFloat() < 0.35) {
                    k = r.nextInt(11) - 5;
                    k = Mth.clamp(cur + k, 92, 122) - cur;
                    int maxK = (int) ((Math.min(len, 90) - 8) / 4);
                    k = Mth.clamp(k, -maxK, maxK);
                }
                if (k != 0) {   // escalera en un extremo del trozo; el resto queda libre para cruces y pruebas
                    boolean first = r.nextBoolean();
                    double a0 = first ? q[0] + 2 : q[1] - 2 - 4 * Math.abs(k);
                    stairs.add(new double[]{a0, cur, k});
                    cur += k;
                    if (first) free.add(new Free(a0 + 4 * Math.abs(k) + 6, q[1]));
                    else free.add(new Free(q[0], a0 - 6));
                } else free.add(new Free(q[0], q[1]));
            }
        }
        free.removeIf(f -> f.b() - f.a() < 30);
        for (int i = 0, si = -1, lv = Y; i < m; i++) {
            double s = i * DS;
            while (si + 1 < stairs.size() && s >= stairs.get(si + 1)[0]) { si++; }
            if (si < 0) { base[i] = Y; continue; }
            double[] stp = stairs.get(si);
            int k = (int) stp[2];
            base[i] = stp[1] + Math.signum(k) * stair(s - stp[0], Math.abs(k));
        }

        // --- carriles: cruces y pruebas, solo en los trozos libres de las rectas
        double[][] off = new double[n][m], lift = new double[n][m], bump = new double[n][m];
        byte[][] zone = new byte[n][m];
        List<List<int[]>> feats = new ArrayList<>();
        for (int i = 0; i < n; i++) feats.add(new ArrayList<>());
        int[] laneAt = new int[n];
        for (int k = 0; k < n; k++) laneAt[k] = k;
        crossAt.clear();
        int filled = 0;
        // cadenas de trozos libres seguidos (sin checkpoint ni espiral entre medio): un cruce puede repartirse entre varias
        // rectas; en las curvas y escaleras de por medio cada carril se queda plano, a su altura y en su posición
        List<List<Free>> chains = new ArrayList<>();
        for (Free f : free) {
            List<Free> last = chains.isEmpty() ? null : chains.get(chains.size() - 1);
            double pb = last == null ? 0 : last.get(last.size() - 1).b();
            boolean barrier = last == null || nearCheckpoint(pb, f.a(), 0) || (hS >= 0 && hS < f.a() && hS + hL > pb);
            if (barrier) chains.add(new ArrayList<>());
            chains.get(chains.size() - 1).add(f);
        }
        for (List<Free> ch : chains) {
            // donde se puede cambiar de lado: los trozos libres y las curvas (planas) que hay entre ellos
            List<Free> latIv = new ArrayList<>(ch);
            for (Seg g : path.segs)
                if (g.arc() && g.kind() == 0 && g.s0() >= ch.get(0).a() && g.s0() + g.len() <= ch.get(ch.size() - 1).b())
                    latIv.add(new Free(g.s0(), g.s0() + g.len()));
            latIv.sort(Comparator.comparingDouble(Free::a));
            double chEnd = ch.get(ch.size() - 1).b();
            int j = 0;
            double c0 = ch.get(0).a();
            while (j < ch.size()) {
                Free f = ch.get(j);
                if (c0 < f.a()) c0 = f.a();
                if (c0 > f.b() - 30) { j++; continue; }
                if (n >= 2 && r.nextFloat() < 0.7) {
                    int[] dst = crossPattern(r, n, r.nextInt(5));
                    int[] hk = crossHeights(dst, n, r.nextBoolean() ? 1 : -1);
                    double[] plan = crossPlan(ch, latIv, c0, dst, hk, n, chEnd);
                    for (int alt : new int[]{1, 2, 4}) {   // no cabe: extremos, rotación o parejas
                        if (plan != null) break;
                        dst = crossPattern(r, n, alt);
                        hk = crossHeights(dst, n, r.nextBoolean() ? 1 : -1);
                        plan = crossPlan(ch, latIv, c0, dst, hk, n, chEnd);
                    }
                    if (plan != null) {
                        double up = plan[0], lat = plan[1], sUp = plan[2], sLat = plan[3], sEnd = plan[4];
                        int i0 = idx(c0), i1 = Math.min(m - 1, idx(sEnd));
                        fillSlots(off, laneAt, n, filled, i1);
                        int[] next = laneAt.clone();
                        for (int k = 0; k < n; k++) {
                            int a = laneAt[k], hl = hk[k], ah = Math.abs(hl), dest = dst[k];
                            double o0 = slotOff(k, n), o1 = slotOff(dest, n), sh = Math.signum(hl);
                            for (int i = i0; i <= i1; i++) {
                                double ss = i * DS;
                                if (ss < sUp) { lift[a][i] = sh * stair(freeLen(ch, c0, ss), ah); off[a][i] = o0; }
                                else if (ss < sLat) { lift[a][i] = hl; off[a][i] = o0 + (o1 - o0) * smooth(freeLen(latIv, sUp, ss) / lat); }
                                else { lift[a][i] = hl - sh * stair(freeLen(ch, sLat, ss), ah); off[a][i] = o1; }
                            }
                            next[dest] = a;
                        }
                        System.arraycopy(next, 0, laneAt, 0, n);
                        crossAt.add(c0);
                        filled = i1 + 1;
                        c0 = sEnd + 20;
                        while (j < ch.size() && ch.get(j).b() < c0) j++;
                        continue;
                    }
                }
                double len = Math.min(140 + r.nextInt(90), f.b() - c0);
                fillSlots(off, laneAt, n, filled, Math.min(m - 1, idx(c0 + len)));
                filled = Math.min(m - 1, idx(c0 + len)) + 1;
                for (int ln = 0; ln < n; ln++) gimmicks(r, c0 + 5, c0 + len - 5, base, bump[ln], zone[ln], feats.get(ln), m);
                c0 += len;
            }
        }
        fillSlots(off, laneAt, n, Math.min(filled, m - 1), m - 1);
        for (double cp : cps)   // franja tranquila de 10 bloques a cada lado del checkpoint
            for (int ln = 0; ln < n; ln++)
                for (int i = Math.max(0, idx(cp - 10.5)); i <= Math.min(m - 1, idx(cp + 10.5)); i++) zone[ln][i] = CHECK;

        // --- construir
        Ops ops = new Ops();
        int shift = r.nextInt(THEMES);
        List<Long2IntOpenHashMap> occ = new ArrayList<>();
        List<int[][]> cands = new ArrayList<>();
        for (int ln = 0; ln < n; ln++) {
            int[][] cand = new int[6][m];
            occ.add(lane(ops, seed, ln, colorsFor(seed, n)[ln], (ln + shift) % THEMES, px, pz, hd, base, off[ln], lift[ln], bump[ln], zone[ln], feats.get(ln), m, cand));
            cands.add(cand);
        }
        luckies(ops, cands, n, m, path.segs);
        int bad = 0;   // comprobación: dos carriles en la misma columna deben estar a 5 o más de altura
        for (int a = 0; a < n; a++)
            for (int b = a + 1; b < n; b++)
                for (Long2IntMap.Entry e : occ.get(a).long2IntEntrySet()) {
                    int v = occ.get(b).get(e.getLongKey());
                    if (v != Integer.MIN_VALUE && Math.abs(v - e.getIntValue()) < 5) {
                        bad++;
                    }
                }
        if (bad > 0) JustALuckyBlock.LOG.warn("Circuito {}: {} columnas con carriles demasiado juntos", seed, bad);
        startArea(ops, n, colorsFor(seed, n));
        finish(ops, px, pz, hd, base, half, m);
        if (hS >= 0) JustALuckyBlock.LOG.info("Circuito {}: con espiral", seed);
        JustALuckyBlock.LOG.info("Circuito {}: {} cruces en {}, recta más larga {}", seed, crossAt.size(), crossAt.stream().map(Math::round).toList(),
                (int) path.segs.stream().filter(g -> !g.arc()).mapToDouble(Seg::len).max().orElse(0));
        double[] helixZone = null;   // centro y radio de la espiral: ahí dentro no va decoración grande
        if (hS >= 0 && path.helixCenters.size() >= 4) {   // torre-faro en el centro de la espiral cuadrada
            double hx = 0, hz = 0;
            for (int k = 0; k < 4; k++) { hx += path.helixCenters.get(k)[0] / 4; hz += path.helixCenters.get(k)[1] / 4; }
            double dc = Math.hypot(path.helixCenters.get(0)[0] - hx, path.helixCenters.get(0)[1] - hz);
            LuckyScenery.lighthouse(ops, Mth.floor(hx), (int) base[idx(hS)] - 14, Mth.floor(hz), 32 + 30);
            helixZone = new double[]{hx, hz, dc + rc + half + 6};
        }
        LuckyScenery.add(ops, r, px, pz, hd, base, m, DS, half, occ, helixZone);
        JustALuckyBlock.LOG.info("Meta en x={} z={}..{}", Mth.floor(px[m - 1]) + 1, (int) Math.floor(pz[m - 1] - half), (int) Math.floor(pz[m - 1] + half));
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
     * Lucky blocks cada ~15 bloques. En las rectas, en el mismo punto en todos los carriles (de lado a lado, en línea).
     * En las curvas, según lo que recorre cada carril: el de dentro lleva menos y el de fuera más, así la densidad es la
     * misma para todos. En cada punto se elige el bloque más centrado; si una prueba lo impide, un poco antes o después.
     */
    private static void luckies(Ops ops, List<int[][]> cands, int n, int m, List<Seg> segs) {
        final double EVERY = 15;
        int near = idx(2), far = idx(4.5), gap = idx(8);
        BlockState lb = JustALuckyBlock.LUCKY_BLOCK.get().defaultBlockState();
        int minC = Integer.MAX_VALUE, maxC = 0;
        for (int ln = 0; ln < n; ln++) {
            int[][] c = cands.get(ln);
            IntArrayList targets = new IntArrayList();
            for (Seg g : segs) {
                int i0 = Math.min(m - 1, idx(g.s0())), i1 = Math.min(m - 1, idx(g.s0() + g.len()));
                if (i1 <= i0) continue;
                if (!g.arc()) {   // recta: igual en todos los carriles
                    int k = Math.max(1, (int) Math.round(g.len() / EVERY));
                    for (int j = 0; j < k; j++) targets.add(idx(g.s0() + (j + 0.5) * g.len() / k));
                } else {   // curva: por el largo de este carril
                    double d0 = c[5][i0] / 10.0, L = c[5][i1] / 10.0 - d0;
                    int k = Math.max(1, (int) Math.round(L / EVERY));
                    int i = i0;
                    for (int j = 0; j < k; j++) {
                        double want = d0 + (j + 0.5) * L / k;
                        while (i < i1 && c[5][i] / 10.0 < want) i++;
                        targets.add(i);
                    }
                }
            }
            List<int[]> picks = new ArrayList<>();
            IntArrayList missing = new IntArrayList();
            for (int t : targets) {
                int j = bestNear(c, t, near, m, picks, gap);
                if (j >= 0) addPick(picks, c, j); else missing.add(t);
            }
            for (int t : missing) {   // los que faltaban: un poco más lejos del punto ideal
                int j = bestNear(c, t, far, m, picks, gap);
                if (j >= 0) addPick(picks, c, j);
            }
            long[] pos = new long[picks.size()];
            for (int q = 0; q < picks.size(); q++) {
                int[] p = picks.get(q);
                ops.set(p[1], p[2] + 1, p[3], lb);   // directamente sobre la pista (sin cruz debajo)
                pos[q] = BlockPos.asLong(p[1], p[2] + 1, p[3]);
            }
            ops.lucky.add(pos);
            minC = Math.min(minC, pos.length);
            maxC = Math.max(maxC, pos.length);
        }
        JustALuckyBlock.LOG.info("Lucky blocks: {}-{} por carril", minC, maxC);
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
        boolean create = LuckyCreate.loaded();
        while (g < to - 25) {
            if (create && r.nextFloat() < 0.12) {   // trampas de Create (pocas: cada una lleva motor y alguna, contraption)
                double len = createTrap(r, r.nextInt(4), g, to, base, bump, zone, f, m);
                if (len > 0) { g += len + 30 + r.nextInt(30); continue; }
            }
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

    /** Tramo plano con una trampa de Create: 0 géiseres, 1 barra giratoria, 2 cintas, 3 eyector. */
    private static double createTrap(Random r, int type, double g, double to, double[] base, double[] bump, byte[] zone, List<int[]> f, int m) {
        double len = type == 2 ? 18 : 14;
        double total = flat(g, len, to, base, bump, zone, NOLUCKY, m);
        if (total < 0) return -1;
        switch (type) {
            case 0 -> { for (int k = 0; k < 3; k++) f.add(new int[]{F_GEYSER, idx(g + 3 + k * 4), r.nextInt(7) - 3, 0}); }
            case 1 -> f.add(new int[]{F_SPIN, idx(g + len / 2), 0, 0});
            case 2 -> f.add(new int[]{F_BELT, idx(g + 3), 0, 12});
            default -> f.add(new int[]{F_EJECT, idx(g + 3), 0, 0});
        }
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
    /** Bloque de luz que va dentro del borde de cada estilo. */
    private static final Block[] LIGHT = {Blocks.SEA_LANTERN, Blocks.SEA_LANTERN, Blocks.SEA_LANTERN, Blocks.OCHRE_FROGLIGHT, Blocks.SEA_LANTERN,
            Blocks.SEA_LANTERN, Blocks.SHROOMLIGHT, Blocks.PEARLESCENT_FROGLIGHT};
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
        Long2IntOpenHashMap curbCol = new Long2IntOpenHashMap();   // todas las columnas de borde (x, z) -> y
        for (int pp = 0; pp < passKey.size(); pp++) {
            long k = passKey.getLong(pp);
            int i = passIdx.getInt(pp), x = BlockPos.getX(k), z = BlockPos.getZ(k);
            float d = passD.getFloat(pp);
            byte zn = zone[i];
            boolean isCurb = d > 4.51f;
            // el inicio queda redondeado (justo detrás de la salida); el final se corta en recto
            // (con margen: la columna justo en el punto final queda entera, no partida por un error de redondeo)
            if (i == m - 1 && (x + 0.5 - cx[i]) * Math.cos(hd[i]) + (z + 0.5 - cz[i]) * Math.sin(hd[i]) > 0.25) continue;
            // bordes rotos cerca de huecos: faltan columnas al azar (nunca el centro) y quedan escombros flotando debajo
            if (edge[i] < 4 && d > 1.5f && hash(seed, x, z) % 100 < (int) ((1 - edge[i] / 4) * 75)) continue;   // borde roto
            int yb = (int) Math.floor(hh[i]);
            boolean half = zn != CHECK && halfAt[i];
            occPut(occ, x, z, yb);
            ops.set(x, yb - 1, z, bed);
            if (zn == TUNNEL) arch(ops, color, x, yb, z, d, tEdge[i] < 1.6, dist[i]);
            if (isCurb) {
                ops.set(x, yb, z, curb);
                curbCol.put(BlockPos.asLong(x, 0, z), yb);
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
                default -> d > 3.5f ? stripe : top;
            };
            ops.set(x, yb, z, s);
            if (half) ops.set(x, yb + 1, z, hazard(zn) ? s : slab);
            else if ((zn == NORMAL || zn == TUNNEL || hazard(zn)) && d <= 3.5f) surface.add(BlockPos.asLong(x, yb, z));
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
        // luz en el propio borde, cada 8 bloques a los dos lados, allí donde la decoración no trae su farol (túneles, pruebas,
        // escalones, bordes rotos…) y siempre en los estilos sin farol: de noche todo el carril queda iluminado
        boolean decoLight = theme == 0 || theme == 1 || theme == 4 || theme == 5 || theme == 7;
        BlockState light = LIGHT[theme].defaultBlockState();
        double nextL = 4;
        for (int i = 0; i < m; i++) {
            if (dist[i] < nextL) continue;
            nextL += 8;
            if (decoLight && (zone[i] == NORMAL || zone[i] == NOLUCKY) && edge[i] > 6 && !halfAt[i]) continue;
            double nx = -Math.sin(hd[i]), nz = Math.cos(hd[i]);
            for (int side = -1; side <= 1; side += 2)
                for (double w : new double[]{5.0, 5.3, 4.8, 5.45}) {
                    int x = Mth.floor(cx[i] + nx * side * w), z = Mth.floor(cz[i] + nz * side * w);
                    long ck = BlockPos.asLong(x, 0, z);
                    if (!curbCol.containsKey(ck)) continue;
                    ops.set(x, curbCol.get(ck), z, light);
                    break;
                }
        }
        for (double cp : cps) {   // checkpoint: plantilla fija sobre la cuadrícula (5 filas de cuarzo, las 3 del medio con placa de oro)
            int i = idx(cp), y = (int) Math.floor(hh[i]);
            boolean alongX = Math.abs(Math.cos(hd[i])) > 0.5;
            double along = alongX ? cx[i] : cz[i], lat = alongX ? cz[i] : cx[i];
            int a0 = (int) Math.floor(along);
            for (int q = a0 - 2; q <= a0 + 2; q++)
                for (int w = (int) Math.floor(lat - 5); w <= (int) Math.floor(lat + 5); w++) {
                    if (Math.abs(w + 0.5 - lat) > 4.51) continue;
                    int x = alongX ? q : w, z = alongX ? w : q;
                    ops.set(x, y, z, checkTop);
                    ops.set(x, y + 1, z, Math.abs(q - a0) <= 1 ? Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE.defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
            torii(ops, cx, cz, hd, hh, i, m);
        }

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
            cand[5][i] = (int) Math.round(dist[i] * 10);   // largo recorrido por el carril (décimas)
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
                case F_GEYSER, F_SPIN, F_BELT, F_EJECT -> {
                    double nx = -Math.sin(hd[i]), nz = Math.cos(hd[i]), fx = Math.cos(hd[i]), fz = Math.sin(hd[i]);
                    BlockPos at = new BlockPos(Mth.floor(cx[i] + nx * f[2]), y, Mth.floor(cz[i] + nz * f[2]));
                    Direction dir = Math.abs(fx) > Math.abs(fz) ? (fx > 0 ? Direction.EAST : Direction.WEST) : (fz > 0 ? Direction.SOUTH : Direction.NORTH);
                    boolean straight = Math.max(Math.abs(fx), Math.abs(fz)) > 0.94;
                    int kind = f[0] == F_BELT && !straight ? F_GEYSER : f[0], len = f[3], col = color.getId();
                    ops.post.add(l -> {
                        switch (kind) {
                            case F_GEYSER -> LuckyCreate.geyser(l, at);
                            case F_SPIN -> LuckyCreate.spinner(l, at, col);
                            case F_BELT -> LuckyCreate.belts(l, at, dir, 4, len, 64);
                            default -> LuckyCreate.ejector(l, at, dir);
                        }
                    });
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
            if (Math.floorMod(x * 7 + z * 13, 9) == 0)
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

    /**
     * Salida: sin plataforma detrás (el carril empieza redondeado justo detrás del jugador, que aparece 2 bloques antes
     * de la línea). Línea a cuadros y un arco del color de cada carril encima.
     */
    private static void startArea(Ops ops, int n, DyeColor[] cols) {
        BlockState black = Blocks.BLACK_CONCRETE.defaultBlockState(), white = Blocks.WHITE_CONCRETE.defaultBlockState(),
                light = Blocks.SEA_LANTERN.defaultBlockState();
        int lx = START_X + 4;   // línea de salida: x = lx, lx + 1
        for (int k = 0; k < n; k++) {
            int zc = Mth.floor(slotOff(k, n) + 0.5);
            BlockState arch = block(cols[k], "concrete");
            for (int x = lx; x <= lx + 1; x++) {
                for (int z = zc - 4; z <= zc + 4; z++) ops.set(x, Y, z, ((x + z) & 1) == 0 ? black : white);
                // fila de bloques flecha del color del carril justo después de la línea, apuntando hacia delante (este)
                for (int z = zc - 4; z <= zc + 4; z++)
                    ops.set(lx + 2, Y, z, JustALuckyBlock.ARROWS.get(cols[k].getId()).get().getBlock().defaultBlockState()
                            .setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.WEST));
                // arco: pilares sobre los bordes, curva arriba
                for (int dz = -5; dz <= 5; dz++) {
                    int a = Math.abs(dz), z = zc + dz;
                    if (a == 5) for (int y = 1; y <= 4; y++) ops.set(x, Y + y, z, arch);
                    if (a >= 4) ops.set(x, Y + 5, z, arch);
                    if (a <= 3) ops.set(x, Y + 6, z, a == 0 ? light : arch);
                }
            }
        }
    }

    /**
     * Meta (plantilla fija sobre la cuadrícula, la recta final siempre va hacia el este): 5 filas a cuadros blancos y
     * negros de lado a lado, las 3 del medio con placas de oro.
     */
    private static void finish(Ops ops, double[] px, double[] pz, double[] hd, double[] base, double half, int m) {
        int e = m - 1, y = (int) Math.floor(base[e] + 0.5);
        int a0 = (int) Math.floor(px[e] - 0.5) + 1;   // justo después del último bloque de los carriles
        BlockState bed = Blocks.BEDROCK.defaultBlockState();
        for (int x = a0; x <= a0 + 4; x++)
            for (int z = (int) Math.floor(pz[e] - half - 1); z <= (int) Math.floor(pz[e] + half + 1); z++) {
                if (Math.abs(z + 0.5 - pz[e]) > half) continue;
                ops.set(x, y, z, ((x + z) & 1) == 0 ? Blocks.BLACK_CONCRETE.defaultBlockState() : Blocks.WHITE_CONCRETE.defaultBlockState());
                ops.set(x, y - 1, z, bed);
                if (x >= a0 + 1 && x <= a0 + 3) ops.set(x, y + 1, z, Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE.defaultBlockState());
            }
    }
}
