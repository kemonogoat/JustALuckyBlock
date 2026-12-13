package com.justaluckyblock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Eventos de caos y nostalgia del lucky block: estructuras que aparecen, fuente de los deseos (se le tiran pepitas de
 * oro), gigantes, mobs gigantes y diminutos, enjambres raros, ovejas jeb_, Dinnerbones, un comerciante con ofertas
 * buenísimas, illagers (también los de Illager Invasion), laberinto de obsidiana, Herobrine, conejos asesinos,
 * jinetes de pollo, calabaza maldita, diamantes falsos, lluvia de flechas, teletransporte, el susto del creeper,
 * espada de la suerte, cerdo de carreras y fiesta de jukebox con loros bailando. No les importa romper el circuito.
 */
final class LuckyChaos {
    private LuckyChaos() {}

    private static final Random R = new Random();

    // ---------- utilidades ----------
    static BlockPos ground(ServerLevel l, int x, int y, int z) {
        for (int dy = 3; dy >= -6; dy--) {
            BlockPos p = new BlockPos(x, y + dy, z);
            if (l.getBlockState(p).canBeReplaced() && l.getBlockState(p.above()).canBeReplaced()
                    && l.getBlockState(p.below()).isFaceSturdy(l, p.below(), Direction.UP)) return p;
        }
        return null;
    }

    static BlockPos around(ServerLevel l, ServerPlayer pl, int rMin, int rMax) {
        for (int k = 0; k < 20; k++) {
            int r = Math.max(1, rMax - k / 4);
            double a = R.nextDouble() * Math.PI * 2, d = rMin + R.nextDouble() * Math.max(0, r - rMin);
            BlockPos g = ground(l, Mth.floor(pl.getX() + Math.cos(a) * d), pl.getBlockY(), Mth.floor(pl.getZ() + Math.sin(a) * d));
            if (g != null) return g;
        }
        return pl.blockPosition();
    }

