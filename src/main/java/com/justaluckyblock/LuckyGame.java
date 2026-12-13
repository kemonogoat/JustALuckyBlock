package com.justaluckyblock;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.BlankFormat;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

/**
 * Modo carrera: cronómetro, estrellas y muertes en la tabla ("Leaderboard").
 * 1. Carrera: el primero en llegar gana una estrella; quien rompa todos los lucky blocks de su carril, otra.
 *    Quien llega va directo a la sala de preparación (sin PvP).
 * 2. Desde que llega el primero hay 2 minutos; después TODOS van a la arena, hayan llegado o no, como estén.
 * 3. Arena: cuenta atrás de 10 s y PvP; quien muere queda de espectador; el último en pie gana una estrella.
 * 4. Gana quien tenga más estrellas. Si hay empate, desempate en la MISMA arena (tal como quedó) solo con los empatados,
 *    con otra cuenta atrás de 10 s. En los lucky blocks también puede salir una estrella (muy rara: 1 de cada 150).
 */
public final class LuckyGame {
    private LuckyGame() {}

    enum Phase { IDLE, RACE, LAST_CALL, PREP, ARENA_WAIT, ARENA, END }

    private static Phase phase = Phase.IDLE;
    private static boolean tiebreak;
    private static ServerLevel level;
    private static long now, phaseEnd, raceStart;
    private static int len;
    private static boolean keepInv, raceMode;
    private static final Map<UUID, Integer> COLOR = new LinkedHashMap<>();
    private static final Map<UUID, Integer> STARS = new LinkedHashMap<>(), DEATHS = new LinkedHashMap<>();
    private static final Map<UUID, String> NAMES = new LinkedHashMap<>();
    private static final Set<UUID> FINISHED = new LinkedHashSet<>(), ALIVE = new HashSet<>(), FIGHTERS = new HashSet<>(), QUIT = new HashSet<>();
    private static boolean roomReady;
    /** Lucky blocks que le quedan a cada jugador en su carril (al romperlos todos: estrella) y cuántos eran. */
    private static final Map<UUID, it.unimi.dsi.fastutil.longs.LongOpenHashSet> LANE_LEFT = new LinkedHashMap<>();
    private static final Map<UUID, Integer> LANE_TOTAL = new LinkedHashMap<>();
    /** Tiempo de llegada a la meta (ticks). */
    private static final Map<UUID, Long> TIMES = new LinkedHashMap<>();

    public static boolean active() { return phase != Phase.IDLE; }

    /** Durante la carrera en modo Lucky Race (para la estrella de los lucky blocks). */
    public static boolean racing() { return raceMode && running(); }

    /** Se sigue corriendo: también durante los 2 minutos de la sala (los que no llegaron aún pueden llegar). */
    private static boolean running() { return phase == Phase.RACE || phase == Phase.LAST_CALL || phase == Phase.PREP; }

    /**
     * En cuanto alguien de la partida está en la sala de preparación (llegó a la meta, se teletransportó, lo que sea),
     * empiezan los 2 minutos para TODOS: aviso en pantalla y en el chat, y barra arriba. Al acabar, todos a la arena.
     */
    /** Quienes ya entraron a la sala (cada nuevo se anuncia a todos con el tiempo que queda). */
    private static final Set<UUID> ARRIVED = new HashSet<>();

    private static void arrived(ServerPlayer p) {
        if (!ARRIVED.add(p.getUUID())) return;
        if (phase == Phase.RACE || phase == Phase.LAST_CALL) startPrep(p);
        else if (phase == Phase.PREP)
            titleAll(Component.translatable("msg.justaluckyblock.arena_left", clock(phaseEnd - now)).withColor(0xFF5555),
                    Component.translatable("msg.justaluckyblock.arrived", p.getGameProfile().getName()).withColor(COLOR.getOrDefault(p.getUUID(), 0xFFFFFF)),
                    SoundEvents.NOTE_BLOCK_BELL.value());
    }

