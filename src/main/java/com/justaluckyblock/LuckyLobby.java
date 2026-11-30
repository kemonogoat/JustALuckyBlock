package com.justaluckyblock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;

/**
 * Lobby cerrado tipo palacio/biblioteca en (0, 100, 0), separado de los carriles y protegido (no se puede romper):
 * - Planta baja de cuarzo con fuente y lucky block decorativo en el centro, bancos y alfombra.
 * - Segundo piso de madera con balcón y barandilla, como una biblioteca: estanterías solo en los lados norte y sur.
 * - Cúpula de cristal encima, lámparas y faroles colgantes.
 * - Muro oeste: 8 botones (de izquierda a derecha 1 a 8 jugadores) que generan el circuito.
 * - Muro este, en simetría: INICIAR (con el circuito al 100 %) y RE-GENERAR (otro circuito con los mismos jugadores).
 * Los bloques de comandos quedan escondidos detrás del muro; el botón activa el muro, que activa el bloque de detrás.
 */
public final class LuckyLobby {
    private LuckyLobby() {}

    static final int R = 12, H1 = 7, H2 = 6, Y = LuckyRace.Y;
    static final int TOP = Y + H1 + H2;   // base de la cúpula

    /** Encima del bloque de magnetita del lobby, mirando hacia la fuente. */
    public static final BlockPos SPAWN = new BlockPos(-6, Y + 2, 0);
    public static final float SPAWN_YAW = -90f;

    /** Lleva al jugador al punto de aparición del lobby (de pie sobre la magnetita). */
    public static void toSpawn(net.minecraft.server.level.ServerPlayer p) {
        p.teleportTo(p.server.overworld(), SPAWN.getX() + 0.5, SPAWN.getY(), SPAWN.getZ() + 0.5, SPAWN_YAW, 0f);
    }

    /** ¿Está dentro del lobby? (para protegerlo) */
    public static boolean inside(BlockPos p) {
        return p.getX() * p.getX() + p.getZ() * p.getZ() <= (R + 3) * (R + 3) && p.getY() >= Y - 2 && p.getY() <= TOP + R + 2;
    }