    static <T extends Entity> T spawn(ServerLevel l, EntityType<T> t, BlockPos at, ServerPlayer target) {
        try {
            T e = t.create(l);
            if (e == null) return null;
            e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, R.nextFloat() * 360, 0);
            if (e instanceof Mob m) {
                m.finalizeSpawn(l, l.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null);
                if (target != null) m.setTarget(target);
            }
            l.addFreshEntity(e);
            l.sendParticles(ParticleTypes.POOF, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 6, 0.3, 0.4, 0.3, 0.02);
            return e;
        } catch (Exception ex) {
            return null;
        }
    }

    static void attr(Mob m, Holder<Attribute> a, double v) {
        var i = m.getAttribute(a);
        if (i != null) i.setBaseValue(v);
    }

    static void pop(ServerLevel l, Vec3 at, ItemStack st) {
        ItemEntity e = new ItemEntity(l, at.x, at.y, at.z, st);
        e.setDeltaMovement(R.nextGaussian() * 0.08, 0.3, R.nextGaussian() * 0.08);
        e.setDefaultPickUpDelay();
        l.addFreshEntity(e);
    }

    static Holder<Enchantment> ench(ServerLevel l, net.minecraft.resources.ResourceKey<Enchantment> k) {
        return l.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getHolderOrThrow(k);
    }

    // =====================================================================
    // Estructuras que aparecen (piezas de estructuras del juego, con sus cofres)
    // =====================================================================
    private static final String[] STRUCTURES = {
            "igloo/top", "pillager_outpost/watchtower", "shipwreck/with_mast", "shipwreck/rightsideup_full", "shipwreck/upsidedown_full",
            "village/plains/houses/plains_small_house_1", "village/plains/houses/plains_medium_house_1", "village/plains/houses/plains_temple_3",
            "village/desert/houses/desert_small_house_1", "village/desert/houses/desert_temple_1", "village/snowy/houses/snowy_small_house_1",
            "village/taiga/houses/taiga_small_house_1", "village/savanna/houses/savanna_small_house_1", "village/plains/houses/plains_library_1",
            "ruined_portal/portal_1", "ruined_portal/portal_2", "ruined_portal/portal_3", "ruined_portal/portal_4", "ruined_portal/portal_5",
            "ruined_portal/portal_6", "ruined_portal/portal_7", "ruined_portal/portal_8", "ruined_portal/portal_9", "ruined_portal/portal_10",
            "end_city/ship", "end_city/fat_tower_top", "fossil/spine_1", "fossil/skull_2", "trail_ruins/tower/tower_1",
            "bastion/treasure/bases/lava_basin", "underwater_ruin/big_brick_1", "woodland_mansion/1x1_a1"};

    static void structure(ServerLevel l, BlockPos p, ServerPlayer pl) {
        var mgr = l.getStructureManager();
        for (int k = 0; k < 6; k++) {
            var tpl = mgr.get(ResourceLocation.withDefaultNamespace(STRUCTURES[R.nextInt(STRUCTURES.length)]));
            if (tpl.isEmpty()) continue;
            var size = tpl.get().getSize();
            double a = R.nextDouble() * Math.PI * 2;
            int d = 3 + Math.max(size.getX(), size.getZ()) / 2;
            BlockPos at = new BlockPos(Mth.floor(pl.getX() + Math.cos(a) * d) - size.getX() / 2, pl.getBlockY() - 1, Mth.floor(pl.getZ() + Math.sin(a) * d) - size.getZ() / 2);
            StructurePlaceSettings s = new StructurePlaceSettings().setRotation(Rotation.getRandom(l.random)).addProcessor(JigsawReplacementProcessor.INSTANCE);
            tpl.get().placeInWorld(l, at, at, s, l.random, 2);
            l.playSound(null, at, SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.BLOCKS, 1f, 0.8f);
            l.sendParticles(ParticleTypes.CLOUD, at.getX() + size.getX() / 2.0, at.getY() + 2, at.getZ() + size.getZ() / 2.0, 60, size.getX() / 3.0, 2, size.getZ() / 3.0, 0.05);
            return;
        }
    }

    // =====================================================================
    // Fuente de los deseos: se tiran pepitas de oro al agua
    // =====================================================================
    private record Well(ServerLevel l, BlockPos c, long until) {}
    private static final List<Well> WELLS = new ArrayList<>();
    private static long ticks;

    static void wishingWell(ServerLevel l, BlockPos p, ServerPlayer pl) {
        BlockPos c = around(l, pl, 4, 6);
        BlockState rim = Blocks.MOSSY_STONE_BRICKS.defaultBlockState(), floor = Blocks.STONE_BRICKS.defaultBlockState();
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++) {
                boolean edge = Math.abs(x) == 2 || Math.abs(z) == 2;
                l.setBlock(c.offset(x, -2, z), floor, 3);
                l.setBlock(c.offset(x, -1, z), edge ? rim : Blocks.WATER.defaultBlockState(), 3);
                l.setBlock(c.offset(x, 0, z), edge ? Blocks.MOSSY_STONE_BRICK_WALL.defaultBlockState() : Blocks.WATER.defaultBlockState(), 3);
                for (int y = 1; y <= 3; y++) l.setBlock(c.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                if (Math.abs(x) == 2 && Math.abs(z) == 2) for (int y = 1; y <= 2; y++) l.setBlock(c.offset(x, y, z), Blocks.OAK_FENCE.defaultBlockState(), 3);
                l.setBlock(c.offset(x, 3, z), (Math.abs(x) + Math.abs(z)) % 2 == 0 ? Blocks.SPRUCE_SLAB.defaultBlockState()
                        : Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP), 3);
            }
        l.setBlock(c.above(2), Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true), 3);
        WELLS.add(new Well(l, c.immutable(), ticks + 20 * 60 * 10));
        pop(l, Vec3.atCenterOf(p), new ItemStack(Items.GOLD_NUGGET, 4 + R.nextInt(9)));
        l.playSound(null, c, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 2f, 1f);
    }

    private static void wellTick() {
        for (Iterator<Well> it = WELLS.iterator(); it.hasNext(); ) {
            Well w = it.next();
            if (ticks > w.until || !w.l.getBlockState(w.c.below()).is(Blocks.WATER)) { it.remove(); continue; }
            if (!w.l.isLoaded(w.c)) continue;
            for (ItemEntity e : w.l.getEntitiesOfClass(ItemEntity.class, new AABB(w.c).inflate(1.5, 1.2, 1.5).move(0, -0.5, 0))) {
                if (!e.getItem().is(Items.GOLD_NUGGET) || !e.isInWater()) continue;
                int n = e.getItem().getCount();
                e.discard();
                Vec3 up = Vec3.atCenterOf(w.c).add(0, 1.2, 0);
                for (int i = 0; i < n; i++) {
                    int roll = R.nextInt(100);
                    int d = i * 8;
                    if (roll < 30) LuckyEvents.later(1 + d, () -> w.l.sendParticles(ParticleTypes.BUBBLE_POP, up.x, up.y - 1, up.z, 15, 0.6, 0.2, 0.6, 0.05));
                    else if (roll < 70) LuckyEvents.later(1 + d, () -> pop(w.l, up, LuckyEvents.luckyItem(w.l)));
                    else if (roll < 82) LuckyEvents.later(1 + d, () -> net.minecraft.world.entity.ExperienceOrb.award(w.l, up, 10 + R.nextInt(30)));
                    else if (roll < 94) LuckyEvents.later(1 + d, () -> pop(w.l, up, new ItemStack(R.nextBoolean() ? Items.DIAMOND : Items.EMERALD, 1 + R.nextInt(3))));
                    else if (roll < 98) LuckyEvents.later(1 + d, () -> pop(w.l, up, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE)));
                    else LuckyEvents.later(1 + d, () -> spawn(w.l, EntityType.SILVERFISH, w.c, null));   // el pozo muerde
                    LuckyEvents.later(1 + d, () -> w.l.playSound(null, w.c, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1f, 0.8f + R.nextFloat() * 0.8f));
                }
                w.l.sendParticles(ParticleTypes.HAPPY_VILLAGER, up.x, up.y, up.z, 20, 0.8, 0.5, 0.8, 0.1);
            }
        }
    }

    // =====================================================================
    // Gigantes, mobs gigantes y diminutos
    // =====================================================================
    static void giants(ServerLevel l, BlockPos p, ServerPlayer pl) {
        spawn(l, EntityType.GIANT, around(l, pl, 6, 10), pl);   // el gigante clásico
        Mob z = spawn(l, EntityType.ZOMBIE, around(l, pl, 5, 9), pl);
        if (z != null) {   // y uno que sí camina y pega
            attr(z, Attributes.SCALE, 5);
            attr(z, Attributes.MAX_HEALTH, 120);
            z.setHealth(z.getMaxHealth());
            attr(z, Attributes.ATTACK_DAMAGE, 12);
            attr(z, Attributes.STEP_HEIGHT, 3);
            z.setCustomName(Component.translatable("entity.minecraft.giant"));
        }
        l.playSound(null, pl.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 2f, 0.5f);
    }

    static void giantMobs(ServerLevel l, BlockPos p, ServerPlayer pl) {
        EntityType<?>[] t = {EntityType.CREEPER, EntityType.SPIDER, EntityType.SLIME, EntityType.SKELETON, EntityType.CHICKEN, EntityType.PIG,
                EntityType.SILVERFISH, EntityType.ENDERMITE, EntityType.RABBIT, EntityType.BEE, EntityType.CAVE_SPIDER, EntityType.HUSK};
        for (int i = 0; i < 2 + R.nextInt(2); i++)
            if (spawn(l, t[R.nextInt(t.length)], around(l, pl, 4, 8), pl) instanceof Mob m) {
                attr(m, Attributes.SCALE, 2.5 + R.nextDouble() * 2);
                attr(m, Attributes.MAX_HEALTH, Math.max(40, m.getMaxHealth() * 3));
                m.setHealth(m.getMaxHealth());
                attr(m, Attributes.STEP_HEIGHT, 2);
            }
    }

    static void tinyArmy(ServerLevel l, BlockPos p, ServerPlayer pl) {
        EntityType<?>[] t = {EntityType.ZOMBIE, EntityType.SKELETON, EntityType.HUSK, EntityType.PIGLIN, EntityType.VINDICATOR, EntityType.WITHER_SKELETON};
        EntityType<?> type = t[R.nextInt(t.length)];
        for (int i = 0; i < 8 + R.nextInt(5); i++)
            if (spawn(l, type, around(l, pl, 3, 7), pl) instanceof Mob m) {
                attr(m, Attributes.SCALE, 0.35);
                attr(m, Attributes.MOVEMENT_SPEED, m.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) * 1.4);
            }
    }

    // =====================================================================
    // Bichos raros, ovejas jeb_, Dinnerbones
    // =====================================================================
    static void weirdSwarm(ServerLevel l, BlockPos p, ServerPlayer pl) {
        EntityType<?>[] t = {EntityType.ALLAY, EntityType.AXOLOTL, EntityType.FROG, EntityType.ARMADILLO, EntityType.SNIFFER, EntityType.MOOSHROOM,
                EntityType.PANDA, EntityType.GOAT, EntityType.FOX, EntityType.CAMEL, EntityType.STRIDER, EntityType.PARROT, EntityType.TURTLE,
                EntityType.OCELOT, EntityType.BAT, EntityType.GLOW_SQUID, EntityType.TADPOLE, EntityType.POLAR_BEAR, EntityType.LLAMA};
        EntityType<?> type = t[R.nextInt(t.length)];
        for (int i = 0; i < 10 + R.nextInt(8); i++) {
            EntityType<?> tt = R.nextInt(4) == 0 ? t[R.nextInt(t.length)] : type;
            spawn(l, tt, around(l, pl, 2, 8), null);
        }
    }

    static void jebSheep(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 5 + R.nextInt(4); i++)
            if (spawn(l, EntityType.SHEEP, around(l, pl, 2, 6), null) instanceof Sheep s) {
                s.setCustomName(Component.literal("jeb_"));
                s.setColor(DyeColor.values()[R.nextInt(16)]);
                if (R.nextInt(3) == 0) s.setBaby(true);
            }
        pop(l, Vec3.atCenterOf(p), new ItemStack(Items.SHEARS));
    }

    static void dinnerbone(ServerLevel l, BlockPos p, ServerPlayer pl) {
        EntityType<?>[] t = {EntityType.PIG, EntityType.COW, EntityType.CHICKEN, EntityType.SHEEP, EntityType.HORSE, EntityType.WOLF, EntityType.CAT,
                EntityType.VILLAGER, EntityType.CREEPER, EntityType.SPIDER, EntityType.RABBIT, EntityType.MOOSHROOM};
        for (int i = 0; i < 6 + R.nextInt(5); i++) {
            Entity e = spawn(l, t[R.nextInt(t.length)], around(l, pl, 2, 7), null);
            if (e != null) e.setCustomName(Component.literal(R.nextBoolean() ? "Dinnerbone" : "Grumm"));
        }
    }

    // =====================================================================
    // Comerciante con ofertas buenísimas
    // =====================================================================
    static void trader(ServerLevel l, BlockPos p, ServerPlayer pl) {
        WanderingTrader t = spawn(l, EntityType.WANDERING_TRADER, around(l, pl, 2, 4), null);
        if (t == null) return;
        t.setDespawnDelay(20 * 60 * 10);
        t.setCustomName(Component.literal("✦ Lucky Trader ✦").withColor(0xFFD700));
        t.setCustomNameVisible(true);
        var offers = t.getOffers();
        offers.clear();
        List<MerchantOffer> all = new ArrayList<>();
        all.add(offer(Items.DIRT, 1, new ItemStack(Items.DIAMOND, 2)));
        all.add(offer(Items.EMERALD, 1, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE)));
        all.add(offer(Items.COBBLESTONE, 4, new ItemStack(Items.TOTEM_OF_UNDYING)));
        all.add(offer(Items.WHEAT_SEEDS, 1, new ItemStack(JustALuckyBlock.LUCKY_BLOCK.get(), 3)));
        all.add(offer(Items.EMERALD, 2, new ItemStack(Items.NETHERITE_INGOT)));
        all.add(offer(Items.FEATHER, 1, new ItemStack(Items.ELYTRA)));
        all.add(offer(Items.ROTTEN_FLESH, 1, new ItemStack(Items.EMERALD, 12)));
        all.add(offer(Items.POPPY, 1, LuckyEvents.enchant(l, new ItemStack(Items.DIAMOND_PICKAXE))));
        all.add(offer(Items.STICK, 1, LuckyEvents.enchant(l, new ItemStack(Items.DIAMOND_SWORD))));
        all.add(offer(Items.GOLD_NUGGET, 1, new ItemStack(Items.GOLDEN_CARROT, 16)));
        all.add(offer(Items.EMERALD, 3, new ItemStack(Items.NETHER_STAR)));
        all.add(offer(Items.BONE, 1, new ItemStack(Items.EXPERIENCE_BOTTLE, 32)));
        java.util.Collections.shuffle(all, R);
        for (int i = 0; i < 6; i++) offers.add(all.get(i));
        pop(l, Vec3.atCenterOf(p), new ItemStack(Items.EMERALD, 4 + R.nextInt(5)));
        l.playSound(null, t.blockPosition(), SoundEvents.WANDERING_TRADER_YES, SoundSource.NEUTRAL, 1.5f, 1f);
    }

    private static MerchantOffer offer(Item cost, int n, ItemStack result) {
        return new MerchantOffer(new ItemCost(cost, n), result, 99, 0, 0f);
    }

    // =====================================================================
    // Illagers (también los de Illager Invasion)
    // =====================================================================
    static void illagers(ServerLevel l, BlockPos p, ServerPlayer pl) {
        List<EntityType<?>> t = new ArrayList<>(List.of(EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.PILLAGER, EntityType.EVOKER, EntityType.ILLUSIONER));
        for (EntityType<?> e : BuiltInRegistries.ENTITY_TYPE)
            if (BuiltInRegistries.ENTITY_TYPE.getKey(e).getNamespace().equals("illagerinvasion") && e.getCategory() == MobCategory.MONSTER && e.canSummon())
                t.add(e);
        for (int i = 0; i < 5 + R.nextInt(3); i++) spawn(l, t.get(R.nextInt(t.size())), around(l, pl, 4, 9), pl);
        if (R.nextInt(4) == 0) spawn(l, EntityType.RAVAGER, around(l, pl, 6, 10), pl);
        l.playSound(null, pl.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 3f, 1f);
    }

    // =====================================================================
    // Laberinto de obsidiana: reemplaza un trozo del carril; hasta cruzarlo no se pueden poner ni romper bloques
    // =====================================================================
    private record Maze(BlockPos plate, long until, List<BlockPos> lamps, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim,
                        net.minecraft.world.phys.Vec3 back, float yaw, float pitch) {}
    private static final Map<UUID, Maze> MAZES = new HashMap<>();
    private static int mazeSlot;

    /**
     * Laberinto en otra parte (lejos del circuito): concreto negro, techo negro y suelo de lámparas de redstone que se
     * encienden y apagan al azar. Se empieza en una salita negra; al final hay una placa de presión que te devuelve
     * a donde estabas. 5 minutos como mucho.
     */
    static void obsidianMaze(ServerLevel l, BlockPos p, ServerPlayer pl) {
        if (MAZES.containsKey(pl.getUUID())) return;
        Direction fwd = Direction.SOUTH, side = fwd.getClockWise();
        int cells = 10, size = cells * 2 + 1;   // 21 x 21 bloques, paredes de 3 de alto
        boolean[][] open = new boolean[size][size];   // [a lo largo][a lo ancho]
        boolean[][] seen = new boolean[cells][cells];
        java.util.ArrayDeque<int[]> st = new java.util.ArrayDeque<>();
        int sc = cells / 2;
        st.push(new int[]{0, sc});
        seen[0][sc] = true;
        open[1][1 + sc * 2] = true;
        while (!st.isEmpty()) {
            int[] c = st.peek();
            List<int[]> nb = new ArrayList<>();
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int a = c[0] + d[0], b = c[1] + d[1];
                if (a >= 0 && b >= 0 && a < cells && b < cells && !seen[a][b]) nb.add(new int[]{a, b});
            }
            if (nb.isEmpty()) { st.pop(); continue; }
            int[] n = nb.get(R.nextInt(nb.size()));
            seen[n[0]][n[1]] = true;
            open[1 + n[0] * 2][1 + n[1] * 2] = true;
            open[1 + c[0] + n[0]][1 + c[1] + n[1]] = true;
            st.push(n);
        }
        int entry = 1 + sc * 2, exitB = 1 + R.nextInt(cells) * 2;
        open[0][entry] = true;   // entrada desde la salita
        open[size - 1][exitB] = true;   // salida al otro lado
        BlockPos o = new BlockPos(-15000 + (mazeSlot++ % 12) * 48, 120, -15000);
        BlockState wall = Blocks.BLACK_CONCRETE.defaultBlockState(), air = Blocks.AIR.defaultBlockState(),
                lamp = Blocks.REDSTONE_LAMP.defaultBlockState();
        List<BlockPos> lamps = new ArrayList<>();
        BlockPos plate = null;
        for (int a = -4; a <= size + 1; a++)
            for (int b = -1; b <= size; b++) {
                BlockPos col = o.relative(fwd, a).relative(side, b);
                boolean room = a < 0 && a >= -3 && Math.abs(b - entry) <= 1;
                boolean end = a == size && b == exitB;
                boolean path = room || end || a >= 0 && a < size && b >= 0 && b < size && open[a][b];
                l.setBlock(col.below(), path ? lamp : wall, 2);
                if (path) lamps.add(col.below().immutable());
                for (int y = 0; y < 3; y++) l.setBlock(col.above(y), path ? air : wall, 2);
                l.setBlock(col.above(3), wall, 2);
                if (end) plate = col.immutable();
            }
        l.setBlock(plate, Blocks.POLISHED_BLACKSTONE_PRESSURE_PLATE.defaultBlockState(), 2);
        for (BlockPos q : lamps)
            if (R.nextInt(3) == 0) l.setBlock(q, lamp.setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, true), 2);
        MAZES.put(pl.getUUID(), new Maze(plate, ticks + 20 * 60 * 5, lamps, pl.level().dimension(), pl.position(), pl.getYRot(), pl.getXRot()));
        BlockPos start = o.relative(fwd, -2).relative(side, entry);
        pl.stopRiding();
        pl.teleportTo(l, start.getX() + 0.5, start.getY(), start.getZ() + 0.5, fwd.toYRot(), 0f);
        pl.resetFallDistance();
        l.playSound(null, start, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.BLOCKS, 1.5f, 0.6f);
    }

    /** ¿Está dentro de un laberinto (sin poder poner ni romper bloques)? */
    static boolean locked(net.minecraft.world.entity.player.Player p) {
        if (!MAZES.containsKey(p.getUUID())) return false;
        p.displayClientMessage(Component.literal("⛓").withColor(0x9B59FF), true);
        return true;
    }

    private static void leaveMaze(ServerPlayer p, Maze m, boolean won) {
        ServerLevel back = p.server.getLevel(m.dim);
        if (back == null) back = p.server.overworld();
        p.teleportTo(back, m.back.x, m.back.y, m.back.z, m.yaw, m.pitch);
        p.resetFallDistance();
        p.playNotifySound(won ? SoundEvents.PLAYER_LEVELUP : SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.MASTER, 1f, won ? 1.8f : 0.6f);
    }

    private static void mazeTick(net.minecraft.server.MinecraftServer server) {
        for (Iterator<Map.Entry<UUID, Maze>> it = MAZES.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Maze m = e.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null || !p.isAlive()) { it.remove(); continue; }
            if (ticks > m.until) { it.remove(); leaveMaze(p, m, false); continue; }
            ServerLevel lv = p.serverLevel();
            for (int k = 0; k < Math.max(1, m.lamps.size() / 10); k++) {   // parpadeo al azar
                BlockPos q = m.lamps.get(R.nextInt(m.lamps.size()));
                BlockState st = lv.getBlockState(q);
                if (st.is(Blocks.REDSTONE_LAMP))
                    lv.setBlock(q, st.setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, !st.getValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT)), 2);
            }
            if (p.blockPosition().equals(m.plate)) { it.remove(); leaveMaze(p, m, true); }   // pisó la placa del final
        }
    }

    static void onDeath(ServerPlayer p) { MAZES.remove(p.getUUID()); }

    // =====================================================================
    // Clásicos
    // =====================================================================
    static void herobrine(ServerLevel l, BlockPos p, ServerPlayer pl) {
        var pls = l.getServer().getPlayerList();
        pls.broadcastSystemMessage(Component.translatable("multiplayer.player.joined", "Herobrine").withStyle(net.minecraft.ChatFormatting.YELLOW), false);
        pl.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 200, 0));
        for (int i = 0; i < 4; i++) {
            int d = 20 + i * 25;
            LuckyEvents.later(d, () -> {
                LightningBolt b = EntityType.LIGHTNING_BOLT.create(l);
                if (b == null) return;
                BlockPos at = around(l, pl, 5, 12);
                b.moveTo(Vec3.atBottomCenterOf(at));
                b.setVisualOnly(true);
                l.addFreshEntity(b);
            });
        }
        LuckyEvents.later(60, () -> l.playSound(null, pl.blockPosition(), SoundEvents.AMBIENT_CAVE.value(), SoundSource.AMBIENT, 2f, 0.6f));
        LuckyEvents.later(140, () -> pls.broadcastSystemMessage(Component.translatable("multiplayer.player.left", "Herobrine").withStyle(net.minecraft.ChatFormatting.YELLOW), false));
    }

    static void killerBunny(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 3 + R.nextInt(3); i++)
            if (spawn(l, EntityType.RABBIT, around(l, pl, 3, 7), pl) instanceof Rabbit r) {
                r.setVariant(Rabbit.Variant.EVIL);
                r.setTarget(pl);
            }
    }

    static void chickenJockeys(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 3 + R.nextInt(3); i++) {
            BlockPos at = around(l, pl, 3, 7);
            Mob ch = spawn(l, EntityType.CHICKEN, at, null);
            EntityType<? extends Mob> zt = R.nextBoolean() ? EntityType.ZOMBIE : EntityType.HUSK;
            Mob z = spawn(l, zt, at, pl);
            if (ch != null && z != null) {
                if (z instanceof net.minecraft.world.entity.monster.Zombie zz) zz.setBaby(true);
                z.startRiding(ch, true);
            }
        }
    }

    static void pumpkinHead(ServerLevel l, BlockPos p, ServerPlayer pl) {
        ItemStack old = pl.getItemBySlot(EquipmentSlot.HEAD);
        if (!old.isEmpty()) pop(l, pl.position().add(0, 1, 0), old.copy());
        ItemStack pk = new ItemStack(Items.CARVED_PUMPKIN);
        pk.enchant(ench(l, Enchantments.BINDING_CURSE), 1);
        pl.setItemSlot(EquipmentSlot.HEAD, pk);
        l.playSound(null, pl.blockPosition(), SoundEvents.PUMPKIN_CARVE, SoundSource.PLAYERS, 1f, 0.8f);
    }

    static void fakeDiamonds(ServerLevel l, BlockPos p, ServerPlayer pl) {
        Item[] fake = {Items.LIGHT_BLUE_DYE, Items.CYAN_DYE, Items.PRISMARINE_CRYSTALS, Items.DIAMOND_HORSE_ARMOR};
        for (int i = 0; i < 8 + R.nextInt(8); i++) {
            ItemStack st = new ItemStack(fake[R.nextInt(fake.length)]);
            st.set(net.minecraft.core.component.DataComponents.ITEM_NAME, Component.translatable("item.minecraft.diamond"));
            int d = i * 3;
            LuckyEvents.later(1 + d, () -> pop(l, Vec3.atCenterOf(p), st));
        }
    }

    static void arrowRain(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 60; i++) {
            int d = i * 2;
            LuckyEvents.later(d, () -> {
                Vec3 v = pl.position().add(R.nextGaussian() * 4, 18 + R.nextInt(5), R.nextGaussian() * 4);
                Arrow a = new Arrow(l, v.x, v.y, v.z, new ItemStack(Items.ARROW), null);
                a.pickup = AbstractArrow.Pickup.DISALLOWED;
                a.setDeltaMovement(0, -1.5, 0);
                l.addFreshEntity(a);
            });
        }
    }

    static void randomTp(ServerLevel l, BlockPos p, ServerPlayer pl) {
        BlockPos to = null;
        for (int k = 0; k < 30 && to == null; k++) {
            double a = R.nextDouble() * Math.PI * 2, d = 10 + R.nextDouble() * 20;
            to = ground(l, Mth.floor(pl.getX() + Math.cos(a) * d), pl.getBlockY(), Mth.floor(pl.getZ() + Math.sin(a) * d));
        }
        l.playSound(null, pl.blockPosition(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 1f, 1f);
        if (to != null) pl.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
        else {
            pl.teleportTo(pl.getX(), pl.getY() + 25, pl.getZ());
            pl.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 400, 0));
        }
    }

    static void creeperHiss(ServerLevel l, BlockPos p, ServerPlayer pl) {
        Vec3 behind = pl.position().subtract(pl.getLookAngle().multiply(1.5, 0, 1.5));
        l.playSound(null, behind.x, behind.y, behind.z, SoundEvents.CREEPER_PRIMED, SoundSource.HOSTILE, 1.5f, 1f);
    }

    static void luckySword(ServerLevel l, BlockPos p, ServerPlayer pl) {
        ItemStack s = new ItemStack(Items.GOLDEN_SWORD);
        s.enchant(ench(l, Enchantments.SHARPNESS), 10);
        s.enchant(ench(l, Enchantments.LOOTING), 5);
        s.enchant(ench(l, Enchantments.KNOCKBACK), 3);
        s.enchant(ench(l, Enchantments.FIRE_ASPECT), 2);
        s.set(net.minecraft.core.component.DataComponents.UNBREAKABLE, new net.minecraft.world.item.component.Unbreakable(true));
        s.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Lucky Sword").withColor(0xFFD700));
        pop(l, Vec3.atCenterOf(p), s);
    }

    static void pigRide(ServerLevel l, BlockPos p, ServerPlayer pl) {
        if (spawn(l, EntityType.PIG, around(l, pl, 1, 3), null) instanceof net.minecraft.world.entity.animal.Pig pig) {
            pig.equipSaddle(new ItemStack(Items.SADDLE), null);
            pig.setCustomName(Component.literal("Speedy"));
            attr(pig, Attributes.MOVEMENT_SPEED, 0.5);
            pig.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, -1, 2));
            pig.addEffect(new MobEffectInstance(MobEffects.JUMP, -1, 1));
        }
        pop(l, Vec3.atCenterOf(p), new ItemStack(Items.CARROT_ON_A_STICK));
    }

    private static final Item[] DISCS = {Items.MUSIC_DISC_CAT, Items.MUSIC_DISC_BLOCKS, Items.MUSIC_DISC_CHIRP, Items.MUSIC_DISC_FAR, Items.MUSIC_DISC_MALL,
            Items.MUSIC_DISC_MELLOHI, Items.MUSIC_DISC_STAL, Items.MUSIC_DISC_STRAD, Items.MUSIC_DISC_WARD, Items.MUSIC_DISC_WAIT, Items.MUSIC_DISC_PIGSTEP,
            Items.MUSIC_DISC_OTHERSIDE, Items.MUSIC_DISC_RELIC, Items.MUSIC_DISC_CREATOR, Items.MUSIC_DISC_PRECIPICE};

    static void jukebox(ServerLevel l, BlockPos p, ServerPlayer pl) {
        BlockPos at = around(l, pl, 2, 4);
        l.setBlock(at, Blocks.JUKEBOX.defaultBlockState(), 3);
        if (l.getBlockEntity(at) instanceof JukeboxBlockEntity jb) jb.setTheItem(new ItemStack(DISCS[R.nextInt(DISCS.length)]));
        for (int i = 0; i < 4; i++) spawn(l, EntityType.PARROT, around(l, pl, 1, 4), null);   // los loros bailan junto al jukebox
        for (int i = 0; i < 12; i++) {
            int d = i * 10;
            LuckyEvents.later(d, () -> l.sendParticles(ParticleTypes.NOTE, at.getX() + 0.5, at.getY() + 1.2, at.getZ() + 0.5, 3, 1.5, 0.5, 1.5, 1));
        }
    }

    // =====================================================================
    // Más caos
    // =====================================================================
    /** ¡MLG! Te lanza 45 bloques hacia arriba con un cubo de agua en la mano. */
    static void skyDrop(ServerLevel l, BlockPos p, ServerPlayer pl) {
        ItemStack held = pl.getMainHandItem().copy();
        pl.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        if (!held.isEmpty() && !pl.getInventory().add(held)) pop(l, pl.position(), held);
        pl.teleportTo(pl.getX(), pl.getY() + 45, pl.getZ());
        l.playSound(null, pl.blockPosition(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 2f, 0.8f);
    }

    /** Torre de lucky blocks. */
    static void luckyTower(ServerLevel l, BlockPos p, ServerPlayer pl) {
        int h = 4 + R.nextInt(5);
        for (int y = 0; y < h; y++) l.setBlock(p.above(y), JustALuckyBlock.LUCKY_BLOCK.get().defaultBlockState(), 3);
    }

    /** Toque de Midas: el suelo alrededor se vuelve de oro (y algo de diamante y esmeralda). */
    static void midas(ServerLevel l, BlockPos p, ServerPlayer pl) {
        BlockPos f = pl.blockPosition().below();
        for (int x = -4; x <= 4; x++)
            for (int z = -4; z <= 4; z++) {
                if (x * x + z * z > 18) continue;
                BlockPos at = f.offset(x, 0, z);
                if (l.getBlockState(at).isAir() || l.getBlockEntity(at) != null) continue;
                int r = R.nextInt(30);
                l.setBlock(at, (r == 0 ? Blocks.DIAMOND_BLOCK : r == 1 ? Blocks.EMERALD_BLOCK : Blocks.GOLD_BLOCK).defaultBlockState(), 3);
            }
        l.playSound(null, f, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 2f, 1.5f);
    }

    /** Fiesta de slimes y un trampolín de bloques de slime. */
    static void slimeParty(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 8; i++)
        {
            EntityType<? extends net.minecraft.world.entity.monster.Slime> st = i % 3 == 0 ? EntityType.MAGMA_CUBE : EntityType.SLIME;
            if (spawn(l, st, around(l, pl, 2, 7), null) instanceof net.minecraft.world.entity.monster.Slime sl) sl.setSize(1 + R.nextInt(3), true);
        }
        BlockPos f = pl.blockPosition().below();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) l.setBlock(f.offset(x, 0, z), Blocks.SLIME_BLOCK.defaultBlockState(), 3);
    }

    /** Camino arcoíris de cristal hacia delante (30 bloques). */
    static void rainbowRoad(ServerLevel l, BlockPos p, ServerPlayer pl) {
        Direction d = pl.getDirection(), sd = d.getClockWise();
        BlockPos o = pl.blockPosition().below();
        DyeColor[] c = {DyeColor.RED, DyeColor.ORANGE, DyeColor.YELLOW, DyeColor.LIME, DyeColor.LIGHT_BLUE, DyeColor.BLUE, DyeColor.PURPLE};
        for (int a = 1; a <= 30; a++)
            for (int w = -1; w <= 1; w++) {
                BlockPos at = o.relative(d, a).relative(sd, w);
                if (l.getBlockState(at).isAir()) l.setBlock(at, LuckyRace.block(c[Math.floorMod(a / 2 + w, c.length)], "stained_glass"), 3);
            }
    }

    /** Un portal del Nether encendido. */
    static void netherPortal(ServerLevel l, BlockPos p, ServerPlayer pl) {
        Direction d = pl.getDirection().getClockWise();
        BlockPos o = around(l, pl, 3, 5);
        for (int a = -1; a <= 2; a++)
            for (int y = -1; y <= 3; y++) {
                boolean frame = a == -1 || a == 2 || y == -1 || y == 3;
                l.setBlock(o.relative(d, a).above(y), frame ? Blocks.OBSIDIAN.defaultBlockState()
                        : Blocks.NETHER_PORTAL.defaultBlockState().setValue(net.minecraft.world.level.block.NetherPortalBlock.AXIS, d.getAxis()), 18);
            }
        l.playSound(null, o, SoundEvents.PORTAL_TRIGGER, SoundSource.BLOCKS, 1f, 1f);
    }

    /** Piñata: una llama de colores que, al morir, suelta un montón de cosas. */
    static void pinata(ServerLevel l, BlockPos p, ServerPlayer pl) {
        if (spawn(l, EntityType.LLAMA, around(l, pl, 2, 4), null) instanceof net.minecraft.world.entity.animal.horse.Llama ll) {
            ll.setCustomName(Component.literal("Piñata").withColor(0xFF55FF));
            ll.setCustomNameVisible(true);
            ll.addTag("jalb_pinata");
            ll.setGlowingTag(true);
        }
        pop(l, Vec3.atCenterOf(p), new ItemStack(Items.STICK));
    }

    static void onEntityDeath(net.minecraft.world.entity.LivingEntity e) {
        if (!(e.level() instanceof ServerLevel l) || !e.getTags().contains("jalb_pinata")) return;
        for (int i = 0; i < 12; i++) {
            int d = i * 2;
            LuckyEvents.later(1 + d, () -> pop(l, e.position().add(0, 1, 0), LuckyEvents.luckyItem(l)));
        }
        for (int i = 0; i < 4; i++) {
            net.minecraft.world.entity.projectile.FireworkRocketEntity fw = new net.minecraft.world.entity.projectile.FireworkRocketEntity(l, e.getX(), e.getY() + 1, e.getZ(), new ItemStack(Items.FIREWORK_ROCKET));
            l.addFreshEntity(fw);
        }
    }

    /** Patata caliente: si la sigues teniendo a los 10 segundos, explota. ¡Pásala! */
    static void hotPotato(ServerLevel l, BlockPos p, ServerPlayer pl) {
        ItemStack hp = new ItemStack(Items.BAKED_POTATO);
        hp.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Hot Potato").withColor(0xFF5500));
        net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
        t.putBoolean("jalb_hot", true);
        hp.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(t));
        if (!pl.getInventory().add(hp)) pop(l, pl.position(), hp);
        for (int s = 1; s <= 10; s++) {
            int left = 10 - s;
            LuckyEvents.later(s * 20, () -> {
                for (ServerPlayer q : l.getServer().getPlayerList().getPlayers()) {
                    var inv = q.getInventory();
                    for (int i = 0; i < inv.getContainerSize(); i++) {
                        ItemStack st = inv.getItem(i);
                        var cd = st.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                        if (cd == null || !cd.copyTag().getBoolean("jalb_hot")) continue;
                        if (left > 0) { q.playNotifySound(SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.MASTER, 1f, 2f - left * 0.1f); continue; }
                        inv.setItem(i, ItemStack.EMPTY);
                        q.serverLevel().explode(null, q.getX(), q.getY(), q.getZ(), 2.5f, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
                    }
                }
            });
        }
    }

    /** Intercambio: cambias de sitio con el jugador más cercano (o con un mob si no hay nadie). */
    static void swap(ServerLevel l, BlockPos p, ServerPlayer pl) {
        Entity other = null;
        double best = Double.MAX_VALUE;
        for (ServerPlayer q : l.players())
            if (q != pl && !q.isSpectator() && q.distanceToSqr(pl) < best) { best = q.distanceToSqr(pl); other = q; }
        if (other == null)
            for (Mob m : l.getEntitiesOfClass(Mob.class, pl.getBoundingBox().inflate(40)))
                if (m.distanceToSqr(pl) < best) { best = m.distanceToSqr(pl); other = m; }
        if (other == null) { randomTp(l, p, pl); return; }
        Vec3 a = pl.position(), b = other.position();
        pl.teleportTo(b.x, b.y, b.z);
        other.teleportTo(a.x, a.y, a.z);
        l.playSound(null, pl.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1f, 1f);
    }

    /** Revuelve el inventario (la barra rápida incluida). */
    static void shuffle(ServerLevel l, BlockPos p, ServerPlayer pl) {
        var inv = pl.getInventory();
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < 36; i++) items.add(inv.getItem(i));
        java.util.Collections.shuffle(items, R);
        for (int i = 0; i < 36; i++) inv.setItem(i, items.get(i));
        l.playSound(null, pl.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 1f, 0.5f);
    }

    /** Lluvia de patatas asadas (y alguna venenosa). */
    static void potatoRain(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 40; i++) {
            int d = i * 2;
            LuckyEvents.later(d, () -> {
                Vec3 v = pl.position().add(R.nextGaussian() * 3, 12 + R.nextInt(4), R.nextGaussian() * 3);
                ItemEntity e = new ItemEntity(l, v.x, v.y, v.z, new ItemStack(R.nextInt(8) == 0 ? Items.POISONOUS_POTATO : Items.BAKED_POTATO));
                e.setDefaultPickUpDelay();
                l.addFreshEntity(e);
            });
        }
    }

    /** Fiesta de pasteles: tartas con velas alrededor y fuegos artificiales. */
    static void cakeParty(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 6; i++) {
            BlockPos at = around(l, pl, 2, 5);
            l.setBlock(at, Blocks.CANDLE_CAKE.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, true), 3);
        }
        for (int i = 0; i < 6; i++) {
            int d = i * 8;
            LuckyEvents.later(d, () -> l.addFreshEntity(new net.minecraft.world.entity.projectile.FireworkRocketEntity(l,
                    pl.getX() + R.nextGaussian() * 3, pl.getY(), pl.getZ() + R.nextGaussian() * 3, new ItemStack(Items.FIREWORK_ROCKET))));
        }
        l.playSound(null, pl.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1f, 2f);
    }

    static void ghasts(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 2; i++) spawn(l, EntityType.GHAST, pl.blockPosition().offset(R.nextInt(21) - 10, 10 + R.nextInt(6), R.nextInt(21) - 10), pl);
    }

    /** Cerdos voladores. */
    static void flyingPigs(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 6; i++)
            if (spawn(l, EntityType.PIG, around(l, pl, 2, 6), null) instanceof Mob m) {
                m.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 200 + R.nextInt(200), 0));
                m.setCustomName(Component.literal("When pigs fly"));
            }
    }

    /** Muro de cristal tintado justo delante: hay que romperlo o rodearlo. */
    static void wall(ServerLevel l, BlockPos p, ServerPlayer pl) {
        Direction d = pl.getDirection(), sd = d.getClockWise();
        BlockPos o = pl.blockPosition().relative(d, 3);
        for (int w = -6; w <= 6; w++)
            for (int y = 0; y < 5; y++) {
                BlockPos at = o.relative(sd, w).above(y);
                if (l.getBlockState(at).canBeReplaced()) l.setBlock(at, Blocks.TINTED_GLASS.defaultBlockState(), 3);
            }
    }

    // =====================================================================
    // Aún más
    // =====================================================================
    /** Apocalipsis zombi: de todos los tipos. */
    static void zombieApocalypse(ServerLevel l, BlockPos p, ServerPlayer pl) {
        EntityType<?>[] t = {EntityType.ZOMBIE, EntityType.HUSK, EntityType.DROWNED, EntityType.ZOMBIE_VILLAGER, EntityType.ZOMBIFIED_PIGLIN, EntityType.ZOGLIN};
        for (int i = 0; i < 10 + R.nextInt(5); i++) {
            EntityType<?> tt = t[R.nextInt(t.length)];
            spawn(l, tt, around(l, pl, 4, 10), pl);
        }
        l.playSound(null, pl.blockPosition(), SoundEvents.ZOMBIE_VILLAGER_CONVERTED, SoundSource.HOSTILE, 2f, 0.6f);
    }

    /** Colmillos del evocador en círculos que se cierran sobre ti: ¡salta fuera! */
    static void evokerFangs(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int ring = 0; ring < 4; ring++) {
            double rad = 6 - ring * 1.5;
            int warm = 10 + ring * 8, n = (int) (rad * 5) + 4;
            for (int k = 0; k < n; k++) {
                double a = Math.PI * 2 * k / n;
                l.addFreshEntity(new net.minecraft.world.entity.projectile.EvokerFangs(l, pl.getX() + Math.cos(a) * rad, pl.getY(), pl.getZ() + Math.sin(a) * rad,
                        (float) a, warm, null));
            }
        }
        l.playSound(null, pl.blockPosition(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.HOSTILE, 2f, 1f);
    }

    /** Todos flotan un rato: tú y los mobs de alrededor. */
    static void levitation(ServerLevel l, BlockPos p, ServerPlayer pl) {
        pl.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 60, 1));
        pl.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 260, 0));
        for (var m : l.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, pl.getBoundingBox().inflate(20)))
            if (m != pl) m.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 100, 1));
    }

    /** Lluvia de oro. */
    static void goldenRain(ServerLevel l, BlockPos p, ServerPlayer pl) {
        Item[] g = {Items.GOLD_NUGGET, Items.GOLD_NUGGET, Items.GOLD_INGOT, Items.GOLDEN_APPLE, Items.GOLDEN_CARROT, Items.RAW_GOLD, Items.GOLD_BLOCK};
        for (int i = 0; i < 40; i++) {
            int d = i * 2;
            LuckyEvents.later(d, () -> {
                Vec3 v = pl.position().add(R.nextGaussian() * 3, 12 + R.nextInt(4), R.nextGaussian() * 3);
                ItemEntity e = new ItemEntity(l, v.x, v.y, v.z, new ItemStack(g[R.nextInt(g.length)], 1 + R.nextInt(3)));
                e.setDefaultPickUpDelay();
                l.addFreshEntity(e);
                l.sendParticles(ParticleTypes.WAX_ON, v.x, v.y, v.z, 2, 0.1, 0.1, 0.1, 0.01);
            });
        }
    }

    /** Un faro encendido con su pirámide de hierro (velocidad, fuerza, regeneración o salto). */
    static void beacon(ServerLevel l, BlockPos p, ServerPlayer pl) {
        BlockPos at = around(l, pl, 2, 4);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) l.setBlock(at.offset(x, 0, z), Blocks.IRON_BLOCK.defaultBlockState(), 3);
        BlockPos b = at.above();
        l.setBlock(b, Blocks.BEACON.defaultBlockState(), 3);
        for (int y = 2; y < 40; y++) if (!l.getBlockState(at.above(y)).isAir()) l.setBlock(at.above(y), Blocks.AIR.defaultBlockState(), 3);
        String[] fx = {"minecraft:speed", "minecraft:strength", "minecraft:jump_boost", "minecraft:haste", "minecraft:resistance"};
        if (l.getBlockEntity(b) instanceof net.minecraft.world.level.block.entity.BeaconBlockEntity be) {
            net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
            t.putString("primary_effect", fx[R.nextInt(fx.length)]);
            t.putString("secondary_effect", "minecraft:regeneration");
            be.loadWithComponents(t, l.registryAccess());
            be.setChanged();
        }
    }

    /** Cristales del End alrededor: si les pegas, explotan. */
    static void endCrystals(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 4; i++) {
            BlockPos at = around(l, pl, 3, 6);
            l.setBlock(at.below(), Blocks.OBSIDIAN.defaultBlockState(), 3);
            var c = new net.minecraft.world.entity.boss.enderdragon.EndCrystal(l, at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            c.setShowBottom(false);
            l.addFreshEntity(c);
        }
    }

    static void vexSwarm(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 6; i++) spawn(l, EntityType.VEX, pl.blockPosition().offset(R.nextInt(9) - 4, 3 + R.nextInt(3), R.nextInt(9) - 4), pl);
        l.playSound(null, pl.blockPosition(), SoundEvents.VEX_CHARGE, SoundSource.HOSTILE, 2f, 1f);
    }

    /** El Warden (muy raro). */
    static void warden(ServerLevel l, BlockPos p, ServerPlayer pl) {
        pl.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 400, 0));
        if (spawn(l, EntityType.WARDEN, around(l, pl, 8, 14), null) instanceof net.minecraft.world.entity.monster.warden.Warden w)
            w.increaseAngerAt(pl, 120, false);
        l.playSound(null, pl.blockPosition(), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 3f, 1f);
    }

    /** Lluvia de lucky blocks que caen del cielo (bloques que caen y se quedan). */
    static void luckyRain(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 6; i++) {
            int d = i * 6;
            LuckyEvents.later(d, () -> {
                BlockPos at = BlockPos.containing(pl.getX() + R.nextGaussian() * 4, pl.getY() + 15, pl.getZ() + R.nextGaussian() * 4);
                if (l.getBlockState(at).isAir())
                    net.minecraft.world.entity.item.FallingBlockEntity.fall(l, at, JustALuckyBlock.LUCKY_BLOCK.get().defaultBlockState());
            });
        }
    }

    /** Zoológico de huevos: te tira un montón de huevos que al romperse sueltan pollitos. */
    static void eggStorm(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 30; i++) {
            int d = i;
            LuckyEvents.later(d, () -> {
                var egg = new net.minecraft.world.entity.projectile.ThrownEgg(l, pl.getX() + R.nextGaussian() * 2, pl.getY() + 8, pl.getZ() + R.nextGaussian() * 2);
                egg.setDeltaMovement(R.nextGaussian() * 0.1, -0.5, R.nextGaussian() * 0.1);
                l.addFreshEntity(egg);
            });
        }
    }

    // ---------- tick ----------
    static void tick(net.minecraft.server.MinecraftServer server) {
        ticks++;
        if (ticks % 5 == 0 && !WELLS.isEmpty()) wellTick();
        if (ticks % 5 == 0 && !MAZES.isEmpty()) mazeTick(server);
    }

    static void clear() {
        WELLS.clear();
        MAZES.clear();
    }
}
