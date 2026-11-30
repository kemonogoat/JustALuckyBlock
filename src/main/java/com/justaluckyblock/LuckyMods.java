package com.justaluckyblock;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.neoforge.common.Tags;

/**
 * Premios con los mods que haya en la instancia (si un mod no está, simplemente no sale):
 * - Armas de fuego con SU munición (TACZ: por su API, cargada y con caja de munición; Scorched Guns: la bala de cada arma).
 * - Cajas de munición para las armas que lleva el jugador.
 * - Reliquias: armas y escudos legendarios (Celestisynth, Cataclysm, Mowzie's, BOMD, Mutant Monsters) y artefactos de Incendium.
 * - Torretas de Scorched Guns con sus módulos.
 * - Pociones de todos los mods y elixires de Incendium (inmortalidad incluida).
 * - Huevos generadores; los de jefes, muy raros.
 * Todo se busca por nombre o por reflexión, sin depender de los mods para compilar.
 */
final class LuckyMods {
    private LuckyMods() {}

    private static Item item(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return null;
        Item it = BuiltInRegistries.ITEM.get(rl);
        return it == Items.AIR ? null : it;
    }

    private static List<Item> items(String ns, String... names) {
        List<Item> out = new ArrayList<>();
        for (String n : names) { Item it = item(ns + ":" + n); if (it != null) out.add(it); }
        return out;
    }

    private static <T> T any(List<T> l, Random r) { return l.isEmpty() ? null : l.get(r.nextInt(l.size())); }

    // =====================================================================
    // Armas de fuego
    // =====================================================================
    /** Arma lista para disparar + su munición (y a veces la caja de munición). Vacío si no hay mods de armas. */
    static List<ItemStack> arsenal(Random r) {
        List<List<ItemStack>> opts = new ArrayList<>();
        List<ItemStack> t = taczKit(r, null);
        if (!t.isEmpty()) opts.add(t);
        List<ItemStack> s = scgunsKit(r, null);
        if (!s.isEmpty()) opts.add(s);
        return opts.isEmpty() ? List.of() : opts.get(r.nextInt(opts.size()));
    }

    /** Munición (y cajas) para las armas que lleva el jugador; si no lleva ninguna, la de un arma al azar. */
    static List<ItemStack> ammoFor(ServerPlayer p, Random r) {
        List<ItemStack> out = new ArrayList<>();
        Set<String> done = new java.util.HashSet<>();
        for (ItemStack st : p.getInventory().items) {
            if (st.isEmpty()) continue;
            String gid = taczGunId(st);
            if (gid != null && done.add(gid)) out.addAll(taczAmmo(ResourceLocation.parse(gid), r, true));
            Item a = scgunsAmmo(st.getItem());
            if (a != null && done.add(BuiltInRegistries.ITEM.getKey(a).toString())) out.addAll(scgunsAmmoStacks(a, r, true));
        }
        if (out.isEmpty()) {
            List<ItemStack> k = arsenal(r);
            for (ItemStack st : k) if (taczGunId(st) == null && scgunsAmmo(st.getItem()) == null) out.add(st);   // solo la munición
        }
        return out;
    }

    // ---- TACZ (por reflexión sobre su API) ----
    private static final Map<ResourceLocation, Object[]> TACZ = new LinkedHashMap<>();   // arma -> {munición, cargador}
    private static boolean taczLoaded, scgLoaded;

    /** Al recargar datos (paquetes de armas, etiquetas…) se vuelve a leer todo. */
    static void reset() { taczLoaded = false; scgLoaded = false; }

