package com.justaluckyblock;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.Tags;

/**
 * Lista de ítems que puede soltar el lucky block, cada uno "lucky" o "unlucky".
 * Se guarda compacta: base (todos / ninguno) + excepciones + ítems con la clasificación cambiada.
 * Así, con base = todos, los ítems de mods que se instalen después entran solos.
 */
public final class LuckyPool {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String[] JUNK = {"rotten", "poison", "spider_eye", "dirt", "gravel", "dead_bush", "stick", "bone_meal",
            "cobblestone", "sand", "clay_ball", "wheat_seeds", "string", "feather", "ink_sac", "suspicious", "glass_bottle"};

    // ---------- lista compacta ----------
    public static final class Pool {
        public boolean all = true;
        public final Set<String> except = new TreeSet<>(), flip = new TreeSet<>();

        public JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("base", all ? "all" : "none");
            JsonArray ex = new JsonArray(), fl = new JsonArray();
            except.forEach(ex::add);
            flip.forEach(fl::add);
            o.add("except", ex);
            o.add("flip", fl);
            return o;
        }

        public static Pool fromJson(JsonObject o) {
            Pool p = new Pool();
            if (o == null) return p;
            p.all = !o.has("base") || !"none".equals(o.get("base").getAsString());
            if (o.get("except") instanceof JsonArray a) a.forEach(e -> p.except.add(e.getAsString()));
            if (o.get("flip") instanceof JsonArray a) a.forEach(e -> p.flip.add(e.getAsString()));
            return p;
        }

        /** Ítem → true = lucky / false = unlucky (solo los que están en la lista). */
        public Map<Item, Boolean> expand() {
            Map<Item, Boolean> m = new LinkedHashMap<>();
            for (Item it : BuiltInRegistries.ITEM) {
                if (it == Items.AIR) continue;
                String id = key(it);
                if (all == except.contains(id)) continue;
                m.put(it, defaultLucky(it) != flip.contains(id));
            }
            return m;
        }

        /** Lo inverso: elige la base que deja menos excepciones (para que pese poco al enviarlo). */
        public static Pool compact(Map<Item, Boolean> m) {
            Pool p = new Pool();
            int total = 0;
            for (Item it : BuiltInRegistries.ITEM) if (it != Items.AIR) total++;
            p.all = m.size() * 2 >= total;
            for (Item it : BuiltInRegistries.ITEM) {
                if (it == Items.AIR) continue;
                Boolean v = m.get(it);
                if ((v != null) != p.all) p.except.add(key(it));
                if (v != null && v != defaultLucky(it)) p.flip.add(key(it));
            }
            return p;
        }
    }

    public static String key(Item it) { return BuiltInRegistries.ITEM.getKey(it).toString(); }

    /** Clasificación por defecto: herramientas, armas, armaduras, raros, minerales y buena comida = lucky; el resto = unlucky. */
    public static boolean defaultLucky(Item it) {
        try { return classify(it); } catch (Exception e) { return false; }   // un ítem raro de algún mod no rompe nada
    }

    private static boolean classify(Item it) {
        String path = BuiltInRegistries.ITEM.getKey(it).getPath();
        if (it == JustALuckyBlock.LUCKY_ITEM.get()) return true;
        for (String j : JUNK) if (path.contains(j) && !path.contains("stone_") && !path.contains("sandstone")) return false;
        ItemStack st = it.getDefaultInstance();
        if (st.getRarity() != Rarity.COMMON) return true;
        if (st.getMaxStackSize() == 1 && (st.isDamageableItem() || it instanceof ArmorItem)) return true;
        if (st.is(Tags.Items.INGOTS) || st.is(Tags.Items.GEMS) || st.is(Tags.Items.ORES) || st.is(Tags.Items.STORAGE_BLOCKS)
                || st.is(Tags.Items.RAW_MATERIALS)) return true;
        FoodProperties f = st.get(DataComponents.FOOD);
        return f != null && f.nutrition() >= 5;
    }

    // ---------- estado del servidor ----------
    public static Pool active = new Pool();
    public static boolean crazy;
    private static List<Item> lucky, unlucky;

    private static Path dir() { return FMLPaths.CONFIGDIR.get().resolve(JustALuckyBlock.ID); }
    private static Path presetDir() { return dir().resolve("presets"); }

    public static void load() {
        try {
            Path f = dir().resolve("config.json");
            if (Files.exists(f)) {
                JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
                crazy = o.has("crazy") && o.get("crazy").getAsBoolean();
                active = Pool.fromJson(o.getAsJsonObject("pool"));
            }
        } catch (Exception e) {
            JustALuckyBlock.LOG.error("config.json ilegible, se usan todos los ítems: {}", e.toString());
            active = new Pool();
        }
        dirty();
    }

    public static void save() throws Exception {
        Files.createDirectories(dir());
        JsonObject o = new JsonObject();
        o.addProperty("crazy", crazy);
        o.add("pool", active.toJson());
        Files.writeString(dir().resolve("config.json"), GSON.toJson(o), StandardCharsets.UTF_8);
        dirty();
    }

    /** Ítems lucky / unlucky de la lista activa (se recalculan solo cuando cambia algo). */
    public static List<Item> lucky() { if (lucky == null) build(); return lucky; }
    public static List<Item> unlucky() { if (unlucky == null) build(); return unlucky; }
    public static void dirty() { lucky = unlucky = null; }

    private static void build() {
        List<Item> l = new ArrayList<>(), u = new ArrayList<>();
        active.expand().forEach((it, v) -> (v ? l : u).add(it));
        lucky = l;
        unlucky = u;
    }

    // ---------- presets ----------
    public static Map<String, Pool> presets() {
        Map<String, Pool> m = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        if (!Files.isDirectory(presetDir())) return m;
        try (Stream<Path> s = Files.list(presetDir())) {
            for (Path p : (Iterable<Path>) s::iterator) {
                String n = p.getFileName().toString();
                if (!n.endsWith(".json")) continue;
                try {
                    JsonElement e = JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8));
                    m.put(n.substring(0, n.length() - 5), Pool.fromJson(e.getAsJsonObject()));
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return m;
    }

    public static String safe(String n) {
        String s = n.replaceAll("[\\\\/:*?\"<>|]", "").trim();
        return s.length() > 40 ? s.substring(0, 40).trim() : s;
    }

    public static void savePreset(String name, Pool p) throws Exception {
        Files.createDirectories(presetDir());
        Files.writeString(presetDir().resolve(safe(name) + ".json"), GSON.toJson(p.toJson()), StandardCharsets.UTF_8);
    }

    public static void deletePreset(String name) throws Exception { Files.deleteIfExists(presetDir().resolve(safe(name) + ".json")); }

    public static void renamePreset(String a, String b) throws Exception {
        Path src = presetDir().resolve(safe(a) + ".json");
        if (Files.exists(src)) Files.move(src, presetDir().resolve(safe(b) + ".json"));
    }

    static ResourceLocation rl(String s) { return ResourceLocation.tryParse(s); }
}
