package com.justaluckyblock;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Sala de preparación (todas las mesas y estaciones de trabajo) y arena final: una "rebanada" perfectamente redonda
 * (radio 30, 10 de profundidad con bedrock abajo) de un bioma en miniatura elegido al azar: pradera, playa, islotes,
 * nether, end, badlands, desierto, volcán, nieve, champiñones o cerezos. Superficie casi plana y despejada.
 * Las dos están lejos del lobby y del circuito.
 */
public final class LuckyArena {
    private LuckyArena() {}

    public static final BlockPos ROOM = new BlockPos(0, 100, -3000), ARENA = new BlockPos(0, 100, -3200);

    private static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, Block.UPDATE_CLIENTS); }

    private static BlockState b(Block b) { return b.defaultBlockState(); }

    // =====================================================================
    // Sala de preparación
    // =====================================================================
    public static void buildRoom(ServerLevel l) {
        int cx = ROOM.getX(), cy = ROOM.getY(), cz = ROOM.getZ(), h = 6, w = 9;
        for (int x = -w - 1; x <= w + 1; x++)
            for (int z = -w - 1; z <= w + 1; z++)
                for (int y = -1; y <= h + 1; y++) {
                    boolean wall = Math.abs(x) == w + 1 || Math.abs(z) == w + 1;
                    BlockState s = y == -1 ? b(Blocks.BEDROCK) : y == 0 ? (wall ? b(Blocks.POLISHED_DEEPSLATE) : ((x + z) & 1) == 0 ? b(Blocks.SPRUCE_PLANKS) : b(Blocks.DARK_OAK_PLANKS))
                            : y == h + 1 ? (wall ? b(Blocks.POLISHED_DEEPSLATE) : (Math.floorMod(x, 4) == 0 && Math.floorMod(z, 4) == 0 ? b(Blocks.SEA_LANTERN) : b(Blocks.GLASS)))
                            : wall ? (y == 3 && Math.abs(x) % 4 != 0 && Math.abs(z) % 4 != 0 ? b(Blocks.GLASS) : b(Blocks.STONE_BRICKS)) : b(Blocks.AIR);
                    set(l, cx + x, cy + y, cz + z, s);
                }
        // estaciones a lo largo de las paredes
        Block[] st = {Blocks.CRAFTING_TABLE, Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.SMOKER, Blocks.ANVIL, Blocks.BREWING_STAND,
                Blocks.SMITHING_TABLE, Blocks.GRINDSTONE, Blocks.STONECUTTER, Blocks.LOOM, Blocks.CARTOGRAPHY_TABLE, Blocks.FLETCHING_TABLE,
                Blocks.CAULDRON, Blocks.COMPOSTER, Blocks.BARREL, Blocks.LECTERN, Blocks.CRAFTER, Blocks.CHEST, Blocks.CRAFTING_TABLE, Blocks.FURNACE};
        int k = 0;
        for (int t = -w + 1; t <= w - 1 && k < st.length; t += 2) {
            set(l, cx + t, cy + 1, cz - w, facing(st[k++], Direction.SOUTH));
            if (k < st.length) set(l, cx + t, cy + 1, cz + w, facing(st[k++], Direction.NORTH));
        }
        // mesa de encantamientos con su anillo de estanterías
        set(l, cx, cy + 1, cz, b(Blocks.ENCHANTING_TABLE));
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++)
                if ((Math.abs(x) == 2 || Math.abs(z) == 2) && !(z == 2 && x == 0)) {
                    set(l, cx + x, cy + 1, cz + z, b(Blocks.BOOKSHELF));
                    if (Math.abs(x) != Math.abs(z)) set(l, cx + x, cy + 2, cz + z, b(Blocks.BOOKSHELF));
                }
        for (int[] c : new int[][]{{-w, -w}, {w, -w}, {-w, w}, {w, w}}) set(l, cx + c[0], cy + 1, cz + c[1], b(Blocks.LANTERN));
    }

    private static BlockState facing(Block b, Direction d) {
        BlockState s = b.defaultBlockState();
        if (s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) s = s.setValue(BlockStateProperties.HORIZONTAL_FACING, d);
        return s;
    }

    /** Posiciones dentro de la sala para n jugadores. */
    public static List<BlockPos> roomSpots(int n) {
        List<BlockPos> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / Math.max(1, n);
            out.add(ROOM.offset((int) Math.round(Math.cos(a) * 5), 1, (int) Math.round(Math.sin(a) * 5)));
        }
        return out;
    }

    // =====================================================================
    // Arena: una "rebanada" perfectamente redonda (radio 30, 10 de profundidad) de un bioma en miniatura, al azar:
    // superficie casi plana y despejada, con detalles pequeños. Los líquidos siempre quedan encerrados (nunca caen al vacío).
    // =====================================================================
    public static final int R = 30;
    static final String[] THEMES = {"meadow", "beach", "islets", "nether", "end", "badlands", "desert", "volcanic", "snow",
            "mushroom", "cherry"};
    private static final String[] BIOMES = {"justaluckyblock:arena", "minecraft:beach", "minecraft:warm_ocean", "minecraft:crimson_forest",
            "minecraft:the_end", "minecraft:badlands", "minecraft:desert", "minecraft:basalt_deltas", "minecraft:snowy_plains",
            "minecraft:mushroom_fields", "minecraft:cherry_grove"};
    private static final int NONE = Integer.MIN_VALUE;
    /** Altura de la superficie (y absoluta) por columna, NONE fuera del círculo; blocked = líquido (no se aparece ahí). */
    private static final int[][] TOP = new int[2 * R + 1][2 * R + 1];
    private static final boolean[][] BLOCKED = new boolean[2 * R + 1][2 * R + 1];

    static { for (int[] row : TOP) java.util.Arrays.fill(row, NONE); }

    private static int hsh(int x, int z, int salt) { return Math.floorMod((x * 73856093) ^ (z * 19349663) ^ (salt * 83492791), 1000); }

    /** Altura de la superficie de la arena en (x, z) relativos al centro, o -1 si es líquido o está fuera. */
    public static int groundY(int x, int z) {
        if (Math.abs(x) > R || Math.abs(z) > R) return -1;
        int t = TOP[x + R][z + R];
        return t == NONE || BLOCKED[x + R][z + R] ? -1 : t;
    }

    public static String buildArena(ServerLevel l) { return buildArena(l, new java.util.Random().nextInt(THEMES.length)); }

    public static String buildArena(ServerLevel l, int theme) {
        java.util.Random r = new java.util.Random();
        int cx = ARENA.getX(), cy = ARENA.getY(), cz = ARENA.getZ();
        BlockState air = b(Blocks.AIR);
        for (int x = -R - 6; x <= R + 6; x++)          // limpiar (también agua que haya quedado)
            for (int z = -R - 6; z <= R + 6; z++)
                for (int y = cy - 14; y <= cy + 14; y++) set(l, cx + x, y, cz + z, air);
        for (int[] row : TOP) java.util.Arrays.fill(row, NONE);
        for (boolean[] row : BLOCKED) java.util.Arrays.fill(row, false);
        double p1 = r.nextDouble() * 10, p2 = r.nextDouble() * 10, p3 = r.nextDouble() * 10, f = 0.14 + r.nextDouble() * 0.08;
        // charcos (agua o lava) bien adentro del círculo: los rodea suelo más alto, así no se derraman
        boolean water = theme == 0 || theme == 1 || theme == 6 || theme == 10, lava = theme == 3 || theme == 7, ice = theme == 8;
        List<double[]> pools = new ArrayList<>();
        int np = water || lava || ice ? (theme == 6 ? 1 : 2 + r.nextInt(2)) : 0;
        for (int k = 0; k < np * 20 && pools.size() < np; k++) {
            double a = r.nextDouble() * Math.PI * 2, d = 9 + r.nextDouble() * (R - 15), pr = 2 + r.nextDouble() * 2.2;
            double[] pl = {Math.cos(a) * d, Math.sin(a) * d, pr};
            boolean ok = true;
            for (double[] q : pools) if (Math.hypot(q[0] - pl[0], q[1] - pl[1]) < q[2] + pr + 6) ok = false;
            if (ok) pools.add(pl);
        }
        // islotes (tema "islets"): uno en el centro y varios alrededor
        List<double[]> isles = new ArrayList<>();
        if (theme == 2) {
            isles.add(new double[]{0, 0, 5.5});
            for (int k = 0; k < 9; k++) {
                double a = Math.PI * 2 * k / 9 + r.nextDouble() * 0.4, d = 14 + r.nextDouble() * 9;
                isles.add(new double[]{Math.cos(a) * d, Math.sin(a) * d, 3 + r.nextDouble() * 2.5});
            }
        }
        BlockState bed = b(Blocks.BEDROCK);
        int bottom = cy - 9;   // 10 de profundidad: la capa de abajo es bedrock
        List<int[]> liquid = new ArrayList<>();
        for (int x = -R; x <= R; x++)
            for (int z = -R; z <= R; z++) {
                double dist = Math.sqrt(x * x + z * z);
                if (dist > R + 0.4) continue;
                double n = 0.55 * Math.sin(x * f + p1) + 0.45 * Math.cos(z * f * 1.1 + p2) + 0.35 * Math.sin((x + z) * f * 0.7 + p3);
                int h = Mth.clamp((int) Math.round(n * 0.8 + 0.35), 0, 2);   // casi plana: 0, 1 y a veces 2
                int top = cy + h, liqTop = NONE, liqBot = NONE;
                if (theme == 2) {   // cuenca de agua con borde; islotes de arena
                    boolean rim = dist > R - 1.5;
                    boolean isle = false;
                    for (double[] q : isles) if (Math.hypot(x - q[0], z - q[1]) < q[2] + 0.8 * Math.sin(x * 0.7 + z * 0.5 + q[0])) isle = true;
                    if (rim || isle) top = cy + 1;
                    else { top = cy - 3; liqBot = cy - 2; liqTop = cy; }
                } else {
                    for (double[] q : pools)
                        if (Math.hypot(x - q[0], z - q[1]) < q[2]) {
                            double dd = Math.hypot(x - q[0], z - q[1]);
                            top = cy - (dd < q[2] - 1.2 ? 2 : 1);
                            if (!ice) { liqBot = top + 1; liqTop = cy; }
                        }
                }
                for (int y = bottom; y <= top; y++) set(l, cx + x, y, cz + z, y == bottom ? bed : layer(theme, x, y, z, top, cy, dist));
                if (ice && top < cy) for (int y = top + 1; y <= cy; y++) set(l, cx + x, y, cz + z, b(y == cy ? Blocks.ICE : Blocks.PACKED_ICE));
                if (liqTop != NONE) {
                    for (int y = liqBot; y <= liqTop; y++) liquid.add(new int[]{cx + x, y, cz + z});
                    BLOCKED[x + R][z + R] = true;
                    TOP[x + R][z + R] = liqTop;
                    continue;
                }
                int ty = ice && top < cy ? cy : top;
                TOP[x + R][z + R] = ty;
                deco(l, theme, cx + x, ty + 1, cz + z, x, z, dist);
            }
        BlockState liq = b(lava ? Blocks.LAVA : Blocks.WATER);
        for (int[] w : liquid) l.setBlock(new BlockPos(w[0], w[1], w[2]), liq, Block.UPDATE_CLIENTS);   // fuentes quietas, encerradas
        if (theme == 10) cherryTree(l, cx + 11, TOP[R + 11][R - 6] + 1, cz - 6);
        // bioma de la arena
        var biome = l.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME)
                .getHolder(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BIOME,
                        net.minecraft.resources.ResourceLocation.parse(BIOMES[theme])));
        if (biome.isPresent()) {
            List<net.minecraft.world.level.chunk.ChunkAccess> chs = new ArrayList<>();
            for (int qx = (cx - R - 6) >> 4; qx <= (cx + R + 6) >> 4; qx++)
                for (int qz = (cz - R - 6) >> 4; qz <= (cz + R + 6) >> 4; qz++) {
                    var ch = l.getChunk(qx, qz);
                    ch.fillBiomesFromNoise((a, b2, c, d) -> biome.get(), net.minecraft.world.level.biome.Climate.empty());
                    ch.setUnsaved(true);
                    chs.add(ch);
                }
            l.getChunkSource().chunkMap.resendBiomesForChunks(chs);
        }
        return THEMES[theme];
    }

    /** Bloque de la columna a la altura y (top = superficie). */
    private static BlockState layer(int theme, int x, int y, int z, int top, int cy, double dist) {
        int depth = top - y, hs = hsh(x, z, 1);
        boolean surf = depth == 0;
        return switch (theme) {
            case 1 -> surf ? b(hsh(x / 3, z / 3, 2) < 550 ? Blocks.SAND : hsh(x / 3, z / 3, 2) < 850 ? Blocks.GRAVEL : Blocks.STONE)
                    : depth < 3 ? b(Blocks.SANDSTONE) : b(Blocks.STONE);
            case 2 -> surf ? b(top >= cy ? Blocks.SAND : hs < 300 ? Blocks.GRAVEL : Blocks.SAND) : depth < 3 ? b(Blocks.SANDSTONE) : b(Blocks.STONE);
            case 3 -> surf ? b(hsh(x / 4, z / 4, 3) < 300 ? Blocks.CRIMSON_NYLIUM : hsh(x / 4, z / 4, 3) < 450 ? Blocks.WARPED_NYLIUM
                    : hs < 20 ? Blocks.NETHER_GOLD_ORE : hs < 35 ? Blocks.GLOWSTONE : hs < 120 ? Blocks.SOUL_SOIL : Blocks.NETHERRACK)
                    : depth < 4 ? b(Blocks.NETHERRACK) : b(Blocks.BLACKSTONE);
            case 4 -> surf && hs < 40 ? b(Blocks.OBSIDIAN) : b(Blocks.END_STONE);
            case 5 -> {
                if (surf && hsh(x / 3, z / 3, 4) < 450) yield b(Blocks.RED_SAND);
                Block[] bands = {Blocks.TERRACOTTA, Blocks.ORANGE_TERRACOTTA, Blocks.YELLOW_TERRACOTTA, Blocks.WHITE_TERRACOTTA,
                        Blocks.RED_TERRACOTTA, Blocks.BROWN_TERRACOTTA, Blocks.LIGHT_GRAY_TERRACOTTA};
                yield b(bands[Math.floorMod(y, bands.length)]);
            }
            case 6 -> surf ? b(Blocks.SAND) : depth < 3 ? b(Blocks.SANDSTONE) : b(Blocks.STONE);
            case 7 -> surf ? b(hs < 90 ? Blocks.MAGMA_BLOCK : hsh(x / 3, z / 3, 5) < 450 ? Blocks.BASALT : hsh(x / 3, z / 3, 5) < 750 ? Blocks.BLACKSTONE : Blocks.TUFF)
                    : depth < 4 ? b(Blocks.BLACKSTONE) : b(Blocks.BASALT);
            case 8 -> surf ? b(Blocks.SNOW_BLOCK) : depth < 3 ? b(Blocks.DIRT) : b(Blocks.STONE);
            case 9 -> surf ? b(Blocks.MYCELIUM) : depth < 3 ? b(Blocks.DIRT) : b(Blocks.STONE);
            default -> surf ? b(Blocks.GRASS_BLOCK) : depth < 3 ? b(Blocks.DIRT) : b(Blocks.STONE);   // pradera y cerezos
        };
    }

    /** Detalles pequeños sobre la superficie (pocas cosas altas: el suelo queda despejado). */
    private static void deco(ServerLevel l, int theme, int wx, int y, int wz, int x, int z, double dist) {
        int hs = hsh(x, z, 7);
        if (dist > R - 1) return;
        switch (theme) {
            case 0 -> {   // pradera
                if (hs < 200) set(l, wx, y, wz, b(Blocks.SHORT_GRASS));
                else if (hs < 240) set(l, wx, y, wz, b(hs % 3 == 0 ? Blocks.DANDELION : hs % 3 == 1 ? Blocks.POPPY : Blocks.CORNFLOWER));
                else if (hs < 247) set(l, wx, y, wz, leaves(Blocks.AZALEA_LEAVES));
            }
            case 1 -> {   // playa
                if (hs < 12) set(l, wx, y, wz, b(Blocks.DEAD_BRAIN_CORAL_BLOCK));
                else if (hs < 25) set(l, wx, y, wz, Blocks.DEAD_TUBE_CORAL.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, false));
            }
            case 2 -> {   // islotes
                if (y > ARENA.getY() + 1 && hs < 25) set(l, wx, y, wz, b(Blocks.DEAD_BUSH));
                else if (y > ARENA.getY() + 1 && hs < 33) set(l, wx, y, wz, Blocks.SEA_PICKLE.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, false));
            }
            case 3 -> {   // nether
                BlockState below = l.getBlockState(new BlockPos(wx, y - 1, wz));
                if (below.is(Blocks.CRIMSON_NYLIUM) && hs < 220) set(l, wx, y, wz, b(hs < 20 ? Blocks.CRIMSON_FUNGUS : Blocks.CRIMSON_ROOTS));
                else if (below.is(Blocks.WARPED_NYLIUM) && hs < 220) set(l, wx, y, wz, b(hs < 20 ? Blocks.WARPED_FUNGUS : Blocks.WARPED_ROOTS));
                else if (below.is(Blocks.SOUL_SOIL) && hs < 60) set(l, wx, y, wz, b(Blocks.BONE_BLOCK));
            }
            case 4 -> {   // end
                if (hs < 6) { set(l, wx, y, wz, b(Blocks.PURPUR_PILLAR)); set(l, wx, y + 1, wz, b(Blocks.END_ROD)); }
                else if (hs < 14) set(l, wx, y, wz, b(Blocks.END_ROD));
                else if (hs < 20) set(l, wx, y, wz, b(Blocks.PURPUR_SLAB));
            }
            case 5 -> { if (hs < 30) set(l, wx, y, wz, b(Blocks.DEAD_BUSH)); }   // badlands
            case 6 -> {   // desierto
                if (hs < 25) set(l, wx, y, wz, b(Blocks.DEAD_BUSH));
                else if (hs < 31 && isolated(x, z)) { set(l, wx, y, wz, b(Blocks.CACTUS)); if (hs % 2 == 0) set(l, wx, y + 1, wz, b(Blocks.CACTUS)); }
            }
            case 7 -> {   // volcán
                if (hs < 8) { set(l, wx, y, wz, b(Blocks.BASALT)); set(l, wx, y + 1, wz, b(Blocks.POLISHED_BASALT)); }
                else if (hs < 14) set(l, wx, y, wz, b(Blocks.BLACKSTONE_SLAB));
            }
            case 8 -> {   // nieve
                if (hs < 10) set(l, wx, y, wz, leaves(Blocks.SPRUCE_LEAVES));
                else if (hs < 400) set(l, wx, y, wz, b(Blocks.SNOW));
            }
            case 9 -> { if (hs < 50) set(l, wx, y, wz, b(hs % 2 == 0 ? Blocks.RED_MUSHROOM : Blocks.BROWN_MUSHROOM)); }   // champiñones
            case 10 -> {   // cerezos
                if (hs < 300) set(l, wx, y, wz, Blocks.PINK_PETALS.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.PinkPetalsBlock.AMOUNT, 1 + hs % 4)
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.from2DDataValue(hs % 4)));
                else if (hs < 330) set(l, wx, y, wz, b(Blocks.SHORT_GRASS));
            }
            default -> {}
        }
    }

    /** El cactus se rompe si tiene algo al lado: solo donde los vecinos no tienen decoración. */
    private static boolean isolated(int x, int z) {
        for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (hsh(x + o[0], z + o[1], 7) < 31) return false;
        return true;
    }

    private static BlockState leaves(Block bl) { return bl.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true); }

    private static void cherryTree(ServerLevel l, int x, int y, int z) {
        for (int t = 0; t < 4; t++) set(l, x, y + t, z, b(Blocks.CHERRY_LOG));
        BlockState lv = leaves(Blocks.CHERRY_LEAVES);
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++)
                for (int dy = 3; dy <= 5; dy++) {
                    if (Math.abs(dx) + Math.abs(dz) + Math.abs(dy - 4) > 3 || (dx == 0 && dz == 0 && dy == 3)) continue;
                    set(l, x + dx, y + dy, z + dz, lv);
                }
    }

    /** Puntos de salida repartidos en un círculo, sobre suelo firme (nunca en un charco). */
    public static List<BlockPos> arenaSpots(int n) {
        List<BlockPos> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / Math.max(1, n) + 0.4;
            BlockPos best = null;
            for (int rr = 18; rr <= R - 2 && best == null; rr++)
                for (double da = 0; da <= 0.6 && best == null; da += 0.1)
                    for (int sg = 1; sg >= -1 && best == null; sg -= 2) {
                        int x = (int) Math.round(Math.cos(a + da * sg) * rr), z = (int) Math.round(Math.sin(a + da * sg) * rr);
                        int y = groundY(x, z);
                        if (y >= 0) best = ARENA.offset(x, y - ARENA.getY() + 1, z);
                    }
            out.add(best != null ? best : ARENA.offset(0, Math.max(1, groundY(0, 0) - ARENA.getY() + 1), 0));
        }
        return out;
    }
}
