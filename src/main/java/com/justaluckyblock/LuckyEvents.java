package com.justaluckyblock;

import com.mojang.brigadier.arguments.BoolArgumentType;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Lo que pasa al romper un lucky block. 55 % suerte, 45 % mala suerte; dentro de cada lado, un evento al azar por peso.
 * Todo reconoce lo que haya en la instancia: mobs hostiles, efectos, menas, gemas, comida y armaduras de cualquier mod.
 */
public final class LuckyEvents {
    private LuckyEvents() {}

    private static final RandomSource R = RandomSource.create();

    // ---------- tareas con retraso (eventos que duran unos segundos) ----------
    private record Task(long at, Runnable run) {}
    private static final List<Task> TASKS = new ArrayList<>();
    private static long now;

    public static void later(int ticks, Runnable r) { TASKS.add(new Task(now + Math.max(1, ticks), r)); }

    private static void tick() {
        now++;
        if (TASKS.isEmpty()) return;
        List<Task> due = new ArrayList<>();
        TASKS.removeIf(t -> t.at <= now && due.add(t));
        for (Task t : due) {
            try { t.run.run(); } catch (Exception e) { JustALuckyBlock.LOG.warn("evento falló: {}", e.toString()); }
        }
    }

    // ---------- eventos ----------
    private record Ev(String id, int weight, Consumer<Ctx> run) {}
    private record Ctx(ServerLevel l, BlockPos p, ServerPlayer pl) {
        Vec3 c() { return Vec3.atCenterOf(p); }
    }

    private static final List<Ev> GOOD = List.of(
            new Ev("items", 30, LuckyEvents::items),
            new Ev("ore_rain", 8, LuckyEvents::oreRain),
            new Ev("food_rain", 6, LuckyEvents::foodRain),
            new Ev("treasure", 8, LuckyEvents::treasure),
            new Ev("xp", 6, LuckyEvents::xp),
            new Ev("blessing", 6, c -> effects(c, MobEffectCategory.BENEFICIAL)),
            new Ev("pets", 4, LuckyEvents::pets),
            new Ev("guardians", 4, LuckyEvents::guardians),
            new Ev("ore_pillar", 5, LuckyEvents::orePillar),
            new Ev("lucky_ring", 4, LuckyEvents::luckyRing),
            new Ev("kit", 6, LuckyEvents::kit),
            new Ev("party", 3, LuckyEvents::party),
            new Ev("elytra", 3, LuckyEvents::elytra),
            new Ev("totem", 2, LuckyEvents::totem),
            new Ev("feast", 3, LuckyEvents::feast),
            new Ev("chickens", 2, LuckyEvents::chickens));

    private static final List<Ev> BAD = List.of(
            new Ev("junk", 22, LuckyEvents::junk),
            new Ev("anvil", 8, LuckyEvents::anvil),
            new Ev("prison", 8, LuckyEvents::prison),
            new Ev("tnt", 7, LuckyEvents::tnt),
            new Ev("horde", 9, LuckyEvents::horde),
            new Ev("lightning", 5, LuckyEvents::lightning),
            new Ev("launch", 5, LuckyEvents::launch),
            new Ev("curse", 6, c -> effects(c, MobEffectCategory.HARMFUL)),
            new Ev("webs", 5, LuckyEvents::webs),
            new Ev("creepers", 4, LuckyEvents::creepers),
            new Ev("silverfish", 4, LuckyEvents::silverfish),
            new Ev("meteor", 5, LuckyEvents::meteor),
            new Ev("fake_treasure", 3, LuckyEvents::fakeTreasure),
            new Ev("gravel", 4, LuckyEvents::gravel),
            new Ev("aquarium", 5, LuckyEvents::aquarium),
            new Ev("tnt_ring", 4, LuckyEvents::tntRing),
            new Ev("crumble", 5, LuckyEvents::crumble),
            new Ev("miniboss", 6, LuckyEvents::miniboss),
            new Ev("patrol", 4, LuckyEvents::patrol),
            new Ev("witches", 3, LuckyEvents::witches),
            new Ev("phantoms", 3, LuckyEvents::phantoms),
            new Ev("bees", 3, LuckyEvents::bees),
            new Ev("darkness", 3, LuckyEvents::darkness),
            new Ev("tick_rush", 1, LuckyEvents::tickRush));

    /** true mientras el servidor va a 500 ticks/s: el siguiente lucky block roto lo devuelve a 20. */
    private static boolean fastTick;

