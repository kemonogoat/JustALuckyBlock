package com.justaluckyblock;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Decoración flotante alrededor del circuito. Las figuras son plantillas fijas (pixel art dibujado a mano, tetris, globo,
 * planeta, islas…), colocadas alineadas a los ejes para que se vean limpias y simétricas. Los pixel art cuelgan sobre el
 * circuito mirando de frente a quien corre. Nunca tocan los carriles (se comprueba antes de poner cada una).
 */
final class LuckyScenery {
    private LuckyScenery() {}

    /** Figura temporal: se construye entera y solo se añade si no choca con nada. */
    private static final class Shape {
        final LongOpenHashSet keys = new LongOpenHashSet();
        final List<long[]> list = new ArrayList<>();
        final List<BlockState> st = new ArrayList<>();

        void put(int x, int y, int z, BlockState s) {
            if (keys.add(BlockPos.asLong(x, y, z))) { list.add(new long[]{x, y, z}); st.add(s); }
        }
    }

    private static BlockState b(Block b) { return b.defaultBlockState(); }

    static void add(LuckyRace.Ops ops, Random r, double[] px, double[] pz, double[] hd, double[] base, int m, double ds,
                    double half, List<Long2IntOpenHashMap> lanes, double[] quiet) {
        LongOpenHashSet used = new LongOpenHashSet();
        double end = (m - 1) * ds - 30;
        lights(ops, r, px, pz, hd, base, m, ds, half, lanes, end);
        // carteles de pixel art sobre el circuito, mirando de frente a quien corre
        for (double s = 90; s < end; s += 60 + r.nextInt(30)) {
            int i = Math.min(m - 1, (int) Math.round(s / ds));
            double nx = -Math.sin(hd[i]), nz = Math.cos(hd[i]), lat = (r.nextDouble() * 2 - 1) * half * 0.5;
            Shape sh = new Shape();
            pixelArt(sh, ART[r.nextInt(ART.length)], Mth.floor(px[i] + nx * lat), (int) base[i] + 26 + r.nextInt(10), Mth.floor(pz[i] + nz * lat), hd[i]);
            place(ops, sh, lanes, used);
        }
        // figuras a los lados (y algunas por encima)
        for (double s = 60; s < end; s += 14 + r.nextInt(16)) {
            int i = Math.min(m - 1, (int) Math.round(s / ds));
            double nx = -Math.sin(hd[i]), nz = Math.cos(hd[i]);
            boolean above = r.nextFloat() < 0.3;
            double lat = above ? (r.nextDouble() * 2 - 1) * half : (r.nextBoolean() ? 1 : -1) * (half + 16 + r.nextInt(30));
            int x = Mth.floor(px[i] + nx * lat), z = Mth.floor(pz[i] + nz * lat);
            int y = (int) (above ? base[i] + 46 + r.nextInt(16) : base[i] - 18 + r.nextInt(40));
            Shape sh = new Shape();
            switch (r.nextInt(12)) {
                case 0, 1 -> pixelArt(sh, ART[r.nextInt(ART.length)], x, y, z, hd[i]);
                case 2 -> tetris(sh, r, x, y, z, hd[i]);
                case 3 -> sphere(sh, r, x, y, z, 3 + r.nextInt(4));
                case 4 -> pyramid(sh, r, x, y, z, 4 + r.nextInt(4));
                case 5 -> skyblock(sh, x, y, z);
                case 6 -> desert(sh, x, y, z);
                case 7 -> hoop(sh, r, x, y, z, hd[i], 6 + r.nextInt(3));
                case 8 -> balloon(sh, x, y, z);
                case 9 -> rainbow(sh, x, y, z, hd[i]);
                case 10 -> planet(sh, r, x, y, z);
                default -> cherryIsland(sh, x, y, z);
            }
            place(ops, sh, lanes, used);
        }
    }

    private static boolean clear(Shape sh, List<Long2IntOpenHashMap> lanes) {
        for (long[] p : sh.list)
            for (Long2IntOpenHashMap lane : lanes) {
                int y = lane.get(BlockPos.asLong((int) p[0], 0, (int) p[2]));
                if (y != Integer.MIN_VALUE && Math.abs(y - p[1]) < 10) return false;
            }
        return true;
    }