    @SuppressWarnings("unchecked")
    private static Map<ResourceLocation, Object[]> taczGuns() {
        if (taczLoaded && !TACZ.isEmpty()) return TACZ;
        taczLoaded = true;
        TACZ.clear();
        try {
            Class<?> api = Class.forName("com.tacz.guns.api.TimelessAPI");
            Set<Map.Entry<ResourceLocation, Object>> all = (Set<Map.Entry<ResourceLocation, Object>>) api.getMethod("getAllCommonGunIndex").invoke(null);
            for (Map.Entry<ResourceLocation, Object> e : all) {
                Object idx = e.getValue(), data = idx.getClass().getMethod("getGunData").invoke(idx);
                ResourceLocation ammo = (ResourceLocation) data.getClass().getMethod("getAmmoId").invoke(data);
                int mag = (int) data.getClass().getMethod("getAmmoAmount").invoke(data);
                Object mode = null;   // primer modo de disparo del arma (sin esto queda en UNKNOWN)
                if (data.getClass().getMethod("getFireModeSet").invoke(data) instanceof List<?> modes && !modes.isEmpty())
                    for (Object md : modes) if (mode == null || md.toString().equals("AUTO")) mode = md;
                if (ammo != null) TACZ.put(e.getKey(), new Object[]{ammo, mag, mode});
            }
        } catch (Throwable ignored) {}
        return TACZ;
    }

    private static List<ItemStack> taczKit(Random r, ResourceLocation gunId) {
        Map<ResourceLocation, Object[]> g = taczGuns();
        if (g.isEmpty()) return List.of();
        List<ResourceLocation> ids = new ArrayList<>(g.keySet());
        ResourceLocation id = gunId != null ? gunId : ids.get(r.nextInt(ids.size()));
        Object[] d = g.get(id);
        if (d == null) return List.of();
        List<ItemStack> out = new ArrayList<>();
        try {
            Class<?> b = Class.forName("com.tacz.guns.api.item.builder.GunItemBuilder");
            Object bl = b.getMethod("create").invoke(null);
            bl = b.getMethod("setId", ResourceLocation.class).invoke(bl, id);
            bl = b.getMethod("setAmmoCount", int.class).invoke(bl, (int) d[1]);
            bl = b.getMethod("setAmmoInBarrel", boolean.class).invoke(bl, true);
            if (d[2] != null) bl = b.getMethod("setFireMode", d[2].getClass()).invoke(bl, d[2]);
            ItemStack gun = (ItemStack) b.getMethod("build").invoke(bl);
            if (gun != null && !gun.isEmpty()) out.add(gun);
        } catch (Throwable ignored) {}
        if (out.isEmpty()) return List.of();
        out.addAll(taczAmmo(id, r, r.nextFloat() < 0.35f));
        return out;
    }

    /** Munición del arma de TACZ: 2-4 cargadores y, si toca, una caja de munición llena. */
    private static List<ItemStack> taczAmmo(ResourceLocation gunId, Random r, boolean box) {
        Object[] d = taczGuns().get(gunId);
        if (d == null) return List.of();
        ResourceLocation ammo = (ResourceLocation) d[0];
        int mag = Math.max(1, (int) d[1]);
        List<ItemStack> out = new ArrayList<>();
        try {
            Class<?> b = Class.forName("com.tacz.guns.api.item.builder.AmmoItemBuilder");
            int total = mag * (2 + r.nextInt(3));
            while (total > 0) {
                int n = Math.min(64, total);
                total -= n;
                Object bl = b.getMethod("create").invoke(null);
                bl = b.getMethod("setId", ResourceLocation.class).invoke(bl, ammo);
                bl = b.getMethod("setCount", int.class).invoke(bl, n);
                ItemStack st = (ItemStack) b.getMethod("build").invoke(bl);
                if (st != null && !st.isEmpty()) out.add(st);
            }
        } catch (Throwable ignored) {}
        Item boxItem = item("tacz:ammo_box");
        if (box && boxItem != null) {
            ItemStack st = new ItemStack(boxItem);
            CompoundTag tag = new CompoundTag();
            tag.putString("AmmoId", ammo.toString());
            tag.putInt("Level", 2);
            tag.putInt("AmmoCount", mag * (6 + r.nextInt(7)));
            st.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            out.add(st);
        }
        return out;
    }

