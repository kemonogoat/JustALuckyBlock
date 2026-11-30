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
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Sala de preparación (todas las mesas y estaciones de trabajo) y arena final: una "rebanada" perfectamente redonda
 * (radio 30, 10 de profundidad con bedrock abajo) de un bioma en miniatura elegido al azar: pradera, playa, islotes,
 * nether, end, badlands, desierto, volcán, nieve, champiñones o cerezos. Superficie casi plana y despejada.
 * La sala está cerca del lobby (pero aparte) y la arena lejos; las dos lejos del circuito.
 */
public final class LuckyArena {
    private LuckyArena() {}

    public static final BlockPos ROOM = new BlockPos(0, 100, -52), ARENA = new BlockPos(0, 100, -3200);

    private static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, Block.UPDATE_CLIENTS); }

    private static BlockState b(Block b) { return b.defaultBlockState(); }

    // =====================================================================
    // Sala de preparación: un óvalo de pizarra, cuarzo cincelado y madera, con techo de cristal en cúpula y sensores de
    // luz en modo luna. Al centro, la magnetita de aparición entre escaleras de cuarzo y una alfombra arcoíris. Alrededor:
    // encantamientos (con barriles de lapislázuli), pociones (agua infinita y barriles de verrugas), cocina (los 3 hornos y
    // barriles de carbón), mesa de crafteo, cartografía, telar, afilador, herrería, cortapiedras y 3 yunques apilados.
    // El lado este queda libre (para objetos de otros mods), con un gran ventanal al vacío.
    // =====================================================================
    static final int RA = 17, RB = 12, RH = 7;

    /** ¿Está dentro de la sala de preparación? (para protegerla) */
    public static boolean inRoom(BlockPos p) {
        return Math.abs(p.getX() - ROOM.getX()) <= RA + 3 && Math.abs(p.getZ() - ROOM.getZ()) <= RB + 3
                && p.getY() >= ROOM.getY() - 2 && p.getY() <= ROOM.getY() + RH + 9;
    }

    private static double ef(double x, double z, double a, double b) { return (x * x) / (a * a) + (z * z) / (b * b); }

    private static boolean roomIn(int x, int z) { return ef(x, z, RA - 0.5, RB - 0.5) <= 1; }

    private static boolean roomWall(int x, int z) { return !roomIn(x, z) && ef(x, z, RA + 1, RB + 1) <= 1; }

    /** Última fila de dentro (z >= 0) para esa x. */
    private static int innerZ(int x) {
        int z = 0;
        while (roomIn(x, z + 1)) z++;
        return z;
    }

    private static int roofY(int x, int z) {
        double f = ef(x, z, RA, RB);
        return ROOM.getY() + RH + 1 + (roomIn(x, z) ? (int) Math.floor(4 * Math.sqrt(Math.max(0, 1 - f))) : 0);
    }

    private static final DyeColor[] RAINBOW = {DyeColor.RED, DyeColor.ORANGE, DyeColor.YELLOW, DyeColor.LIME, DyeColor.GREEN, DyeColor.CYAN,
            DyeColor.LIGHT_BLUE, DyeColor.BLUE, DyeColor.PURPLE, DyeColor.MAGENTA, DyeColor.PINK};

    /**
     * Coloca la sala desde la plantilla data/justaluckyblock/structure/prep_room.nbt (hecha a mano, con mesas de otros mods,
     * barriles llenos, carteles...): así siempre queda como nueva y los barriles se rellenan. Los bloques de mods que no
     * estén instalados simplemente no se ponen. Si falta la plantilla, se construye por código.
     */
    public static void buildRoom(ServerLevel l) {
        var tpl = l.getStructureManager().get(JustALuckyBlock.id("prep_room"));
        if (tpl.isEmpty()) { buildRoomProcedural(l); return; }
        BlockState air = b(Blocks.AIR);
        for (int x = -RA - 3; x <= RA + 3; x++)
            for (int z = -RB - 3; z <= RB + 3; z++)
                for (int y = ROOM.getY() - 1; y <= ROOM.getY() + RH + 8; y++) {
                    BlockPos p = new BlockPos(ROOM.getX() + x, y, ROOM.getZ() + z);
                    if (!l.getBlockState(p).isAir()) {
                        net.minecraft.world.Clearable.tryClear(l.getBlockEntity(p));   // sin soltar lo que tenían dentro
                        l.setBlock(p, air, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);   // sin actualizar vecinos: nada se cae
                    }
                }
        BlockPos origin = ROOM.offset(-RA - 3, -1, -RB - 3);
        tpl.get().placeInWorld(l, origin, origin, new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings().setKnownShape(true),
                l.random, Block.UPDATE_CLIENTS);
        if (!l.getBlockState(ROOM.above()).is(Blocks.LODESTONE)) set(l, ROOM.getX(), ROOM.getY() + 1, ROOM.getZ(), b(Blocks.LODESTONE));
        carpets(l);
    }

    private static final DyeColor[] MANDALA = {DyeColor.RED, DyeColor.ORANGE, DyeColor.YELLOW, DyeColor.LIME, DyeColor.CYAN,
            DyeColor.LIGHT_BLUE, DyeColor.PURPLE, DyeColor.MAGENTA, DyeColor.PINK};

    /**
     * Alfombras de colores en el suelo, simétricas respecto al centro de la sala: anillos ovalados de colores, cortados en
     * gajos. Solo donde las 4 posiciones espejo están libres y con suelo firme debajo (nunca se quita ni tapa nada).
     */
    static void carpets(ServerLevel l) {
        int cx = ROOM.getX(), cy = ROOM.getY() + 1, cz = ROOM.getZ();
        for (int x = 0; x <= RA; x++)
            for (int z = 0; z <= RB; z++) {
                double e = Math.sqrt(ef(x, z, RA, RB));
                if (e > 0.82 || Math.hypot(x, z) < 5.5) continue;   // ni pegado a las paredes ni encima de la alfombra del centro
                int ring = (int) Math.floor(e * 11);
                int sector = (int) Math.floor(Math.atan2(z / (double) RB, x / (double) RA) / (Math.PI / 2) * 4);
                boolean ok = true;
                for (int sx = -1; sx <= 1 && ok; sx += 2)
                    for (int sz = -1; sz <= 1 && ok; sz += 2) {
                        BlockPos q = new BlockPos(cx + sx * x, cy, cz + sz * z);
                        ok = l.getBlockState(q).isAir() && l.getBlockState(q.below()).isFaceSturdy(l, q.below(), Direction.UP);
                    }
                if (!ok) continue;
                BlockState carpet = LuckyRace.block(MANDALA[Math.floorMod(ring + sector, MANDALA.length)], "carpet");
                for (int sx = -1; sx <= 1; sx += 2)
                    for (int sz = -1; sz <= 1; sz += 2) set(l, cx + sx * x, cy, cz + sz * z, carpet);
            }
    }

    static void buildRoomProcedural(ServerLevel l) {
        int cx = ROOM.getX(), cy = ROOM.getY(), cz = ROOM.getZ();
        BlockState air = b(Blocks.AIR);
        for (int x = -RA - 3; x <= RA + 3; x++)
            for (int z = -RB - 3; z <= RB + 3; z++)
                for (int y = cy - 1; y <= cy + RH + 8; y++) set(l, cx + x, y, cz + z, air);
        for (int x = -RA - 2; x <= RA + 2; x++)
            for (int z = -RB - 2; z <= RB + 2; z++) {
                boolean in = roomIn(x, z), wall = roomWall(x, z);
                if (!in && !wall) continue;
                int wx = cx + x, wz = cz + z;
                boolean east = x >= 10;
                set(l, wx, cy - 1, wz, b(Blocks.BEDROCK));
                double f = ef(x, z, RA, RB);
                BlockState floor = wall ? b(Blocks.POLISHED_DEEPSLATE)
                        : east ? (((x + z) & 1) == 0 ? b(Blocks.SMOOTH_QUARTZ) : b(Blocks.QUARTZ_BRICKS))
                        : f > 0.80 ? b(Blocks.DEEPSLATE_TILES)
                        : f > 0.40 && f < 0.47 ? (Math.floorMod(x * 31 + z * 17, 7) == 0 ? b(Blocks.SEA_LANTERN) : b(Blocks.CHISELED_QUARTZ_BLOCK))
                        : (((x >> 1) + (z >> 1)) & 1) == 0 ? b(Blocks.SPRUCE_PLANKS) : b(Blocks.DARK_OAK_PLANKS);
                set(l, wx, cy, wz, floor);
                if (wall) {
                    double ang = Math.toDegrees(Math.atan2(z / (double) RB, x / (double) RA));
                    boolean pillar = Math.floorMod((int) Math.round(ang), 24) < 4;
                    for (int y = 1; y <= RH; y++) {
                        BlockState s;
                        if (y == 1) s = b(Blocks.POLISHED_DEEPSLATE);
                        else if (y == RH) s = b(Blocks.DEEPSLATE_TILES);
                        else if (y == RH - 1) s = b(Blocks.CHISELED_QUARTZ_BLOCK);
                        else if (east) s = Math.floorMod(z, 4) == 0 && Math.abs(z) > 1 ? b(Blocks.QUARTZ_PILLAR) : b(Blocks.GLASS);   // ventanal
                        else s = pillar ? b(Blocks.QUARTZ_PILLAR) : b(Blocks.SPRUCE_PLANKS);
                        set(l, wx, cy + y, wz, s);
                    }
                    set(l, wx, cy + RH + 1, wz, b(Blocks.CHISELED_QUARTZ_BLOCK));
                    continue;
                }
                // cúpula de cristal (sin huecos entre escalones) con sensores de luz en modo luna encima
                int top = roofY(x, z), lo = top;
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) lo = Math.min(lo, roofY(x + d[0], z + d[1]) + 1);
                for (int y = Math.min(lo, top); y <= top; y++) set(l, wx, y, wz, b(Blocks.GLASS));
                if (Math.floorMod(x, 4) == 2 && Math.floorMod(z, 4) == 2)
                    set(l, wx, top + 1, wz, Blocks.DAYLIGHT_DETECTOR.defaultBlockState().setValue(BlockStateProperties.INVERTED, true));
            }

        // centro: magnetita entre escaleras de cuarzo, con alfombra arcoíris hasta un radio de 4
        set(l, cx, cy + 1, cz, b(Blocks.LODESTONE));
        for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++) {
                if (x == 0 && z == 0) continue;
                Direction d = x == 0 ? (z > 0 ? Direction.NORTH : Direction.SOUTH) : (x > 0 ? Direction.WEST : Direction.EAST);
                set(l, cx + x, cy + 1, cz + z, Blocks.QUARTZ_STAIRS.defaultBlockState().setValue(StairBlock.FACING, d));
            }
        for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++) {
                if (x == 0 && z == 0) continue;
                BlockPos p = new BlockPos(cx + x, cy + 1, cz + z);
                l.setBlock(p, Block.updateFromNeighbourShapes(l.getBlockState(p), l, p), Block.UPDATE_CLIENTS);
            }
        for (int x = -4; x <= 4; x++)
            for (int z = -4; z <= 4; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d <= 1.5 || d > 4.5) continue;
                double a = (Math.toDegrees(Math.atan2(z, x)) + 360) % 360;
                set(l, cx + x, cy + 1, cz + z, LuckyRace.block(RAINBOW[(int) (a / 360 * RAINBOW.length) % RAINBOW.length], "carpet"));
            }

        // pared norte: crafteo, cartografía, telar, afilador, 3 yunques, herrería, cortapiedras
        Object[] north = {Blocks.CRAFTING_TABLE, Blocks.CARTOGRAPHY_TABLE, "bush", Blocks.LOOM, Blocks.GRINDSTONE, "candle", Blocks.ANVIL,
                "candle", Blocks.SMITHING_TABLE, Blocks.STONECUTTER, "bush", Blocks.CRAFTING_TABLE, Blocks.CARTOGRAPHY_TABLE};
        row(l, north, -1);
        // pared sur: cocina (3 hornos y carbón) y pociones (agua infinita y verrugas del Nether)
        Object[] south = {"coal", Blocks.SMOKER, Blocks.FURNACE, Blocks.BLAST_FURNACE, "coal", "cake", "bush",
                "wart", Blocks.BREWING_STAND, "water", "water", Blocks.BREWING_STAND, "wart"};
        row(l, south, 1);
        for (int x = -9; x <= 9; x += 18)
            for (int s = -1; s <= 1; s += 2) bush(l, cx + x, cy + 1, cz + s * innerZ(x));

        // oeste: mesa de encantamientos con estanterías (abiertas hacia el centro) y barriles de lapislázuli
        int ex = cx - 12;
        set(l, ex, cy + 1, cz, b(Blocks.ENCHANTING_TABLE));
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) != 2 || (x == 2 && Math.abs(z) <= 1)) continue;
                set(l, ex + x, cy + 1, cz + z, b(Blocks.BOOKSHELF));
                set(l, ex + x, cy + 2, cz + z, b(Blocks.BOOKSHELF));
                if (Math.abs(x) == 2 && Math.abs(z) == 2) set(l, ex + x, cy + 3, cz + z, candles(DyeColor.PURPLE, 3));
            }
        for (int s = -1; s <= 1; s += 2) {
            barrel(l, ex + 2, cy + 1, cz + 3 * s, Items.LAPIS_LAZULI);
            set(l, ex + 2, cy + 2, cz + 3 * s, candles(DyeColor.BLUE, 2));
            bush(l, cx - 15, cy + 1, cz + 4 * s);
        }
        wallBanner(l, cx - 16, cy + 5, cz, Direction.EAST, DyeColor.PURPLE);
        wallBanner(l, cx - 14, cy + 5, cz - 5, Direction.EAST, DyeColor.BLUE);
        wallBanner(l, cx - 14, cy + 5, cz + 5, Direction.EAST, DyeColor.MAGENTA);

        // estandartes de colores sobre las paredes norte y sur
        int k = 0;
        for (int x = -8; x <= 8; x += 4)
            for (int s = -1; s <= 1; s += 2)
                wallBanner(l, cx + x, cy + 5, cz + s * innerZ(x), s < 0 ? Direction.SOUTH : Direction.NORTH, RAINBOW[k++ % RAINBOW.length]);

        // este: zona libre junto al ventanal, con jardineras en las esquinas
        for (int s = -1; s <= 1; s += 2) {
            int x = 11, z = s * innerZ(11);
            bush(l, cx + x, cy + 1, cz + z);
            set(l, cx + x - 1, cy + 1, cz + z, Blocks.POTTED_AZALEA.defaultBlockState());
            set(l, cx + x + 1, cy + 1, cz + z - s, candles(DyeColor.WHITE, 4));
        }

        // lámparas colgantes (cadenas desde la cúpula)
        chandelier(l, cx, cz, roofY(0, 0) - 1, cy + RH);
        for (int[] p : new int[][]{{8, 5}, {-8, 5}, {8, -5}, {-8, -5}, {0, 8}, {0, -8}}) chandelier(l, cx + p[0], cz + p[1], roofY(p[0], p[1]) - 1, cy + RH - 1);
    }

    private static void chandelier(ServerLevel l, int x, int z, int yTop, int yLamp) {
        for (int y = yLamp + 1; y <= yTop; y++) set(l, x, y, z, b(Blocks.CHAIN));
        set(l, x, yLamp, z, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
    }

    /** Estaciones a lo largo de la pared norte (side -1) o sur (side 1), de x = -6 a 6, mirando al centro. */
    private static void row(ServerLevel l, Object[] items, int side) {
        int cx = ROOM.getX(), cy = ROOM.getY(), cz = ROOM.getZ();
        Direction face = side < 0 ? Direction.SOUTH : Direction.NORTH;
        for (int i = 0; i < items.length; i++) {
            int x = i - items.length / 2, wx = cx + x, wz = cz + side * innerZ(x), y = cy + 1;
            Object it = items[i];
            if (it instanceof Block bl) {
                BlockState s = facing(bl, face);
                if (bl == Blocks.GRINDSTONE) s = s.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR);
                if (bl == Blocks.ANVIL) {   // 3 yunques uno encima de otro
                    for (int h = 0; h < 3; h++) set(l, wx, y + h, wz, facing(bl, face.getClockWise()));
                    continue;
                }
                set(l, wx, y, wz, s);
                if (bl == Blocks.CRAFTING_TABLE || bl == Blocks.CARTOGRAPHY_TABLE || bl == Blocks.SMITHING_TABLE)
                    set(l, wx, y + 1, wz, Blocks.LANTERN.defaultBlockState());
            } else switch ((String) it) {
                case "bush" -> bush(l, wx, y, wz);
                case "candle" -> {
                    set(l, wx, y, wz, b(Blocks.CHISELED_QUARTZ_BLOCK));
                    set(l, wx, y + 1, wz, candles(RAINBOW[Math.floorMod(x * 3, RAINBOW.length)], 3));
                }
                case "coal" -> { barrel(l, wx, y, wz, Items.COAL); set(l, wx, y + 1, wz, candles(DyeColor.ORANGE, 2)); }
                case "wart" -> { barrel(l, wx, y, wz, Items.NETHER_WART); set(l, wx, y + 1, wz, candles(DyeColor.RED, 2)); }
                case "cake" -> {
                    set(l, wx, y, wz, b(Blocks.SPRUCE_PLANKS));
                    set(l, wx, y + 1, wz, Blocks.CANDLE_CAKE.defaultBlockState().setValue(BlockStateProperties.LIT, true));
                }
                case "water" -> {   // 2x2 de agua a ras de suelo: fuente infinita
                    set(l, wx, y - 1, wz, b(Blocks.WATER));
                    set(l, wx, y - 1, wz - side, b(Blocks.WATER));
                }
                default -> {}
            }
        }
    }

    private static void bush(ServerLevel l, int x, int y, int z) {
        set(l, x, y, z, b(Blocks.MOSS_BLOCK));
        set(l, x, y + 1, z, Blocks.AZALEA_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
        set(l, x, y + 2, z, Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
    }

    private static BlockState candles(DyeColor c, int n) {
        return LuckyRace.block(c, "candle").setValue(BlockStateProperties.CANDLES, n).setValue(BlockStateProperties.LIT, true);
    }

    private static void barrel(ServerLevel l, int x, int y, int z, net.minecraft.world.item.Item item) {
        BlockPos p = new BlockPos(x, y, z);
        l.setBlock(p, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP), Block.UPDATE_CLIENTS);
        if (l.getBlockEntity(p) instanceof BarrelBlockEntity be)
            for (int i = 0; i < be.getContainerSize(); i++) be.setItem(i, new ItemStack(item, 64));
    }

    private static void wallBanner(ServerLevel l, int x, int y, int z, Direction d, DyeColor c) {
        set(l, x, y, z, LuckyRace.block(c, "wall_banner").setValue(BlockStateProperties.HORIZONTAL_FACING, d));
    }

    private static BlockState facing(Block b, Direction d) {
        BlockState s = b.defaultBlockState();
        if (s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) s = s.setValue(BlockStateProperties.HORIZONTAL_FACING, d);
        return s;
    }

    /** Construye la sala solo si no está (le falta la magnetita del centro): nunca se sobrescribe. */
    public static void ensureRoom(ServerLevel l) {
        if (!l.getBlockState(ROOM.above()).is(Blocks.LODESTONE)) buildRoom(l);
    }

    /** Rellena los barriles de la sala con lo que traen en la plantilla, sin tocar nada más (para cada partida). */
    public static void refillRoom(ServerLevel l) {
        var tpl = l.getStructureManager().get(JustALuckyBlock.id("prep_room"));
        if (tpl.isEmpty()) return;
        BlockPos origin = ROOM.offset(-RA - 3, -1, -RB - 3);
        var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings();
        for (var info : tpl.get().filterBlocks(origin, settings, Blocks.BARREL)) {
            if (info.nbt() == null || !(l.getBlockEntity(info.pos()) instanceof BarrelBlockEntity be)) continue;
            be.clearContent();
            be.loadWithComponents(info.nbt(), l.registryAccess());
            be.setChanged();
        }
    }

    /** Lleva al jugador a la sala de preparación (sobre la magnetita), construyéndola si hace falta. */
    public static void sendToRoom(net.minecraft.server.level.ServerPlayer p) {
        ServerLevel l = p.server.overworld();
        ensureRoom(l);
        p.teleportTo(l, ROOM.getX() + 0.5, ROOM.getY() + 2, ROOM.getZ() + 0.5, 90f, 0f);
    }

    /** Todos aparecen sobre la magnetita del centro. */
    public static List<BlockPos> roomSpots(int n) {
        List<BlockPos> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(ROOM.offset(0, 2, 0));
        return out;
    }

    // =====================================================================
    // Arena: una "rebanada" perfectamente redonda (radio 30, 10 de profundidad) de un bioma en miniatura, al azar:
    // superficie casi plana y despejada, con detalles pequeños. Los líquidos siempre quedan encerrados (nunca caen al vacío).
    // =====================================================================
    public static final int R = 40;
    static final String[] THEMES = {"meadow", "beach", "islets", "nether", "end", "badlands", "desert", "volcanic", "snow",
            "mushroom", "cherry", "jungle", "swamp", "deep_dark", "ice", "lush", "candy", "ocean", "honey",
            "farm", "crystal", "copper", "graveyard", "temple", "savanna", "cloud", "warped", "quarry"};
    private static final String[] BIOMES = {"justaluckyblock:arena", "minecraft:beach", "minecraft:warm_ocean", "minecraft:crimson_forest",
            "minecraft:the_end", "minecraft:badlands", "minecraft:desert", "minecraft:basalt_deltas", "minecraft:snowy_plains",
            "minecraft:mushroom_fields", "minecraft:cherry_grove", "minecraft:jungle", "minecraft:mangrove_swamp", "minecraft:deep_dark",
            "minecraft:ice_spikes", "minecraft:lush_caves", "justaluckyblock:arena", "minecraft:warm_ocean", "minecraft:flower_forest",
            "minecraft:plains", "minecraft:dripstone_caves", "justaluckyblock:arena", "minecraft:dark_forest", "minecraft:stony_peaks",
            "minecraft:savanna", "justaluckyblock:arena", "minecraft:warped_forest", "minecraft:stony_peaks"};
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
                for (int y = cy - 14; y <= cy + 26; y++) set(l, cx + x, y, cz + z, air);
        for (int[] row : TOP) java.util.Arrays.fill(row, NONE);
        for (boolean[] row : BLOCKED) java.util.Arrays.fill(row, false);
        double p1 = r.nextDouble() * 10, p2 = r.nextDouble() * 10, p3 = r.nextDouble() * 10, f = 0.14 + r.nextDouble() * 0.08;
        // charcos (agua o lava) bien adentro del círculo: los rodea suelo más alto, así no se derraman
        boolean water = theme == 0 || theme == 1 || theme == 6 || theme == 10 || theme == 12 || theme == 15 || theme == 17, lava = theme == 3 || theme == 7, ice = theme == 8;
        List<double[]> pools = new ArrayList<>();
        int np = water || lava || ice ? (theme == 6 ? 1 : 2 + r.nextInt(2)) : 0;
        for (int k = 0; k < np * 20 && pools.size() < np; k++) {
            double a = r.nextDouble() * Math.PI * 2, d = 9 + r.nextDouble() * (R - 15), pr = 2 + r.nextDouble() * 2.2;
            double[] pl = {Math.cos(a) * d, Math.sin(a) * d, pr};
            boolean ok = true;
            for (double[] q : pools) if (Math.hypot(q[0] - pl[0], q[1] - pl[1]) < q[2] + pr + 6) ok = false;
            if (ok) pools.add(pl);
        }
        List<double[]> hills = new ArrayList<>();
        for (int k = 0; k < 3 + r.nextInt(3); k++) {
            double a = r.nextDouble() * Math.PI * 2, d = 8 + r.nextDouble() * (R - 14);
            hills.add(new double[]{Math.cos(a) * d, Math.sin(a) * d, 4 + r.nextDouble() * 5, 1.5 + r.nextDouble() * 2});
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
                double hill = 0;   // algunas lomas suaves (desniveles para empujar y esconderse)
                for (double[] hl : hills) hill += hl[3] * Math.exp(-((x - hl[0]) * (x - hl[0]) + (z - hl[1]) * (z - hl[1])) / (2 * hl[2] * hl[2]));
                int h = Mth.clamp((int) Math.round(n * 1.1 + 0.6 + hill), 0, 5);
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
        features(l, theme, r);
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
            case 11 -> surf ? b(hs < 250 ? Blocks.PODZOL : hs < 380 ? Blocks.MOSS_BLOCK : Blocks.GRASS_BLOCK) : depth < 3 ? b(Blocks.DIRT) : b(Blocks.STONE);   // selva
            case 12 -> surf ? b(hsh(x / 3, z / 3, 8) < 450 ? Blocks.MUD : Blocks.GRASS_BLOCK) : depth < 3 ? b(Blocks.MUD) : b(Blocks.CLAY);   // pantano
            case 13 -> surf ? b(hsh(x / 3, z / 3, 9) < 600 ? Blocks.SCULK : hs < 100 ? Blocks.REINFORCED_DEEPSLATE : Blocks.DEEPSLATE_TILES)
                    : depth < 3 ? b(Blocks.DEEPSLATE) : b(Blocks.SCULK);   // abismo
            case 14 -> surf ? b(hsh(x / 4, z / 4, 10) < 400 ? Blocks.BLUE_ICE : Blocks.PACKED_ICE) : depth < 3 ? b(Blocks.PACKED_ICE) : b(Blocks.SNOW_BLOCK);   // hielo (resbala)
            case 15 -> surf ? b(hsh(x / 3, z / 3, 11) < 700 ? Blocks.MOSS_BLOCK : Blocks.CLAY) : depth < 3 ? b(Blocks.ROOTED_DIRT) : b(Blocks.STONE);   // cueva frondosa
            case 16 -> {   // golosinas: cuadros de colores
                Block[] c = {Blocks.PINK_CONCRETE, Blocks.WHITE_CONCRETE, Blocks.LIME_CONCRETE, Blocks.LIGHT_BLUE_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.MAGENTA_CONCRETE};
                yield surf ? b(c[Math.floorMod(Math.floorDiv(x, 3) + Math.floorDiv(z, 3), c.length)]) : depth < 3 ? b(Blocks.PINK_TERRACOTTA) : b(Blocks.WHITE_TERRACOTTA);
            }
            case 17 -> surf ? b(hs < 70 ? Blocks.SEA_LANTERN : hsh(x / 3, z / 3, 12) < 500 ? Blocks.PRISMARINE_BRICKS : Blocks.DARK_PRISMARINE)
                    : b(Blocks.PRISMARINE);   // templo del océano
            case 18 -> surf ? b(hsh(x / 3, z / 3, 13) < 250 ? Blocks.HONEYCOMB_BLOCK : hs < 120 ? Blocks.HONEY_BLOCK : Blocks.GRASS_BLOCK)
                    : depth < 3 ? b(Blocks.DIRT) : b(Blocks.STONE);   // panal
            case 19 -> surf ? b(hsh(x / 4, z / 4, 14) < 350 ? Blocks.COARSE_DIRT
                    : hs < 60 ? Blocks.HAY_BLOCK : Blocks.GRASS_BLOCK) : depth < 3 ? b(Blocks.DIRT) : b(Blocks.STONE);   // granja
            case 20 -> surf ? b(hs < 140 ? Blocks.AMETHYST_BLOCK : hsh(x / 3, z / 3, 15) < 450 ? Blocks.CALCITE : Blocks.SMOOTH_BASALT)
                    : depth < 3 ? b(Blocks.CALCITE) : b(Blocks.TUFF);   // cristal
            case 21 -> {   // cobre: se va oxidando con el tiempo
                Block[] c = {Blocks.COPPER_BLOCK, Blocks.CUT_COPPER, Blocks.EXPOSED_COPPER, Blocks.EXPOSED_CUT_COPPER, Blocks.WEATHERED_COPPER, Blocks.OXIDIZED_COPPER};
                yield surf ? b(c[Math.floorMod(Math.floorDiv(x, 4) * 3 + Math.floorDiv(z, 4), c.length)]) : depth < 3 ? b(Blocks.COPPER_BLOCK) : b(Blocks.STONE);
            }
            case 22 -> surf ? b(hsh(x / 3, z / 3, 16) < 400 ? Blocks.PODZOL : hs < 200 ? Blocks.SOUL_SOIL : Blocks.COARSE_DIRT)
                    : depth < 3 ? b(Blocks.DIRT) : b(Blocks.STONE);   // cementerio
            case 23 -> surf ? b(hs < 80 ? Blocks.CHISELED_STONE_BRICKS : hs < 300 ? Blocks.CRACKED_STONE_BRICKS : hsh(x / 3, z / 3, 17) < 400 ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS)
                    : b(Blocks.STONE_BRICKS);   // templo
            case 24 -> surf ? b(hsh(x / 3, z / 3, 18) < 400 ? Blocks.COARSE_DIRT : Blocks.GRASS_BLOCK) : depth < 3 ? b(Blocks.DIRT) : b(Blocks.STONE);   // sabana
            case 25 -> surf ? b(hs < 500 ? Blocks.WHITE_WOOL : hs < 800 ? Blocks.SNOW_BLOCK : Blocks.WHITE_CONCRETE_POWDER) : b(Blocks.WHITE_WOOL);   // nubes
            case 26 -> surf ? b(hsh(x / 3, z / 3, 19) < 650 ? Blocks.WARPED_NYLIUM : Blocks.NETHERRACK) : depth < 3 ? b(Blocks.NETHERRACK) : b(Blocks.BLACKSTONE);   // bosque distorsionado
            case 27 -> {   // cantera: piedras de colores con alguna mena
                Block[] st = {Blocks.STONE, Blocks.ANDESITE, Blocks.DIORITE, Blocks.GRANITE, Blocks.TUFF, Blocks.CALCITE};
                yield surf && hs < 25 ? b(hs % 3 == 0 ? Blocks.IRON_ORE : hs % 3 == 1 ? Blocks.COAL_ORE : Blocks.COPPER_ORE)
                        : b(st[hsh(x / 4, z / 4, 20) % st.length]);
            }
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
            case 11 -> {   // selva
                if (hs < 120) set(l, wx, y, wz, b(Blocks.FERN));
                else if (hs < 150) set(l, wx, y, wz, leaves(Blocks.JUNGLE_LEAVES));
                else if (hs < 156) set(l, wx, y, wz, b(Blocks.MELON));
                else if (hs < 160) set(l, wx, y, wz, b(Blocks.BAMBOO));
            }
            case 12 -> {   // pantano
                if (hs < 60) set(l, wx, y, wz, b(Blocks.BLUE_ORCHID));
                else if (hs < 90) set(l, wx, y, wz, b(Blocks.SHORT_GRASS));
                else if (hs < 96) set(l, wx, y, wz, b(Blocks.MANGROVE_ROOTS));
            }
            case 13 -> {   // abismo
                if (hs < 12) set(l, wx, y, wz, b(Blocks.SCULK_SENSOR));
                else if (hs < 16) set(l, wx, y, wz, b(Blocks.SCULK_SHRIEKER));
                else if (hs < 30) set(l, wx, y, wz, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.LIT, true).setValue(BlockStateProperties.CANDLES, 1 + hs % 4));
            }
            case 14 -> { if (hs < 120) set(l, wx, y, wz, b(Blocks.SNOW)); else if (hs < 126) set(l, wx, y, wz, b(Blocks.PACKED_ICE)); }   // hielo
            case 15 -> {   // cueva frondosa
                if (hs < 220) set(l, wx, y, wz, b(Blocks.MOSS_CARPET));
                else if (hs < 245) set(l, wx, y, wz, b(hs % 2 == 0 ? Blocks.AZALEA : Blocks.FLOWERING_AZALEA));
                else if (hs < 255) set(l, wx, y, wz, b(Blocks.SMALL_DRIPLEAF));
            }
            case 16 -> {   // golosinas
                if (hs < 10) set(l, wx, y, wz, b(Blocks.CAKE));
                else if (hs < 22) set(l, wx, y, wz, Blocks.PINK_CANDLE.defaultBlockState().setValue(BlockStateProperties.LIT, true).setValue(BlockStateProperties.CANDLES, 1 + hs % 4));
            }
            case 17 -> {   // océano
                if (hs < 20) set(l, wx, y, wz, Blocks.SEA_PICKLE.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, false));
                else if (hs < 26) set(l, wx, y, wz, b(Blocks.PRISMARINE_WALL));
            }
            case 18 -> {   // panal
                if (hs < 140) set(l, wx, y, wz, b(hs % 3 == 0 ? Blocks.ALLIUM : hs % 3 == 1 ? Blocks.OXEYE_DAISY : Blocks.CORNFLOWER));
                else if (hs < 146) set(l, wx, y, wz, b(Blocks.BEEHIVE));
            }
            case 19 -> {   // granja
                if (hs < 25) set(l, wx, y, wz, b(hs % 2 == 0 ? Blocks.PUMPKIN : Blocks.MELON));
                else if (hs < 35) set(l, wx, y, wz, b(Blocks.HAY_BLOCK));
                else if (hs < 120) set(l, wx, y, wz, b(Blocks.SHORT_GRASS));
                else if (hs < 128) set(l, wx, y, wz, b(Blocks.COMPOSTER));
            }
            case 20 -> {   // cristal
                if (hs < 30) set(l, wx, y, wz, b(hs % 3 == 0 ? Blocks.AMETHYST_CLUSTER : hs % 3 == 1 ? Blocks.LARGE_AMETHYST_BUD : Blocks.MEDIUM_AMETHYST_BUD));
                else if (hs < 36) set(l, wx, y, wz, b(Blocks.POINTED_DRIPSTONE));
            }
            case 21 -> {   // cobre
                if (hs < 12) set(l, wx, y, wz, b(Blocks.LIGHTNING_ROD));
                else if (hs < 20) set(l, wx, y, wz, b(Blocks.CUT_COPPER_SLAB));
            }
            case 22 -> {   // cementerio: lápidas, calabazas encendidas y algún hueso
                if (hs < 14 && isolated(x, z)) { set(l, wx, y, wz, b(Blocks.COBBLESTONE_WALL)); if (hs % 2 == 0) set(l, wx, y + 1, wz, b(Blocks.STONE_BRICK_SLAB)); }
                else if (hs < 20) set(l, wx, y, wz, b(Blocks.JACK_O_LANTERN));
                else if (hs < 28) set(l, wx, y, wz, b(Blocks.DEAD_BUSH));
                else if (hs < 32) set(l, wx, y, wz, b(Blocks.SKELETON_SKULL));
            }
            case 23 -> {   // templo
                if (hs < 8) { set(l, wx, y, wz, b(Blocks.STONE_BRICK_WALL)); set(l, wx, y + 1, wz, b(Blocks.TORCH)); }
                else if (hs < 18) set(l, wx, y, wz, b(Blocks.MOSSY_STONE_BRICK_SLAB));
                else if (hs < 40) set(l, wx, y, wz, b(Blocks.MOSS_CARPET));
            }
            case 24 -> { if (hs < 160) set(l, wx, y, wz, b(Blocks.SHORT_GRASS)); else if (hs < 175) set(l, wx, y, wz, b(Blocks.FERN)); }
            case 25 -> { if (hs < 30) set(l, wx, y, wz, b(Blocks.WHITE_CARPET)); else if (hs < 36) set(l, wx, y, wz, b(Blocks.SNOW)); }
            case 26 -> {
                BlockState below = l.getBlockState(new BlockPos(wx, y - 1, wz));
                if (below.is(Blocks.WARPED_NYLIUM) && hs < 200) set(l, wx, y, wz, b(hs < 25 ? Blocks.WARPED_FUNGUS : hs < 60 ? Blocks.NETHER_SPROUTS : Blocks.WARPED_ROOTS));
            }
            case 27 -> { if (hs < 20) set(l, wx, y, wz, b(Blocks.COBBLESTONE_SLAB)); else if (hs < 26) set(l, wx, y, wz, b(Blocks.POINTED_DRIPSTONE)); }
            default -> {}
        }
    }

    /** Unas pocas cosas grandes para que no sea todo plano: árboles, picos de hielo, rocas altas, setas gigantes… */
    private static void features(ServerLevel l, int theme, java.util.Random r) {
        int cx = ARENA.getX(), cz = ARENA.getZ();
        List<int[]> used = new ArrayList<>();
        int n = 6 + r.nextInt(5);
        for (int k = 0; k < n * 15 && used.size() < n; k++) {
            double a = r.nextDouble() * Math.PI * 2, d = 6 + r.nextDouble() * (R - 11);
            int x = (int) Math.round(Math.cos(a) * d), z = (int) Math.round(Math.sin(a) * d);
            int y = groundY(x, z);
            if (y < 0) continue;
            boolean ok = true;
            for (int[] u : used) if ((u[0] - x) * (u[0] - x) + (u[1] - z) * (u[1] - z) < 64) ok = false;
            if (!ok) continue;
            used.add(new int[]{x, z});
            int wx = cx + x, wz = cz + z, wy = y + 1;
            switch (theme) {
                case 0, 19 -> tree(l, wx, wy, wz, Blocks.OAK_LOG, Blocks.OAK_LEAVES, 4 + r.nextInt(3), r);
                case 10 -> cherryTree(l, wx, wy, wz);
                case 11 -> tree(l, wx, wy, wz, Blocks.JUNGLE_LOG, Blocks.JUNGLE_LEAVES, 6 + r.nextInt(4), r);
                case 12 -> tree(l, wx, wy, wz, Blocks.MANGROVE_LOG, Blocks.MANGROVE_LEAVES, 5 + r.nextInt(3), r);
                case 15 -> tree(l, wx, wy, wz, Blocks.OAK_LOG, r.nextBoolean() ? Blocks.AZALEA_LEAVES : Blocks.FLOWERING_AZALEA_LEAVES, 4 + r.nextInt(2), r);
                case 18 -> { tree(l, wx, wy, wz, Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 5 + r.nextInt(2), r); set(l, wx + 1, wy + 3, wz, b(Blocks.BEE_NEST)); }
                case 22 -> tree(l, wx, wy, wz, Blocks.DARK_OAK_LOG, null, 4 + r.nextInt(3), r);   // árbol muerto
                case 24 -> tree(l, wx, wy, wz, Blocks.ACACIA_LOG, Blocks.ACACIA_LEAVES, 5 + r.nextInt(2), r);
                case 26 -> { set(l, wx, wy - 1, wz, b(Blocks.WARPED_NYLIUM)); tree(l, wx, wy, wz, Blocks.WARPED_STEM, Blocks.WARPED_WART_BLOCK, 5 + r.nextInt(3), r); }
                case 9 -> bigMushroom(l, wx, wy, wz, r);
                case 8, 14 -> spike(l, wx, wy, wz, new Block[]{Blocks.PACKED_ICE, Blocks.PACKED_ICE, Blocks.BLUE_ICE}, 6 + r.nextInt(8), 1.6 + r.nextDouble(), r);
                case 3 -> spike(l, wx, wy, wz, new Block[]{Blocks.BLACKSTONE, Blocks.BASALT, Blocks.NETHERRACK, Blocks.GLOWSTONE}, 5 + r.nextInt(6), 1.4 + r.nextDouble(), r);
                case 4 -> spike(l, wx, wy, wz, new Block[]{Blocks.OBSIDIAN, Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN}, 7 + r.nextInt(7), 1.2, r);
                case 5 -> spike(l, wx, wy, wz, new Block[]{Blocks.TERRACOTTA, Blocks.ORANGE_TERRACOTTA, Blocks.RED_TERRACOTTA, Blocks.YELLOW_TERRACOTTA}, 5 + r.nextInt(6), 1.8 + r.nextDouble(), r);
                case 6 -> spike(l, wx, wy, wz, new Block[]{Blocks.SANDSTONE, Blocks.SMOOTH_SANDSTONE, Blocks.CUT_SANDSTONE}, 4 + r.nextInt(5), 1.5 + r.nextDouble(), r);
                case 7 -> spike(l, wx, wy, wz, new Block[]{Blocks.BASALT, Blocks.POLISHED_BASALT, Blocks.BLACKSTONE, Blocks.MAGMA_BLOCK}, 5 + r.nextInt(7), 1.5 + r.nextDouble(), r);
                case 13 -> spike(l, wx, wy, wz, new Block[]{Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE, Blocks.SCULK}, 5 + r.nextInt(5), 1.5, r);
                case 16 -> spike(l, wx, wy, wz, new Block[]{Blocks.PINK_CONCRETE, Blocks.WHITE_CONCRETE, Blocks.LIME_CONCRETE, Blocks.LIGHT_BLUE_CONCRETE}, 4 + r.nextInt(5), 1.2, r);
                case 17 -> spike(l, wx, wy, wz, new Block[]{Blocks.PRISMARINE, Blocks.PRISMARINE_BRICKS, Blocks.SEA_LANTERN}, 5 + r.nextInt(5), 1.3, r);
                case 20 -> spike(l, wx, wy, wz, new Block[]{Blocks.AMETHYST_BLOCK, Blocks.BUDDING_AMETHYST, Blocks.CALCITE}, 4 + r.nextInt(6), 1.2, r);
                case 21 -> spike(l, wx, wy, wz, new Block[]{Blocks.COPPER_BLOCK, Blocks.EXPOSED_COPPER, Blocks.OXIDIZED_COPPER}, 4 + r.nextInt(5), 1.3, r);
                case 23 -> spike(l, wx, wy, wz, new Block[]{Blocks.STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS}, 4 + r.nextInt(5), 1.0, r);
                case 25 -> spike(l, wx, wy, wz, new Block[]{Blocks.WHITE_WOOL, Blocks.SNOW_BLOCK, Blocks.WHITE_WOOL}, 2 + r.nextInt(3), 2.4, r);
                case 27 -> spike(l, wx, wy, wz, new Block[]{Blocks.STONE, Blocks.ANDESITE, Blocks.DIORITE, Blocks.GRANITE, Blocks.IRON_ORE, Blocks.COAL_ORE}, 5 + r.nextInt(6), 1.6, r);
                default -> spike(l, wx, wy, wz, new Block[]{Blocks.STONE, Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.ANDESITE}, 4 + r.nextInt(5), 1.5 + r.nextDouble(), r);
            }
            for (int dx = -2; dx <= 2; dx++)   // las salidas de los jugadores no caen encima
                for (int dz = -2; dz <= 2; dz++)
                    if (Math.abs(x + dx) <= R && Math.abs(z + dz) <= R) BLOCKED[x + dx + R][z + dz + R] = true;
        }
    }

    private static void tree(ServerLevel l, int x, int y, int z, Block log, Block leaves, int h, java.util.Random r) {
        for (int t = 0; t < h; t++) set(l, x, y + t, z, b(log));
        if (leaves == null) {   // árbol muerto: un par de ramas
            set(l, x + 1, y + h - 2, z, b(log).trySetValue(BlockStateProperties.AXIS, Direction.Axis.X));
            set(l, x, y + h - 3, z - 1, b(log).trySetValue(BlockStateProperties.AXIS, Direction.Axis.Z));
            return;
        }
        BlockState lv = leaves.defaultBlockState().hasProperty(LeavesBlock.PERSISTENT) ? leaves(leaves) : b(leaves);
        int top = y + h;
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++)
                for (int dy = -2; dy <= 1; dy++) {
                    int rr = dy == 1 ? 1 : 2;
                    if (Math.abs(dx) > rr || Math.abs(dz) > rr || (Math.abs(dx) == 2 && Math.abs(dz) == 2 && r.nextBoolean())) continue;
                    BlockPos p = new BlockPos(x + dx, top + dy, z + dz);
                    if (l.getBlockState(p).isAir()) l.setBlock(p, lv, Block.UPDATE_CLIENTS);
                }
    }

    /** Pico o roca alta: un cono irregular. */
    private static void spike(ServerLevel l, int x, int y, int z, Block[] mats, int h, double rad, java.util.Random r) {
        for (int t = 0; t < h; t++) {
            double rr = rad * (1 - (double) t / (h + 1)) + 0.3;
            int ir = (int) Math.ceil(rr);
            for (int dx = -ir; dx <= ir; dx++)
                for (int dz = -ir; dz <= ir; dz++)
                    if (dx * dx + dz * dz <= rr * rr + r.nextDouble() * 0.6) set(l, x + dx, y + t, z + dz, b(mats[r.nextInt(mats.length)]));
        }
    }

    private static void bigMushroom(ServerLevel l, int x, int y, int z, java.util.Random r) {
        int h = 4 + r.nextInt(3);
        for (int t = 0; t < h; t++) set(l, x, y + t, z, b(Blocks.MUSHROOM_STEM));
        Block cap = r.nextBoolean() ? Blocks.RED_MUSHROOM_BLOCK : Blocks.BROWN_MUSHROOM_BLOCK;
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++)
                if (Math.abs(dx) + Math.abs(dz) <= 3) set(l, x + dx, y + h, z + dz, b(cap));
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
            for (int rr = 22; rr <= R - 3 && best == null; rr++)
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