    private static void startPrep(ServerPlayer who) {
        if (phase != Phase.RACE && phase != Phase.LAST_CALL) return;
        phase = Phase.PREP;
        phaseEnd = now + PREP_TICKS;
        if (!roomReady) { LuckyArena.ensureRoom(level); LuckyArena.refillRoom(level); roomReady = true; }
        timerBar(Component.translatable("bar.justaluckyblock.prep", clock(phaseEnd - now)).withColor(0x55FFFF), 1f, net.minecraft.world.BossEvent.BossBarColor.BLUE);
        titleAll(Component.translatable("msg.justaluckyblock.arena_left", clock(phaseEnd - now)).withColor(0xFF5555),
                Component.translatable("msg.justaluckyblock.arrived", who.getGameProfile().getName()).withColor(COLOR.getOrDefault(who.getUUID(), 0xFFFFFF)),
                SoundEvents.RAID_HORN.value());
        level.getServer().getPlayerList().broadcastSystemMessage(Component.translatable("msg.justaluckyblock.prep_start").withColor(0xFF5555), false);
        board();
    }

    private static List<ServerPlayer> online() {
        List<ServerPlayer> out = new ArrayList<>();
        if (level == null) return out;
        for (UUID u : STARS.keySet()) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(u);
            if (p != null && !QUIT.contains(u)) out.add(p);
        }
        return out;
    }

    // ---------- inicio ----------
    static void begin(ServerLevel l, List<ServerPlayer> players, Map<UUID, net.minecraft.world.item.DyeColor> lanes, Map<UUID, Integer> laneIdx,
                      List<long[]> lucky, int length, boolean keep, boolean race) {
        stop();
        LANE_LEFT.clear();
        LANE_TOTAL.clear();
        TIMES.clear();
        laneIdx.forEach((u, k) -> {
            if (k < lucky.size()) {
                LANE_LEFT.put(u, new it.unimi.dsi.fastutil.longs.LongOpenHashSet(lucky.get(k)));
                LANE_TOTAL.put(u, lucky.get(k).length);
            }
        });
        level = l;
        len = length;
        keepInv = keep;
        raceMode = race;
        COLOR.clear();
        lanes.forEach((u, c) -> COLOR.put(u, c.getTextColor()));
        STARS.clear();
        DEATHS.clear();
        NAMES.clear();
        FINISHED.clear();
        QUIT.clear();
        roomReady = false;
        ARRIVED.clear();
        ALIVE.clear();
        FIGHTERS.clear();
        tiebreak = false;
        for (ServerPlayer p : players) {
            STARS.put(p.getUUID(), 0);
            DEATHS.put(p.getUUID(), 0);
            NAMES.put(p.getUUID(), p.getGameProfile().getName());
        }
        phase = Phase.RACE;
        raceStart = now + 120;   // tras la cuenta atrás de 5
        board();
    }

    /** Barra de arriba con la cuenta atrás (sala de preparación y últimos 5 minutos). */
    private static net.minecraft.server.level.ServerBossEvent timer;

    private static void timerBar(Component name, float progress, net.minecraft.world.BossEvent.BossBarColor color) {
        if (timer == null) timer = new net.minecraft.server.level.ServerBossEvent(name, color, net.minecraft.world.BossEvent.BossBarOverlay.PROGRESS);
        timer.setName(name);
        timer.setColor(color);
        timer.setProgress(Math.max(0f, Math.min(1f, progress)));
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) timer.addPlayer(p);
    }

    private static void hideTimer() {
        if (timer != null) { timer.removeAllPlayers(); timer = null; }
    }

    /** Batalla de la arena: siempre de día (se para el ciclo); al acabar la partida vuelve a correr. */
    private static boolean dayLocked;

    private static void lockDay(boolean on) {
        if (level == null || on == dayLocked) return;
        dayLocked = on;
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(!on, level.getServer());
        if (on) level.setDayTime(Math.floorDiv(level.getDayTime(), 24000L) * 24000L + 6000L);
    }

    public static void stop() {
        lockDay(false);
        phase = Phase.IDLE;
        hideTimer();   // la tabla se queda (siempre visible), pero a cero: la partida acabó
        STARS.clear();
        DEATHS.clear();
        TIMES.clear();
        LANE_LEFT.clear();
        LANE_TOTAL.clear();
        COLOR.clear();
        FINISHED.clear();
        QUIT.clear();
        ALIVE.clear();
        FIGHTERS.clear();
    }

    private static long finishedActive() { return FINISHED.stream().filter(u -> !QUIT.contains(u)).count(); }

    /** /lobby durante una partida: se rinde (queda en gris en la tabla y ya no cuenta para nada). */
    public static void quit(ServerPlayer p) {
        if (!active() || !STARS.containsKey(p.getUUID()) || !QUIT.add(p.getUUID())) return;
        ALIVE.remove(p.getUUID());
        level.getServer().getPlayerList().broadcastSystemMessage(Component.translatable("msg.justaluckyblock.gave_up", p.getDisplayName()).withColor(0xAAAAAA), false);
        if (online().isEmpty()) { stop(); return; }
        if (running() && !raceMode && finishedActive() >= online().size()) { phase = Phase.END; phaseEnd = now + 600; }
        if (phase == Phase.ARENA && ALIVE.size() <= 1) arenaWin();
        board();
    }

    // ---------- eventos ----------
    public static void star(ServerPlayer p, String why) {
        if (!STARS.containsKey(p.getUUID())) return;
        STARS.merge(p.getUUID(), 1, Integer::sum);
        level.getServer().getPlayerList().broadcastSystemMessage(Component.translatable("msg.justaluckyblock.star_" + why, p.getDisplayName()).withColor(0xFFD700), false);
        p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.MASTER, 1f, 1.5f);   // (la fanfarria es solo para el campeón)
        board();
    }

    static void onFinish(ServerPlayer p) {
        if (!running() || !STARS.containsKey(p.getUUID()) || QUIT.contains(p.getUUID()) || !FINISHED.add(p.getUUID())) return;
        TIMES.put(p.getUUID(), Math.max(0, now - raceStart));
        long t = Math.max(0, now - raceStart) / 20;
        level.getServer().getPlayerList().broadcastSystemMessage(Component.translatable("msg.justaluckyblock.finished_time",
                p.getDisplayName(), FINISHED.size(), String.format("%d:%02d", t / 60, t % 60)).withColor(0xFFD700), false);
        if (FINISHED.size() == 1) star(p, "first");
        arrived(p);
        // ya llegó: directo a la sala de preparación (sin PvP) mientras los demás terminan
        if (!roomReady) { LuckyArena.ensureRoom(level); LuckyArena.refillRoom(level); roomReady = true; }
        BlockPos s = LuckyArena.roomSpots(Math.max(8, STARS.size())).get((FINISHED.size() - 1) % Math.max(8, STARS.size()));
        p.setGameMode(GameType.SURVIVAL);
        p.teleportTo(level, s.getX() + 0.5, s.getY(), s.getZ() + 0.5, 0f, 0f);
        p.setRespawnPosition(Level.OVERWORLD, s, 0f, true, false);
        board();
    }

    public static void onDeath(ServerPlayer p) {
        if (!active() || !STARS.containsKey(p.getUUID())) return;
        DEATHS.merge(p.getUUID(), 1, Integer::sum);
        if ((phase == Phase.ARENA || phase == Phase.ARENA_WAIT) && ALIVE.remove(p.getUUID())) {
            level.getServer().getPlayerList().broadcastSystemMessage(Component.translatable("msg.justaluckyblock.eliminated", p.getDisplayName()).withColor(0xFF5555), false);
            if (phase == Phase.ARENA && ALIVE.size() <= 1) arenaWin();
        }
        board();
    }

    /** Al reaparecer en la arena (eliminado) se queda de espectador mirando. */
    public static void onRespawn(ServerPlayer p) {
        if (!active() || !STARS.containsKey(p.getUUID())) return;
        if (phase == Phase.ARENA || phase == Phase.ARENA_WAIT || phase == Phase.END) {
            if (!ALIVE.contains(p.getUUID())) {
                p.setGameMode(GameType.SPECTATOR);
                p.teleportTo(level, LuckyArena.ARENA.getX() + 0.5, LuckyArena.ARENA.getY() + 15, LuckyArena.ARENA.getZ() + 0.5, 0f, 60f);
            }
        }
    }

    /** El PvP solo está activo en la arena (tras la cuenta atrás). */
    public static boolean blockPvp(Entity target, DamageSource src) {
        if (!active() || !(target instanceof Player)) return false;
        Entity a = src.getEntity();
        return a instanceof Player && a != target && phase != Phase.ARENA;
    }

    // ---------- fases ----------
    /** 2 minutos en la sala de preparación desde que llega el primero. */
    private static final int PREP_TICKS = 2 * 60 * 20;

    private static void toPrep() {
        phase = Phase.PREP;
        phaseEnd = now + PREP_TICKS;
        timerBar(Component.translatable("bar.justaluckyblock.prep", clock(phaseEnd - now)).withColor(0x55FFFF), 1f, net.minecraft.world.BossEvent.BossBarColor.BLUE);
        if (!roomReady) { LuckyArena.ensureRoom(level); LuckyArena.refillRoom(level); roomReady = true; }
        List<ServerPlayer> ps = online();
        for (ServerPlayer p : ps) ARRIVED.add(p.getUUID());   // llevados todos a la vez: sin anuncio por cada uno
        List<BlockPos> spots = LuckyArena.roomSpots(ps.size());
        for (int i = 0; i < ps.size(); i++) {
            ServerPlayer p = ps.get(i);
            BlockPos s = spots.get(i);
            p.setGameMode(GameType.SURVIVAL);
            p.teleportTo(level, s.getX() + 0.5, s.getY(), s.getZ() + 0.5, 0f, 0f);
            p.setRespawnPosition(Level.OVERWORLD, s, 0f, true, false);
            p.setHealth(p.getMaxHealth());
        }
        titleAll(Component.translatable("msg.justaluckyblock.prep_title").withColor(0x55FFFF),
                Component.translatable("msg.justaluckyblock.prep_sub"), SoundEvents.BELL_BLOCK);
        board();
    }

    private static void toArena(Set<UUID> fighters, boolean tb) {
        hideTimer();
        tiebreak = tb;
        phase = Phase.ARENA_WAIT;
        phaseEnd = now + 10 * 20;
        if (!tb) LuckyArena.buildArena(level);   // el desempate, en la misma arena tal como quedó
        lockDay(true);
        FIGHTERS.clear();
        FIGHTERS.addAll(fighters);
        ALIVE.clear();
        ALIVE.addAll(fighters);
        List<ServerPlayer> ps = online();
        List<ServerPlayer> fs = new ArrayList<>();
        for (ServerPlayer p : ps) if (fighters.contains(p.getUUID())) fs.add(p);
        List<BlockPos> spots = LuckyArena.arenaSpots(fs.size());
        for (int i = 0; i < fs.size(); i++) {
            ServerPlayer p = fs.get(i);
            BlockPos s = spots.get(i);
            float yaw = (float) Math.toDegrees(Math.atan2(-(LuckyArena.ARENA.getX() - s.getX()), LuckyArena.ARENA.getZ() - s.getZ()));
            p.setGameMode(GameType.SURVIVAL);
            p.teleportTo(level, s.getX() + 0.5, s.getY(), s.getZ() + 0.5, yaw, 0f);
            p.setRespawnPosition(Level.OVERWORLD, LuckyArena.ARENA.above(15), 0f, true, false);
            p.setHealth(p.getMaxHealth());
            p.getFoodData().setFoodLevel(20);
        }
        for (ServerPlayer p : ps)
            if (!fighters.contains(p.getUUID())) {
                p.setGameMode(GameType.SPECTATOR);
                p.teleportTo(level, LuckyArena.ARENA.getX() + 0.5, LuckyArena.ARENA.getY() + 15, LuckyArena.ARENA.getZ() + 0.5, 0f, 60f);
            }
        if (tb) titleAll(Component.translatable("msg.justaluckyblock.tiebreaker").withColor(0xFF55FF), Component.literal(""), SoundEvents.WITHER_SPAWN);
        board();
    }

    private static void arenaWin() {
        UUID w = ALIVE.isEmpty() ? null : ALIVE.iterator().next();
        ServerPlayer wp = w == null ? null : level.getServer().getPlayerList().getPlayer(w);
        if (wp != null) star(wp, "arena");
        int max = STARS.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        Set<UUID> top = new LinkedHashSet<>();
        for (Map.Entry<UUID, Integer> e : STARS.entrySet())
            if (e.getValue() == max && level.getServer().getPlayerList().getPlayer(e.getKey()) != null) top.add(e.getKey());
        if (top.size() > 1) {
            phase = Phase.END;   // pausa breve antes del desempate
            phaseEnd = now + 100;
            pendingTie = top;
        } else champion(top.isEmpty() ? w : top.iterator().next());
    }

    private static Set<UUID> pendingTie;

    private static void champion(UUID u) {
        pendingTie = null;
        phase = Phase.END;
        phaseEnd = now + 200;
        String name = u == null ? "?" : NAMES.getOrDefault(u, "?");
        titleAll(Component.translatable("msg.justaluckyblock.champion", name).withColor(0xFFD700),
                Component.translatable("msg.justaluckyblock.champion_sub", STARS.getOrDefault(u, 0)), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE);
        level.getServer().getPlayerList().broadcastSystemMessage(Component.translatable("msg.justaluckyblock.champion", name).withColor(0xFFD700), false);
    }

    /** Fin de la partida: inventario vacío (también armadura y segunda mano), sin efectos, vida y comida llenas. */
    private static void resetPlayer(ServerPlayer p) {
        p.getInventory().clearContent();
        p.removeAllEffects();
        p.setHealth(p.getMaxHealth());
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(5f);
        p.inventoryMenu.broadcastChanges();
    }

    private static void finishGame() {
        for (ServerPlayer p : online()) {
            resetPlayer(p);
            p.setGameMode(GameType.SURVIVAL);
            p.setRespawnPosition(Level.OVERWORLD, null, 0f, false, false);
            LuckyLobby.toSpawn(p);
        }
        stop();
    }

    // ---------- tick ----------
    public static void tick(MinecraftServer server) {
        now++;
        if (level == null && LuckyWorld.is(server.overworld())) {
            level = server.overworld();
            LuckyArena.ensureRoom(level);   // mundos de antes: la sala nueva aparece sola (si ya está, no se toca)
        }
        if (phase == Phase.IDLE) {   // la tabla se ve siempre (en el lobby: los conectados y lo de la última partida)
            if (level != null && now % 20 == 0) board();
            return;
        }
        if (level == null) return;
        if (now % 10 == 0 && running())   // alguien entró a la sala: el primero empieza los 2 minutos, los demás se anuncian
            for (ServerPlayer p : online())
                if (p.level() == level && LuckyArena.inRoom(p.blockPosition())) arrived(p);
        switch (phase) {
            case LAST_CALL -> {
                if (now % 20 == 0) timerBar(Component.translatable("board.justaluckyblock.last_call", clock(phaseEnd - now)).withColor(0xFF5555),
                        (phaseEnd - now) / (5f * 60 * 20), net.minecraft.world.BossEvent.BossBarColor.RED);
                if (now >= phaseEnd) toPrep();
            }
            case PREP -> {
                if ((phaseEnd - now) % 20 == 0) timerBar(Component.translatable("bar.justaluckyblock.prep", clock(phaseEnd - now)).withColor(0x55FFFF),
                        (phaseEnd - now) / (float) PREP_TICKS, net.minecraft.world.BossEvent.BossBarColor.BLUE);
                long left = (phaseEnd - now) / 20;
                if ((phaseEnd - now) % 20 == 0 && (left == 60 || left == 30 || left <= 5 && left > 0))
                    titleAll(Component.literal(String.valueOf(left)).withColor(0x55FFFF), Component.translatable("msg.justaluckyblock.prep_sub"), SoundEvents.NOTE_BLOCK_HAT.value());
                if (now >= phaseEnd) {
                    Set<UUID> all = new LinkedHashSet<>();
                    for (ServerPlayer p : online()) all.add(p.getUUID());
                    toArena(all, false);
                }
            }
            case ARENA_WAIT -> {
                long left = (phaseEnd - now + 19) / 20;
                if ((phaseEnd - now) % 20 == 0 && left > 0)
                    titleAll(Component.literal(String.valueOf(left)).withColor(0xFF5555),
                            tiebreak ? Component.translatable("msg.justaluckyblock.tiebreaker") : Component.translatable("msg.justaluckyblock.arena_sub"),
                            SoundEvents.NOTE_BLOCK_PLING.value());
                if (now >= phaseEnd) {
                    phase = Phase.ARENA;
                    titleAll(Component.translatable("msg.justaluckyblock.fight").withColor(0xFF5555), Component.literal(""), SoundEvents.ENDER_DRAGON_GROWL);
                    ALIVE.removeIf(u -> server.getPlayerList().getPlayer(u) == null);
                    if (ALIVE.size() <= 1) arenaWin();
                }
            }
            case ARENA -> {
                if (now % 20 == 0) {
                    ALIVE.removeIf(u -> server.getPlayerList().getPlayer(u) == null);
                    if (ALIVE.size() <= 1) arenaWin();
                }
            }
            case END -> {
                if (now >= phaseEnd) {
                    if (pendingTie != null) { Set<UUID> t = pendingTie; pendingTie = null; toArena(t, true); }
                    else if (raceMode) finishGame();
                    else { for (ServerPlayer p : online()) resetPlayer(p); stop(); }
                }
            }
            default -> {}
        }
        if (now % 20 == 0 && phase != Phase.IDLE) board();
    }

    private static void titleAll(Component title, Component sub, SoundEvent snd) {
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
            p.connection.send(new ClientboundSetSubtitleTextPacket(sub));
            p.connection.send(new ClientboundSetTitleTextPacket(title));
            p.playNotifySound(snd, SoundSource.MASTER, 1f, 1f);
        }
    }

    // ---------- tabla a la derecha ----------
    private static final String OBJ = "jalb_race";
    private static int shownLines;

    private static String clock(long ticks) {
        long t = Math.max(0, ticks) / 20;
        return String.format("%d:%02d", t / 60, t % 60);
    }

    /** Lucky block roto: si era de su carril, cuenta; al romper todos los de su carril, estrella (modo carrera). */
    public static void onLuckyBroken(ServerPlayer p, BlockPos pos) {
        if (!racing()) return;
        var left = LANE_LEFT.get(p.getUUID());
        if (left == null || !left.remove(pos.asLong())) return;
        if (left.isEmpty() && LANE_TOTAL.getOrDefault(p.getUUID(), 0) > 0) star(p, "lane");
        board();
    }

    /**
     * Tabla ("Leaderboard"): keepInventory y modo; el estado (tiempo, sala, arena); y una fila por cada jugador conectado,
     * siempre (aunque tenga 0): ★ estrellas, ☠ muertes, nombre, lucky blocks rotos de su carril y su tiempo de llegada.
     * Toda la fila va del color de su carril (gris si se rindió, se desconectó o cayó en la arena).
     */
    private static void board() {
        if (level == null) return;
        Scoreboard sb = level.getServer().getScoreboard();
        Objective o = sb.getObjective(OBJ);
        if (o == null) {
            o = sb.addObjective(OBJ, ObjectiveCriteria.DUMMY, Component.translatable("board.justaluckyblock.title").withColor(0xFFD700),
                    ObjectiveCriteria.RenderType.INTEGER, false, BlankFormat.INSTANCE);
            sb.setDisplayObjective(DisplaySlot.SIDEBAR, o);
        }
        List<Component> lines = new ArrayList<>();
        boolean kp = keepInv, rm = raceMode;
        if (phase == Phase.IDLE) {   // en el lobby: las opciones elegidas ahora
            LuckyRace.Data d = LuckyRace.Data.get(level);
            kp = d.optKeep;
            rm = d.optRace;
        }
        lines.add(Component.literal("keepInventory ").withColor(0xCCCCCC)
                .append(Component.literal(kp ? "true" : "false").withColor(kp ? 0x55FF55 : 0xFF5555)));
        lines.add(Component.translatable(rm ? "board.justaluckyblock.mode_race" : "board.justaluckyblock.mode_free").withColor(rm ? 0xFFD700 : 0x55FFFF));
        int np = phase == Phase.IDLE ? LuckyRace.Data.get(level).optN : online().size();   // en el lobby: los elegidos; en partida: los que juegan
        lines.add(Component.translatable("board.justaluckyblock.players", Component.literal(np > 0 ? String.valueOf(np) : "—").withColor(0xFFFFFF)).withColor(0xCCCCCC));
        Component status = switch (phase) {
            case RACE -> Component.translatable("board.justaluckyblock.race", clock(now - raceStart));
            case LAST_CALL -> Component.translatable("board.justaluckyblock.last_call", clock(phaseEnd - now)).withColor(0xFF5555);
            case PREP -> Component.translatable("board.justaluckyblock.prep", clock(phaseEnd - now)).withColor(0x55FFFF);
            case ARENA_WAIT, ARENA -> Component.translatable(tiebreak ? "board.justaluckyblock.tiebreak" : "board.justaluckyblock.arena", ALIVE.size()).withColor(0xFF55FF);
            case IDLE -> Component.translatable("board.justaluckyblock.lobby").withColor(0x55FF55);
            default -> Component.translatable("board.justaluckyblock.end").withColor(0xFFD700);
        };
        lines.add(status);
        lines.add(Component.literal(" "));
        List<UUID> order = new ArrayList<>();   // todos los conectados (los que no juegan también, con 0)
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            order.add(p.getUUID());
            NAMES.putIfAbsent(p.getUUID(), p.getGameProfile().getName());
        }
        order.sort((a2, b2) -> STARS.getOrDefault(b2, 0) != STARS.getOrDefault(a2, 0).intValue() ? STARS.getOrDefault(b2, 0) - STARS.getOrDefault(a2, 0)
                : Long.compare(TIMES.getOrDefault(a2, Long.MAX_VALUE), TIMES.getOrDefault(b2, Long.MAX_VALUE)));
        for (UUID u : order) {
            int st = STARS.getOrDefault(u, 0), d = DEATHS.getOrDefault(u, 0);
            boolean out = QUIT.contains(u) || ((phase == Phase.ARENA || phase == Phase.ARENA_WAIT || phase == Phase.END) && !ALIVE.contains(u) && !FIGHTERS.isEmpty());
            int col = out ? 0x777777 : COLOR.getOrDefault(u, 0xFFFFFF);
            StringBuilder row = new StringBuilder("★" + st + " ☠" + d + " " + NAMES.getOrDefault(u, "?"));
            Integer tot = LANE_TOTAL.get(u);
            if (raceMode && tot != null && tot > 0) row.append(" ").append(tot - LANE_LEFT.get(u).size()).append("/").append(tot);
            if (TIMES.containsKey(u)) row.append(" ⌚").append(clock(TIMES.get(u)));
            lines.add(Component.literal(row.toString()).withColor(col));
        }
        for (int i = 0; i < lines.size(); i++) {
            var acc = sb.getOrCreatePlayerScore(ScoreHolder.forNameOnly("jalb_l" + i), o);
            acc.set(100 - i);
            acc.display(lines.get(i));
        }
        for (int i = lines.size(); i < shownLines; i++) sb.resetSinglePlayerScore(ScoreHolder.forNameOnly("jalb_l" + i), o);
        shownLines = lines.size();
    }

    /** Ajusta keep inventory según la opción del lobby. */
    static void applyKeepInventory(ServerLevel l, boolean keep) {
        l.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(keep, l.getServer());
    }
}