    private static String taczGunId(ItemStack st) {
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd == null || !BuiltInRegistries.ITEM.getKey(st.getItem()).getNamespace().equals("tacz")) return null;
        CompoundTag t = cd.copyTag();
        return t.contains("GunId") ? t.getString("GunId") : null;
    }

    // ---- Scorched Guns (la bala de cada arma, por reflexión) ----
    private static final Map<Item, Item> SCG = new HashMap<>();

    private static Item scgunsAmmo(Item gun) {
        if (!scgLoaded || SCG.isEmpty()) {
            scgLoaded = true;
            SCG.clear();
            for (Item it : BuiltInRegistries.ITEM) {
                if (!BuiltInRegistries.ITEM.getKey(it).getNamespace().equals("scguns")) continue;
                try {
                    Method m = it.getClass().getMethod("getGun");
                    Object g = m.invoke(it);
                    if (g == null) continue;
                    Object proj = g.getClass().getMethod("getProjectile").invoke(g);
                    Item ammo = (Item) proj.getClass().getMethod("getItem").invoke(proj);
                    if (ammo != null && ammo != Items.AIR) SCG.put(it, ammo);
                } catch (Throwable ignored) {}
            }
        }
        return SCG.get(gun);
    }

    private static List<ItemStack> scgunsKit(Random r, Item gun) {
        scgunsAmmo(Items.AIR);
        if (SCG.isEmpty()) return List.of();
        List<Item> guns = new ArrayList<>(SCG.keySet());
        guns.removeIf(g -> BuiltInRegistries.ITEM.getKey(g).getPath().contains("creative"));
        Item g = gun != null ? gun : any(guns, r);
        if (g == null) return List.of();
        List<ItemStack> out = new ArrayList<>();
        out.add(new ItemStack(g));
        out.addAll(scgunsAmmoStacks(SCG.get(g), r, r.nextFloat() < 0.35f));
        return out;
    }

    private static List<ItemStack> scgunsAmmoStacks(Item ammo, Random r, boolean box) {
        List<ItemStack> out = new ArrayList<>();
        int max = Math.max(1, new ItemStack(ammo).getMaxStackSize());
        int stacks = 1 + r.nextInt(3);
        for (int i = 0; i < stacks; i++) out.add(new ItemStack(ammo, Math.max(1, max / 2 + r.nextInt(max / 2 + 1))));
        if (box) {   // la caja que guarda esa munición (según las etiquetas scguns:<tipo>_ammo)
            Item b = BuiltInRegistries.ITEM.getKey(ammo).getPath().equals("microjet") ? item("scguns:microjet_ammo_box") : null;
            for (String k : new String[]{"pistol", "rifle", "shotgun", "magnum", "rocket", "energy", "special"}) {
                if (b != null) break;
                var tag = net.minecraft.tags.TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("scguns", k + "_ammo"));
                if (new ItemStack(ammo).is(tag)) b = item("scguns:" + k + "_ammo_box");
            }
            if (b != null) out.add(new ItemStack(b));
        }
        return out;
    }

    // =====================================================================
    // Torretas (Scorched Guns) con sus módulos
    // =====================================================================
    static List<ItemStack> turret(Random r) {
        Item t = any(items("scguns", "basic_turret", "auto_turret", "shotgun_turret", "sniper_turret"), r);
        if (t == null) return List.of();
        List<ItemStack> out = new ArrayList<>();
        out.add(new ItemStack(t));
        Item target = any(items("scguns", "hostile_turret_targeting_module", "turret_targeting_module", "player_turret_targeting_module"), r);
        if (target != null) out.add(new ItemStack(target));
        List<Item> mods = items("scguns", "fire_rate_turret_module", "damage_turret_module", "range_turret_module", "shell_catcher_turret_module", "ammo_turret_module");
        int n = 1 + r.nextInt(3);
        for (int i = 0; i < n && !mods.isEmpty(); i++) out.add(new ItemStack(mods.remove(r.nextInt(mods.size()))));
        String path = BuiltInRegistries.ITEM.getKey(t).getPath();
        Item ammo = item(path.startsWith("shotgun") ? "scguns:shotgun_shell" : path.startsWith("sniper") ? "scguns:standard_copper_round" : "scguns:compact_copper_round");
        if (ammo != null) for (int i = 0; i < 3; i++) out.add(new ItemStack(ammo, 64));
        return out;
    }

    // =====================================================================
    // Reliquias: armas y escudos legendarios
    // =====================================================================
    static List<ItemStack> relic(ServerLevel l, ServerPlayer p, Random r) {
        List<Item> c = new ArrayList<>();
        c.addAll(items("celestisynth", "solaris", "crescentia", "breezebreaker", "poltergeist", "aquaflora", "rainfall_serenity", "frostbound", "keres"));
        c.addAll(items("cataclysm", "infernal_forge", "void_forge", "the_incinerator", "the_annihilator", "soul_render", "cursed_bow",
                "wither_assault_shoulder_weapon", "void_assault_shoulder_weapon", "gauntlet_of_guard", "gauntlet_of_bulwark", "gauntlet_of_maelstrom",
                "bulwark_of_the_flame", "black_steel_targe", "azure_sea_shield", "coral_spear", "coral_bardiche", "tidal_claws", "meat_shredder",
                "laser_gatling", "astrape", "ceraunus", "the_immolator", "wrath_of_the_desert", "athame", "khopesh", "ancient_spear", "zweiender",
                "final_fractal", "blazing_grips", "sticky_gloves", "chitin_claw"));
        c.addAll(items("mowziesmobs", "wrought_axe", "earthrend_gauntlet", "naga_fang_dagger", "spear", "sculptor_staff", "sol_visage", "wrought_helmet"));
        c.addAll(items("bosses_of_mass_destruction", "earthdive_spear"));
        c.addAll(items("mutantmonsters", "hulk_hammer", "endersoul_hand"));
        List<ResourceLocation> art = lootTables(l, "incendium", "artifact/", "artifact/potions", "artifact/banners");
        if (!art.isEmpty() && (c.isEmpty() || r.nextFloat() < 0.3f)) {
            List<ItemStack> got = roll(l, p, any(art, r));
            if (!got.isEmpty()) return got;
        }
        Item it = any(c, r);
        if (it == null) return List.of();
        List<ItemStack> out = new ArrayList<>();
        out.add(LuckyEvents.enchant(l, new ItemStack(it)));
        if (it == item("mowziesmobs:spear") || it == item("cataclysm:cursed_bow")) {   // con algo para usarla
            Item extra = it == item("cataclysm:cursed_bow") ? Items.ARROW : null;
            if (extra != null) out.add(new ItemStack(extra, 32));
        }
        return out;
    }

    // =====================================================================
    // Pociones y elixires
    // =====================================================================
    static List<ItemStack> potions(ServerLevel l, ServerPlayer p, Random r) {
        List<ItemStack> out = new ArrayList<>();
        List<net.minecraft.core.Holder.Reference<Potion>> all = BuiltInRegistries.POTION.holders().filter(h -> !h.value().getEffects().isEmpty()).toList();
        int n = 3 + r.nextInt(4);
        Item[] kinds = {Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION};
        for (int i = 0; i < n && !all.isEmpty(); i++)
            out.add(PotionContents.createItemStack(kinds[r.nextFloat() < 0.6f ? 0 : 1 + r.nextInt(2)], all.get(r.nextInt(all.size()))));
        List<ResourceLocation> elix = lootTables(l, "incendium", "artifact/potions/");
        if (!elix.isEmpty() && r.nextFloat() < 0.45f) {
            ResourceLocation pick = r.nextFloat() < 0.35f ? ResourceLocation.fromNamespaceAndPath("incendium", "artifact/potions/elixer_of_undying") : any(elix, r);
            out.addAll(roll(l, p, pick));
        }
        return out;
    }

    // =====================================================================
    // Huevos generadores
    // =====================================================================
    private static final Set<String> BOSSES = Set.of("ender_guardian", "netherite_monstrosity", "ignis", "the_harbinger", "the_leviathan",
            "ancient_remnant", "maledictus", "scylla", "frostmaw", "wroughtnaut", "umvuthi", "sculptor", "naga", "mutant_zombie",
            "mutant_skeleton", "mutant_creeper", "mutant_enderman", "mutant_snow_golem", "wither", "ender_dragon", "warden", "elder_guardian");

    private static boolean boss(EntityType<?> t) {
        return t.is(Tags.EntityTypes.BOSSES) || BOSSES.contains(BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath());
    }

    static List<ItemStack> eggs(Random r, boolean bosses) {
        List<Item> c = new ArrayList<>();
        for (Item it : BuiltInRegistries.ITEM)
            if (it instanceof SpawnEggItem egg && boss(egg.getType(new ItemStack(it))) == bosses) c.add(it);
        if (c.isEmpty()) return List.of();
        List<ItemStack> out = new ArrayList<>();
        int n = bosses ? 1 : 2 + r.nextInt(3);
        for (int i = 0; i < n; i++) out.add(new ItemStack(c.get(r.nextInt(c.size()))));
        return out;
    }

    /** Prueba (comando de operador): qué daría cada premio, en texto. */
    static String test(ServerLevel l, ServerPlayer p) {
        Random r = new Random();
        StringBuilder sb = new StringBuilder();
        Map<String, List<ItemStack>> m = new LinkedHashMap<>();
        m.put("arsenal", arsenal(r));
        m.put("arsenal2", arsenal(r));
        m.put("relic", relic(l, p, r));
        m.put("relic2", relic(l, p, r));
        m.put("turret", turret(r));
        m.put("potions", potions(l, p, r));
        m.put("eggs", eggs(r, false));
        m.put("boss_egg", eggs(r, true));
        if (p != null) m.put("ammo_for", ammoFor(p, r));
        sb.append("tacz=").append(taczGuns().size()).append(" scguns=").append(SCG.size()).append(" incendium=")
                .append(lootTables(l, "incendium", "artifact/").size()).append('\n');
        for (var e : m.entrySet()) {
            sb.append(e.getKey()).append(": ");
            for (ItemStack st : e.getValue()) {
                sb.append(st.getCount()).append("x ").append(BuiltInRegistries.ITEM.getKey(st.getItem()));
                CustomData cd = st.get(DataComponents.CUSTOM_DATA);
                if (cd != null) sb.append(cd.copyTag());
                PotionContents pc = st.get(DataComponents.POTION_CONTENTS);
                if (pc != null && pc.potion().isPresent()) sb.append("(").append(pc.potion().get().getRegisteredName()).append(")");
                if (st.isEnchanted()) sb.append("*");
                sb.append(", ");
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    // =====================================================================
    // Tablas de botín de otros mods (Incendium)
    // =====================================================================
    private static List<ResourceLocation> lootTables(ServerLevel l, String ns, String prefix, String... exclude) {
        List<ResourceLocation> out = new ArrayList<>();
        for (ResourceLocation rl : l.getServer().reloadableRegistries().getKeys(Registries.LOOT_TABLE)) {
            if (!rl.getNamespace().equals(ns) || !rl.getPath().startsWith(prefix)) continue;
            boolean skip = false;
            for (String e : exclude) if (rl.getPath().startsWith(e)) skip = true;
            if (!skip) out.add(rl);
        }
        return out;
    }

    private static List<ItemStack> roll(ServerLevel l, ServerPlayer p, ResourceLocation id) {
        try {
            LootTable t = l.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, id));
            LootParams ps = new LootParams.Builder(l).withParameter(LootContextParams.ORIGIN, p != null ? p.position() : net.minecraft.world.phys.Vec3.ZERO)
                    .withOptionalParameter(LootContextParams.THIS_ENTITY, p).withLuck(p != null ? p.getLuck() : 0).create(LootContextParamSets.CHEST);
            List<ItemStack> out = new ArrayList<>(t.getRandomItems(ps));
            out.removeIf(ItemStack::isEmpty);
            return out;
        } catch (Throwable e) {
            return List.of();
        }
    }
}