    private static void place(LuckyRace.Ops ops, Shape sh, List<Long2IntOpenHashMap> lanes, LongOpenHashSet used) {
        for (long[] p : sh.list) if (used.contains(BlockPos.asLong((int) p[0], 0, (int) p[2]))) return;
        if (!clear(sh, lanes)) return;
        for (int k = 0; k < sh.list.size(); k++) {
            long[] p = sh.list.get(k);
            ops.set((int) p[0], (int) p[1], (int) p[2], sh.st.get(k));
            used.add(BlockPos.asLong((int) p[0], 0, (int) p[2]));
        }
    }

    /** Eje horizontal del plano que mira de frente a quien avanza (perpendicular al rumbo, redondeado a X o Z). */
    private static int[] faceAxis(double heading) {
        double nx = -Math.sin(heading), nz = Math.cos(heading);
        return Math.abs(nz) >= Math.abs(nx) ? new int[]{0, nz >= 0 ? 1 : -1} : new int[]{nx >= 0 ? 1 : -1, 0};
    }

    // ---------- pixel art (plantillas dibujadas a mano) ----------
    private static final String[][] ART = {
            {   // espada de diamante
                    "..............KK", ".............KCK", "............KCAK", "...........KCAK.", "..........KCAK..", ".........KCAK...",
                    "........KCAK....", "..KK...KCAK.....", "..KcK.KCAK......", "...KcKCAK.......", "....KcAK........", "....KBKcK.......",
                    "...KBK.KcK......", "..KBK...KK......", ".KKK............", "KKK............."},
            {   // manzana
                    "........KK......", ".......KBK.KK...", "......KBK.KGGK..", "...KKKBKKKGGK...", "..KRRRKRRRKKK...", ".KRWWRRRRRRRK...",
                    ".KRWRRRRRRRRK...", "KRRRRRRRRRRRRK..", "KRRRRRRRRRRRRK..", "KRRRRRRRRRRRDK..", "KDRRRRRRRRRRDK..", ".KDRRRRRRRRDK...",
                    "..KDDRRRRDDK....", "...KKDDDDKK.....", ".....KKKK......."},
            {   // manzana dorada
                    "........KK......", ".......KBK.KK...", "......KBK.KGGK..", "...KKKBKKKGGK...", "..KYYYKYYYKKK...", ".KYWWYYYYYYYK...",
                    ".KYWYYYYYYYYK...", "KYYYYYYYYYYYYK..", "KYYYYYYYYYYYYK..", "KYYYYYYYYYYYOK..", "KOYYYYYYYYYYOK..", ".KOYYYYYYYYOK...",
                    "..KOOYYYYOOK....", "...KKOOOOKK.....", ".....KKKK......."},
            {   // diamante
                    "...KKKKKK...", "..KWCCCCAK..", ".KWCCCCCCAK.", "KWCCCCCCCCAK", "KCCCCCCCCCAK", ".KCCCCCCCAK.", "..KCCCCCAK..",
                    "...KCCCAK...", "....KCAK....", ".....KK....."},
            {   // esmeralda
                    "....KKKK....", "...KWGGgK...", "..KWGGGGgK..", ".KWGGGGGGgK.", ".KGGGGGGGgK.", ".KGGGGGGGgK.", ".KGGGGGGGgK.",
                    "..KGGGGGgK..", "...KGGGgK...", "....KKKK...."},
            {   // corazón
                    ".KKK...KKK..", "KRRRK.KRRRK.", "KRWRRKRRRRRK", "KRWRRRRRRRRK", "KRRRRRRRRRRK", ".KRRRRRRRRK.", "..KRRRRRRK..",
                    "...KRRRRK...", "....KRRK....", ".....KK....."},
            {   // cara de creeper
                    "GGGGGGGG", "GgGGGGgG", "GKKGGKKG", "GKKGGKKG", "GGGKKGGG", "GGKKKKGG", "GGKKKKGG", "GGKGGKGG"},
            {   // lucky block
                    "OOOOOOOO", "OYWWWWYO", "OWWYYWWO", "OYYYYWWO", "OYYYWWYO", "OYYWWYYO", "OYYYYYYO", "OOOWWOOO"},
            {   // pico de diamante
                    "....KKKKKKK.....", "..KKCCCCCCCKK...", ".KCCAAAAAAACCK..", "KCAAKKKKKKKAACK.", "KAKK..KBK..KKAK.", "KK....KBK....KK.",
                    "......KBK.......", "......KBK.......", "......KBK.......", "......KBK.......", "......KBK.......", "......KBK.......", "......KKK......."},
            {   // estrella
                    ".....K.....", "....KYK....", "....KYK....", "KKKKYYYKKKK", ".KYYYYYYYK.", "..KYYYYYK..", "..KYYKYYK..",
                    ".KYYK.KYYK.", ".KK.....KK."},
            {   // poción
                    "....KKK....", "....KWK....", "....KWK....", "...KWWWK...", "..KPPPPPK..", ".KPWPPPPPK.", ".KPWPPPPPK.",
                    ".KPPPPPPPK.", "..KPPPPPK..", "...KKKKK..."},
            {   // TNT
                    "RRRRRRRRRRRRRRRR", "RDRRDRRDRRDRRDRR", "RRRRRRRRRRRRRRRR", "WWWWWWWWWWWWWWWW", "WKKKWKWWKWKKKWWW", "WWKWWKKWKWWKWWWW",
                    "WWKWWKWKKWWKWWWW", "WWKWWKWWKWWKWWWW", "WWWWWWWWWWWWWWWW", "RRRRRRRRRRRRRRRR", "RDRRDRRDRRDRRDRR", "RRRRRRRRRRRRRRRR"},
            {   // champiñón rojo
                    ".....KKKKKK.....", "...KKRRRRRRKK...", "..KRRWWRRRRRRK..", ".KRRWWRRRWWRRRK.", ".KRRRRRRRWWRRRK.", "KRRWWRRRRRRRWWRK",
                    "KRRWWRRRRRRRWWRK", "KRRRRRRRRRRRRRRK", ".KKKKKKKKKKKKKK.", "....KWWWWWWK....", "....KWWWWWWK....", "....KWLWWWWK....",
                    "....KWWWWLWK....", ".....KKKKKK....."},
            {   // perla de ender
                    "...KKKKKK...", "..KcccccgK..", ".KcCCcccggK.", "KcCWCccccggK", "KcCCccccccgK", "KcccccccccgK", "KcccccccccgK",
                    "KgcccccccggK", "KggcccccgggK", ".KgggggggggK", "..KgggggggK.", "...KKKKKK..."},
    };

