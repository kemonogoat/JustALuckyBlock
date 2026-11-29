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
 * Modo carrera: cronómetro, estrellas y muertes en una tabla a la derecha de la pantalla.
 * 1. Carrera: el primero en llegar gana una estrella y los demás tienen 5 minutos para llegar.
 * 2. Sala de preparación (3 minutos, sin PvP) con todas las mesas y estaciones de trabajo.
 * 3. Arena: cuenta atrás de 10 s y PvP; quien muere queda de espectador; el último en pie gana una estrella.
 * 4. Gana quien tenga más estrellas. Si hay empate, desempate en una arena nueva solo con los empatados ("TIEBREAKER").
 * En los lucky blocks también puede salir una estrella (1 de cada 100) durante la carrera.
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
    private static final Set<UUID> FINISHED = new LinkedHashSet<>(), ALIVE = new HashSet<>(), FIGHTERS = new HashSet<>();

    public static boolean active() { return phase != Phase.IDLE; }

    /** Durante la carrera en modo Lucky Race (para la estrella de los lucky blocks). */
    public static boolean racing() { return raceMode && (phase == Phase.RACE || phase == Phase.LAST_CALL); }

    private static boolean running() { return phase == Phase.RACE || phase == Phase.LAST_CALL; }

    private static List<ServerPlayer> online() {
        List<ServerPlayer> out = new ArrayList<>();
        if (level == null) return out;
        for (UUID u : STARS.keySet()) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(u);
            if (p != null) out.add(p);
        }
        return out;
    }

    // ---------- inicio ----------
    static void begin(ServerLevel l, List<ServerPlayer> players, Map<UUID, net.minecraft.world.item.DyeColor> lanes, int length, boolean keep, boolean race) {
        stop();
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
        ALIVE.clear();
        FIGHTERS.clear();
        tiebreak = false;
        for (ServerPlayer p : players) {
            STARS.put(p.getUUID(), 0);
            DEATHS.put(p.getUUID(), 0);
            NAMES.put(p.getUUID(), p.getGameProfile().getName());
        }
        phase = Phase.RACE;
        raceStart = now + 220;   // tras la cuenta atrás de 10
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

    public static void stop() {
        phase = Phase.IDLE;
        hideTimer();
        if (level != null) {
            Scoreboard sb = level.getServer().getScoreboard();
            Objective o = sb.getObjective(OBJ);
            if (o != null) sb.removeObjective(o);
        }
    }

    // ---------- eventos ----------
    public static void star(ServerPlayer p, String why) {
        if (!STARS.containsKey(p.getUUID())) return;
        STARS.merge(p.getUUID(), 1, Integer::sum);
        level.getServer().getPlayerList().broadcastSystemMessage(Component.translatable("msg.justaluckyblock.star_" + why, p.getDisplayName()).withColor(0xFFD700), false);
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1f, 1.2f);
        board();
    }

    static void onFinish(ServerPlayer p) {
        if (!running() || !STARS.containsKey(p.getUUID()) || !FINISHED.add(p.getUUID())) return;
        long t = Math.max(0, now - raceStart) / 20;
        level.getServer().getPlayerList().broadcastSystemMessage(Component.translatable("msg.justaluckyblock.finished_time",
                p.getDisplayName(), FINISHED.size(), String.format("%d:%02d", t / 60, t % 60)).withColor(0xFFD700), false);
        if (!raceMode) {   // modo libre: solo tiempos; al llegar todos, la tabla se queda un rato y se quita
            p.setRespawnPosition(Level.OVERWORLD, null, 0f, false, false);
            if (FINISHED.size() >= online().size()) { phase = Phase.END; phaseEnd = now + 600; }
            board();
            return;
        }
        if (FINISHED.size() == 1) {
            star(p, "first");
            phase = Phase.LAST_CALL;
            phaseEnd = now + 5 * 60 * 20;
            titleAll(Component.translatable("msg.justaluckyblock.last_call_title").withColor(0xFF5555),
                    Component.translatable("msg.justaluckyblock.last_call_sub"), SoundEvents.RAID_HORN.value());
        }
        p.setGameMode(GameType.SPECTATOR);   // ya llegó: mira a los demás
        if (FINISHED.size() >= online().size()) toPrep();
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
    private static void toPrep() {
        phase = Phase.PREP;
        phaseEnd = now + 3 * 60 * 20;
        timerBar(Component.translatable("bar.justaluckyblock.prep", clock(phaseEnd - now)).withColor(0x55FFFF), 1f, net.minecraft.world.BossEvent.BossBarColor.BLUE);
        LuckyArena.buildRoom(level);
        List<ServerPlayer> ps = online();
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
        LuckyArena.buildArena(level);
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

    private static void finishGame() {
        for (ServerPlayer p : online()) {
            p.setGameMode(GameType.SURVIVAL);
            p.setRespawnPosition(Level.OVERWORLD, null, 0f, false, false);
            LuckyLobby.toSpawn(p);
        }
        stop();
    }

    // ---------- tick ----------
    public static void tick(MinecraftServer server) {
        now++;
        if (phase == Phase.IDLE || level == null) return;
        switch (phase) {
            case LAST_CALL -> {
                if (now % 20 == 0) timerBar(Component.translatable("board.justaluckyblock.last_call", clock(phaseEnd - now)).withColor(0xFF5555),
                        (phaseEnd - now) / (5f * 60 * 20), net.minecraft.world.BossEvent.BossBarColor.RED);
                if (now >= phaseEnd) toPrep();
            }
            case PREP -> {
                if ((phaseEnd - now) % 20 == 0) timerBar(Component.translatable("bar.justaluckyblock.prep", clock(phaseEnd - now)).withColor(0x55FFFF),
                        (phaseEnd - now) / (3f * 60 * 20), net.minecraft.world.BossEvent.BossBarColor.BLUE);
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
                    else stop();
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
        lines.add(Component.translatable("board.justaluckyblock.mode", Component.translatable(raceMode ? "board.justaluckyblock.mode_race" : "board.justaluckyblock.mode_free")
                .withColor(raceMode ? 0xFFD700 : 0x55FFFF)).withColor(0xCCCCCC));
        lines.add(Component.translatable("board.justaluckyblock.keep", keepInv ? "true" : "false").withColor(0xCCCCCC));
        lines.add(Component.translatable("board.justaluckyblock.length", len).withColor(0xCCCCCC));
        Component status = switch (phase) {
            case RACE -> Component.translatable("board.justaluckyblock.race", clock(now - raceStart));
            case LAST_CALL -> Component.translatable("board.justaluckyblock.last_call", clock(phaseEnd - now)).withColor(0xFF5555);
            case PREP -> Component.translatable("board.justaluckyblock.prep", clock(phaseEnd - now)).withColor(0x55FFFF);
            case ARENA_WAIT, ARENA -> Component.translatable(tiebreak ? "board.justaluckyblock.tiebreak" : "board.justaluckyblock.arena", ALIVE.size()).withColor(0xFF55FF);
            default -> Component.translatable("board.justaluckyblock.end").withColor(0xFFD700);
        };
        lines.add(status);
        lines.add(Component.literal(" "));
        List<UUID> order = new ArrayList<>(STARS.keySet());
        order.sort((a2, b2) -> STARS.get(b2) - STARS.get(a2));
        for (UUID u : order) {
            int st = STARS.get(u), d = DEATHS.getOrDefault(u, 0);
            boolean online = level.getServer().getPlayerList().getPlayer(u) != null;
            boolean out = !online || ((phase == Phase.ARENA || phase == Phase.ARENA_WAIT || phase == Phase.END) && !ALIVE.contains(u) && !FIGHTERS.isEmpty());
            lines.add(Component.literal("")
                    .append(Component.literal("☠" + d + " ").withColor(out ? 0x777777 : 0xFF7777))
                    .append(Component.literal("★" + st + " ").withColor(out ? 0x777777 : 0xFFD700))
                    .append(Component.literal(NAMES.getOrDefault(u, "?")).withColor(out ? 0x777777 : COLOR.getOrDefault(u, 0xFFFFFF))));
        }
        for (int i = 0; i < lines.size(); i++) {
            var acc = sb.getOrCreatePlayerScore(ScoreHolder.forNameOnly("#l" + i), o);
            acc.set(100 - i);
            acc.display(lines.get(i));
        }
        for (int i = lines.size(); i < shownLines; i++) sb.resetSinglePlayerScore(ScoreHolder.forNameOnly("#l" + i), o);
        shownLines = lines.size();
    }

    /** Ajusta keep inventory según la opción del lobby. */
    static void applyKeepInventory(ServerLevel l, boolean keep) {
        l.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(keep, l.getServer());
    }
}
