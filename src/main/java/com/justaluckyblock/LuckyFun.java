package com.justaluckyblock;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Ítems chistosos hechos "con comandos" (nombre y colores propios, descripción, encantamientos imposibles y atributos)
 * y más eventos malos.
 */
final class LuckyFun {
    private LuckyFun() {}

    private static final Random R = new Random();

    // ---------- fabricar ítems ----------
    private static ItemStack named(Item it, String name, int color, String... lore) {
        ItemStack st = new ItemStack(it);
        st.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(color)).withItalic(false).withBold(true)));
        List<Component> ls = new ArrayList<>();
        for (String s : lore) ls.add(Component.literal(s).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(0xAAAAAA)).withItalic(true)));
        if (!ls.isEmpty()) st.set(DataComponents.LORE, new ItemLore(ls));
        return st;
    }

    private static ItemStack ench(ServerLevel l, ItemStack st, ResourceKey<Enchantment> k, int lvl) {
        Holder<Enchantment> h = LuckyChaos.ench(l, k);
        st.enchant(h, lvl);
        return st;
    }

    private static ItemStack attrs(ItemStack st, EquipmentSlotGroup slot, Object... mods) {   // (atributo, cantidad, operación) …
        var b = ItemAttributeModifiers.builder();
        for (int i = 0; i < mods.length; i += 3) {
            @SuppressWarnings("unchecked") Holder<Attribute> a = (Holder<Attribute>) mods[i];
            b.add(a, new AttributeModifier(JustALuckyBlock.id("fun_" + i + "_" + slot.getSerializedName()), (double) mods[i + 1],
                    (AttributeModifier.Operation) mods[i + 2]), slot);
        }
        st.set(DataComponents.ATTRIBUTE_MODIFIERS, b.build());
        return st;
    }

    private static ItemStack unbreakable(ItemStack st) {
        st.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
        return st;
    }

    private static ItemStack dyed(ItemStack st, int rgb) {
        st.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb, false));
        return st;
    }

    private static final AttributeModifier.Operation ADD = AttributeModifier.Operation.ADD_VALUE, MUL = AttributeModifier.Operation.ADD_MULTIPLIED_BASE;

    static ItemStack knockbackStick(ServerLevel l) {
        return ench(l, named(Items.STICK, "Palo del Empujón", 0xFFD700, "¡Fuera de aquí!", "Empuje X"), Enchantments.KNOCKBACK, 10);
    }

    private static final String[] FORTUNES = {"Hoy romperás un lucky block… malo.", "Un creeper te extraña.", "La meta está más cerca de lo que crees (no).",
            "Herobrine te manda saludos.", "Tu próximo lucky será un yunque.", "Confía en el cerdo.", "El que ríe último, ríe en la arena."};

    /** Todos los ítems chistosos. */
    private static final List<Function<ServerLevel, ItemStack>> FUNNY = List.of(
            LuckyFun::knockbackStick,
            l -> ench(l, ench(l, named(Items.COD, "Pescado Bofetada", 0x55FFFF, "Huele fatal. Pega peor."), Enchantments.KNOCKBACK, 5), Enchantments.SHARPNESS, 3),
            l -> unbreakable(dyed(attrs(named(Items.LEATHER_BOOTS, "Zapatillas Turbo", 0xFF5555, "Vroom vroom"), EquipmentSlotGroup.FEET,
                    Attributes.MOVEMENT_SPEED, 0.6, MUL, Attributes.STEP_HEIGHT, 0.5, ADD), 0xFF3030)),
            l -> unbreakable(dyed(attrs(named(Items.LEATHER_BOOTS, "Botas Saltarinas", 0x55FF55, "Boing boing"), EquipmentSlotGroup.FEET,
                    Attributes.JUMP_STRENGTH, 0.35, ADD, Attributes.SAFE_FALL_DISTANCE, 12.0, ADD), 0x30FF30)),
            l -> unbreakable(dyed(attrs(named(Items.LEATHER_HELMET, "Casco de Gigante", 0xFFAA00, "Ahora eres ENORME"), EquipmentSlotGroup.HEAD,
                    Attributes.SCALE, 1.0, ADD, Attributes.STEP_HEIGHT, 1.0, ADD, Attributes.ENTITY_INTERACTION_RANGE, 2.0, ADD), 0xC08040)),
            l -> unbreakable(dyed(attrs(named(Items.LEATHER_HELMET, "Gorrito Diminuto", 0xFF55FF, "¿Dónde te metiste?"), EquipmentSlotGroup.HEAD,
                    Attributes.SCALE, -0.6, ADD), 0xFF77CC)),
            l -> ench(l, ench(l, named(Items.BLAZE_ROD, "Varita de Fuego", 0xFF7700, "No la uses en la biblioteca"), Enchantments.FIRE_ASPECT, 5), Enchantments.KNOCKBACK, 2),
            l -> unbreakable(ench(l, named(Items.GOLDEN_AXE, "Hacha del Leñador Loco", 0xFFFF55, "Talar es mi pasión"), Enchantments.EFFICIENCY, 10)),
            l -> {
                ItemStack st = ench(l, named(Items.DIAMOND_PICKAXE, "Pico de Cartón", 0xAAAAFF, "Un solo uso. Elige bien."), Enchantments.EFFICIENCY, 10);
                st.set(DataComponents.DAMAGE, st.getMaxDamage() - 1);
                return st;
            },
            l -> ench(l, named(Items.FEATHER, "Plumero Mortal", 0xFFFFFF, "Cosquillas letales"), Enchantments.SHARPNESS, 10),
            l -> named(Items.COOKIE, "Galleta de la Fortuna", 0xD2A060, FORTUNES[R.nextInt(FORTUNES.length)]),
            l -> ench(l, ench(l, ench(l, named(Items.TRIDENT, "Tridente de Zeus", 0x55AAFF, "Mejor con tormenta"), Enchantments.CHANNELING, 1),
                    Enchantments.LOYALTY, 3), Enchantments.IMPALING, 5),
            l -> ench(l, ench(l, named(Items.BOW, "Arco Chistoso", 0xFF55AA, "Las flechas vuelan… y tú también"), Enchantments.PUNCH, 10), Enchantments.INFINITY, 1),
            l -> {
                ItemStack st = named(Items.SHIELD, "Escudo de Cartón", 0xBBAA88, "Aguanta un golpe. Uno.");
                st.set(DataComponents.DAMAGE, st.getMaxDamage() - 1);
                return st;
            },
            l -> named(Items.ENCHANTED_GOLDEN_APPLE, "Manzana Prohibida", 0xFF2222, "No se la digas a nadie"),
            l -> attrs(named(Items.WOODEN_SWORD, "Brazos de Mono", 0xC08040, "Llegas a todas partes"), EquipmentSlotGroup.MAINHAND,
                    Attributes.ENTITY_INTERACTION_RANGE, 4.0, ADD, Attributes.BLOCK_INTERACTION_RANGE, 5.0, ADD, Attributes.ATTACK_DAMAGE, 4.0, ADD),
            l -> attrs(named(Items.PHANTOM_MEMBRANE, "Pluma Antigravedad", 0xDDDDFF, "En la otra mano: ¡a flotar!"), EquipmentSlotGroup.OFFHAND,
                    Attributes.GRAVITY, -0.7, MUL, Attributes.SAFE_FALL_DISTANCE, 20.0, ADD),
            l -> ench(l, named(Items.SNOWBALL, "Bola de Nieve Furiosa", 0xFFFFFF, "Mejor no preguntes"), Enchantments.KNOCKBACK, 5),
            l -> {
                ItemStack st = named(Items.POTION, "Jugo de Coraje", 0xFF55FF, "Sabe a fresa y a pólvora");
                st.set(DataComponents.POTION_CONTENTS, new PotionContents(java.util.Optional.empty(), java.util.Optional.of(0xFF55FF), List.of(
                        new MobEffectInstance(MobEffects.DAMAGE_BOOST, 1200, 2), new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 1200, 2),
                        new MobEffectInstance(MobEffects.CONFUSION, 200, 0))));
                return st;
            });

    static void funnyItem(ServerLevel l, BlockPos p, ServerPlayer pl) {
        int n = R.nextInt(4) == 0 ? 2 : 1;
        for (int i = 0; i < n; i++) {
            ItemStack st = FUNNY.get(R.nextInt(FUNNY.size())).apply(l);
            LuckyChaos.pop(l, Vec3.atCenterOf(p), st);
            if (st.is(Items.BOW)) LuckyChaos.pop(l, Vec3.atCenterOf(p), new ItemStack(Items.ARROW));
        }
        l.sendParticles(ParticleTypes.NOTE, p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5, 8, 0.5, 0.3, 0.5, 1);
    }

    static void knockbackStickEvent(ServerLevel l, BlockPos p, ServerPlayer pl) {
        LuckyChaos.pop(l, Vec3.atCenterOf(p), knockbackStick(l));
    }

    // =====================================================================
    // Más eventos malos
    // =====================================================================
    static void hunger(ServerLevel l, BlockPos p, ServerPlayer pl) {
        pl.getFoodData().setFoodLevel(2);
        pl.getFoodData().setSaturation(0);
        pl.addEffect(new MobEffectInstance(MobEffects.HUNGER, 600, 2));
        l.playSound(null, pl.blockPosition(), SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 1f, 0.5f);
    }

    /** El suelo quema: anillo de magma alrededor. */
    static void hotFloor(ServerLevel l, BlockPos p, ServerPlayer pl) {
        BlockPos f = pl.blockPosition().below();
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++) {
                BlockPos at = f.offset(x, 0, z);
                if (!l.getBlockState(at).isAir() && l.getBlockEntity(at) == null) l.setBlock(at, Blocks.MAGMA_BLOCK.defaultBlockState(), 3);
            }
        l.playSound(null, f, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1f, 0.6f);
    }

    /** Ladrón: un zombi bebé rapidísimo se lleva dos cosas tuyas. Si lo atrapas, las suelta. */
    static void thief(ServerLevel l, BlockPos p, ServerPlayer pl) {
        var inv = pl.getInventory();
        List<Integer> full = new ArrayList<>();
        for (int i = 0; i < 36; i++) if (!inv.getItem(i).isEmpty()) full.add(i);
        java.util.Collections.shuffle(full, R);
        var z = LuckyChaos.spawn(l, EntityType.ZOMBIE, LuckyChaos.around(l, pl, 1, 2), null);
        if (z == null) return;
        z.setBaby(true);
        z.setCustomName(Component.literal("Ladrón").withColor(0x777777));
        z.setCustomNameVisible(true);
        z.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, -1, 2));
        z.setPersistenceRequired();
        EquipmentSlot[] slots = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
        for (int k = 0; k < 2 && k < full.size(); k++) {
            z.setItemSlot(slots[k], inv.getItem(full.get(k)).copy());
            z.setDropChance(slots[k], 2f);
            inv.setItem(full.get(k), ItemStack.EMPTY);
        }
        z.setTarget(null);
        l.playSound(null, pl.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.HOSTILE, 1f, 0.6f);
    }

    /** Lluvia ácida: pociones persistentes de veneno y daño. */
    static void acidRain(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 8; i++) {
            int d = i * 6;
            LuckyEvents.later(d, () -> {
                var pot = new net.minecraft.world.entity.projectile.ThrownPotion(l, pl.getX() + R.nextGaussian() * 2, pl.getY() + 10, pl.getZ() + R.nextGaussian() * 2);
                pot.setItem(PotionContents.createItemStack(Items.LINGERING_POTION, R.nextBoolean() ? Potions.POISON : Potions.WEAKNESS));
                pot.setDeltaMovement(0, -0.5, 0);
                l.addFreshEntity(pot);
            });
        }
    }

    /** Manos de mantequilla: se te cae lo que tienes en la mano, lejos. */
    static void butterfingers(ServerLevel l, BlockPos p, ServerPlayer pl) {
        ItemStack st = pl.getMainHandItem();
        if (st.isEmpty()) return;
        ItemEntity e = new ItemEntity(l, pl.getX(), pl.getEyeY(), pl.getZ(), st.copy());
        pl.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Vec3 look = pl.getLookAngle();
        e.setDeltaMovement(look.x * 1.2 + R.nextGaussian() * 0.2, 0.5, look.z * 1.2 + R.nextGaussian() * 0.2);
        e.setPickUpDelay(40);
        l.addFreshEntity(e);
    }

    /** Torre de mobs: uno montado encima de otro. */
    static void mobTower(ServerLevel l, BlockPos p, ServerPlayer pl) {
        EntityType<?>[] t = {EntityType.SPIDER, EntityType.ZOMBIE, EntityType.SKELETON, EntityType.CREEPER, EntityType.HUSK, EntityType.STRAY, EntityType.WITCH};
        BlockPos at = LuckyChaos.around(l, pl, 3, 6);
        Mob below = null;
        for (int i = 0; i < 4 + R.nextInt(3); i++) {
            EntityType<?> tt = t[R.nextInt(t.length)];
            if (!(LuckyChaos.spawn(l, tt, at, pl) instanceof Mob m)) continue;
            if (below != null) m.startRiding(below, true);
            below = m;
        }
    }

    static void invisibleCreepers(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 3; i++)
            if (LuckyChaos.spawn(l, EntityType.CREEPER, LuckyChaos.around(l, pl, 4, 8), pl) instanceof Mob m)
                m.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, -1, 0, false, false));
    }

    /** Un yunque justo encima de la cabeza. */
    static void anvilHat(ServerLevel l, BlockPos p, ServerPlayer pl) {
        BlockPos at = pl.blockPosition().above(8);
        if (l.getBlockState(at).isAir()) FallingBlockEntity.fall(l, at, Blocks.DAMAGED_ANVIL.defaultBlockState());
    }

    static void brutes(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 3; i++)
            if (LuckyChaos.spawn(l, EntityType.PIGLIN_BRUTE, LuckyChaos.around(l, pl, 4, 8), pl) instanceof Mob m) {
                m.setTarget(pl);
                m.addTag("jalb_noconvert");
            }
        l.playSound(null, pl.blockPosition(), SoundEvents.PIGLIN_BRUTE_ANGRY, SoundSource.HOSTILE, 2f, 1f);
    }

    static void angryEndermen(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 4; i++)
            if (LuckyChaos.spawn(l, EntityType.ENDERMAN, LuckyChaos.around(l, pl, 4, 9), pl) instanceof net.minecraft.world.entity.monster.EnderMan e)
                e.setTarget(pl);
        l.playSound(null, pl.blockPosition(), SoundEvents.ENDERMAN_SCREAM, SoundSource.HOSTILE, 2f, 1f);
    }

    /** Ovejas explosivas: ovejas rojas que a los 4 segundos ¡bum! */
    static void sheepBombs(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (int i = 0; i < 3; i++) {
            var s = LuckyChaos.spawn(l, EntityType.SHEEP, LuckyChaos.around(l, pl, 2, 5), null);
            if (s == null) continue;
            s.setColor(DyeColor.RED);
            s.setCustomName(Component.literal("¿Beee…?").withColor(0xFF3333));
            s.setGlowingTag(true);
            LuckyEvents.later(80 + i * 10, () -> {
                if (s.isAlive()) {
                    l.explode(s, s.getX(), s.getY(), s.getZ(), 2.5f, net.minecraft.world.level.Level.ExplosionInteraction.MOB);
                    s.discard();
                }
            });
        }
    }

    // =====================================================================
    // Con mobs e ítems de otros mods (los que haya en la instancia)
    // =====================================================================
    private static List<EntityType<?>> modded(net.minecraft.world.entity.MobCategory cat) {
        List<EntityType<?>> out = new ArrayList<>();
        for (EntityType<?> t : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE) {
            var id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(t);
            if (id.getNamespace().equals("minecraft") || id.getNamespace().equals("justaluckyblock") || !t.canSummon() || t.getCategory() != cat) continue;
            if (t.is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES) || id.getPath().contains("boss") || BOSSISH.contains(id.getPath())) continue;
            out.add(t);
        }
        return out;
    }

    private static final java.util.Set<String> BOSSISH = java.util.Set.of("ender_guardian", "netherite_monstrosity", "ignis", "the_harbinger",
            "the_leviathan", "ancient_remnant", "maledictus", "scylla", "frostmaw", "wroughtnaut", "umvuthi", "sculptor", "naga");

    private static final String[] SILLY = {"Bob", "Juanito", "Sr. Pelusa", "Chispitas", "El Jefe", "Panchito", "Doña Rosa", "Gustavo", "Kevin",
            "Pepe", "Firulais", "Tío Rico", "La Abuela", "Don Gato", "Michi", "Toby"};

    /** Monstruos de los mods instalados (con nombres ridículos). */
    static void moddedMonsters(ServerLevel l, BlockPos p, ServerPlayer pl) {
        List<EntityType<?>> t = modded(net.minecraft.world.entity.MobCategory.MONSTER);
        if (t.isEmpty()) { LuckyChaos.zombieApocalypse(l, p, pl); return; }
        for (int i = 0; i < 3 + R.nextInt(3); i++) {
            EntityType<?> tt = t.get(R.nextInt(t.size()));
            var e = LuckyChaos.spawn(l, tt, LuckyChaos.around(l, pl, 4, 9), pl);
            if (e != null) e.setCustomName(Component.literal(SILLY[R.nextInt(SILLY.length)]).withColor(0xFF5555));
        }
    }

    /** Un monstruo de mod… gigante. */
    static void moddedGiant(ServerLevel l, BlockPos p, ServerPlayer pl) {
        List<EntityType<?>> t = modded(net.minecraft.world.entity.MobCategory.MONSTER);
        if (t.isEmpty()) { LuckyChaos.giantMobs(l, p, pl); return; }
        EntityType<?> tt = t.get(R.nextInt(t.size()));
        if (LuckyChaos.spawn(l, tt, LuckyChaos.around(l, pl, 5, 9), pl) instanceof Mob m) {
            LuckyChaos.attr(m, Attributes.SCALE, 2.5 + R.nextDouble() * 1.5);
            LuckyChaos.attr(m, Attributes.MAX_HEALTH, Math.max(60, m.getMaxHealth() * 3));
            m.setHealth(m.getMaxHealth());
            m.setCustomName(Component.literal("Big " + SILLY[R.nextInt(SILLY.length)]).withColor(0xFFAA00));
        }
    }

    /** Animalitos de los mods instalados, ya mansos si se puede. */
    static void moddedPets(ServerLevel l, BlockPos p, ServerPlayer pl) {
        List<EntityType<?>> t = modded(net.minecraft.world.entity.MobCategory.CREATURE);
        t.addAll(modded(net.minecraft.world.entity.MobCategory.AMBIENT));
        if (t.isEmpty()) { LuckyChaos.weirdSwarm(l, p, pl); return; }
        for (int i = 0; i < 3 + R.nextInt(4); i++) {
            EntityType<?> tt = t.get(R.nextInt(t.size()));
            var e = LuckyChaos.spawn(l, tt, LuckyChaos.around(l, pl, 2, 6), null);
            if (e instanceof net.minecraft.world.entity.TamableAnimal ta) ta.tame(pl);
            if (e != null) e.setCustomName(Component.literal(SILLY[R.nextInt(SILLY.length)]).withColor(0x55FF55));
        }
    }

    /** Lluvia de cosas de los mods instalados. */
    static void moddedRain(ServerLevel l, BlockPos p, ServerPlayer pl) {
        List<Item> items = new ArrayList<>();
        for (Item it : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it);
            if (!id.getNamespace().equals("minecraft") && !id.getNamespace().equals("justaluckyblock") && !id.getPath().contains("spawn_egg")
                    && !id.getPath().contains("creative") && !id.getPath().contains("debug") && !id.getPath().contains("test")) items.add(it);
        }
        if (items.isEmpty()) { LuckyChaos.goldenRain(l, p, pl); return; }
        for (int i = 0; i < 25; i++) {
            int d = i * 3;
            LuckyEvents.later(d, () -> {
                Vec3 v = pl.position().add(R.nextGaussian() * 3, 12 + R.nextInt(4), R.nextGaussian() * 3);
                ItemEntity e = new ItemEntity(l, v.x, v.y, v.z, new ItemStack(items.get(R.nextInt(items.size()))));
                e.setDefaultPickUpDelay();
                l.addFreshEntity(e);
            });
        }
    }

    /** ¡Rodeo! Te sube a lomos de algo grande y salvaje. */
    static void rodeo(ServerLevel l, BlockPos p, ServerPlayer pl) {
        EntityType<?>[] t = {EntityType.RAVAGER, EntityType.HOGLIN, EntityType.CAMEL, EntityType.POLAR_BEAR, EntityType.SNIFFER, EntityType.STRIDER,
                EntityType.IRON_GOLEM, EntityType.COW, EntityType.SPIDER, EntityType.GOAT};
        List<EntityType<?>> pool = new ArrayList<>(List.of(t));
        pool.addAll(modded(net.minecraft.world.entity.MobCategory.CREATURE));
        EntityType<?> tt = pool.get(R.nextInt(pool.size()));
        var e = LuckyChaos.spawn(l, tt, pl.blockPosition(), null);
        if (e == null) return;
        if (e instanceof Mob m) { m.setNoAi(false); m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 400, 1)); }
        pl.startRiding(e, true);
        l.playSound(null, pl.blockPosition(), SoundEvents.HORSE_ANGRY, SoundSource.NEUTRAL, 1.5f, 1f);
    }

    /** Fiesta: los mobs de alrededor se ponen gorritos de colores y saltan. */
    static void mobParty(ServerLevel l, BlockPos p, ServerPlayer pl) {
        for (Mob m : l.getEntitiesOfClass(Mob.class, pl.getBoundingBox().inflate(24))) {
            ItemStack hat = dyed(new ItemStack(Items.LEATHER_HELMET), R.nextInt(0xFFFFFF));
            m.setItemSlot(EquipmentSlot.HEAD, hat);
            m.setDropChance(EquipmentSlot.HEAD, 0f);
            m.addEffect(new MobEffectInstance(MobEffects.JUMP, 400, 2));
            m.addEffect(new MobEffectInstance(MobEffects.GLOWING, 200, 0));
        }
        LuckyChaos.jukebox(l, p, pl);
    }

    /** Transmutación: los mobs de alrededor se convierten en otros al azar. */
    static void transmute(ServerLevel l, BlockPos p, ServerPlayer pl) {
        List<EntityType<?>> pool = new ArrayList<>(List.of(EntityType.CHICKEN, EntityType.PIG, EntityType.SHEEP, EntityType.CREEPER, EntityType.ZOMBIE,
                EntityType.SLIME, EntityType.FROG, EntityType.SILVERFISH, EntityType.BAT, EntityType.WITCH, EntityType.AXOLOTL));
        pool.addAll(modded(net.minecraft.world.entity.MobCategory.MONSTER));
        pool.addAll(modded(net.minecraft.world.entity.MobCategory.CREATURE));
        int n = 0;
        for (Mob m : l.getEntitiesOfClass(Mob.class, pl.getBoundingBox().inflate(16))) {
            if (n++ > 12 || m.getTags().contains("jalb_pinata")) continue;
            BlockPos at = m.blockPosition();
            l.sendParticles(net.minecraft.core.particles.ParticleTypes.WITCH, m.getX(), m.getY() + 1, m.getZ(), 15, 0.4, 0.6, 0.4, 0.05);
            m.discard();
            EntityType<?> tt = pool.get(R.nextInt(pool.size()));
            LuckyChaos.spawn(l, tt, at, null);
        }
        l.playSound(null, pl.blockPosition(), SoundEvents.EVOKER_PREPARE_WOLOLO, SoundSource.HOSTILE, 2f, 1f);
    }
}