    private static final Map<Character, Block> PAL = Map.ofEntries(
            Map.entry('K', Blocks.BLACK_CONCRETE), Map.entry('W', Blocks.WHITE_CONCRETE), Map.entry('L', Blocks.LIGHT_GRAY_CONCRETE),
            Map.entry('G', Blocks.LIME_CONCRETE), Map.entry('g', Blocks.GREEN_CONCRETE), Map.entry('B', Blocks.BROWN_CONCRETE),
            Map.entry('R', Blocks.RED_CONCRETE), Map.entry('D', Blocks.RED_TERRACOTTA), Map.entry('C', Blocks.LIGHT_BLUE_CONCRETE),
            Map.entry('A', Blocks.CYAN_CONCRETE), Map.entry('c', Blocks.CYAN_TERRACOTTA), Map.entry('Y', Blocks.YELLOW_CONCRETE),
            Map.entry('O', Blocks.ORANGE_CONCRETE), Map.entry('P', Blocks.PURPLE_CONCRETE));

    /** Dibuja el pixel art centrado en (x, y = abajo, z) en un plano vertical que mira hacia quien avanza. */
    private static void pixelArt(Shape sh, String[] art, int x, int y, int z, double heading) {
        int w = art[0].length(), h = art.length, scale = w <= 8 ? 3 : 2;
        int[] ax = faceAxis(heading);
        for (int row = 0; row < h; row++)
            for (int col = 0; col < art[row].length(); col++) {
                Block blk = PAL.get(art[row].charAt(col));
                if (blk == null) continue;
                for (int a = 0; a < scale; a++)
                    for (int c = 0; c < scale; c++) {
                        int u = col * scale + a - (w * scale) / 2, v = (h - 1 - row) * scale + c;
                        sh.put(x + ax[0] * u, y + v, z + ax[1] * u, b(blk));
                    }
            }
    }