    public static void open(ServerLevel l, BlockPos p, ServerPlayer pl) {
        boolean wasFast = fastTick;
        if (fastTick) {
            fastTick = false;
            l.getServer().tickRateManager().setTickRate(20f);
            l.getServer().getPlayerList().broadcastSystemMessage(Component.translatable("msg.justaluckyblock.tick_normal").withColor(0x55FFFF), false);
        }
        if (LuckyGame.racing() && R.nextInt(100) == 0) {   // ¡estrella!
            LuckyGame.star(pl, "lucky");
            l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 40, 0.4, 0.6, 0.4, 0.3);
            return;
        }
        boolean lucky = R.nextFloat() < 0.55f;
        Ev ev = pick(lucky ? GOOD : BAD);
        while (ev.id.equals("crumble") && roofed(l, pl)) ev = pick(BAD);   // nunca dentro de un túnel
        while (wasFast && ev.id.equals("tick_rush")) ev = pick(BAD);
        Ctx c = new Ctx(l, p, pl);
        l.sendParticles(lucky ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.ANGRY_VILLAGER, c.c().x, c.c().y, c.c().z, 12, 0.4, 0.4, 0.4, 0.1);
        l.playSound(null, p, lucky ? SoundEvents.PLAYER_LEVELUP : SoundEvents.WITCH_CELEBRATE, SoundSource.BLOCKS, 1f, lucky ? 1.4f : 0.9f);
        pl.displayClientMessage(Component.translatable(lucky ? "msg.justaluckyblock.lucky" : "msg.justaluckyblock.unlucky",
                Component.translatable("event.justaluckyblock." + ev.id)).withColor(lucky ? 0x55FF55 : 0xFF5555), true);
        ev.run.accept(c);
    }

    /** ¿Hay techo encima del jugador (túnel)? */
    private static boolean roofed(ServerLevel l, ServerPlayer pl) {
        for (int y = 2; y <= 8; y++) if (!l.getBlockState(pl.blockPosition().above(y)).isAir()) return true;
        return false;
    }

    private static Ev pick(List<Ev> evs) {
        int total = 0;
        for (Ev e : evs) total += e.weight;
        int k = R.nextInt(total);
        for (Ev e : evs) if ((k -= e.weight) < 0) return e;
        return evs.get(0);
    }

    // ===== buenos =====
    private static void items(Ctx c) {
        int n = 1 + R.nextInt(3);
        for (int i = 0; i < n; i++) later(1 + i * 6, () -> pop(c.l, c.c(), luckyStack(c.l, LuckyPool.lucky())));
    }

    private static void oreRain(Ctx c) {
        List<Item> ores = fromTags(Tags.Items.GEMS, Tags.Items.INGOTS, Tags.Items.RAW_MATERIALS, Tags.Items.NUGGETS);
        if (ores.isEmpty()) ores = List.of(Items.DIAMOND, Items.EMERALD, Items.GOLD_INGOT, Items.IRON_INGOT);
        rain(c, ores, 30 + R.nextInt(20));
    }

    private static void foodRain(Ctx c) {
        List<Item> food = new ArrayList<>();
        for (Item it : pool()) {
            var f = it.getDefaultInstance().get(DataComponents.FOOD);
            if (f != null && f.nutrition() >= 4) food.add(it);
        }
        if (food.isEmpty()) food = List.of(Items.COOKED_BEEF, Items.BREAD, Items.GOLDEN_CARROT, Items.COOKED_PORKCHOP);
        rain(c, food, 20 + R.nextInt(15));
    }

    private static void rain(Ctx c, List<Item> items, int n) {
        for (int i = 0; i < n; i++) {
            later(i * 3, () -> {
                Vec3 v = c.pl.position().add(R.nextGaussian() * 3, 12 + R.nextInt(4), R.nextGaussian() * 3);
                ItemEntity e = new ItemEntity(c.l, v.x, v.y, v.z, new ItemStack(items.get(R.nextInt(items.size())), 1 + R.nextInt(3)));
                e.setDefaultPickUpDelay();
                c.l.addFreshEntity(e);
                c.l.sendParticles(ParticleTypes.END_ROD, v.x, v.y, v.z, 2, 0.1, 0.1, 0.1, 0.01);
            });
        }
    }

    private static void treasure(Ctx c) {
        c.l.setBlock(c.p, Blocks.CHEST.defaultBlockState(), 3);
        if (c.l.getBlockEntity(c.p) instanceof ChestBlockEntity ch) {
            int n = 4 + R.nextInt(7);
            for (int i = 0; i < n; i++) ch.setItem(R.nextInt(27), luckyStack(c.l, LuckyPool.lucky()));
        }
        c.l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, c.c().x, c.c().y + 0.5, c.c().z, 30, 0.4, 0.5, 0.4, 0.2);
    }

    private static void xp(Ctx c) {
        for (int i = 0; i < 25; i++) later(i * 2, () -> ExperienceOrb.award(c.l, c.c().add(0, 0.5, 0), 5 + R.nextInt(20)));
    }

    private static void effects(Ctx c, MobEffectCategory cat) {
        List<Holder.Reference<MobEffect>> fx = BuiltInRegistries.MOB_EFFECT.holders().filter(h -> h.value().getCategory() == cat).toList();
        if (fx.isEmpty()) return;
        int n = 2 + R.nextInt(3);
        boolean bad = cat == MobEffectCategory.HARMFUL;
        for (int i = 0; i < n; i++) {
            Holder<MobEffect> h = fx.get(R.nextInt(fx.size()));
            int dur = h.value().isInstantenous() ? 1 : (bad ? 200 + R.nextInt(400) : 600 + R.nextInt(1800));
            c.pl.addEffect(new MobEffectInstance(h, dur, R.nextInt(bad ? 2 : 3)));
        }
    }

    private static void pets(Ctx c) {
        for (int i = 0; i < 3; i++) {
            EntityType<? extends TamableAnimal> t = i < 2 ? EntityType.WOLF : EntityType.CAT;
            BlockPos at = around(c, 1, 3);
            if (at != null && t.create(c.l) instanceof TamableAnimal a) {
                a.moveTo(Vec3.atBottomCenterOf(at));
                a.tame(c.pl);
                c.l.addFreshEntity(a);
                c.l.sendParticles(ParticleTypes.HEART, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0);
            }
        }
    }

    private static void guardians(Ctx c) {
        BlockPos at = around(c, 2, 3);
        if (at != null && EntityType.IRON_GOLEM.create(c.l) instanceof IronGolem g) {
            g.setPlayerCreated(true);
            g.moveTo(Vec3.atBottomCenterOf(at));
            c.l.addFreshEntity(g);
        }
        for (int i = 0; i < 2; i++) spawn(c, EntityType.SNOW_GOLEM, around(c, 1, 3), false);
    }

    private static void orePillar(Ctx c) {
        List<Block> ores = blocksFromTags(Tags.Blocks.ORES, Tags.Blocks.STORAGE_BLOCKS);
        if (ores.isEmpty()) return;
        int h = 3 + R.nextInt(4);
        for (int i = 0; i < h; i++) {
            BlockPos at = c.p.above(i);
            if (c.l.getBlockState(at).canBeReplaced()) c.l.setBlock(at, ores.get(R.nextInt(ores.size())).defaultBlockState(), 3);
        }
    }

    private static void luckyRing(Ctx c) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos at = c.p.relative(d, 2);
            if (c.l.getBlockState(at).canBeReplaced() && !c.l.getBlockState(at.below()).canBeReplaced())
                c.l.setBlock(at, JustALuckyBlock.LUCKY_BLOCK.get().defaultBlockState(), 3);
        }
        c.l.setBlock(c.p, JustALuckyBlock.LUCKY_BLOCK.get().defaultBlockState(), 3);
    }

    /** Armadura completa (de cualquier mod, puede salir mezclada) + un arma, con encantamientos al azar. */
    private static void kit(Ctx c) {
        List<List<Item>> slots = new ArrayList<>();
        for (int i = 0; i < 5; i++) slots.add(new ArrayList<>());
        for (Item it : pool()) {
            if (it instanceof ArmorItem a) {
                int k = switch (a.getType()) { case HELMET -> 0; case CHESTPLATE -> 1; case LEGGINGS -> 2; case BOOTS -> 3; default -> -1; };
                if (k >= 0) slots.get(k).add(it);
            } else if (it instanceof SwordItem || it instanceof AxeItem || it instanceof TridentItem || it instanceof ProjectileWeaponItem) {
                slots.get(4).add(it);
            }
        }
        int i = 0;
        for (List<Item> s : slots) {
            if (s.isEmpty()) continue;
            ItemStack st = enchant(c.l, new ItemStack(s.get(R.nextInt(s.size()))));
            later(1 + i++ * 5, () -> pop(c.l, c.c(), st));
        }
    }

    private static void party(Ctx c) {
        for (int i = 0; i < 8; i++) {
            later(i * 5, () -> {
                IntList cols = IntList.of(R.nextInt(0xFFFFFF), R.nextInt(0xFFFFFF));
                FireworkExplosion ex = new FireworkExplosion(FireworkExplosion.Shape.values()[R.nextInt(FireworkExplosion.Shape.values().length)],
                        cols, IntList.of(), R.nextBoolean(), R.nextBoolean());
                ItemStack fw = new ItemStack(Items.FIREWORK_ROCKET);
                fw.set(DataComponents.FIREWORKS, new Fireworks(1 + R.nextInt(2), List.of(ex)));
                Vec3 v = c.c().add(R.nextGaussian() * 2, 0, R.nextGaussian() * 2);
                c.l.addFreshEntity(new FireworkRocketEntity(c.l, v.x, v.y, v.z, fw));
            });
        }
        Item[] gift = {Items.DIAMOND, Items.EMERALD, Items.GOLD_INGOT};
        for (int i = 0; i < 3 + R.nextInt(4); i++) pop(c.l, c.c(), new ItemStack(gift[R.nextInt(gift.length)]));
    }

    // ===== malos =====
    private static void junk(Ctx c) {
        int n = 1 + R.nextInt(4);
        for (int i = 0; i < n; i++) later(1 + i * 5, () -> pop(c.l, c.c(), luckyStack(c.l, LuckyPool.unlucky())));
    }

    /** Jaula de barrotes alrededor del jugador y yunques cayéndole encima. */
    private static void anvil(Ctx c) {
        BlockPos f = c.pl.blockPosition();
        for (int y = 0; y < 3; y++) c.l.setBlock(f.above(y), Blocks.AIR.defaultBlockState(), 3);
        c.pl.teleportTo(f.getX() + 0.5, f.getY(), f.getZ() + 0.5);
        c.pl.setDeltaMovement(Vec3.ZERO);
        c.pl.hurtMarked = true;
        for (int x = -1; x <= 1; x++)          // jaula cuadrada de 3x3 (los 8 bloques alrededor), 3 de alto
            for (int z = -1; z <= 1; z++)
                for (int y = 0; y < 3; y++)
                    if (x != 0 || z != 0) put(c, f.offset(x, y, z), Blocks.IRON_BARS.defaultBlockState());
        int n = 2 + R.nextInt(3);
        for (int i = 0; i < n; i++) {
            later(6 + i * 10, () -> {
                BlockPos top = f.above(7);
                if (!c.l.getBlockState(top).isAir()) return;
                FallingBlockEntity fb = FallingBlockEntity.fall(c.l, top, Blocks.ANVIL.defaultBlockState());
                fb.setHurtsEntities(2f, 40);
            });
        }
    }

    /** Caja cerrada alrededor del jugador: hay que romper los bloques para salir (algunos traen pececillos de plata). */
    private static void prison(Ctx c) {
        BlockState[] mats = {Blocks.STONE.defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState(), Blocks.DEEPSLATE.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState(), Blocks.STONE_BRICKS.defaultBlockState(), Blocks.MOSSY_COBBLESTONE.defaultBlockState(),
                Blocks.INFESTED_STONE.defaultBlockState(), Blocks.TUFF.defaultBlockState()};
        BlockPos f = c.pl.blockPosition();
        c.pl.teleportTo(f.getX() + 0.5, f.getY(), f.getZ() + 0.5);
        for (int x = -2; x <= 2; x++)
            for (int y = -1; y <= 3; y++)
                for (int z = -2; z <= 2; z++) {
                    boolean wall = Math.abs(x) == 2 || Math.abs(z) == 2 || y == -1 || y == 3;
                    BlockPos at = f.offset(x, y, z);
                    if (wall) { if (y != -1 || c.l.getBlockState(at).canBeReplaced()) put(c, at, mats[R.nextInt(mats.length)]); }
                    else if (c.l.getBlockState(at).canBeReplaced() || c.l.getBlockState(at).is(JustALuckyBlock.LUCKY_BLOCK.get()))
                        c.l.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
                }
        c.l.setBlock(f.offset(1, 0, 1), Blocks.TORCH.defaultBlockState(), 3);
    }

    private static void tnt(Ctx c) {
        int n = 4 + R.nextInt(5);
        for (int i = 0; i < n; i++) {
            BlockPos at = around(c, 2, 5);
            if (at == null) continue;
            PrimedTnt t = new PrimedTnt(c.l, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, null);
            t.setFuse(40 + R.nextInt(40));
            c.l.addFreshEntity(t);
        }
        for (int i = 0; i < 2; i++) {
            PrimedTnt t = new PrimedTnt(c.l, c.pl.getX() + R.nextGaussian(), c.pl.getY() + 15, c.pl.getZ() + R.nextGaussian(), null);
            t.setFuse(60);
            c.l.addFreshEntity(t);
        }
        c.l.playSound(null, c.p, SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1f, 1f);
    }

    /** Anillo de mobs hostiles (de cualquier mod, sin jefes) rodeando al jugador. */
    private static void horde(Ctx c) {
        List<EntityType<?>> types = hostiles();
        if (types.isEmpty()) return;
        int n = 6 + R.nextInt(7);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            BlockPos at = ground(c.l, Mth.floor(c.pl.getX() + Math.cos(a) * 6), c.pl.getBlockY(), Mth.floor(c.pl.getZ() + Math.sin(a) * 6));
            if (at == null) at = around(c, 2, 4);
            spawn(c, types.get(R.nextInt(types.size())), at, true);
        }
    }

    private static void lightning(Ctx c) {
        int n = 3 + R.nextInt(3);
        for (int i = 0; i < n; i++) {
            boolean last = i == n - 1 && R.nextBoolean();
            later(i * 12, () -> {
                Vec3 v = last ? c.pl.position() : c.pl.position().add(R.nextGaussian() * 4, 0, R.nextGaussian() * 4);
                Entity b = EntityType.LIGHTNING_BOLT.create(c.l);
                if (b == null) return;
                b.moveTo(v.x, v.y, v.z);
                c.l.addFreshEntity(b);
            });
        }
    }

    private static void launch(Ctx c) {
        c.pl.setDeltaMovement(R.nextGaussian() * 0.2, 4.5 + R.nextDouble() * 1.5, R.nextGaussian() * 0.2);
        c.pl.hurtMarked = true;
        ItemStack bucket = new ItemStack(R.nextInt(4) == 0 ? Items.LAVA_BUCKET : Items.WATER_BUCKET);   // water drop… o no
        later(10, () -> {
            if (c.pl.getMainHandItem().isEmpty()) c.pl.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, bucket);
            else if (!c.pl.getInventory().add(bucket)) c.pl.drop(bucket, false);
        });
        c.l.sendParticles(ParticleTypes.CLOUD, c.pl.getX(), c.pl.getY(), c.pl.getZ(), 20, 0.3, 0.1, 0.3, 0.1);
        c.l.playSound(null, c.pl.blockPosition(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1f, 0.6f);
    }

    private static void webs(Ctx c) {
        BlockPos f = c.pl.blockPosition();
        for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++)
                for (int y = 0; y < 2; y++) put(c, f.offset(x, y, z), Blocks.COBWEB.defaultBlockState());
        for (int i = 0; i < 3 + R.nextInt(2); i++) spawn(c, EntityType.CAVE_SPIDER, around(c, 2, 4), true);
    }

    private static void creepers(Ctx c) {
        for (int i = 0; i < 1 + R.nextInt(2); i++) {
            BlockPos at = around(c, 2, 3);
            if (at == null) continue;
            CompoundTag t = new CompoundTag();
            t.putString("id", "minecraft:creeper");
            t.putBoolean("powered", true);
            EntityType.create(t, c.l).ifPresent(e -> {
                e.moveTo(Vec3.atBottomCenterOf(at));
                if (e instanceof Mob m) m.setTarget(c.pl);
                c.l.addFreshEntity(e);
            });
        }
    }

    private static void silverfish(Ctx c) {
        for (int i = 0; i < 6 + R.nextInt(5); i++) spawn(c, i % 4 == 3 ? EntityType.ENDERMITE : EntityType.SILVERFISH, around(c, 1, 3), true);
    }

    /** Bolas de fuego cayendo del cielo alrededor del jugador. */
    private static void meteor(Ctx c) {
        int n = 18 + R.nextInt(12);
        for (int i = 0; i < n; i++) {
            later(i * 4, () -> {
                CompoundTag t = new CompoundTag();
                t.putString("id", "minecraft:fireball");
                t.putInt("ExplosionPower", 1 + R.nextInt(3));
                EntityType.create(t, c.l).ifPresent(e -> {
                    Vec3 target = c.pl.position().add(R.nextGaussian() * 7, 0, R.nextGaussian() * 7);
                    e.moveTo(target.x + R.nextGaussian() * 4, target.y + 35, target.z + R.nextGaussian() * 4);
                    e.setDeltaMovement(target.subtract(e.position()).normalize().scale(1.8));
                    c.l.addFreshEntity(e);
                });
            });
        }
    }

    /** Cofre trampa con un diamante de cebo… y TNT debajo. */
    private static void fakeTreasure(Ctx c) {
        c.l.setBlock(c.p, Blocks.TRAPPED_CHEST.defaultBlockState(), 3);
        c.l.setBlock(c.p.below(), Blocks.TNT.defaultBlockState(), 3);
        if (c.l.getBlockEntity(c.p) instanceof ChestBlockEntity ch) {
            ch.setItem(13, new ItemStack(Items.DIAMOND));
            for (int i = 0; i < 3; i++) ch.setItem(R.nextInt(27), luckyStack(c.l, LuckyPool.unlucky()));
        }
    }

    private static void gravel(Ctx c) {
        BlockPos f = c.pl.blockPosition();
        for (int y = 4; y < 10; y++) put(c, f.above(y), (y % 2 == 0 ? Blocks.GRAVEL : Blocks.SAND).defaultBlockState());
    }

    // ===== nuevos: buenos =====
    private static void elytra(Ctx c) {
        pop(c.l, c.c(), enchant(c.l, new ItemStack(Items.ELYTRA)));
        pop(c.l, c.c(), new ItemStack(Items.FIREWORK_ROCKET, 32));
    }

    private static void totem(Ctx c) {
        pop(c.l, c.c(), new ItemStack(Items.TOTEM_OF_UNDYING));
        c.pl.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, 200, 1));
    }

    private static void feast(Ctx c) {
        pop(c.l, c.c(), new ItemStack(Items.GOLDEN_APPLE, 2 + R.nextInt(4)));
        if (R.nextInt(5) == 0) pop(c.l, c.c(), new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
        pop(c.l, c.c(), new ItemStack(Items.ENDER_PEARL, 4 + R.nextInt(12)));
        c.l.setBlock(c.p, Blocks.CAKE.defaultBlockState(), 3);
    }

    private static void chickens(Ctx c) {
        for (int i = 0; i < 25; i++) later(i * 2, () -> {
            Entity e = EntityType.CHICKEN.create(c.l);
            if (e == null) return;
            e.moveTo(c.pl.getX() + R.nextGaussian() * 3, c.pl.getY() + 14, c.pl.getZ() + R.nextGaussian() * 3);
            c.l.addFreshEntity(e);
        });
    }

    // ===== nuevos: malos =====
    /** Cubo de obsidiana lleno de agua con el jugador dentro. Un bloque de lana negra (rompible) es la salida. */
    private static void aquarium(Ctx c) {
        BlockPos f = c.pl.blockPosition();
        c.pl.teleportTo(f.getX() + 0.5, f.getY(), f.getZ() + 0.5);
        int weak = R.nextInt(4);
        for (int x = -2; x <= 2; x++)
            for (int y = -1; y <= 3; y++)
                for (int z = -2; z <= 2; z++) {
                    BlockPos at = f.offset(x, y, z);
                    if (c.l.getBlockEntity(at) != null || c.l.getBlockState(at).is(Blocks.BEDROCK)) continue;
                    boolean wall = Math.abs(x) == 2 || Math.abs(z) == 2 || y == -1 || y == 3;
                    BlockState s = !wall ? Blocks.WATER.defaultBlockState() : Blocks.OBSIDIAN.defaultBlockState();
                    if (wall && y == 1 && (weak == 0 && x == 2 && z == 0 || weak == 1 && x == -2 && z == 0
                            || weak == 2 && z == 2 && x == 0 || weak == 3 && z == -2 && x == 0)) s = Blocks.BLACK_WOOL.defaultBlockState();
                    c.l.setBlock(at, s, 3);
                }
    }

    /** Anillos con más de cien TNT encendidas sobre el jugador. */
    private static void tntRing(Ctx c) {
        Vec3 o = c.pl.position();
        int total = 0;
        for (int ring = 0; ring < 4; ring++) {
            double rad = 2.5 + ring * 2;
            int n = 14 + ring * 10;
            for (int i = 0; i < n; i++) {
                double a = Math.PI * 2 * i / n;
                PrimedTnt t = new PrimedTnt(c.l, o.x + Math.cos(a) * rad, o.y + 7 + ring, o.z + Math.sin(a) * rad, null);
                t.setFuse(50 + R.nextInt(40));
                c.l.addFreshEntity(t);
                total++;
            }
        }
        c.l.playSound(null, c.pl.blockPosition(), SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 2f, 0.8f);
        JustALuckyBlock.LOG.debug("tnt_ring: {} TNT", total);
    }

    /** El camino de delante se desmorona y deja solo piedras sueltas para hacer parkour. */
    private static void crumble(Ctx c) {
        Vec3 look = c.pl.getLookAngle().multiply(1, 0, 1);
        if (look.lengthSqr() < 1e-4) look = new Vec3(1, 0, 0);
        Vec3 fw = look.normalize(), side = new Vec3(-fw.z, 0, fw.x);
        int fy = c.pl.getBlockY();
        Set<Long> keep = new HashSet<>();
        int lat = 0;
        for (int d = 3; d <= 24; d += 3) {   // piedras de paso cada 3 bloques, algo desviadas
            lat = Mth.clamp(lat + R.nextInt(3) - 1, -2, 2);
            Vec3 v = c.pl.position().add(fw.scale(d)).add(side.scale(lat));
            keep.add(BlockPos.asLong(Mth.floor(v.x), 0, Mth.floor(v.z)));
        }
        Set<Long> done = new HashSet<>();
        Vec3 base = c.pl.position();
        for (int d = 2; d <= 25; d++) {
            int dd = d;
            later(d * 2, () -> {
                for (double w = -5.5; w <= 5.5; w += 0.5) {
                    Vec3 q = base.add(fw.scale(dd)).add(side.scale(w));
                    int x = Mth.floor(q.x), z = Mth.floor(q.z);
                    long k = BlockPos.asLong(x, 0, z);
                    if (keep.contains(k) || !done.add(k)) continue;
                    for (int y = fy - 1; y >= fy - 3; y--) {
                        BlockPos bp = new BlockPos(x, y, z);
                        BlockState st = c.l.getBlockState(bp);
                        if (st.isAir() || c.l.getBlockEntity(bp) != null) continue;
                        if (y == fy - 1) FallingBlockEntity.fall(c.l, bp, st);
                        else c.l.setBlock(bp, Blocks.AIR.defaultBlockState(), 3);
                    }
                }
            });
        }
        c.l.playSound(null, c.pl.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.6f, 0.5f);
    }

    // ----- minijefes -----
    private record Boss(Mob m, net.minecraft.server.level.ServerBossEvent bar, java.util.UUID target) {}
    private static final List<Boss> BOSSES = new ArrayList<>();
    private static final String[] TITLES = {"swift", "giant", "berserk", "shadow", "iron", "plague"};

    /** Un mob hostil al azar convertido en minijefe: mucha vida, rápido, fuerte, armado, con barra de jefe. */
    private static Mob makeBoss(Ctx c, EntityType<?> t, BlockPos at, boolean leader) {
        if (at == null) return null;
        Entity e;
        try { e = t.create(c.l); } catch (Exception ex) { return null; }
        if (!(e instanceof Mob m)) return null;
        m.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, R.nextFloat() * 360, 0);
        m.finalizeSpawn(c.l, c.l.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null);
        String title = TITLES[R.nextInt(TITLES.length)];
        double hp = leader ? 80 + R.nextInt(120) : 40 + R.nextInt(40);
        attr(m, net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH, hp);
        m.setHealth(m.getMaxHealth());
        mul(m, net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED, title.equals("swift") ? 2.0 : 1.4);
        add(m, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE, title.equals("berserk") ? 10 : 5);
        attr(m, net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE, 96);
        attr(m, net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE, 0.8);
        if (title.equals("giant") || leader) attr(m, net.minecraft.world.entity.ai.attributes.Attributes.SCALE, title.equals("giant") ? 2.0 : 1.4);
        if (title.equals("iron")) attr(m, net.minecraft.world.entity.ai.attributes.Attributes.ARMOR, 20);
        m.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED, -1, title.equals("swift") ? 2 : 1));
        m.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_BOOST, -1, 1));
        m.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, -1, 0));
        if (title.equals("shadow")) m.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.INVISIBILITY, -1, 0));
        if (title.equals("berserk")) m.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE, -1, 1));
        Item[][] armor = {{Items.IRON_HELMET, Items.DIAMOND_HELMET, Items.NETHERITE_HELMET}, {Items.IRON_CHESTPLATE, Items.DIAMOND_CHESTPLATE, Items.NETHERITE_CHESTPLATE},
                {Items.IRON_LEGGINGS, Items.DIAMOND_LEGGINGS, Items.NETHERITE_LEGGINGS}, {Items.IRON_BOOTS, Items.DIAMOND_BOOTS, Items.NETHERITE_BOOTS}};
        net.minecraft.world.entity.EquipmentSlot[] slots = {net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST,
                net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET};
        for (int i = 0; i < 4; i++) {
            m.setItemSlot(slots[i], enchant(c.l, new ItemStack(armor[i][R.nextInt(3)])));
            m.setDropChance(slots[i], 0.15f);
        }
        if (m.getMainHandItem().isEmpty()) m.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
                enchant(c.l, new ItemStack(R.nextBoolean() ? Items.DIAMOND_SWORD : Items.NETHERITE_AXE)));
        Component name = Component.translatable("boss.justaluckyblock." + title, t.getDescription())
                .withStyle(leader ? net.minecraft.ChatFormatting.GOLD : net.minecraft.ChatFormatting.RED);
        m.setCustomName(name);
        m.setCustomNameVisible(true);
        m.setPersistenceRequired();
        m.setGlowingTag(leader);
        m.setTarget(c.pl);
        c.l.addFreshEntity(m);
        c.l.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, m.getX(), m.getY() + 1, m.getZ(), 30, 0.4, 0.8, 0.4, 0.05);
        if (leader || BOSSES.size() < 12) {
            var bar = new net.minecraft.server.level.ServerBossEvent(name, leader ? net.minecraft.world.BossEvent.BossBarColor.YELLOW
                    : net.minecraft.world.BossEvent.BossBarColor.RED, net.minecraft.world.BossEvent.BossBarOverlay.NOTCHED_10);
            bar.addPlayer(c.pl);
            BOSSES.add(new Boss(m, bar, c.pl.getUUID()));
        }
        return m;
    }

    private static void attr(Mob m, Holder<net.minecraft.world.entity.ai.attributes.Attribute> a, double v) {
        var i = m.getAttribute(a);
        if (i != null) i.setBaseValue(v);
    }

    private static void mul(Mob m, Holder<net.minecraft.world.entity.ai.attributes.Attribute> a, double k) {
        var i = m.getAttribute(a);
        if (i != null) i.setBaseValue(i.getBaseValue() * k);
    }

    private static void add(Mob m, Holder<net.minecraft.world.entity.ai.attributes.Attribute> a, double k) {
        var i = m.getAttribute(a);
        if (i != null) i.setBaseValue(i.getBaseValue() + k);
    }

    private static void miniboss(Ctx c) {
        List<EntityType<?>> types = hostiles();
        if (!types.isEmpty()) makeBoss(c, types.get(R.nextInt(types.size())), around(c, 3, 6), true);
        c.l.playSound(null, c.pl.blockPosition(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 0.7f, 1.3f);
    }

    /** Patrulla: un capitán minijefe con estandarte y su escolta, todos del mismo tipo de mob. */
    private static void patrol(Ctx c) {
        List<EntityType<?>> types = hostiles();
        if (types.isEmpty()) return;
        EntityType<?> t = R.nextInt(3) == 0 ? EntityType.PILLAGER : types.get(R.nextInt(types.size()));
        Mob cap = makeBoss(c, t, around(c, 4, 7), true);
        if (cap != null) {
            cap.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD,
                    net.minecraft.world.entity.raid.Raid.getLeaderBannerInstance(c.l.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN)));
            cap.setDropChance(net.minecraft.world.entity.EquipmentSlot.HEAD, 1f);
        }
        for (int i = 0; i < 4 + R.nextInt(3); i++) makeBoss(c, t, around(c, 3, 7), false);
        c.l.playSound(null, c.pl.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 2f, 1f);
    }

    private static void bossTick(ServerLevel l) {
        for (var it = BOSSES.iterator(); it.hasNext(); ) {
            Boss b = it.next();
            if (!b.m.isAlive() || b.m.isRemoved()) {
                b.bar.removeAllPlayers();
                it.remove();
                continue;
            }
            b.bar.setProgress(Mth.clamp(b.m.getHealth() / b.m.getMaxHealth(), 0f, 1f));
            if (b.m.level() instanceof ServerLevel bl) {
                for (ServerPlayer p : bl.players()) {
                    if (p.distanceToSqr(b.m) < 64 * 64) b.bar.addPlayer(p); else b.bar.removePlayer(p);
                }
                if (b.m.getTarget() == null && bl.getPlayerByUUID(b.target) instanceof ServerPlayer sp && sp.isAlive() && !sp.isCreative())
                    b.m.setTarget(sp);
            }
        }
    }

    private static void witches(Ctx c) {
        for (int i = 0; i < 3; i++) spawn(c, EntityType.WITCH, around(c, 3, 6), true);
    }

    private static void phantoms(Ctx c) {
        for (int i = 0; i < 4; i++) {
            Entity e = EntityType.PHANTOM.create(c.l);
            if (!(e instanceof Mob m)) continue;
            m.moveTo(c.pl.getX() + R.nextGaussian() * 6, c.pl.getY() + 12, c.pl.getZ() + R.nextGaussian() * 6);
            m.setTarget(c.pl);
            c.l.addFreshEntity(m);
        }
    }

    private static void bees(Ctx c) {
        for (int i = 0; i < 6; i++) {
            Entity e = EntityType.BEE.create(c.l);
            if (!(e instanceof net.minecraft.world.entity.animal.Bee b)) continue;
            b.moveTo(c.c().x + R.nextGaussian(), c.c().y + 1, c.c().z + R.nextGaussian());
            b.setRemainingPersistentAngerTime(600);
            b.setPersistentAngerTarget(c.pl.getUUID());
            b.setTarget(c.pl);
            c.l.addFreshEntity(b);
        }
    }

    private static void darkness(Ctx c) {
        c.pl.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.DARKNESS, 300, 0));
        c.pl.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.BLINDNESS, 100, 0));
        c.l.playSound(null, c.pl.blockPosition(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 1.5f, 1f);
        later(40, () -> c.l.playSound(null, c.pl.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 2f, 1f));
        for (int i = 0; i < 2; i++) spawn(c, EntityType.ZOMBIE, around(c, 2, 4), true);
    }

    /** Muy raro: el juego se acelera a 500 ticks por segundo hasta que se rompa el siguiente lucky block. */
    private static void tickRush(Ctx c) {
        fastTick = true;
        c.l.getServer().tickRateManager().setTickRate(500f);
        c.l.getServer().getPlayerList().broadcastSystemMessage(Component.translatable("msg.justaluckyblock.tick_fast").withColor(0xFF55FF), false);
    }

    // ---------- ítems y encantamientos ----------
    private static ItemStack luckyStack(ServerLevel l, List<Item> from) {
        if (from.isEmpty()) return new ItemStack(Items.STICK);
        Item it = from.get(R.nextInt(from.size()));
        ItemStack st = new ItemStack(it);
        if (st.getMaxStackSize() > 1) st.setCount(1 + R.nextInt(Math.min(st.getMaxStackSize(), 16)));
        return enchant(l, st);
    }

    /**
     * 50 %: sin encantar. 50 %: encantamientos al azar compatibles con el ítem (si tiene alguno):
     * pocos o muchos, de nivel bajo, al azar o al máximo. Modo loco: niveles por encima del límite (hasta 255)
     * y sin respetar incompatibilidades.
     */
    public static ItemStack enchant(ServerLevel l, ItemStack st) {
        if (R.nextBoolean()) return st;
        boolean book = st.is(Items.ENCHANTED_BOOK);
        List<Holder<Enchantment>> cand = new ArrayList<>();
        l.registryAccess().registryOrThrow(Registries.ENCHANTMENT).holders().forEach(h -> {
            if (book || h.value().canEnchant(st)) cand.add(h);
        });
        if (cand.isEmpty()) return st;
        Collections.shuffle(cand, new java.util.Random(R.nextLong()));
        double q = R.nextDouble();
        int n = Math.min(cand.size(), q < 0.4 ? 1 + R.nextInt(2) : q < 0.75 ? 2 + R.nextInt(3) : 1 + R.nextInt(cand.size()));
        int style = R.nextInt(3);   // 0 = niveles bajos, 1 = al azar, 2 = al máximo
        boolean crazy = LuckyPool.crazy;
        List<Holder<Enchantment>> chosen = new ArrayList<>();
        for (Holder<Enchantment> h : cand) {
            if (chosen.size() >= n) break;
            if (!crazy && !chosen.stream().allMatch(o -> Enchantment.areCompatible(o, h))) continue;
            chosen.add(h);
        }
        EnchantmentHelper.updateEnchantments(st, m -> {
            for (Holder<Enchantment> h : chosen) {
                int max = h.value().getMaxLevel();
                int lv = style == 0 ? 1 : style == 2 ? max : 1 + R.nextInt(max);
                if (crazy && R.nextInt(4) != 0) lv = R.nextBoolean() ? max + 1 + R.nextInt(50) : 50 + R.nextInt(206);
                m.set(h, Math.min(255, lv));
            }
        });
        return st;
    }

    // ---------- utilidades ----------
    private static void pop(ServerLevel l, Vec3 at, ItemStack st) {
        ItemEntity e = new ItemEntity(l, at.x, at.y, at.z, st);
        e.setDeltaMovement(R.nextGaussian() * 0.08, 0.3, R.nextGaussian() * 0.08);
        e.setDefaultPickUpDelay();
        l.addFreshEntity(e);
    }

    /** Ítems activos de la lista (lucky y unlucky), para eventos que eligen entre lo instalado. */
    private static List<Item> pool() {
        List<Item> all = new ArrayList<>(LuckyPool.lucky());
        all.addAll(LuckyPool.unlucky());
        return all;
    }

    @SafeVarargs
    private static List<Item> fromTags(TagKey<Item>... tags) {
        Set<Item> s = new HashSet<>();
        for (TagKey<Item> t : tags) BuiltInRegistries.ITEM.getTag(t).ifPresent(hs -> hs.forEach(h -> s.add(h.value())));
        return new ArrayList<>(s);
    }

    @SafeVarargs
    private static List<Block> blocksFromTags(TagKey<Block>... tags) {
        Set<Block> s = new HashSet<>();
        for (TagKey<Block> t : tags) BuiltInRegistries.BLOCK.getTag(t).ifPresent(hs -> hs.forEach(h -> s.add(h.value())));
        s.removeIf(b -> b.defaultBlockState().hasBlockEntity());
        return new ArrayList<>(s);
    }

    private static List<EntityType<?>> hostiles;

    /** Todos los mobs hostiles invocables de la instancia, sin jefes. */
    private static List<EntityType<?>> hostiles() {
        if (hostiles != null) return hostiles;
        List<EntityType<?>> l = new ArrayList<>();
        Set<EntityType<?>> no = Set.of(EntityType.ENDER_DRAGON, EntityType.WITHER, EntityType.WARDEN, EntityType.ELDER_GUARDIAN, EntityType.GIANT);
        for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE)
            if (t.getCategory() == MobCategory.MONSTER && t.canSummon() && !no.contains(t) && !t.is(Tags.EntityTypes.BOSSES)) l.add(t);
        return hostiles = l;
    }

    private static void spawn(Ctx c, EntityType<?> t, BlockPos at, boolean angry) {
        if (at == null) return;
        try {
            Entity e = t.create(c.l);
            if (e == null) return;
            e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, R.nextFloat() * 360, 0);
            if (e instanceof Mob m) {
                m.finalizeSpawn(c.l, c.l.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null);
                if (angry) m.setTarget(c.pl);
            }
            c.l.addFreshEntity(e);
            c.l.sendParticles(ParticleTypes.POOF, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 6, 0.3, 0.4, 0.3, 0.02);
        } catch (Exception e) {
            JustALuckyBlock.LOG.debug("no se pudo invocar {}: {}", t, e.toString());
        }
    }

    /** Pone un bloque solo donde no hay nada importante (aire, plantas, agua…). */
    private static void put(Ctx c, BlockPos at, BlockState s) {
        if (c.l.getBlockState(at).canBeReplaced()) c.l.setBlock(at, s, 3);
    }

    /** Punto con suelo firme cerca del jugador, entre rMin y rMax bloques (se acerca si no encuentra). */
    private static BlockPos around(Ctx c, int rMin, int rMax) {
        for (int k = 0; k < 16; k++) {
            int r = Math.max(1, rMax - k / 4);
            double a = R.nextDouble() * Math.PI * 2, d = rMin + R.nextDouble() * Math.max(0, r - rMin);
            BlockPos g = ground(c.l, Mth.floor(c.pl.getX() + Math.cos(a) * d), c.pl.getBlockY(), Mth.floor(c.pl.getZ() + Math.sin(a) * d));
            if (g != null) return g;
        }
        return null;
    }

    private static BlockPos ground(ServerLevel l, int x, int y, int z) {
        for (int dy = 3; dy >= -6; dy--) {
            BlockPos p = new BlockPos(x, y + dy, z);
            if (l.getBlockState(p).canBeReplaced() && l.getBlockState(p.above()).canBeReplaced()
                    && l.getBlockState(p.below()).isFaceSturdy(l, p.below(), Direction.UP)) return p;
        }
        return null;
    }

    // ---------- eventos del juego ----------
    public static final class Hooks {
        @SubscribeEvent
        public void onTick(ServerTickEvent.Post e) {
            tick();
            if (now % 10 == 0 && !BOSSES.isEmpty()) bossTick(null);
            LuckyRace.tick(e.getServer());
            if (now % 10 == 5) LuckyRace.checkPlayers(e.getServer());
            LuckyGame.tick(e.getServer());
        }

        @SubscribeEvent
        public void onStarted(net.neoforged.neoforge.event.server.ServerStartedEvent e) {
            LuckyRace.resume(e.getServer().overworld());
        }

        @SubscribeEvent
        public void onStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent e) {
            LuckyGame.stop();
        }

        @SubscribeEvent
        public void onDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) {
            if (e.getEntity() instanceof ServerPlayer p) LuckyGame.onDeath(p);
        }

        @SubscribeEvent
        public void onRespawn(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent e) {
            if (e.getEntity() instanceof ServerPlayer p) LuckyGame.onRespawn(p);
        }

        @SubscribeEvent
        public void onHurt(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) {
            if (LuckyGame.blockPvp(e.getEntity(), e.getSource())) e.setCanceled(true);
        }

        @SubscribeEvent
        public void onStart(ServerStartingEvent e) {
            TASKS.clear();
            BOSSES.clear();
            fastTick = false;
            LuckyPool.load();
        }

        /** El lobby no se puede romper (salvo en creativo) ni lo destruyen las explosiones. */
        @SubscribeEvent
        public void onBreak(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e) {
            if (e.getLevel() instanceof ServerLevel l && l.dimension() == net.minecraft.world.level.Level.OVERWORLD
                    && LuckyLobby.inside(e.getPos()) && !e.getPlayer().isCreative()) e.setCanceled(true);
        }

        @SubscribeEvent
        public void onExplode(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate e) {
            if (e.getLevel().dimension() == net.minecraft.world.level.Level.OVERWORLD) e.getAffectedBlocks().removeIf(LuckyLobby::inside);
        }

        @SubscribeEvent
        public void onTags(TagsUpdatedEvent e) {
            LuckyPool.dirty();
            hostiles = null;
        }

        @SubscribeEvent
        public void onCommands(RegisterCommandsEvent e) {
            e.getDispatcher().register(Commands.literal("luckyblock").requires(s -> s.hasPermission(2))
                    .executes(ctx -> {
                        LuckyNet.openFor(ctx.getSource().getPlayerOrException());
                        return 1;
                    })
                    .then(Commands.literal("race")
                            .then(Commands.literal("map").then(Commands.argument("x0", com.mojang.brigadier.arguments.IntegerArgumentType.integer())
                                    .then(Commands.argument("x1", com.mojang.brigadier.arguments.IntegerArgumentType.integer()).executes(ctx -> {
                                        int a0 = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "x0");
                                        int a1 = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "x1");
                                        try {
                                            var out = LuckyMap.export(ctx.getSource().getLevel(), a0, a1, -260, 260);
                                            ctx.getSource().sendSuccess(() -> Component.literal(out.toString()), false);
                                        } catch (Exception ex) { ctx.getSource().sendFailure(Component.literal(ex.toString())); }
                                        return 1;
                                    }))))
                            .then(Commands.literal("regen").executes(ctx -> {
                                Component res = LuckyRace.regen(ctx.getSource().getLevel());
                                ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(res.copy().withColor(0xFFDD55), false);
                                return 1;
                            }))
                            .then(Commands.literal("start").executes(ctx -> {
                                Component res = LuckyRace.go(ctx.getSource().getLevel());
                                ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(res.copy().withColor(0xFFDD55), false);
                                return 1;
                            }))
                            .then(Commands.literal("clear").executes(ctx -> {
                                boolean ok = LuckyRace.clear(ctx.getSource().getLevel());
                                ctx.getSource().sendSuccess(() -> Component.translatable(ok ? "msg.justaluckyblock.race_clearing" : "msg.justaluckyblock.race_busy"), false);
                                return ok ? 1 : 0;
                            }))
                            .then(Commands.argument("players", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 8)).executes(ctx -> {
                                int n = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "players");
                                boolean ok = LuckyRace.start(ctx.getSource().getLevel(), n);
                                ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(Component.translatable(
                                        ok ? "msg.justaluckyblock.race_start" : "msg.justaluckyblock.race_busy", n).withColor(0xFFDD55), false);
                                return ok ? 1 : 0;
                            })))
                    .then(Commands.literal("option")
                            .then(Commands.literal("length").then(Commands.argument("blocks", com.mojang.brigadier.arguments.IntegerArgumentType.integer(500, 5000)).executes(ctx -> {
                                var d = LuckyRace.Data.get(ctx.getSource().getLevel());
                                d.optLen = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "blocks");
                                d.setDirty();
                                LuckyLobby.refreshSigns(ctx.getSource().getLevel());
                                ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(Component.translatable("msg.justaluckyblock.opt_len", d.optLen).withColor(0xFFDD55), false);
                                return 1;
                            })))
                            .then(Commands.literal("race").executes(ctx -> {
                                var d = LuckyRace.Data.get(ctx.getSource().getLevel());
                                d.optRace = !d.optRace;
                                d.setDirty();
                                LuckyLobby.refreshSigns(ctx.getSource().getLevel());
                                ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(Component.translatable(d.optRace ? "msg.justaluckyblock.opt_race_on" : "msg.justaluckyblock.opt_race_off").withColor(0xFFDD55), false);
                                return 1;
                            }))
                            .then(Commands.literal("keepinv").executes(ctx -> {
                                var d = LuckyRace.Data.get(ctx.getSource().getLevel());
                                d.optKeep = !d.optKeep;
                                d.setDirty();
                                LuckyLobby.refreshSigns(ctx.getSource().getLevel());
                                LuckyGame.applyKeepInventory(ctx.getSource().getLevel(), d.optKeep);
                                ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(Component.translatable(d.optKeep ? "msg.justaluckyblock.opt_keep_on" : "msg.justaluckyblock.opt_keep_off").withColor(0xFFDD55), false);
                                return 1;
                            }))
                            .then(Commands.literal("stopgame").executes(ctx -> { LuckyGame.stop(); return 1; })))
                    .then(Commands.literal("arena").executes(ctx -> {
                        LuckyArena.buildRoom(ctx.getSource().getLevel());
                        String th = LuckyArena.buildArena(ctx.getSource().getLevel());
                        ctx.getSource().sendSuccess(() -> Component.literal("arena (" + th + "): " + LuckyArena.ARENA.toShortString() + " · sala: " + LuckyArena.ROOM.toShortString()), true);
                        return 1;
                    }).then(Commands.argument("theme", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, LuckyArena.THEMES.length - 1)).executes(ctx -> {
                        String th = LuckyArena.buildArena(ctx.getSource().getLevel(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "theme"));
                        ctx.getSource().sendSuccess(() -> Component.literal("arena (" + th + ")"), true);
                        return 1;
                    })))
                    .then(Commands.literal("lobby").executes(ctx -> {
                        LuckyLobby.build(ctx.getSource().getLevel());
                        ctx.getSource().sendSuccess(() -> Component.translatable("msg.justaluckyblock.lobby_built"), true);
                        return 1;
                    }))
                    .then(Commands.literal("crazy").then(Commands.argument("on", BoolArgumentType.bool()).executes(ctx -> {
                        LuckyPool.crazy = BoolArgumentType.getBool(ctx, "on");
                        try { LuckyPool.save(); } catch (Exception ex) { JustALuckyBlock.LOG.error(ex.toString()); }
                        ctx.getSource().sendSuccess(() -> Component.translatable(LuckyPool.crazy ? "msg.justaluckyblock.crazy_on" : "msg.justaluckyblock.crazy_off"), true);
                        return 1;
                    }))));
        }
    }
}
