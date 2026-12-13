package com.justaluckyblock;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;

/**
 * Trampas hechas con Create (solo si está instalado), movidas por motores de creativo. Sin dependencia de compilación:
 * todo por registro y reflexión; si algo falla, la trampa simplemente no se pone.
 * - Géiser: ventilador bajo un charco de lava en el suelo; sopla hacia arriba, lanza y quema.
 * - Barra giratoria: rodamiento con una cruz de bloques a la altura de los pies (hay que saltarla).
 * - Cintas: todo el ancho del carril es una cinta transportadora.
 * - Eyector: pisarlo te lanza por los aires hacia delante.
 */
public final class LuckyCreate {
    private LuckyCreate() {}

    public static boolean loaded() {
        try { return ModList.get().isLoaded("create"); } catch (Exception e) { return false; }
    }

    private static BlockState st(String id) {
        Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", id));
        if (b == Blocks.AIR) throw new IllegalStateException("create:" + id);
        return b.defaultBlockState();
    }

    private static Object field(Object o, String name) throws ReflectiveOperationException {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(name);
    }

    /** Motor de creativo mirando hacia "face" (su eje sale por esa cara) a cierta velocidad. */
    private static void motor(ServerLevel l, BlockPos p, Direction face, int rpm) throws ReflectiveOperationException {
        l.setBlock(p, st("creative_motor").setValue(BlockStateProperties.FACING, face), 3);
        var be = l.getBlockEntity(p);
        if (be == null) return;
        Object sv = field(be, "generatedSpeed");
        sv.getClass().getMethod("setValue", int.class).invoke(sv, rpm);
    }

    private static void safe(String what, BlockPos p, Action a) {
        try { a.run(); } catch (Throwable t) { JustALuckyBlock.LOG.warn("Trampa de Create ({}) en {}: {}", what, p, t.toString()); }
    }

    private interface Action { void run() throws Throwable; }

    /** p = bloque del suelo del carril. */
    public static void geyser(ServerLevel l, BlockPos p) {
        safe("géiser", p, () -> {
            l.setBlock(p, Blocks.LAVA.defaultBlockState(), 3);
            l.setBlock(p.below(), st("encased_fan").setValue(BlockStateProperties.FACING, Direction.UP), 3);
            motor(l, p.below(2), Direction.UP, 128);
        });
    }

    /** p = suelo en el centro del carril; la cruz gira a la altura de los pies, radio 3. */
    public static void spinner(ServerLevel l, BlockPos p, int color) {
        safe("barra giratoria", p, () -> {
            BlockState bar = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(net.minecraft.world.item.DyeColor.byId(color).getName() + "_concrete")).defaultBlockState();
            BlockPos hub = p.above();
            l.setBlock(hub, Blocks.POLISHED_ANDESITE.defaultBlockState(), 3);
            for (Direction d : Direction.Plane.HORIZONTAL)
                for (int k = 1; k <= 3; k++) l.setBlock(hub.relative(d, k), bar, 3);
            var glue = Class.forName("com.simibubi.create.content.contraptions.glue.SuperGlueEntity")
                    .getConstructor(net.minecraft.world.level.Level.class, AABB.class)
                    .newInstance(l, new AABB(hub.offset(-3, 0, -3).getCenter(), hub.offset(3, 0, 3).getCenter()).inflate(0.5));
            l.addFreshEntity((net.minecraft.world.entity.Entity) glue);
            l.setBlock(p, st("mechanical_bearing").setValue(BlockStateProperties.FACING, Direction.UP), 3);
            motor(l, p.below(), Direction.UP, 12);
        });
    }

    /** Cintas en todo el ancho (half bloques a cada lado del centro), "len" bloques hacia "dir", empezando en p (suelo). */
    public static void belts(ServerLevel l, BlockPos p, Direction dir, int half, int len, int rpm) {
        safe("cintas", p, () -> {
            Method create = Class.forName("com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem")
                    .getMethod("createBelts", net.minecraft.world.level.Level.class, BlockPos.class, BlockPos.class);
            Direction side = dir.getClockWise();
            for (int s = -half; s <= half; s++) {
                BlockPos a = p.relative(side, s), b = a.relative(dir, len - 1);
                for (int k = 0; k < len; k++) {
                    l.setBlock(a.relative(dir, k), Blocks.AIR.defaultBlockState(), 2);
                    l.setBlock(a.relative(dir, k).below(), Blocks.BEDROCK.defaultBlockState(), 2);
                }
                create.invoke(null, l, a, b);
            }
            // el motor, en el borde, mueve todas las poleas del principio (están en fila sobre el mismo eje)
            // sentido: la cinta va en contra de la carrera. En Create la cinta avanza hacia el lado negativo de su eje si
            // (velocidad < 0) XOR (eje X), y el motor da velocidad = valor * signo de hacia dónde mira.
            BlockPos m = p.relative(side, half + 1);
            Direction mf = side.getOpposite();
            boolean wantNeg = dir.getOpposite().getAxisDirection() == Direction.AxisDirection.NEGATIVE;
            boolean needNeg = wantNeg ^ (dir.getAxis() == Direction.Axis.X);
            int v = Math.abs(rpm) * (needNeg ? -1 : 1) * mf.getAxisDirection().getStep();
            motor(l, m, mf, v);
        });
    }

    /** Eyector en el suelo mirando hacia "dir": pisarlo lanza hacia delante. */
    public static void ejector(ServerLevel l, BlockPos p, Direction dir) {
        safe("eyector", p, () -> {
            l.setBlock(p, st("weighted_ejector").setValue(BlockStateProperties.HORIZONTAL_FACING, dir), 3);
            var be = l.getBlockEntity(p);
            if (be != null) {
                Object launcher = field(be, "launcher");
                launcher.getClass().getMethod("set", int.class, int.class).invoke(launcher, 7, 4);
                be.setChanged();
            }
            Direction side = dir.getClockWise();
            motor(l, p.relative(side), side.getOpposite(), 32);
        });
    }
}