    // ---------- tetris grande en 3D ----------
    private static final int[][][] TETRO = {
            {{0, 0}, {1, 0}, {2, 0}, {3, 0}}, {{0, 0}, {1, 0}, {0, 1}, {1, 1}}, {{0, 0}, {1, 0}, {2, 0}, {1, 1}},
            {{1, 0}, {2, 0}, {0, 1}, {1, 1}}, {{0, 0}, {1, 0}, {1, 1}, {2, 1}}, {{0, 0}, {0, 1}, {1, 1}, {2, 1}}, {{2, 0}, {0, 1}, {1, 1}, {2, 1}}};
    private static final Block[] TETRO_COL = {Blocks.CYAN_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.PURPLE_CONCRETE, Blocks.LIME_CONCRETE,
            Blocks.RED_CONCRETE, Blocks.BLUE_CONCRETE, Blocks.ORANGE_CONCRETE};
    private static final Block[] TETRO_EDGE = {Blocks.CYAN_TERRACOTTA, Blocks.YELLOW_TERRACOTTA, Blocks.PURPLE_TERRACOTTA, Blocks.LIME_TERRACOTTA,
            Blocks.RED_TERRACOTTA, Blocks.BLUE_TERRACOTTA, Blocks.ORANGE_TERRACOTTA};

    private static void tetris(Shape sh, Random r, int x, int y, int z, double heading) {
        int t = r.nextInt(TETRO.length), sc = 4;
        int[] ax = faceAxis(heading);
        for (int[] c : TETRO[t])
            for (int a = 0; a < sc; a++)
                for (int bb = 0; bb < sc; bb++)
                    for (int d = 0; d < sc; d++) {
                        boolean edge = (a == 0 || a == sc - 1 ? 1 : 0) + (bb == 0 || bb == sc - 1 ? 1 : 0) + (d == 0 || d == sc - 1 ? 1 : 0) >= 2;
                        int u = c[0] * sc + a, v = c[1] * sc + bb;
                        sh.put(x + ax[0] * u + ax[1] * d, y + v, z + ax[1] * u + ax[0] * d, b(edge ? TETRO_EDGE[t] : TETRO_COL[t]));
                    }
    }

    // ---------- esfera ----------
    private static void sphere(Shape sh, Random r, int cx, int cy, int cz, int rad) {
        Block[][] mats = {{Blocks.LIGHT_BLUE_STAINED_GLASS, Blocks.SEA_LANTERN}, {Blocks.PINK_CONCRETE, Blocks.PINK_CONCRETE},
                {Blocks.ORANGE_STAINED_GLASS, Blocks.GLOWSTONE}, {Blocks.PURPLE_STAINED_GLASS, Blocks.AMETHYST_BLOCK},
                {Blocks.WHITE_CONCRETE, Blocks.WHITE_CONCRETE}, {Blocks.LIME_STAINED_GLASS, Blocks.SLIME_BLOCK}};
        Block[] m = mats[r.nextInt(mats.length)];
        for (int x = -rad; x <= rad; x++)
            for (int y = -rad; y <= rad; y++)
                for (int z = -rad; z <= rad; z++) {
                    double d = Math.sqrt(x * x + y * y + z * z);
                    if (d <= rad + 0.3) sh.put(cx + x, cy + y, cz + z, b(d > rad - 0.9 ? m[0] : m[1]));
                }
    }

    // ---------- pirámide escalonada ----------
    private static void pyramid(Shape sh, Random r, int cx, int cy, int cz, int k) {
        Block[] mats = {Blocks.SANDSTONE, Blocks.QUARTZ_BLOCK, Blocks.PRISMARINE_BRICKS, Blocks.RED_SANDSTONE, Blocks.STONE_BRICKS};
        Block m = mats[r.nextInt(mats.length)];
        for (int y = 0; y <= k; y++)
            for (int x = -(k - y); x <= k - y; x++)
                for (int z = -(k - y); z <= k - y; z++) sh.put(cx + x, cy + y, cz + z, b(y == k ? Blocks.GOLD_BLOCK : m));
    }

