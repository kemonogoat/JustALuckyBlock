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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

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
                    double half, List<Long2IntOpenHashMap> lanes, double[] helixZone) {
        LongOpenHashSet used = new LongOpenHashSet();
        BOXES.clear();
        helix = helixZone;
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
            switch (r.nextInt(25)) {
                case 19 -> donut(sh, r, x, y, z);
                case 20 -> gem(sh, r, x, y, z);
                case 21 -> cubeFrame(sh, r, x, y, z);
                case 22 -> snowman(sh, x, y, z, hd[i]);
                case 23 -> castleTower(sh, x, y, z);
                case 24 -> palmIsland(sh, x, y, z);
                case 17 -> rocket(sh, x, y, z);
                case 18 -> ufo(sh, x, y, z);
                case 12 -> cottage(sh, x, y, z);
                case 13 -> giantLucky(sh, x, y, z);
                case 14 -> cake(sh, x, y, z);
                case 15 -> crystal(sh, r, x, y, z);
                case 16 -> mushroomIsland(sh, r, x, y, z);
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
            for (Long2IntOpenHashMap lane : lanes)
                for (int slot = 0; slot < 6; slot++) {   // cada pasada del carril por esa columna (la espiral pasa varias veces)
                    int y = lane.get(BlockPos.asLong((int) p[0], slot, (int) p[2]));
                    if (y == Integer.MIN_VALUE) break;
                    if (Math.abs(y - p[1]) < 10) return false;
                }
        return true;
    }

    /** Cajas de las figuras ya puestas (para dejar un margen entre ellas). */
    private static final List<int[]> BOXES = new ArrayList<>();
    private static final int MARGIN = 10;
    /** Centro (x, z) y radio de la espiral, o null. */
    private static double[] helix;

    private static boolean inHelix(long[] p) {
        return helix != null && Math.hypot(p[0] - helix[0], p[2] - helix[1]) < helix[2];
    }

    private static void place(LuckyRace.Ops ops, Shape sh, List<Long2IntOpenHashMap> lanes, LongOpenHashSet used) {
        if (sh.list.isEmpty()) return;
        int[] bx = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (long[] p : sh.list) {
            if (inHelix(p)) return;   // nada grande dentro de la espiral
            for (int a = 0; a < 3; a++) { bx[a] = (int) Math.min(bx[a], p[a]); bx[a + 3] = (int) Math.max(bx[a + 3], p[a]); }
        }
        for (int[] o : BOXES)   // separación mínima entre figuras
            if (bx[0] - MARGIN <= o[3] && bx[3] + MARGIN >= o[0] && bx[1] - MARGIN <= o[4] && bx[4] + MARGIN >= o[1]
                    && bx[2] - MARGIN <= o[5] && bx[5] + MARGIN >= o[2]) return;
        for (long[] p : sh.list) if (used.contains(BlockPos.asLong((int) p[0], 0, (int) p[2]))) return;
        if (!clear(sh, lanes)) return;
        BOXES.add(bx);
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
                    "RRRRRRRRRRRRRRRR", "RRDRRDRRRRDRRDRR", "RRRRRRRRRRRRRRRR", "WWWWWWWWWWWWWWWW", "WWKKKWKWWKWKKKWW", "WWWKWWKKWKWWKWWW",
                    "WWWKWWKWKKWWKWWW", "WWWKWWKWWKWWKWWW", "WWWWWWWWWWWWWWWW", "RRRRRRRRRRRRRRRR", "RRDRRDRRRRDRRDRR", "RRRRRRRRRRRRRRRR"},
            {   // champiñón rojo
                    ".....KKKKKK.....", "...KKRRRRRRKK...", "..KRRWWRRRRRRK..", ".KRRWWRRRWWRRRK.", ".KRRRRRRRWWRRRK.", "KRRWWRRRRRRRWWRK",
                    "KRRWWRRRRRRRWWRK", "KRRRRRRRRRRRRRRK", ".KKKKKKKKKKKKKK.", "....KWWWWWWK....", "....KWWWWWWK....", "....KWLWWWWK....",
                    "....KWWWWLWK....", ".....KKKKKK....."},
            {   // galleta
                    "...KKKKKK...", "..KBBBBBBK..", ".KBBKBBBBBK.", "KBBBBBBKBBBK", "KBKBBBBBBBBK", "KBBBBBKBBBKK", "KBBBBBBBBBBK",
                    "KBBKBBBBKBBK", ".KBBBBBBBBK.", "..KBBBKBBK..", "...KKKKKK..."},
            {   // lingote de oro
                    "....KKKKKKKK....", "...KWYYYYYYOK...", "..KWYYYYYYYYOK..", ".KYYYYYYYYYYYOK.", "KKKKKKKKKKKKKKKK", "KYYYYYYYYYYYYYOK",
                    "KOOOOOOOOOOOOOOK", "KKKKKKKKKKKKKKKK"},
            {   // ghast
                    "WWWWWWWW", "WWWWWWWW", "WKKWWKKW", "WLKWWLKW", "WWWWWWWW", "WWKKKKWW", "WWKKKKWW", "WWWWWWWW"},
            {   // calabaza tallada
                    "......gg......", ".....gg.......", "..OOOOOOOOOO..", ".OOOOOOOOOOOO.", "OOKKOOOOOOKKOO", "OOKYKOOOOKYKOO",
                    "OOOOOOOOOOOOOO", "OOKYYKKKKYYKOO", "OOOKYYYYYYKOOO", ".OOOKKKKKKOOO.", "..OOOOOOOOOO.."},
            {   // slime
                    "GGGGGGGG", "GSSSSSSG", "GKKSSKKG", "GKWSSKWG", "GSSSSSSG", "GSSSKSSG", "GSSSSSSG", "GGGGGGGG"},
            {   // sandía
                    "KKKKKKKKKKKKKKKK", "KggggggggggggggK", ".KGGGGGGGGGGGGK.", ".KWWWWWWWWWWWWK.",
                    "..KRRKRRRRKRRK..", "...KRRRRKRRRK...", "....KRRRRRRK....", ".....KKRRKK.....", ".......KK......."},
            {   // helado
                    "....KKKK....", "..KKppppKK..", ".KppWppppKK.", ".KpWppppRpK.", "KCCCCCCCCCCK", "KCWCCCCCCCCK", ".KKKKKKKKKK.",
                    "..KBYBYBYK..", "..KYBYBYBK..", "...KBYBYK...", "...KYBYBK...", "....KBYK....", "....KYBK....", ".....KK....."},
            {   // espada de oro
                    "..............KK", ".............KYK", "............KYOK", "...........KYOK.", "..........KYOK..", ".........KYOK...",
                    "........KYOK....", "..KK...KYOK.....", "..KBK.KYOK......", "...KBKYOK.......", "....KBOK........", "....KBKBK.......",
                    "...KBK.KBK......", "..KBK...KK......", ".KKK............", "KKK............."},
            {   // perla de ender
                    "...KKKKKK...", "..KcccccgK..", ".KcCCcccggK.", "KcCWCccccggK", "KcCCccccccgK", "KcccccccccgK", "KcccccccccgK",
                    "KgcccccccggK", "KggcccccgggK", ".KgggggggggK", "..KgggggggK.", "...KKKKKK..."},
    };

    private static final Map<Character, Block> PAL = Map.ofEntries(
            Map.entry('K', Blocks.BLACK_CONCRETE), Map.entry('W', Blocks.WHITE_CONCRETE), Map.entry('L', Blocks.LIGHT_GRAY_CONCRETE),
            Map.entry('G', Blocks.LIME_CONCRETE), Map.entry('g', Blocks.GREEN_CONCRETE), Map.entry('B', Blocks.BROWN_CONCRETE),
            Map.entry('R', Blocks.RED_CONCRETE), Map.entry('D', Blocks.RED_TERRACOTTA), Map.entry('C', Blocks.LIGHT_BLUE_CONCRETE),
            Map.entry('A', Blocks.CYAN_CONCRETE), Map.entry('c', Blocks.CYAN_TERRACOTTA), Map.entry('Y', Blocks.YELLOW_CONCRETE),
            Map.entry('O', Blocks.ORANGE_CONCRETE), Map.entry('P', Blocks.PURPLE_CONCRETE), Map.entry('p', Blocks.PINK_CONCRETE),
            Map.entry('S', Blocks.SLIME_BLOCK));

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

    // ---------- globo aerostático (cuerdas que sí llegan a la tela) ----------
    private static void balloon(Shape sh, int x, int y, int z) {
        Block[] stripes = {Blocks.RED_WOOL, Blocks.WHITE_WOOL, Blocks.YELLOW_WOOL, Blocks.WHITE_WOOL};
        int rad = 5;
        java.util.Set<Long> env = new java.util.HashSet<>();
        for (int dx = -rad; dx <= rad; dx++)
            for (int dy = -rad - 3; dy <= rad; dy++)
                for (int dz = -rad; dz <= rad; dz++) {
                    double yy = dy < 0 ? dy / 1.6 : dy;
                    if (Math.sqrt(dx * dx + yy * yy + dz * dz) > rad + 0.3) continue;
                    int seg = Math.floorMod((int) Math.floor((Math.atan2(dz, dx) + Math.PI) / (Math.PI / 4)), 4);
                    sh.put(x + dx, y + dy, z + dz, b(stripes[seg]));
                    env.add(BlockPos.asLong(dx, dy, dz));
                }
        int basket = -rad - 9;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                sh.put(x + dx, y + basket, z + dz, b(Blocks.SPRUCE_PLANKS));
                if (dx != 0 || dz != 0) sh.put(x + dx, y + basket + 1, z + dz, b(Blocks.SPRUCE_FENCE));
            }
        sh.put(x, y + basket + 1, z, b(Blocks.CAMPFIRE));
        for (int[] c : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}})   // cada cuerda sube hasta tocar la tela
            for (int dy = basket + 2; dy < rad && !env.contains(BlockPos.asLong(c[0], dy, c[1])); dy++) sh.put(x + c[0], y + dy, z + c[1], b(Blocks.SPRUCE_FENCE));
    }

    // ---------- cohete ----------
    private static void rocket(Shape sh, int x, int y, int z) {
        for (int dy = 0; dy <= 16; dy++) {
            double rad = dy < 12 ? 2.4 : 2.4 * (16 - dy) / 4.5;   // cuerpo y punta
            for (int dx = -3; dx <= 3; dx++)
                for (int dz = -3; dz <= 3; dz++) {
                    if (Math.sqrt(dx * dx + dz * dz) > rad + 0.2) continue;
                    Block b = dy >= 12 ? Blocks.RED_CONCRETE : (dy == 8 && (dx == 0 || dz == 0) && Math.abs(dx + dz) == 2) ? Blocks.LIGHT_BLUE_STAINED_GLASS
                            : dy == 3 || dy == 11 ? Blocks.RED_CONCRETE : Blocks.WHITE_CONCRETE;
                    sh.put(x + dx, y + dy, z + dz, b(b));
                }
        }
        for (int[] f : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})   // aletas
            for (int k = 3; k <= 4; k++)
                for (int dy = 0; dy <= 5 - k; dy++) sh.put(x + f[0] * k, y + dy, z + f[1] * k, b(Blocks.RED_CONCRETE));
        for (int dx = -1; dx <= 1; dx++)   // fuego del motor
            for (int dz = -1; dz <= 1; dz++) {
                sh.put(x + dx, y - 1, z + dz, b(Blocks.ORANGE_STAINED_GLASS));
                if (dx == 0 || dz == 0) sh.put(x + dx, y - 2, z + dz, b(Blocks.YELLOW_STAINED_GLASS));
            }
        sh.put(x, y - 3, z, b(Blocks.SHROOMLIGHT));
    }

    // ---------- ovni ----------
    private static void ufo(Shape sh, int x, int y, int z) {
        for (int dx = -7; dx <= 7; dx++)
            for (int dz = -7; dz <= 7; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d <= 7.3) sh.put(x + dx, y, z + dz, b(d > 6.3 && ((dx + dz) & 1) == 0 ? Blocks.SEA_LANTERN : Blocks.LIGHT_GRAY_CONCRETE));
                if (d <= 5.3) sh.put(x + dx, y - 1, z + dz, b(Blocks.GRAY_CONCRETE));
                if (d <= 5.3) sh.put(x + dx, y + 1, z + dz, b(Blocks.IRON_BLOCK));
                if (d <= 3.3) sh.put(x + dx, y - 2, z + dz, b(d < 1.5 ? Blocks.GLOWSTONE : Blocks.GRAY_CONCRETE));
            }
        for (int dx = -3; dx <= 3; dx++)   // cúpula de cristal
            for (int dz = -3; dz <= 3; dz++)
                for (int dy = 2; dy <= 4; dy++)
                    if (Math.sqrt(dx * dx + dz * dz + (dy - 1.5) * (dy - 1.5) * 1.8) <= 3.4) sh.put(x + dx, y + dy, z + dz, b(Blocks.LIME_STAINED_GLASS));
        for (int dy = 3; dy <= 9; dy++)   // rayo abductor
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++)
                    if (Math.abs(dx) + Math.abs(dz) <= (dy > 6 ? 2 : 1)) sh.put(x + dx, y - dy, z + dz, b(Blocks.LIME_STAINED_GLASS));
        sh.put(x, y - 10, z, b(Blocks.WHITE_WOOL));   // la vaca de siempre… en versión bloque
    }

    // ---------- casita flotante ----------
    private static void cottage(Shape sh, int x, int y, int z) {
        for (int dx = -5; dx <= 5; dx++)
            for (int dz = -5; dz <= 5; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > 5.3) continue;
                int depth = (int) ((5.3 - d) * 0.8) + 1;
                for (int dy = 0; dy < depth; dy++) sh.put(x + dx, y - dy, z + dz, b(dy == 0 ? Blocks.GRASS_BLOCK : dy < 2 ? Blocks.DIRT : Blocks.STONE));
            }
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++)
                for (int dy = 1; dy <= 3; dy++) {
                    boolean wall = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                    if (!wall) continue;
                    boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
                    BlockState s = corner ? b(Blocks.OAK_LOG) : dy == 2 && (dx == 0 || dz == 0) ? b(Blocks.GLASS_PANE) : b(Blocks.OAK_PLANKS);
                    if (dz == 2 && dx == 0 && dy < 3) s = b(Blocks.AIR);
                    if (!s.isAir()) sh.put(x + dx, y + dy, z + dz, s);
                }
        for (int k = 0; k <= 3; k++)   // tejado a dos aguas
            for (int dz = -3; dz <= 3; dz++) {
                sh.put(x - 3 + k, y + 4 + k, z + dz, b(Blocks.SPRUCE_PLANKS));
                sh.put(x + 3 - k, y + 4 + k, z + dz, b(Blocks.SPRUCE_PLANKS));
            }
        sh.put(x + 1, y + 4, z - 1, b(Blocks.BRICKS));
        sh.put(x + 1, y + 5, z - 1, b(Blocks.BRICKS));
        sh.put(x + 1, y + 6, z - 1, b(Blocks.CAMPFIRE));
        sh.put(x + 3, y + 1, z + 3, b(Blocks.LANTERN));
        sh.put(x - 3, y + 1, z + 3, b(Blocks.POPPY));
    }

    // ---------- lucky block gigante ----------
    private static void giantLucky(Shape sh, int x, int y, int z) {
        String[] face = {"OOOOOOO", "OYWWWYO", "OYYYWYO", "OYYWWYO", "OYYWYYO", "OYYYYYO", "OOOWOOO"};
        for (int dx = 0; dx < 7; dx++)
            for (int dy = 0; dy < 7; dy++)
                for (int dz = 0; dz < 7; dz++) {
                    boolean shell = dx == 0 || dx == 6 || dy == 0 || dy == 6 || dz == 0 || dz == 6;
                    if (!shell) continue;
                    char c;
                    if (dz == 0 || dz == 6) c = face[6 - dy].charAt(dz == 0 ? dx : 6 - dx);
                    else if (dx == 0 || dx == 6) c = face[6 - dy].charAt(dx == 0 ? 6 - dz : dz);
                    else c = 'O';
                    sh.put(x + dx - 3, y + dy, z + dz - 3, b(PAL.get(c)));
                }
    }

    // ---------- pastel ----------
    private static void cake(Shape sh, int x, int y, int z) {
        for (int dx = -4; dx <= 4; dx++)
            for (int dz = -4; dz <= 4; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > 4.3) continue;
                for (int dy = 0; dy <= 3; dy++) sh.put(x + dx, y + dy, z + dz, b(dy == 3 ? Blocks.WHITE_CONCRETE : dy == 1 ? Blocks.PINK_CONCRETE : Blocks.BROWN_TERRACOTTA));
                if (d > 3.3) sh.put(x + dx, y + 2, z + dz, b(Blocks.WHITE_CONCRETE));   // glaseado que cae
            }
        for (int[] c : new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {0, 0}}) {
            sh.put(x + c[0], y + 4, z + c[1], b(Blocks.RED_CONCRETE));   // cerezas
            if (c[0] == 0 && c[1] == 0) sh.put(x, y + 5, z, b(Blocks.CANDLE).setValue(net.minecraft.world.level.block.CandleBlock.LIT, true));
        }
    }

    // ---------- cristal de amatista ----------
    private static void crystal(Shape sh, java.util.Random r, int x, int y, int z) {
        for (int dx = -3; dx <= 3; dx++)
            for (int dy = -3; dy <= 3; dy++)
                for (int dz = -3; dz <= 3; dz++)
                    if (dx * dx + dy * dy * 1.5 + dz * dz <= 9.5) sh.put(x + dx, y + dy, z + dz, b(dx * dx + dy * dy + dz * dz > 5 ? Blocks.CALCITE : Blocks.AMETHYST_BLOCK));
        int[][] spikes = {{0, 1, 0, 7}, {2, 1, 1, 4}, {-2, 1, -1, 5}, {1, 1, -2, 3}, {-1, 1, 2, 4}};
        for (int[] sp : spikes)
            for (int k = 0; k < sp[3]; k++) sh.put(x + sp[0], y + 3 + k, z + sp[2], b(k == sp[3] - 1 ? Blocks.AMETHYST_CLUSTER : Blocks.AMETHYST_BLOCK));
    }

    // ---------- isla con hongo gigante ----------
    private static void mushroomIsland(Shape sh, java.util.Random r, int x0, int y0, int z0) {
        for (int x = -4; x <= 4; x++)
            for (int z = -4; z <= 4; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > 4.3) continue;
                sh.put(x0 + x, y0, z0 + z, b(Blocks.MYCELIUM));
                if (d < 3) sh.put(x0 + x, y0 - 1, z0 + z, b(Blocks.DIRT));
                if (d < 1.5) sh.put(x0 + x, y0 - 2, z0 + z, b(Blocks.STONE));
            }
        for (int y = 1; y <= 5; y++) sh.put(x0, y0 + y, z0, b(Blocks.MUSHROOM_STEM));
        Block cap = r.nextBoolean() ? Blocks.RED_MUSHROOM_BLOCK : Blocks.BROWN_MUSHROOM_BLOCK;
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++) {
                if (Math.abs(x) == 3 && Math.abs(z) == 3) continue;
                sh.put(x0 + x, y0 + 6, z0 + z, b(cap));
                if (Math.abs(x) == 3 || Math.abs(z) == 3) sh.put(x0 + x, y0 + 5, z0 + z, b(cap));
            }
    }

    // ---------- dona glaseada (toro) ----------
    private static void donut(Shape sh, Random r, int x, int y, int z) {
        double big = 6, small = 2.6;
        Block glaze = r.nextBoolean() ? Blocks.PINK_CONCRETE : Blocks.BROWN_CONCRETE;
        Block[] sprinkles = {Blocks.LIME_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.LIGHT_BLUE_CONCRETE, Blocks.WHITE_CONCRETE, Blocks.RED_CONCRETE};
        for (int dx = -9; dx <= 9; dx++)
            for (int dz = -9; dz <= 9; dz++)
                for (int dy = -3; dy <= 3; dy++) {
                    double q = Math.sqrt(dx * dx + dz * dz) - big;
                    if (q * q + dy * dy > small * small) continue;
                    Block blk = dy >= 0 ? (Math.floorMod(dx * 7 + dz * 13 + dy * 5, 11) == 0 ? sprinkles[Math.floorMod(dx + dz, sprinkles.length)] : glaze)
                            : Blocks.ORANGE_TERRACOTTA;
                    sh.put(x + dx, y + dy, z + dz, b(blk));
                }
    }

    // ---------- gema gigante (octaedro) ----------
    private static void gem(Shape sh, Random r, int x, int y, int z) {
        Block[][] kinds = {{Blocks.DIAMOND_BLOCK, Blocks.LIGHT_BLUE_STAINED_GLASS}, {Blocks.EMERALD_BLOCK, Blocks.LIME_STAINED_GLASS},
                {Blocks.AMETHYST_BLOCK, Blocks.PURPLE_STAINED_GLASS}, {Blocks.REDSTONE_BLOCK, Blocks.RED_STAINED_GLASS}};
        Block[] k = kinds[r.nextInt(kinds.length)];
        int rad = 6;
        for (int dx = -rad; dx <= rad; dx++)
            for (int dz = -rad; dz <= rad; dz++)
                for (int dy = -rad - 3; dy <= rad + 3; dy++) {
                    double d = Math.abs(dx) + Math.abs(dz) + Math.abs(dy) * (dy > 0 ? 0.7 : 0.55);
                    if (d > rad) continue;
                    sh.put(x + dx, y + dy, z + dz, b(d > rad - 1.2 ? k[1] : k[0]));
                }
        sh.put(x, y + 9, z, b(Blocks.END_ROD));
    }

    // ---------- cubo de alambre girando sobre una arista ----------
    private static void cubeFrame(Shape sh, Random r, int x, int y, int z) {
        int a = 5;
        Block blk = r.nextBoolean() ? Blocks.SEA_LANTERN : Blocks.GLOWSTONE;
        Block edge = r.nextBoolean() ? Blocks.CYAN_CONCRETE : Blocks.MAGENTA_CONCRETE;
        for (int dx = -a; dx <= a; dx++)
            for (int dy = -a; dy <= a; dy++)
                for (int dz = -a; dz <= a; dz++) {
                    int e = (Math.abs(dx) == a ? 1 : 0) + (Math.abs(dy) == a ? 1 : 0) + (Math.abs(dz) == a ? 1 : 0);
                    if (e >= 2) sh.put(x + dx, y + dy, z + dz, b(e == 3 ? blk : edge));
                }
        for (int dx = -1; dx <= 1; dx++)
            for (int dy = -1; dy <= 1; dy++)
                for (int dz = -1; dz <= 1; dz++) sh.put(x + dx, y + dy, z + dz, JustALuckyBlock.LUCKY_BLOCK.get().defaultBlockState());
    }

    // ---------- muñeco de nieve sobre una nube ----------
    private static void snowman(Shape sh, int x, int y, int z, double heading) {
        int[] f = faceAxis(heading);   // eje lateral; la cara mira de frente a quien corre (hacia atrás del rumbo)
        int fx = -f[1], fz = f[0];
        double tx = Math.cos(heading), tz = Math.sin(heading);
        if (fx * tx + fz * tz > 0) { fx = -fx; fz = -fz; }
        sh.put(x + fx * 2 + f[0], y + 13, z + fz * 2 + f[1], b(Blocks.COAL_BLOCK));
        sh.put(x + fx * 2 - f[0], y + 13, z + fz * 2 - f[1], b(Blocks.COAL_BLOCK));
        sh.put(x + fx * 3, y + 12, z + fz * 3, b(Blocks.ORANGE_CONCRETE));
        sh.put(x + fx * 3, y + 7, z + fz * 3, b(Blocks.COAL_BLOCK));   // botones (antes que las bolas: quedan en la superficie)
        sh.put(x + fx * 2, y + 5, z + fz * 2, b(Blocks.COAL_BLOCK));
        sh.put(x + fx * 2, y + 9, z + fz * 2, b(Blocks.COAL_BLOCK));
        int[][] balls = {{0, 4}, {7, 3}, {12, 2}};   // altura del centro, radio
        for (int[] bl : balls)
            for (int dx = -bl[1]; dx <= bl[1]; dx++)
                for (int dy = -bl[1]; dy <= bl[1]; dy++)
                    for (int dz = -bl[1]; dz <= bl[1]; dz++)
                        if (dx * dx + dy * dy + dz * dz <= bl[1] * bl[1] + 0.5) sh.put(x + dx, y + bl[0] + dy, z + dz, b(Blocks.SNOW_BLOCK));
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                sh.put(x + dx, y + 15, z + dz, b(Blocks.BLACK_CONCRETE));
                if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) for (int h = 16; h <= 17; h++) sh.put(x + dx, y + h, z + dz, b(h == 16 ? Blocks.RED_CONCRETE : Blocks.BLACK_CONCRETE));
            }
        for (int dx = -7; dx <= 7; dx++)
            for (int dz = -7; dz <= 7; dz++) if (dx * dx + dz * dz <= 45 && (dx * dx + dz * dz <= 20 || (dx * 3 + dz * 5 & 3) != 0)) sh.put(x + dx, y - 4, z + dz, b(Blocks.WHITE_WOOL));
    }

    // ---------- torre de castillo flotante ----------
    private static void castleTower(Shape sh, int x, int y, int z) {
        int rad = 4, h = 16;
        for (int dy = -4; dy <= h + 1; dy++)
            for (int dx = -rad - 1; dx <= rad + 1; dx++)
                for (int dz = -rad - 1; dz <= rad + 1; dz++) {
                    double d = Math.sqrt(dx * dx + dz * dz);
                    if (dy < 0) {   // base de roca colgando
                        if (d <= rad + 0.5 + dy * 0.9) sh.put(x + dx, y + dy, z + dz, b(dy == -1 ? Blocks.DIRT : Blocks.STONE));
                        continue;
                    }
                    if (dy <= h && d <= rad + 0.5 && (d > rad - 0.5 || dy == 0)) {
                        boolean window = dy % 5 == 3 && (dx == 0 || dz == 0);
                        sh.put(x + dx, y + dy, z + dz, window ? b(Blocks.YELLOW_STAINED_GLASS) : b(dy == 0 ? Blocks.POLISHED_ANDESITE : Blocks.STONE_BRICKS));
                    }
                    if (dy == h && d <= rad + 1.5 && d > rad + 0.5) sh.put(x + dx, y + dy, z + dz, b(Blocks.STONE_BRICKS));
                    if (dy == h + 1 && d <= rad + 1.5 && d > rad + 0.5 && Math.floorMod(dx + dz, 2) == 0) sh.put(x + dx, y + dy, z + dz, b(Blocks.STONE_BRICK_WALL));
                }
        for (int dy = 0; dy <= 7; dy++)   // tejado cónico
            for (int dx = -rad; dx <= rad; dx++)
                for (int dz = -rad; dz <= rad; dz++)
                    if (Math.sqrt(dx * dx + dz * dz) <= rad - dy * 0.55) sh.put(x + dx, y + h + 1 + dy, z + dz, b(dy % 2 == 0 ? Blocks.RED_TERRACOTTA : Blocks.RED_CONCRETE));
        for (int dy = 9; dy <= 11; dy++) sh.put(x, y + h + dy, z, b(Blocks.SPRUCE_FENCE));
        sh.put(x + 1, y + h + 11, z, b(Blocks.YELLOW_WOOL));
        sh.put(x + 2, y + h + 11, z, b(Blocks.YELLOW_WOOL));
        sh.put(x + 1, y + h + 10, z, b(Blocks.YELLOW_WOOL));
    }

    // ---------- isla de arena con palmera ----------
    private static void palmIsland(Shape sh, int x0, int y0, int z0) {
        int rad = 6;
        for (int x = -rad; x <= rad; x++)
            for (int z = -rad; z <= rad; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > rad + 0.3) continue;
                int depth = (int) ((rad - d) * 0.9) + 1;
                for (int y = 0; y < depth; y++) sh.put(x0 + x, y0 - y, z0 + z, b(y == 0 ? (d < 2.2 ? Blocks.GRASS_BLOCK : Blocks.SMOOTH_SANDSTONE) : y < 3 ? Blocks.SANDSTONE : Blocks.STONE));
                if (d > rad - 0.8 && Math.floorMod(x * 5 + z * 3, 4) == 0)   // pepinos de mar SIN agua (los de por defecto sueltan agua)
                    sh.put(x0 + x, y0 + 1, z0 + z, Blocks.SEA_PICKLE.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, false));
            }
        int[] lean = {0, 0, 1, 1, 1, 2, 2};
        for (int y = 1; y <= 7; y++) sh.put(x0 + lean[y - 1], y0 + y, z0, b(Blocks.JUNGLE_LOG));
        BlockState lv = Blocks.JUNGLE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        int tx = x0 + 2, ty = y0 + 8;
        sh.put(tx, ty, z0, lv);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}})
            for (int k = 1; k <= 4; k++) sh.put(tx + d[0] * k, ty - (k >= 3 ? 1 : 0) - (k == 4 ? 1 : 0), z0 + d[1] * k, lv);
        sh.put(x0 - 3, y0 + 1, z0 + 2, b(Blocks.DEAD_BUSH));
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
            if (!sh.list.isEmpty() && inHelix(sh.list.get(0))) continue;
            if (clear(sh, lanes)) for (int k = 0; k < sh.list.size(); k++) {
                long[] p = sh.list.get(k);
                ops.set((int) p[0], (int) p[1], (int) p[2], sh.st.get(k));
            }
        }
    }
}
