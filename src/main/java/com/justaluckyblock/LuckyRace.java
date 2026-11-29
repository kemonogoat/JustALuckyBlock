package com.justaluckyblock;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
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

    public static final int Y = 100, START_X = 44, LEN = 1000, SLOT = 14, GEN = 4;
    private static final double DS = 0.4;
    static final DyeColor[] COLORS = {DyeColor.RED, DyeColor.YELLOW, DyeColor.LIME, DyeColor.LIGHT_BLUE,
            DyeColor.PURPLE, DyeColor.ORANGE, DyeColor.CYAN, DyeColor.PINK};
    private static final String[] SKIES = {"sky_sunset", "sky_candy", "sky_aurora", "sky_space", "sky_golden", "sky_mint"};
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    // =====================================================================
    // Datos guardados
    // =====================================================================
    public static final class Data extends SavedData {
        long seed;
        int n, last, gen = GEN;

        static Data get(ServerLevel l) {
            return l.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "justaluckyblock_race");
        }

        static Data load(CompoundTag t, HolderLookup.Provider p) {
            Data d = new Data();
            d.seed = t.getLong("seed");
            d.n = t.getInt("n");
            d.last = t.getInt("last");
            d.gen = t.contains("gen") ? t.getInt("gen") : 1;
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
            t.putLong("seed", seed);
            t.putInt("n", n);
            t.putInt("last", last);
            t.putInt("gen", gen);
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
    private static int ci, cj, done, jobN, requested;
    private static ServerLevel jobL;
    private static List<Holder<Biome>> skies;
    private static Holder<Biome> plainSky;

    /** true mientras se calcula el circuito en otro hilo (antes de empezar a poner bloques). */
    private static volatile boolean pending;

    public static boolean busy() { return job != null || pending; }

    public static boolean start(ServerLevel l, int n) {
        if (busy()) return false;
        Data d = Data.get(l);
        long oldSeed = d.seed, seed = new Random().nextLong();
        int oldN = d.n, oldGen = d.gen;
        d.seed = seed;
        d.n = d.last = n;
        d.gen = GEN;
        d.setDirty();
        compute(l, oldSeed, oldN, oldGen, seed, n);
        return true;
    }

    public static boolean clear(ServerLevel l) {
        if (busy()) return false;
        Data d = Data.get(l);
        int oldN = d.n;
        d.n = 0;
        d.setDirty();
        compute(l, d.seed, oldN, d.gen, 0, 0);
        return true;
    }

    /** Calcula (en otro hilo) el borrado del circuito anterior y el nuevo; después se construye en el hilo del servidor. */
    private static void compute(ServerLevel l, long oldSeed, int oldN, int oldGen, long seed, int n) {
        pending = true;
        boolean oldOk = oldN <= 0 || oldGen == GEN;
        if (!oldOk) l.getServer().getPlayerList().broadcastSystemMessage(Component.translatable("msg.justaluckyblock.race_oldgen").withColor(0xFF8855), false);
        java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            Ops all = new Ops();
            if (oldN > 0 && oldOk) {
                Ops old = course(oldSeed, oldN);
                BlockState air = Blocks.AIR.defaultBlockState();
                for (int i = 0; i < old.pos.size(); i++) { all.pos.add(old.pos.getLong(i)); all.st.add(air); }
            }
            if (n > 0) {
                Ops c = course(seed, n);
                all.pos.addAll(c.pos);
                all.st.addAll(c.st);
                all.post.addAll(c.post);
            }
            return all;
        }, net.minecraft.Util.backgroundExecutor()).whenComplete((ops, err) -> l.getServer().execute(() -> {
            pending = false;
            if (err != null) { JustALuckyBlock.LOG.error("No se pudo generar el circuito", err); return; }
            begin(l, ops, n);
        }));
    }

    private static void begin(ServerLevel l, Ops ops, int n) {
        var by = new Long2ObjectLinkedOpenHashMap<IntArrayList>();
        for (int i = 0; i < ops.pos.size(); i++) {
            long p = ops.pos.getLong(i);
            by.computeIfAbsent(ChunkPos.asLong(BlockPos.getX(p) >> 4, BlockPos.getZ(p) >> 4), k -> new IntArrayList()).add(i);
        }
        chunks = by.keySet().toLongArray();
        chunkOps = new ArrayList<>(by.values());
        job = ops;
        ci = cj = done = requested = 0;
        jobN = n;
        jobL = l;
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
        int size = job.pos.size();
        while (requested < chunks.length && requested < ci + AHEAD) ticket(requested++, true);
        while (ci < chunks.length && System.nanoTime() - t0 < 25_000_000L) {
            ChunkPos cp = new ChunkPos(chunks[ci]);
            LevelChunk ch = jobL.getChunkSource().getChunkNow(cp.x, cp.z);
            if (ch == null) break;   // todavía cargando
            IntArrayList list = chunkOps.get(ci);
            for (int k = 0; k < 512 && cj < list.size(); k++, cj++, done++) {
                int i = list.getInt(cj);
                mp.set(job.pos.getLong(i));
                jobL.setBlock(mp, job.st.get(i), FLAGS);
            }
            if (cj >= list.size()) {
                Holder<Biome> sky = jobN > 0 ? skyFor(cp.getMiddleBlockX()) : plainSky;
                if (sky != null) {
                    ch.fillBiomesFromNoise((qx, qy, qz, smp) -> sky, Climate.empty());
                    ch.setUnsaved(true);
                    jobL.getChunkSource().chunkMap.resendBiomesForChunks(List.of(ch));
                }
                ticket(ci, false);
                ci++;
                cj = 0;
                while (requested < chunks.length && requested < ci + AHEAD) ticket(requested++, true);
            }
        }
        if (ci < chunks.length) {
            if (server.getTickCount() % 20 == 0) {
                String pct = (done * 100L / Math.max(1, size)) + "%";
                for (ServerPlayer p : jobL.players()) p.displayClientMessage(Component.translatable("msg.justaluckyblock.race_building", pct).withColor(0xFFDD55), true);
            }
            return;
        }
        for (Consumer<ServerLevel> c : job.post) {
            try { c.accept(jobL); } catch (Exception e) { JustALuckyBlock.LOG.warn("post: {}", e.toString()); }
        }
        Component msg = jobN > 0 ? Component.translatable("msg.justaluckyblock.race_done", jobN) : Component.translatable("msg.justaluckyblock.race_cleared");
        server.getPlayerList().broadcastSystemMessage(msg.copy().withColor(0x55FF55), false);
        JustALuckyBlock.LOG.info("Circuito: {} bloques ({} carriles)", size, jobN);
        job = null;
        jobL = null;
        chunks = null;
        chunkOps = null;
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
        if (busy()) return Component.translatable("msg.justaluckyblock.race_busy");
        if (d.n == 0) return Component.translatable("msg.justaluckyblock.race_none");
        int n = d.n;
        List<ServerPlayer> ps = new ArrayList<>(l.getServer().getPlayerList().getPlayers());
        ps.removeIf(ServerPlayer::isSpectator);
        Collections.shuffle(ps);
        List<Integer> lanes = new ArrayList<>();
        for (int i = 0; i < n; i++) lanes.add(i);
        Collections.shuffle(lanes);
        FINISHED.clear();
        BlockState gate = Blocks.WHITE_STAINED_GLASS.defaultBlockState();
        for (int lane = 0; lane < n; lane++)
            for (int z = -4; z <= 4; z++)
                for (int y = 0; y < 3; y++) {
                    BlockPos g = laneStart(lane, n).offset(4, y, z);
                    if (l.getBlockState(g).isAir()) l.setBlock(g, gate, 3);
                }
        for (int i = 0; i < ps.size(); i++) {
            ServerPlayer p = ps.get(i);
            int lane = lanes.get(i % n);
            BlockPos sp = laneStart(lane, n);
            p.teleportTo(l, sp.getX() + 0.5, sp.getY(), sp.getZ() + 0.5, -90f, 0f);
            p.setRespawnPosition(Level.OVERWORLD, sp, -90f, true, false);
            p.sendSystemMessage(Component.translatable("msg.justaluckyblock.your_lane", lane + 1,
                    Component.translatable("color.minecraft." + COLORS[lane].getName())).withColor(COLORS[lane].getTextColor()));
        }
        String[] count = {"3", "2", "1"};
        for (int k = 0; k < 3; k++) {
            int kk = k;
            LuckyEvents.later(20 + k * 20, () -> title(l, Component.literal(count[kk]).withColor(0xFFDD55), SoundEvents.NOTE_BLOCK_PLING.value(), 1f));
        }
        LuckyEvents.later(80, () -> {
            for (int lane = 0; lane < n; lane++)
                for (int z = -4; z <= 4; z++)
                    for (int y = 0; y < 3; y++) {
                        BlockPos g = laneStart(lane, n).offset(4, y, z);
                        if (l.getBlockState(g).is(Blocks.WHITE_STAINED_GLASS)) l.setBlock(g, Blocks.AIR.defaultBlockState(), 3);
                    }
            title(l, Component.translatable("msg.justaluckyblock.go").withColor(0x55FF55), SoundEvents.NOTE_BLOCK_PLING.value(), 2f);
        });
        return Component.translatable("msg.justaluckyblock.race_go", ps.size());
    }

    private static void title(ServerLevel l, Component c, SoundEvent snd, float pitch) {
        for (ServerPlayer p : l.getServer().getPlayerList().getPlayers()) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(0, 20, 5));
            p.connection.send(new ClientboundSetTitleTextPacket(c));
            p.playNotifySound(snd, SoundSource.MASTER, 1f, pitch);
        }
    }

    /** Placa de oro = checkpoint (reapareces ahí). Placa de hierro = meta. */
    static void checkPlayers(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level().dimension() != Level.OVERWORLD || p.isSpectator()) continue;
            BlockPos at = p.blockPosition();
            BlockState s = p.level().getBlockState(at);
            if (s.is(Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE)) {
                if (!at.equals(p.getRespawnPosition())) {
                    p.setRespawnPosition(Level.OVERWORLD, at, p.getYRot(), true, false);
                    p.displayClientMessage(Component.translatable("msg.justaluckyblock.checkpoint").withColor(0xFFD700), true);
                    p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.MASTER, 1f, 1.6f);
                }
            } else if (s.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE) && FINISHED.add(p.getUUID())) {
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

    static Ops course(long seed, int n) {
        Random r = new Random(seed);
        double half = (n - 1) * SLOT / 2.0 + 6;
        // --- variante rara: espiral común que sube y se desenrolla
        boolean helix = r.nextFloat() < 0.3;
        double hR = half + 16, hL = helix ? 2 * 2 * Math.PI * hR : 0, hS = 560, hRise = 32;   // 2 vueltas, 16 de subida por vuelta
        int hDir = r.nextBoolean() ? 1 : -1;
        double total = LEN + hL;
        cps = new double[]{500};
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
            if (helix) base[i] += hRise * (s < hS ? 0 : s > hS + hL ? 1 : (s - hS) / hL);
        }

        terraces(base, m);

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
        while (s0 < endAt - 40) {
            if (helix && s0 >= quiet0 && s0 < quiet1) {   // tramo tranquilo con la espiral
                double to = Math.min(quiet1, endAt);
                fillSlots(off, laneAt, n, idx(s0), Math.min(m - 1, idx(to)));
                s0 = to;
                twist = false;
                continue;
            }
            double limit = helix && s0 < quiet0 ? Math.min(endAt, quiet0) : endAt;
            if (twist && n >= 2) {
                int turns = r.nextFloat() < 0.35 ? 2 : 1;   // 1 = cambian de lado, 2 = espiral completa
                double len = turns * (140 + r.nextInt(50));
                twist = false;
                if (s0 + len > limit || nearCheckpoint(s0, s0 + len, 20)) continue;
                int i0 = idx(s0), i1 = Math.min(m - 1, idx(s0 + len));
                fillSlots(off, laneAt, n, i0, i1);
                boolean[] used = new boolean[n];
                List<Integer> pairs = new ArrayList<>();
                for (int k = 0; k + 1 < n; k++)
                    if (!used[k] && !used[k + 1] && r.nextFloat() < 0.65) { used[k] = used[k + 1] = true; pairs.add(k); }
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
                double len = Math.min(170 + r.nextInt(110), limit - s0);
                if (len < 20) { s0 = limit; continue; }
                fillSlots(off, laneAt, n, idx(s0), Math.min(m - 1, idx(s0 + len)));
                for (int ln = 0; ln < n; ln++) gimmicks(r, s0 + 15, s0 + len - 15, base, bump[ln], zone[ln], feats.get(ln), m);
                s0 += len;
                twist = r.nextFloat() < 0.7;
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
            int[][] cand = new int[3][m];
            occ.add(lane(ops, seed, ln, (ln + shift) % THEMES, px, pz, hd, base, off[ln], lift[ln], bump[ln], zone[ln], feats.get(ln), m, cand));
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
        startArea(ops, n);
        finish(ops, px, pz, hd, base, half, m);
        if (helix) JustALuckyBlock.LOG.info("Circuito {}: con espiral", seed);
        if (helix) {   // torre-faro en el centro de la espiral
            int ih = idx(hS);
            double nx = -Math.sin(hd[ih]) * hDir, nz = Math.cos(hd[ih]) * hDir;
            LuckyScenery.lighthouse(ops, Mth.floor(px[ih] + nx * hR), (int) base[ih] - 14, Mth.floor(pz[ih] + nz * hR), (int) (hRise + 30));
        }
        LuckyScenery.add(ops, r, px, pz, hd, base, m, DS, half, occ, helix ? new double[]{quiet0, quiet1} : null);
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
            double a = Math.max(mean - k, prevEnd + 6), b = a + 2.0 * k;   // 1 nivel cada 2 bloques
            int ia = Math.min(m - 1, Math.max(from, idx(a))), ib = Math.min(m - 1, idx(b));
            for (int i = from; i < ia; i++) out[i] = cur;
            for (int i = ia; i <= ib; i++) out[i] = cur + dir * k * Mth.clamp((i * DS - a) / (b - a), 0, 1);
            cur += dir * k;
            from = ib + 1;
            prevEnd = b;
            c++;
        }
        for (int i = from; i < m; i++) out[i] = cur;
        System.arraycopy(out, 0, base, 0, m);
    }

    private static void fillSlots(double[][] off, int[] laneAt, int n, int from, int to) {
        for (int k = 0; k < n; k++) {
            double o = slotOff(k, n);
            for (int i = from; i <= to; i++) off[laneAt[k]][i] = o;
        }
    }

    /**
     * Lucky blocks alineados: cada ~16 bloques de la espina se busca el punto (±6) donde más carriles tienen un sitio bonito
     * (centro de la calle, suelo plano); todos los que pueden lo ponen ahí, así quedan en paralelo (también en curvas).
     * Al final cada carril tiene la misma cantidad.
     */
    private static void luckies(Ops ops, List<int[][]> cands, int n, int m) {
        int step = idx(16), tol = idx(6), gap = idx(11);
        List<List<int[]>> picks = new ArrayList<>();
        int[] prev = new int[n];
        for (int ln = 0; ln < n; ln++) { picks.add(new ArrayList<>()); prev[ln] = -1_000_000; }
        for (int t = idx(24); t < m - idx(20); t += step) {
            int bestJ = -1, bestCnt = 0;
            for (int o = 0; o <= tol; o++)
                for (int sg = 1; sg >= -1; sg -= 2) {
                    int j = t + o * sg;
                    if (j < 0 || j >= m) continue;
                    int cnt = 0;
                    for (int ln = 0; ln < n; ln++) if (cands.get(ln)[1][j] != Integer.MIN_VALUE && j - prev[ln] >= gap) cnt++;
                    if (cnt > bestCnt) { bestCnt = cnt; bestJ = j; }
                    if (o == 0) break;
                }
            if (bestJ < 0) continue;
            for (int ln = 0; ln < n; ln++) {
                int[][] c = cands.get(ln);
                int found = -1;
                for (int o = 0; o <= tol && found < 0; o++)
                    for (int sg = 1; sg >= -1 && found < 0; sg -= 2) {
                        int j = bestJ + o * sg;
                        if (j >= 0 && j < m && c[1][j] != Integer.MIN_VALUE && j - prev[ln] >= gap) found = j;
                        if (o == 0) break;
                    }
                if (found >= 0) { picks.get(ln).add(new int[]{found, c[0][found], c[1][found], c[2][found]}); prev[ln] = found; }
            }
        }
        int min = Integer.MAX_VALUE;
        for (List<int[]> p : picks) min = Math.min(min, p.size());
        BlockState lb = JustALuckyBlock.LUCKY_BLOCK.get().defaultBlockState(), accent = Blocks.WHITE_CONCRETE.defaultBlockState();
        for (List<int[]> p : picks) {
            while (p.size() > min) {   // igualar: se quita el que tiene menos hueco con el anterior
                int worst = 1;
                for (int i = 2; i < p.size(); i++) if (p.get(i)[0] - p.get(i - 1)[0] < p.get(worst)[0] - p.get(worst - 1)[0]) worst = i;
                p.remove(Math.min(worst, p.size() - 1));
            }
            for (int[] c : p) {
                for (int[] o : new int[][]{{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) ops.set(c[1] + o[0], c[2], c[3] + o[1], accent);
                ops.set(c[1], c[2] + 1, c[3], lb);
            }
        }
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

    /** Rampa suave hasta "d" de altura en "up" bloques. */
    private static double ramp(double u, double up, double d) { return d * (0.5 * smooth(u / up) + 0.5 * Mth.clamp(u / up, 0, 1)); }

    /** Tramo totalmente plano (a altura entera) con entrada y salida suaves. Devuelve el largo total o -1. */
    private static double flat(double g, double len, double to, double[] base, double[] bump, byte[] zone, byte z, int m) {
        int i0 = idx(g), i1 = Math.min(m - 1, idx(g + len));
        double b0 = Math.round(base[i0]), pre = 8, dl = b0 - base[i1], rec = Math.max(10, Math.abs(dl) / 0.15), total = len + rec;
        if (g - pre < 0 || g + total > to || nearCheckpoint(g - pre, g + total, 25)) return -1;
        for (int i = idx(g - pre); i < i0; i++) bump[i] = (b0 - base[i]) * smooth((i * DS - g + pre) / pre);
        for (int i = i0; i <= i1; i++) { zone[i] = z; bump[i] = b0 - base[i]; }
        for (int i = i1 + 1; i <= idx(g + total) && i < m; i++) bump[i] = dl * (1 - smooth((i * DS - g - len) / rec));
        return total;
    }

    private static double gimmick(Random r, int type, double g, double to, double[] base, double[] bump, byte[] zone, List<int[]> f, int m) {
        switch (type) {
            case 0 -> {   // loma suave
                int hh = 4 + r.nextInt(5);
                double up = hh / 0.2, top = 6 + r.nextInt(8), len = 2 * up + top;
                if (g + len > to || nearCheckpoint(g, g + len, 25)) return -1;
                for (int i = idx(g); i <= idx(g + len) && i < m; i++) {
                    double u = i * DS - g;
                    bump[i] = hh * (u < up ? smooth(u / up) : u < up + top ? 1 : 1 - smooth((u - up - top) / up));
                }
                return len;
            }
            case 1, 2 -> {   // torre y caída: a 1 bloque de agua (1) o a una plataforma de slime (2)
                int d = type == 1 ? 23 + r.nextInt(5) : 14 + r.nextInt(5);
                double up = d / 0.28, top = 5, len = up + top + 12;
                if (g + len > to || nearCheckpoint(g, g + len, 25)) return -1;
                for (int i = idx(g); i <= idx(g + len) && i < m; i++) {
                    double u = i * DS - g;
                    bump[i] = u < up ? ramp(u, up, d) : u < up + top ? d : 0;
                    if (u >= up + top - 1 && u < up + top + 8) zone[i] = NOLUCKY;
                }
                f.add(new int[]{type == 1 ? F_WATER : F_SLIME, idx(g + up + top + 2.5), 0, 0});
                return len;
            }
            case 3 -> {   // elytra: torre, cofre con elytra y cohetes, gran hueco
                int d = 22 + r.nextInt(5), gap = 40 + r.nextInt(15);
                double up = d / 0.28, top = 7, len = up + top + gap + 10;
                if (g + len > to || nearCheckpoint(g, g + len, 25)) return -1;
                for (int i = idx(g); i <= idx(g + len) && i < m; i++) {
                    double u = i * DS - g;
                    bump[i] = u < up ? ramp(u, up, d) : u < up + top ? d : 0;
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
    private static Long2IntOpenHashMap lane(Ops ops, long seed, int ln, int theme, double[] px, double[] pz, double[] hd, double[] base,
                                           double[] off, double[] lift, double[] bump, byte[] zone, List<int[]> feats, int m,
                                           int[][] cand) {
        DyeColor color = COLORS[ln % COLORS.length];
        double[] cx = new double[m], cz = new double[m], hh = new double[m], dist = new double[m], edge = new double[m], tEdge = new double[m];
        for (int i = 0; i < m; i++) {
            cx[i] = px[i] - Math.sin(hd[i]) * off[i];
            cz[i] = pz[i] + Math.cos(hd[i]) * off[i];
            hh[i] = base[i] + lift[i] + bump[i] + 0.5;   // +0.5: la altura entera cae en el medio de un bloque entero
            if (i > 0) dist[i] = dist[i - 1] + Math.hypot(cx[i] - cx[i - 1], cz[i] - cz[i - 1]);
        }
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

        // rasterizado por distancia a la línea central: pista d <= 4,5, borde 4,5 < d <= 5,5 (exactamente 1 bloque)
        Long2FloatOpenHashMap best = new Long2FloatOpenHashMap();
        best.defaultReturnValue(Float.MAX_VALUE);
        Long2IntOpenHashMap near = new Long2IntOpenHashMap();
        for (int i = 0; i < m; i++) {
            if (edgeZone(zone[i])) continue;
            int bx = Mth.floor(cx[i]), bz = Mth.floor(cz[i]);
            for (int dx = -6; dx <= 6; dx++)
                for (int dz = -6; dz <= 6; dz++) {
                    int x = bx + dx, z = bz + dz;
                    float d = (float) Math.hypot(x + 0.5 - cx[i], z + 0.5 - cz[i]);
                    if (d > 5.51f) continue;
                    long k = BlockPos.asLong(x, 0, z);
                    if (d < best.get(k)) { best.put(k, d); near.put(k, i); }
                }
        }
        Long2IntOpenHashMap occ = new Long2IntOpenHashMap();
        occ.defaultReturnValue(Integer.MIN_VALUE);
        BlockState bed = Blocks.BEDROCK.defaultBlockState(), top = block(color, "concrete"), stripe = block(color, "terracotta"),
                curb = CURB[theme].defaultBlockState(),
                slab = CURB_SLAB[theme].defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM),
                glass = block(color, "stained_glass"), checkTop = Blocks.SMOOTH_QUARTZ.defaultBlockState();
        Map<Long, Integer> curbTop = new HashMap<>();   // bordes decorables (para el patrón simétrico)
        Map<Long, Integer> surface = new HashMap<>();   // columnas de pista enteras (sin losa)
        Map<Long, Integer> rail = new LinkedHashMap<>();  // bordes con baranda continua (muro/cristal/valla)
        for (Long2IntMap.Entry en : near.long2IntEntrySet()) {
            long k = en.getLongKey();
            int i = en.getIntValue(), x = BlockPos.getX(k), z = BlockPos.getZ(k);
            float d = best.get(k);
            byte zn = zone[i];
            boolean isCurb = d > 4.51f;
            // inicio y final del carril cortados en recto (sin la punta redondeada)
            if (i == 0 && (x + 0.5 - cx[0]) * Math.cos(hd[0]) + (z + 0.5 - cz[0]) * Math.sin(hd[0]) < 0) continue;
            if (i == m - 1 && (x + 0.5 - cx[i]) * Math.cos(hd[i]) + (z + 0.5 - cz[i]) * Math.sin(hd[i]) > 0) continue;
            // bordes rotos cerca de huecos: faltan columnas al azar (nunca el centro) y quedan escombros flotando debajo
            if (edge[i] < 4 && d > 1.5f && hash(seed, x, z) % 100 < (int) ((1 - edge[i] / 4) * 75)) {
                if (hash(seed, z, x) % 3 == 0) ops.set(x, (int) Math.floor(hh[i]) - 2 - hash(seed, x + 7, z) % 4, z, isCurb ? curb : top);
                continue;
            }
            int yb = (int) Math.floor(hh[i]);
            // medio escalón solo en una franja fina antes de cada subida (el resto, plano)
            double slope = i > 0 && i < m - 1 ? Math.abs(hh[i + 1] - hh[i - 1]) / (2 * DS) : 0;
            double band = Mth.clamp(slope * 1.6, 0.08, 0.5);
            boolean half = zn != CHECK && hh[i] - yb >= 1 - band;
            occ.put(k, yb);
            ops.set(x, yb - 1, z, bed);
            if (zn == TUNNEL) arch(ops, color, x, yb, z, d, tEdge[i] < 1.6, dist[i]);
            if (isCurb) {
                ops.set(x, yb, z, curb);
                if (half) ops.set(x, yb + 1, z, slab);
                int ct = yb + (half ? 1 : 0);
                if (hazard(zn)) {   // paredes de cristal: no se puede esquivar
                    for (int y = 1; y <= 3; y++) ops.set(x, ct + y, z, glass);
                } else if (zn != CHECK && zn != TUNNEL && edge[i] > 6) {
                    if (RAIL[theme] && !half) rail.put(k, yb);
                    else if (!RAIL[theme] && !half) curbTop.put(k, ct);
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
            else if ((zn == NORMAL || zn == TUNNEL) && d <= 3.5f) surface.put(k, yb);
            if (zn == CHECK && Math.abs(i * DS - nearestCp(i * DS)) < 0.5)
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
                for (int side = -1; side <= 1; side += 2)
                    for (double w : new double[]{5.0, 5.3, 4.8, 5.45}) {
                        int x = Mth.floor(cx[i] + nx * side * w), z = Mth.floor(cz[i] + nz * side * w);
                        Integer ct = curbTop.get(BlockPos.asLong(x, 0, z));
                        if (ct != null) { deco(ops, seed, theme, x, ct + 1, z); break; }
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
            occ.put(k, y);
            if (walkType.get(k) == NARROW) {
                ops.set(x, y, z, top);
                ops.set(x, y - 1, z, bed);
            } else ops.set(x, y, z, connect(pane, walk, x, z));
        }

        // sitios buenos para lucky blocks (por índice de la espina): centro de la calle, suelo plano entero alrededor
        double total = dist[m - 1];
        for (int i = 0; i < m; i++) {
            cand[1][i] = Integer.MIN_VALUE;
            if ((zone[i] != NORMAL && zone[i] != TUNNEL) || edge[i] < 8 || dist[i] < 12 || dist[i] > total - 20) continue;
            int x = Mth.floor(cx[i]), z = Mth.floor(cz[i]);
            Integer y = surface.get(BlockPos.asLong(x, 0, z));
            if (y == null) continue;
            boolean flat = true;
            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}}) {
                Integer q = surface.get(BlockPos.asLong(x + o[0], 0, z + o[1]));
                if (q == null || !q.equals(y)) { flat = false; break; }
            }
            if (!flat) continue;
            cand[0][i] = x;
            cand[1][i] = y;
            cand[2][i] = z;
        }

        // pruebas
        for (int[] f : feats) {
            int i = Math.min(m - 1, f[1]);
            int x = Mth.floor(cx[i]), z = Mth.floor(cz[i]), y = (int) Math.floor(hh[i]);
            switch (f[0]) {
                case F_WATER -> ops.set(x, y, z, Blocks.WATER.defaultBlockState());
                case F_SLIME -> {
                    for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) ops.set(x + a, y, z + b, Blocks.SLIME_BLOCK.defaultBlockState());
                }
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
                    occ.put(BlockPos.asLong(sx, 0, sz), y + f[3]);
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
            boolean north = y == rail.getOrDefault(BlockPos.asLong(x, 0, z - 1), Integer.MIN_VALUE),
                    south = y == rail.getOrDefault(BlockPos.asLong(x, 0, z + 1), Integer.MIN_VALUE),
                    west = y == rail.getOrDefault(BlockPos.asLong(x - 1, 0, z), Integer.MIN_VALUE),
                    east = y == rail.getOrDefault(BlockPos.asLong(x + 1, 0, z), Integer.MIN_VALUE);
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
    private static void startArea(Ops ops, int n) {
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
                for (int x = START_X - 6; x <= START_X - 2; x++) ops.set(x, Y, z, block(COLORS[k], "concrete"));
                for (int x = START_X + 7; x <= START_X + 8; x++)   // línea de salida a cuadros
                    ops.set(x, Y, z, ((x + z) & 1) == 0 ? Blocks.BLACK_CONCRETE.defaultBlockState() : Blocks.WHITE_CONCRETE.defaultBlockState());
            }
            ops.set(START_X - 7, Y + 1, zc - 4, Blocks.LANTERN.defaultBlockState());
            ops.set(START_X - 7, Y + 1, zc + 4, Blocks.LANTERN.defaultBlockState());
        }
    }

    /** Meta a cuadros tras una recta de 100 bloques, con una fila de placas de hierro (se anuncia el puesto). */
    private static void finish(Ops ops, double[] px, double[] pz, double[] hd, double[] base, double half, int m) {
        int e = m - 1, y = (int) Math.floor(base[e] + 0.5);
        double tx = Math.cos(hd[e]), tz = Math.sin(hd[e]), nx = -tz, nz = tx;
        BlockState bed = Blocks.BEDROCK.defaultBlockState();
        Long2IntOpenHashMap col = new Long2IntOpenHashMap();
        for (double d = 0; d <= 18; d += 0.4)
            for (double w = -half; w <= half; w += 0.5) {
                int x = Mth.floor(px[e] + tx * d + nx * w), z = Mth.floor(pz[e] + tz * d + nz * w);
                int t = d >= 16 ? 2 : d >= 3 && d < 4 ? 3 : ((int) Math.floor(d / 2) + (int) Math.floor((w + 1000) / 2)) & 1;
                col.put(BlockPos.asLong(x, 0, z), t);
            }
        for (Long2IntMap.Entry en : col.long2IntEntrySet()) {
            int x = BlockPos.getX(en.getLongKey()), z = BlockPos.getZ(en.getLongKey()), t = en.getIntValue();
            ops.set(x, y, z, t == 2 ? Blocks.GOLD_BLOCK.defaultBlockState() : t == 1 ? Blocks.BLACK_CONCRETE.defaultBlockState() : Blocks.WHITE_CONCRETE.defaultBlockState());
            ops.set(x, y - 1, z, bed);
            if (t == 3) ops.set(x, y + 1, z, Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE.defaultBlockState());
        }
        double yaw = Math.toDegrees(Math.atan2(Math.cos(hd[e]), -Math.sin(hd[e])));
        int rot = Math.floorMod(Math.round((float) (yaw / 22.5)), 16);
        BlockPos sp = new BlockPos(Mth.floor(px[e] + tx * 9), y + 1, Mth.floor(pz[e] + tz * 9));
        ops.set(sp.getX(), sp.getY(), sp.getZ(), Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, rot));
        ops.post.add(l -> {
            if (l.getBlockEntity(sp) instanceof SignBlockEntity s) {
                s.setText(s.getFrontText().setMessage(1, Component.translatable("sign.justaluckyblock.finish").withColor(0xC08000)), true);
                s.setWaxed(true);
                s.setChanged();
                l.sendBlockUpdated(sp, s.getBlockState(), s.getBlockState(), 3);
            }
        });
    }
}