    // ---------- isla de skyblock ----------
    private static void skyblock(Shape sh, int x0, int y0, int z0) {
        for (int x = 0; x < 6; x++)
            for (int z = 0; z < 6; z++) {
                if (x > 2 && z > 2) continue;   // forma de L
                for (int y = 0; y < 3; y++) sh.put(x0 + x, y0 + y, z0 + z, b(y == 2 ? Blocks.GRASS_BLOCK : Blocks.DIRT));
            }
        for (int y = 3; y < 7; y++) sh.put(x0 + 4, y0 + y, z0 + 1, b(Blocks.OAK_LOG));
        BlockState lv = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++)
                for (int y = 5; y <= 7; y++)
                    if (Math.abs(x) + Math.abs(z) + (y - 5) < 4 && !(x == 0 && z == 0 && y < 7)) sh.put(x0 + 4 + x, y0 + y, z0 + 1 + z, lv);
        sh.put(x0 + 1, y0 + 3, z0 + 4, b(Blocks.CHEST));
        sh.put(x0 + 1, y0 + 2, z0 + 1, b(Blocks.BEDROCK));
    }

    // ---------- isla de arenisca con pirámide del desierto (sin arena: no se cae) ----------
    private static void desert(Shape sh, int x0, int y0, int z0) {
        int rad = 7;
        for (int x = -rad; x <= rad; x++)
            for (int z = -rad; z <= rad; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > rad + 0.3) continue;
                int depth = (int) ((rad - d) * 0.9) + 1;
                for (int y = 0; y < depth; y++) sh.put(x0 + x, y0 - y, z0 + z, b(y == 0 ? Blocks.SMOOTH_SANDSTONE : Blocks.SANDSTONE));
            }
        for (int y = 1; y <= 4; y++)
            for (int x = -(5 - y); x <= 5 - y; x++)
                for (int z = -(5 - y); z <= 5 - y; z++) {
                    boolean stripe = y == 2 && (Math.abs(x) == 3 || Math.abs(z) == 3);
                    sh.put(x0 + x, y0 + y, z0 + z, b(y == 4 ? Blocks.BLUE_TERRACOTTA : stripe ? Blocks.ORANGE_TERRACOTTA : Blocks.CUT_SANDSTONE));
                }
        for (int[] c : new int[][]{{6, 0}, {-6, 0}, {0, 6}, {0, -6}}) {
            sh.put(x0 + c[0], y0, z0 + c[1], b(Blocks.ORANGE_TERRACOTTA));
            sh.put(x0 + c[0], y0 + 1, z0 + c[1], b(Blocks.LANTERN));
        }
    }

    // ---------- aro vertical (círculo de vóxeles, simétrico) ----------
    private static void hoop(Shape sh, Random r, int x, int y, int z, double heading, int rad) {
        DyeColor c = DyeColor.values()[r.nextInt(16)];
        int[] ax = faceAxis(heading);
        for (int u = -rad - 1; u <= rad + 1; u++)
            for (int v = -rad - 1; v <= rad + 1; v++) {
                double d = Math.sqrt(u * u + v * v);
                if (Math.abs(d - rad) > 0.5) continue;
                BlockState s = Math.floorMod(u + v, 2) == 0 ? LuckyRace.block(c, "concrete") : LuckyRace.block(c, "stained_glass");
                sh.put(x + ax[0] * u, y + v, z + ax[1] * u, s);
            }
    }

    // ---------- arcoíris de lana entre dos nubes (simétrico) ----------
    private static final Block[] RAINBOW = {Blocks.RED_WOOL, Blocks.ORANGE_WOOL, Blocks.YELLOW_WOOL, Blocks.LIME_WOOL,
            Blocks.LIGHT_BLUE_WOOL, Blocks.BLUE_WOOL, Blocks.PURPLE_WOOL};

    private static void rainbow(Shape sh, int x, int y, int z, double heading) {
        int[] ax = faceAxis(heading);
        int r0 = 10, outer = r0 + RAINBOW.length;
        for (int u = -outer; u <= outer; u++)
            for (int v = 0; v <= outer; v++) {
                double d = Math.sqrt(u * u + v * v);
                int band = (int) Math.floor(outer + 0.5 - d);
                if (band < 0 || band >= RAINBOW.length) continue;
                for (int dd = 0; dd < 2; dd++) sh.put(x + ax[0] * u + ax[1] * dd, y + v, z + ax[1] * u + ax[0] * dd, b(RAINBOW[band]));
            }
        for (int side = -1; side <= 1; side += 2) cloud(sh, x + ax[0] * side * (r0 + 4), y, z + ax[1] * side * (r0 + 4));
    }

    /** Nube simétrica: cinco bolas de lana blanca. */
    private static void cloud(Shape sh, int cx, int cy, int cz) {
        int[][] balls = {{0, 0, 0, 4}, {-3, -1, 0, 3}, {3, -1, 0, 3}, {0, -1, -3, 3}, {0, -1, 3, 3}};
        for (int[] bl : balls)
            for (int x = -bl[3]; x <= bl[3]; x++)
                for (int y = -bl[3]; y <= bl[3]; y++)
                    for (int z = -bl[3]; z <= bl[3]; z++)
                        if (x * x + y * y * 2.2 + z * z <= bl[3] * bl[3] + 0.5) sh.put(cx + bl[0] + x, cy + bl[1] + y, cz + bl[2] + z, b(Blocks.WHITE_WOOL));
    }

    // ---------- globo aerostático ----------
    private static void balloon(Shape sh, int x, int y, int z) {
        Block[] stripes = {Blocks.RED_WOOL, Blocks.WHITE_WOOL, Blocks.YELLOW_WOOL, Blocks.WHITE_WOOL};
        int rad = 5;
        for (int dx = -rad; dx <= rad; dx++)
            for (int dy = -rad - 2; dy <= rad; dy++)
                for (int dz = -rad; dz <= rad; dz++) {
                    double yy = dy < 0 ? dy / 1.4 : dy;
                    double d = Math.sqrt(dx * dx + yy * yy + dz * dz);
                    if (d > rad + 0.3 || d < rad - 0.8) continue;
                    int seg = Math.floorMod((int) Math.floor((Math.atan2(dz, dx) + Math.PI) / (Math.PI / 4)), 4);
                    sh.put(x + dx, y + dy, z + dz, b(stripes[seg]));
                }
        for (int[] c : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}})
            for (int dy = -10; dy <= -8; dy++) sh.put(x + c[0], y + dy, z + c[1], b(Blocks.OAK_FENCE));
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                sh.put(x + dx, y - 12, z + dz, b(Blocks.SPRUCE_PLANKS));
                if (dx != 0 || dz != 0) sh.put(x + dx, y - 11, z + dz, b(Blocks.SPRUCE_TRAPDOOR));
            }
        sh.put(x, y - 11, z, b(Blocks.CAMPFIRE));
    }

    // ---------- planeta con anillo ----------
    private static void planet(Shape sh, Random r, int x, int y, int z) {
        Block body = r.nextBoolean() ? Blocks.ORANGE_TERRACOTTA : Blocks.LIGHT_BLUE_TERRACOTTA, band = r.nextBoolean() ? Blocks.WHITE_TERRACOTTA : Blocks.YELLOW_TERRACOTTA;
        int rad = 5;
        for (int dx = -rad; dx <= rad; dx++)
            for (int dy = -rad; dy <= rad; dy++)
                for (int dz = -rad; dz <= rad; dz++)
                    if (dx * dx + dy * dy + dz * dz <= rad * rad + 0.5) sh.put(x + dx, y + dy, z + dz, b(Math.floorMod(dy, 3) == 0 ? band : body));
        for (int dx = -10; dx <= 10; dx++)
            for (int dz = -10; dz <= 10; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d >= 7 && d <= 9.5) sh.put(x + dx, y, z + dz, b(d < 8.3 ? Blocks.WHITE_STAINED_GLASS : Blocks.LIGHT_GRAY_STAINED_GLASS));
            }
    }

    // ---------- isla con cerezo ----------
    private static void cherryIsland(Shape sh, int x0, int y0, int z0) {
        int rad = 5;
        for (int x = -rad; x <= rad; x++)
            for (int z = -rad; z <= rad; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > rad + 0.3) continue;
                int depth = (int) ((rad - d) * 0.8) + 1;
                for (int y = 0; y < depth; y++) sh.put(x0 + x, y0 - y, z0 + z, b(y == 0 ? Blocks.GRASS_BLOCK : y < 2 ? Blocks.DIRT : Blocks.STONE));
            }
        for (int y = 1; y <= 4; y++) sh.put(x0, y0 + y, z0, b(Blocks.CHERRY_LOG));
        BlockState lv = Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++)
                for (int y = 4; y <= 7; y++) {
                    double d = Math.sqrt(x * x + z * z + (y - 5.5) * (y - 5.5) * 1.6);
                    if (d <= 3.2 && !(x == 0 && z == 0 && y <= 4)) sh.put(x0 + x, y0 + y, z0 + z, lv);
                }
        sh.put(x0 + 3, y0 + 1, z0, b(Blocks.PINK_PETALS));
        sh.put(x0 - 3, y0 + 1, z0, b(Blocks.PINK_PETALS));
    }

    /** Torre-faro en el centro de la espiral (cuarzo con anillos de luz y una corona de glowstone). */
    static void lighthouse(LuckyRace.Ops ops, int x0, int y0, int z0, int h) {
        for (int y = 0; y <= h; y++)
            for (int x = -4; x <= 4; x++)
                for (int z = -4; z <= 4; z++) {
                    double d = Math.sqrt(x * x + z * z);
                    if (d > 4.4) continue;
                    BlockState s = y % 6 == 0 && d > 3.3 ? b(Blocks.SEA_LANTERN) : d > 3.3 ? b(y % 6 == 3 ? Blocks.YELLOW_CONCRETE : Blocks.QUARTZ_BLOCK)
                            : y == h ? b(Blocks.GLOWSTONE) : null;
                    if (s != null) ops.set(x0 + x, y0 + y, z0 + z, s);
                }
        ops.set(x0, y0 + h + 1, z0, JustALuckyBlock.LUCKY_BLOCK.get().defaultBlockState());
    }

    /** Luces flotando por todo el cielo: faroles sobre vallas, glowstone, linternas de mar, faroles colgando de losas. */
    private static void lights(LuckyRace.Ops ops, Random r, double[] px, double[] pz, double[] hd, double[] base, int m, double ds,
                               double half, List<Long2IntOpenHashMap> lanes, double end) {
        for (double s = 40; s < end; s += 5 + r.nextInt(7)) {
            int i = Math.min(m - 1, (int) Math.round(s / ds));
            double nx = -Math.sin(hd[i]), nz = Math.cos(hd[i]);
            double lat = r.nextFloat() < 0.25 ? (r.nextDouble() * 2 - 1) * half : (r.nextBoolean() ? 1 : -1) * (half + 4 + r.nextInt(45));
            double y = r.nextFloat() < 0.25 ? base[i] + 30 + r.nextInt(25) : base[i] - 8 + r.nextInt(26);
            int x = Mth.floor(px[i] + nx * lat), z = Mth.floor(pz[i] + nz * lat), yy = (int) y;
            Shape sh = new Shape();
            switch (r.nextInt(5)) {
                case 0 -> { int h = 2 + r.nextInt(3); for (int k = 0; k < h; k++) sh.put(x, yy + k, z, b(Blocks.DARK_OAK_FENCE)); sh.put(x, yy + h, z, b(Blocks.LANTERN)); }
                case 1 -> { int sz = 1 + r.nextInt(2); for (int a = 0; a < sz; a++) for (int c = 0; c < sz; c++) for (int d = 0; d < sz; d++) sh.put(x + a, yy + c, z + d, b(Blocks.GLOWSTONE)); }
                case 2 -> sh.put(x, yy, z, b(Blocks.SEA_LANTERN));
                case 3 -> { sh.put(x, yy + 1, z, b(Blocks.DARK_OAK_SLAB)); sh.put(x, yy, z, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true)); }
                default -> { sh.put(x, yy + 2, z, b(Blocks.DARK_OAK_SLAB)); sh.put(x, yy + 1, z, b(Blocks.CHAIN)); sh.put(x, yy, z, b(Blocks.CHAIN));
                    sh.put(x, yy - 1, z, Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true)); }
            }
            if (clear(sh, lanes)) for (int k = 0; k < sh.list.size(); k++) {
                long[] p = sh.list.get(k);
                ops.set((int) p[0], (int) p[1], (int) p[2], sh.st.get(k));
            }
        }
    }
}