    /** Coloca el lobby desde la plantilla data/justaluckyblock/structure/lobby.nbt (si falta, lo construye por código). */
    public static void build(ServerLevel l) {
        var tpl = l.getStructureManager().get(JustALuckyBlock.id("lobby"));
        if (tpl.isEmpty()) { buildProcedural(l); return; }
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int x = -22; x <= 22; x++)
            for (int z = -22; z <= 22; z++)
                for (int y = Y - 1; y <= TOP + R + 2; y++) set(l, x, y, z, air);
        BlockPos origin = new BlockPos(-16, Y - 1, -16);
        tpl.get().placeInWorld(l, origin, origin, new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings().setKnownShape(true),
                l.random, Block.UPDATE_CLIENTS);
        refreshSigns(l);
        l.getGameRules().getRule(GameRules.RULE_COMMANDBLOCKOUTPUT).set(false, l.getServer());
        l.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0, l.getServer());
        l.setDefaultSpawnPos(SPAWN, SPAWN_YAW);
    }

    private static void buildProcedural(ServerLevel l) {
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int x = -22; x <= 22; x++)           // limpia lo anterior
            for (int z = -22; z <= 22; z++)
                for (int y = Y - 1; y <= TOP + R + 2; y++) set(l, x, y, z, air);

        for (int x = -R - 2; x <= R + 2; x++)
            for (int z = -R - 2; z <= R + 2; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > R + 1.5) continue;
                boolean wall = d > R - 0.5 && d <= R + 0.5, shell = d > R + 0.5;   // shell = segunda capa (tapa los comandos)
                double ang = Math.toDegrees(Math.atan2(z, x));
                boolean pillar = Math.floorMod((int) Math.round(ang), 45) < 6;
                if (!shell) {
                    set(l, x, Y - 1, z, Blocks.BEDROCK.defaultBlockState());
                    BlockState floor = d < 3.5 ? Blocks.CHISELED_QUARTZ_BLOCK.defaultBlockState()
                            : d >= 8.5 && d < 9.5 ? Blocks.POLISHED_ANDESITE.defaultBlockState()
                            : ((x + z) & 1) == 0 ? Blocks.DARK_OAK_PLANKS.defaultBlockState() : Blocks.SPRUCE_PLANKS.defaultBlockState();
                    set(l, x, Y, z, wall ? Blocks.QUARTZ_BRICKS.defaultBlockState() : floor);
                }
                if (wall) {
                    for (int y = Y + 1; y <= Y + H1; y++)   // planta baja: cuarzo
                        set(l, x, y, z, y == Y + H1 ? Blocks.CHISELED_QUARTZ_BLOCK.defaultBlockState()
                                : pillar ? Blocks.QUARTZ_PILLAR.defaultBlockState() : Blocks.QUARTZ_BRICKS.defaultBlockState());
                    for (int y = Y + H1 + 1; y <= TOP; y++)   // segundo piso: madera
                        set(l, x, y, z, pillar ? Blocks.DARK_OAK_LOG.defaultBlockState()
                                : y == TOP ? Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState() : Blocks.SPRUCE_PLANKS.defaultBlockState());
                } else if (!shell && d >= 5 && d < 6) set(l, x, Y + 1, z, Blocks.RED_CARPET.defaultBlockState());
                if (!wall && !shell && d >= 8.5 && d < 9.5 && Math.floorMod(x * 31 + z * 17, 9) == 0) set(l, x, Y, z, Blocks.SEA_LANTERN.defaultBlockState());
                // balcón del segundo piso: suelo de madera, barandilla y faroles colgando debajo
                if (!wall && !shell && d > R - 3.5) {
                    set(l, x, Y + H1, z, Blocks.DARK_OAK_PLANKS.defaultBlockState());
                    if (d <= R - 2.5) {
                        set(l, x, Y + H1 + 1, z, Blocks.DARK_OAK_FENCE.defaultBlockState());
                        if (Math.floorMod((int) Math.round(ang), 30) < 4) set(l, x, Y + H1 - 1, z, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
                    }
                    boolean library = (ang > 30 && ang < 150) || (ang < -30 && ang > -150);   // norte y sur, no los lados de botones
                    if (library && d > R - 1.5)
                        for (int y = Y + H1 + 1; y <= TOP - 1; y++) set(l, x, y, z, y == TOP - 1 ? Blocks.DARK_OAK_PLANKS.defaultBlockState() : Blocks.BOOKSHELF.defaultBlockState());
                }
            }
        // cúpula de cristal
        for (int x = -R - 1; x <= R + 1; x++)
            for (int z = -R - 1; z <= R + 1; z++)
                for (int y = TOP + 1; y <= TOP + R + 1; y++) {
                    double d = Math.sqrt(x * x + z * z + (y - TOP) * (y - TOP));
                    if (d > R - 0.5 && d <= R + 0.5) set(l, x, y, z, Blocks.GLASS.defaultBlockState());
                }
        set(l, 0, TOP + R, 0, Blocks.SEA_LANTERN.defaultBlockState());
        chandelier(l, 0, 0, TOP + R - 1, TOP - 2);
        for (int[] p : new int[][]{{5, 5}, {-5, 5}, {5, -5}, {-5, -5}}) chandelier(l, p[0], p[1], TOP + 8, TOP);
        // fuente con el lucky block decorativo (protegido)
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d < 1.5) set(l, x, Y + 1, z, Blocks.WATER.defaultBlockState());
                else if (d < 2.5) set(l, x, Y + 1, z, Blocks.STONE_BRICK_WALL.defaultBlockState());
            }
        for (int y = Y + 1; y <= Y + 3; y++) set(l, 0, y, 0, Blocks.QUARTZ_PILLAR.defaultBlockState());
        set(l, 0, Y + 4, 0, Blocks.GLOWSTONE.defaultBlockState());
        set(l, 0, Y + 5, 0, JustALuckyBlock.LUCKY_BLOCK.get().defaultBlockState());
        // bancos norte y sur, mirando a la fuente
        for (int[] b : new int[][]{{0, 6, 0}, {0, -6, 1}})
            for (int k = -1; k <= 1; k++)
                set(l, b[0] + k, Y + 1, b[1], Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, b[2] == 0 ? Direction.SOUTH : Direction.NORTH));
        // planta baja: estanterías y plantas solo en los lados norte y sur
        for (int x = -R; x <= R; x++)
            for (int z = -R; z <= R; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d <= R - 1.5 || d > R - 0.5) continue;
                double ang = Math.toDegrees(Math.atan2(z, x));
                if (!((ang > 35 && ang < 145) || (ang < -35 && ang > -145))) continue;
                int hsh = Math.floorMod(x * 73 + z * 37, 6);
                if (hsh < 4) for (int y = Y + 1; y <= Y + 3; y++) set(l, x, y, z, Blocks.BOOKSHELF.defaultBlockState());
                else set(l, x, Y + 1, z, hsh == 4 ? Blocks.POTTED_FLOWERING_AZALEA.defaultBlockState() : Blocks.POTTED_FERN.defaultBlockState());
            }

        // botones del muro oeste: mirando al muro (al oeste), de izquierda (sur) a derecha (norte) = 1 a 8
        DyeColor[] cols = LuckyRace.COLORS;
        for (int k = 1; k <= 8; k++) {
            int z = 7 - (k - 1) * 2;
            button(l, innerWall(-1, z), z, Direction.EAST, "luckyblock race " + k,
                    k == 1 ? Component.translatable("sign.justaluckyblock.player1") : Component.translatable("sign.justaluckyblock.players", k), cols[k - 1]);
        }
        int xw = innerWall(-1, 0);
        wallSign(l, new BlockPos(xw + 1, Y + 4, 0), Direction.EAST, Component.translatable("sign.justaluckyblock.choose"),
                Component.translatable("sign.justaluckyblock.choose2"), 0x000000);
        // muro este, en simetría: iniciar (izquierda mirando al muro = norte) y re-generar (derecha = sur)
        int xe = innerWall(1, 0);
        for (int y = Y + 1; y <= Y + 4; y++) for (int z = -4; z <= 4; z++) if (Math.abs(z) != 2) set(l, innerWall(1, z), y, z, Blocks.GOLD_BLOCK.defaultBlockState());
        button(l, innerWall(1, -2), -2, Direction.WEST, "luckyblock race start", Component.translatable("sign.justaluckyblock.start"), DyeColor.LIME);
        button(l, innerWall(1, 2), 2, Direction.WEST, "luckyblock race regen", Component.translatable("sign.justaluckyblock.regen"), DyeColor.ORANGE);

        l.getGameRules().getRule(GameRules.RULE_COMMANDBLOCKOUTPUT).set(false, l.getServer());
        l.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0, l.getServer());
        l.setDefaultSpawnPos(new BlockPos(5, Y + 1, 0), 90f);
    }

    // carteles de opciones del muro este (de la plantilla): largo 1000/1600/2250, modo carrera, keep inventory
    private static final int[][] LEN_SIGNS = {{10, 101, 4, 1000}, {10, 103, 4, 1600}, {10, 105, 4, 2250}};
    private static final BlockPos RACE_SIGN = new BlockPos(10, 102, -4), KEEP_SIGN = new BlockPos(10, 104, -4);

    /** Escribe en los carteles de opciones el estado actual (con brillo). */
    public static void refreshSigns(ServerLevel l) {
        LuckyRace.Data d = LuckyRace.Data.get(l);
        for (int[] s : LEN_SIGNS) {
            boolean on = d.optLen == s[3];
            optSign(l, new BlockPos(s[0], s[1], s[2]), Component.translatable("sign.justaluckyblock.blocks", s[3]).withColor(on ? 0x2E8B2E : 0x555555),
                    Component.literal(">>>>>>>>>").withColor(0x3A2A10), Component.translatable(on ? "sign.justaluckyblock.selected" : "sign.justaluckyblock.choose_this").withColor(on ? 0x2E8B2E : 0x777777));
        }
        playerSigns(l, d.optN);
        optSign(l, RACE_SIGN, Component.translatable("sign.justaluckyblock.race_mode").withColor(0x3A2A10), Component.literal("<<<<<<<<<").withColor(0x3A2A10),
                Component.translatable(d.optRace ? "sign.justaluckyblock.on" : "sign.justaluckyblock.off").withColor(d.optRace ? 0x2E8B2E : 0xB02020));
        optSign(l, KEEP_SIGN, Component.translatable("sign.justaluckyblock.keep_inv").withColor(0x3A2A10), Component.literal("<<<<<<<<<").withColor(0x3A2A10),
                Component.translatable(d.optKeep ? "sign.justaluckyblock.on" : "sign.justaluckyblock.off").withColor(d.optKeep ? 0x2E8B2E : 0xB02020));
    }

    private static final int[] PCOL = {0, 0xB02E26, 0xFED83D, 0x80C71F, 0x3AB3DA, 0x8932B8, 0xF9801D, 0x169C9C, 0xF38BAA};

    /** Carteles de los botones de jugadores: el elegido en verde con "✔ elegido"; los demás con su color y la flecha. */
    private static void playerSigns(ServerLevel l, int sel) {
        for (int x = -16; x <= 16; x++)
            for (int z = -16; z <= 16; z++)
                for (int y = Y; y <= Y + 8; y++) {
                    BlockPos at = new BlockPos(x, y, z);
                    if (!(l.getBlockEntity(at) instanceof SignBlockEntity s)) continue;
                    if (!(s.getFrontText().getMessage(1, false).getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc)) continue;
                    int k;
                    if (tc.getKey().equals("sign.justaluckyblock.player1")) k = 1;
                    else if (tc.getKey().equals("sign.justaluckyblock.players") && tc.getArgs().length > 0) {
                        try { k = Integer.parseInt(String.valueOf(tc.getArgs()[0] instanceof Component c ? c.getString() : tc.getArgs()[0])); }
                        catch (NumberFormatException ex) { continue; }
                    } else continue;
                    boolean on = k == sel;
                    Component label = (k == 1 ? Component.translatable("sign.justaluckyblock.player1") : Component.translatable("sign.justaluckyblock.players", k))
                            .withColor(on ? 0x2E8B2E : PCOL[Math.min(8, Math.max(1, k))]);
                    Component mark = on ? Component.translatable("sign.justaluckyblock.selected").withColor(0x2E8B2E) : Component.literal("▼").withColor(0xFFFFFF);
                    s.setText(s.getFrontText().setMessage(0, Component.empty()).setMessage(1, label).setMessage(2, mark).setMessage(3, Component.empty())
                            .setHasGlowingText(true), true);
                    s.setWaxed(true);
                    s.setChanged();
                    l.sendBlockUpdated(at, s.getBlockState(), s.getBlockState(), 3);
                }
    }

    private static void optSign(ServerLevel l, BlockPos at, Component a, Component b, Component c) {
        if (!(l.getBlockEntity(at) instanceof SignBlockEntity s)) return;
        s.setText(s.getFrontText().setMessage(0, a).setMessage(1, b).setMessage(2, c).setMessage(3, Component.empty()).setHasGlowingText(true), true);
        s.setWaxed(true);
        s.setChanged();
        l.sendBlockUpdated(at, s.getBlockState(), s.getBlockState(), 3);
    }

    /** x del primer bloque de muro desde el centro hacia el oeste (-1) o el este (+1), en la fila z. */
    private static int innerWall(int dir, int z) {
        for (int t = 0; t <= R + 2; t++) {
            int x = t * dir;
            if (Math.sqrt(x * x + z * z) > R - 0.5) return x;
        }
        return R * dir;
    }

    private static void chandelier(ServerLevel l, int x, int z, int top, int bottom) {
        for (int y = top; y > bottom; y--) set(l, x, y, z, Blocks.CHAIN.defaultBlockState());
        set(l, x, bottom, z, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
    }

    /**
     * Botón en la cara interior del muro; el bloque de comandos va justo detrás del muro, rodeado por todos lados
     * (el botón activa el bloque del muro y ese activa al de comandos). Cartel encima.
     */
    private static void button(ServerLevel l, int wx, int z, Direction face, String command, Component label, DyeColor color) {
        int back = -face.getStepX();
        BlockPos wallPos = new BlockPos(wx, Y + 2, z), cmd = wallPos.offset(back, 0, 0);
        for (int dx = 0; dx <= 1; dx++)   // tapa: muro alrededor del bloque de comandos
            for (int dy = -1; dy <= 1; dy++)
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = cmd.offset(back * dx, dy, dz);
                    if (!p.equals(cmd)) set(l, p.getX(), p.getY(), p.getZ(), Blocks.QUARTZ_BRICKS.defaultBlockState());
                }
        set(l, wx, Y + 1, z, LuckyRace.block(color, "concrete"));
        set(l, wx, Y + 2, z, Blocks.QUARTZ_BRICKS.defaultBlockState());
        set(l, cmd.getX(), cmd.getY(), cmd.getZ(), Blocks.COMMAND_BLOCK.defaultBlockState());
        if (l.getBlockEntity(cmd) instanceof CommandBlockEntity cb) {
            cb.getCommandBlock().setCommand(command);
            cb.getCommandBlock().setTrackOutput(false);
            cb.setChanged();
        }
        BlockPos b = wallPos.relative(face);
        set(l, b.getX(), b.getY(), b.getZ(), Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState()
                .setValue(ButtonBlock.FACE, AttachFace.WALL).setValue(ButtonBlock.FACING, face));
        wallSign(l, b.above(), face, label, Component.literal("▼"), color.getTextColor());
    }

    private static void wallSign(ServerLevel l, BlockPos at, Direction face, Component a, Component b, int color) {
        set(l, at.getX(), at.getY(), at.getZ(), Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, face));
        if (l.getBlockEntity(at) instanceof SignBlockEntity s) {
            s.setText(s.getFrontText().setMessage(1, a.copy().withColor(color)).setMessage(2, b).setHasGlowingText(true), true);
            s.setWaxed(true);
            s.setChanged();
            l.sendBlockUpdated(at, s.getBlockState(), s.getBlockState(), 3);
        }
    }

    private static void set(ServerLevel l, int x, int y, int z, BlockState s) {
        l.setBlock(new BlockPos(x, y, z), s, Block.UPDATE_CLIENTS);
    }
}
