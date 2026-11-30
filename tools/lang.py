"""Genera los idiomas: en_us y es_* (es_es, es_mx, es_ar). Uso: python3 tools/lang.py"""
import json, os
B = "src/main/resources/assets/justaluckyblock/lang/"
ev = {
 "items": ("Lucky items", "Ítems de la suerte"), "ore_rain": ("Ore rain", "Lluvia de minerales"),
 "food_rain": ("Food rain", "Lluvia de comida"), "treasure": ("Treasure chest", "Cofre del tesoro"),
 "xp": ("XP fountain", "Fuente de experiencia"), "blessing": ("Blessing", "Bendición"), "pets": ("New friends", "Nuevos amigos"),
 "guardians": ("Guardians", "Guardianes"), "ore_pillar": ("Ore pillar", "Pilar de minerales"), "lucky_ring": ("More lucky blocks", "Más lucky blocks"),
 "kit": ("Battle kit", "Equipo de batalla"), "party": ("Party!", "¡Fiesta!"),
 "junk": ("Junk", "Basura"), "anvil": ("Anvil trap", "Trampa de yunques"), "prison": ("Locked in!", "¡Encerrado!"),
 "tnt": ("TNT everywhere", "TNT por todos lados"), "horde": ("Surrounded!", "¡Rodeado!"), "lightning": ("Storm", "Tormenta"),
 "launch": ("To the sky", "Al cielo"), "curse": ("Curse", "Maldición"), "webs": ("Spider nest", "Nido de arañas"),
 "creepers": ("Charged creepers", "Creepers cargados"), "silverfish": ("Infestation", "Plaga"), "meteor": ("Meteor shower", "Lluvia de meteoritos"),
 "fake_treasure": ("Treasure…?", "¿Tesoro…?"), "gravel": ("Landslide", "Derrumbe"),
}
gui = {
 "tab_all": ("All items", "Todos los ítems"), "search": ("Search… (@mod)", "Buscar… (@mod)"),
 "loading": ("Loading…", "Cargando…"), "only_ops": ("Only operators can edit the lucky block", "Solo los operadores pueden editar el lucky block"),
 "offline": ("Join a world to edit the lucky block", "Entra a un mundo para editar el lucky block"),
 "close": ("Close", "Cerrar"), "apply": ("Apply", "Aplicar"), "crazy_on": ("Crazy mode: ON", "Modo loco: SÍ"), "crazy_off": ("Crazy mode: OFF", "Modo loco: NO"),
 "presets": ("Presets", "Presets"), "no_presets": ("No presets yet", "Aún no hay presets"), "sure": ("Sure?", "¿Seguro?"),
 "presets_hint": ("Right-click: rename", "Clic der.: renombrar"), "save_as": ("Save as…", "Guardar como…"),
 "default_name": ("list", "lista"), "reset_all": ("All (default)", "Todo (por defecto)"),
 "f_all": ("All", "Todos"), "f_on": ("Active", "Activos"), "f_lucky": ("Lucky", "Lucky"), "f_unlucky": ("Unlucky", "Unlucky"),
 "select_all": ("Add all", "Activar todo"), "deselect_all": ("Remove all", "Quitar todo"),
 "empty": ("Nothing here", "No hay nada aquí"), "off": ("off", "inactivo"), "lucky": ("lucky", "lucky"), "unlucky": ("unlucky", "unlucky"),
 "count": ("%s active · %s lucky · %s unlucky", "%s activos · %s lucky · %s unlucky"),
 "hint": ("Left: lucky · Right: unlucky · Same click again: off · Drag: many · Buttons act on what you see",
          "Izq.: lucky · Der.: unlucky · Repetir: quitar · Arrastrar: varios · Los botones afectan a lo que se ve"),
 "save_title": ("Save list as", "Guardar lista como"), "rename_title": ("Rename preset", "Renombrar preset"),
 "ok": ("OK", "Aceptar"), "cancel": ("Cancel", "Cancelar"),
 "st.applied": ("Applied on the server", "Aplicado en el servidor"), "st.saved": ("Preset saved", "Preset guardado"),
 "st.deleted": ("Preset deleted", "Preset borrado"), "st.renamed": ("Preset renamed", "Preset renombrado"),
 "st.error": ("Something went wrong (see the server log)", "Algo falló (mira el log del servidor)"),
 "st.only_ops": ("Only operators", "Solo operadores"), "st.loaded": ("Loaded %s (not applied yet)", "%s cargado (sin aplicar)"),
 "st.reset": ("All items, default classes (not applied yet)", "Todos los ítems, clases por defecto (sin aplicar)"),
}
base = {
 "block.justaluckyblock.lucky_block": ("Lucky Block", "Lucky Block"),
 "generator.justaluckyblock.lucky_islands": ("Lucky Islands", "Lucky Islands"),
 "biome.justaluckyblock.lucky_islands": ("Lucky Islands", "Lucky Islands"),
 "msg.justaluckyblock.lucky": ("Lucky! %s", "¡Suerte! %s"), "msg.justaluckyblock.unlucky": ("Unlucky! %s", "¡Mala suerte! %s"),
 "msg.justaluckyblock.crazy_on": ("Lucky block crazy mode: ON", "Modo loco del lucky block: SÍ"),
 "msg.justaluckyblock.crazy_off": ("Lucky block crazy mode: OFF", "Modo loco del lucky block: NO"),
}

ev.update({
 "elytra": ("Wings!", "¡Alas!"), "totem": ("Second life", "Segunda vida"), "feast": ("Feast", "Banquete"), "chickens": ("Chicken rain", "Lluvia de pollos"),
 "aquarium": ("Aquarium", "Acuario"), "tnt_ring": ("TNT halo", "Corona de TNT"), "crumble": ("The road crumbles!", "¡El camino se desmorona!"),
 "miniboss": ("Mini-boss!", "¡Minijefe!"), "patrol": ("Elite patrol", "Patrulla de élite"), "witches": ("Coven", "Aquelarre"),
 "phantoms": ("Phantoms", "Phantoms"), "bees": ("Angry bees", "Abejas furiosas"), "darkness": ("Something is here…", "Algo anda aquí…"),
 "tick_rush": ("TIME WARP x25", "TIEMPO x25"),
 "arsenal": ("Arsenal", "Arsenal"), "ammo_crate": ("Ammo crate", "Caja de munición"), "relic": ("Legendary relic", "Reliquia legendaria"),
 "turret": ("Turret", "Torreta"), "potions": ("Brewer's luck", "Suerte del alquimista"), "spawn_eggs": ("Spawn eggs", "Huevos generadores"),
 "boss_egg": ("BOSS EGG!", "¡HUEVO DE JEFE!"),
})
base.update({
 "msg.justaluckyblock.tick_fast": ("Time runs 25 times faster until the next lucky block!", "¡El tiempo va 25 veces más rápido hasta el próximo lucky block!"),
 "msg.justaluckyblock.tick_normal": ("Time is back to normal", "El tiempo vuelve a la normalidad"),
 "msg.justaluckyblock.race_start": ("Building a new race for %s players…", "Generando un circuito nuevo para %s jugadores…"),
 "msg.justaluckyblock.race_building": ("Building the race… %s", "Generando circuito… %s"),
 "msg.justaluckyblock.race_done": ("Race ready! %s lanes. Go to the start!", "¡Circuito listo! %s carriles. ¡A la salida!"),
 "msg.justaluckyblock.race_busy": ("Already building, wait a moment", "Ya se está generando, espera un momento"),
 "msg.justaluckyblock.race_clearing": ("Clearing the race…", "Borrando el circuito…"),
 "msg.justaluckyblock.race_cleared": ("Race cleared", "Circuito borrado"),
 "msg.justaluckyblock.lobby_built": ("Lobby built at 0 100 0", "Lobby creado en 0 100 0"),
 "sign.justaluckyblock.player1": ("1 player", "1 jugador"), "sign.justaluckyblock.players": ("%s players", "%s jugadores"),
 "sign.justaluckyblock.clear": ("Clear race", "Borrar circuito"), "sign.justaluckyblock.choose": ("How many", "¿Cuántos"),
 "sign.justaluckyblock.choose2": ("players? ←", "jugarán? ←"), "sign.justaluckyblock.lane": ("Lane %s", "Carril %s"),
 "sign.justaluckyblock.finish": ("FINISH!", "¡META!"),
 "boss.justaluckyblock.swift": ("Swift %s", "%s veloz"), "boss.justaluckyblock.giant": ("Giant %s", "%s gigante"),
 "boss.justaluckyblock.berserk": ("Berserk %s", "%s furioso"), "boss.justaluckyblock.shadow": ("Shadow %s", "%s sombrío"),
 "boss.justaluckyblock.iron": ("Iron %s", "%s de hierro"), "boss.justaluckyblock.plague": ("Plague %s", "%s de la plaga"),
})

base.update({
 "msg.justaluckyblock.race_none": ("No race yet: pick how many players first", "Aún no hay circuito: elige primero cuántos jugarán"),
 "msg.justaluckyblock.race_go": ("Race starting with %s players!", "¡Empieza la carrera con %s jugadores!"),
 "msg.justaluckyblock.your_lane": ("Your lane: %s (%s)", "Tu carril: %s (%s)"),
 "msg.justaluckyblock.go": ("GO!", "¡YA!"),
 "msg.justaluckyblock.checkpoint": ("Checkpoint!", "¡Checkpoint!"),
 "msg.justaluckyblock.finished": ("%s reached the finish! Place %s", "¡%s llegó a la meta! Puesto %s"),
 "sign.justaluckyblock.start": ("Start", "Iniciar"),
 "biome.justaluckyblock.sky_sunset": ("Sunset Rim", "Borde del Atardecer"), "biome.justaluckyblock.sky_candy": ("Candy Skies", "Cielo de Caramelo"),
 "biome.justaluckyblock.sky_aurora": ("Aurora Drift", "Deriva Aurora"), "biome.justaluckyblock.sky_space": ("Deep Space", "Espacio Profundo"),
 "biome.justaluckyblock.sky_golden": ("Golden Hour", "Hora Dorada"), "biome.justaluckyblock.sky_mint": ("Mint Meadow", "Pradera de Menta"),
})

base.update({
 "sign.justaluckyblock.regen": ("Regenerate", "Re-generar"),
 "msg.justaluckyblock.race_oldgen": ("The previous race was made by an older version and can't be erased: use a new world for a clean map",
   "El circuito anterior es de una versión vieja y no se puede borrar: usa un mundo nuevo para tenerlo limpio"),
})

base.update({
 "msg.justaluckyblock.race_bar": ("Building the race…", "Generando el circuito…"),
 "msg.justaluckyblock.finished_time": ("%s reached the finish! Place %s · %s", "¡%s llegó a la meta! Puesto %s · %s"),
 "msg.justaluckyblock.last_call_title": ("2 MINUTES TO THE ARENA!", "¡2 MINUTOS PARA LA ARENA!"),
 "msg.justaluckyblock.last_call_sub": ("Someone won the race · then everyone goes to the arena as they are", "Alguien ganó la carrera · luego todos a la arena como estén"),
 "msg.justaluckyblock.prep_title": ("Get ready!", "¡Prepárate!"),
 "msg.justaluckyblock.prep_sub": ("Craft and prepare: the arena starts soon", "Craftea y prepárate: pronto empieza la arena"),
 "msg.justaluckyblock.arena_sub": ("Last one standing wins a star", "El último en pie gana una estrella"),
 "msg.justaluckyblock.tiebreaker": ("TIEBREAKER", "DESEMPATE"),
 "msg.justaluckyblock.fight": ("FIGHT!", "¡A PELEAR!"),
 "msg.justaluckyblock.eliminated": ("%s was eliminated", "%s fue eliminado"),
 "msg.justaluckyblock.champion": ("%s is the champion!", "¡%s es el campeón!"),
 "msg.justaluckyblock.champion_sub": ("%s stars", "%s estrellas"),
 "msg.justaluckyblock.star_first": ("★ %s won the race!", "★ ¡%s ganó la carrera!"),
 "msg.justaluckyblock.star_arena": ("★ %s won the arena!", "★ ¡%s ganó la arena!"),
 "msg.justaluckyblock.star_lucky": ("★ %s found a star in a lucky block!", "★ ¡%s encontró una estrella en un lucky block!"),
 "msg.justaluckyblock.opt_len": ("Track length: %s blocks", "Largo del circuito: %s bloques"),
 "msg.justaluckyblock.opt_race_on": ("Race mode: ON", "Modo carrera: SÍ"), "msg.justaluckyblock.opt_race_off": ("Race mode: OFF", "Modo carrera: NO"),
 "msg.justaluckyblock.opt_keep_on": ("Keep inventory: ON", "Conservar inventario: SÍ"), "msg.justaluckyblock.opt_keep_off": ("Keep inventory: OFF", "Conservar inventario: NO"),
 "board.justaluckyblock.title": ("Leaderboard", "Leaderboard"),
 "board.justaluckyblock.race": ("Time %s", "Tiempo %s"), "board.justaluckyblock.last_call": ("Last call %s", "Últimos %s"),
 "board.justaluckyblock.prep": ("Preparing %s", "Preparación %s"), "board.justaluckyblock.arena": ("Arena · %s alive", "Arena · %s vivos"),
 "board.justaluckyblock.tiebreak": ("Tiebreaker · %s alive", "Desempate · %s vivos"), "board.justaluckyblock.end": ("Finished", "Terminado"),
 "board.justaluckyblock.info": ("%s blocks · %s", "%s bloques · %s"),
 "board.justaluckyblock.keep_on": ("keep inv.", "conserva inv."), "board.justaluckyblock.keep_off": ("loses inv.", "pierde inv."),
 "sign.justaluckyblock.blocks": ("%s BLOCKS", "%s BLOQUES"), "sign.justaluckyblock.selected": ("✔ selected", "✔ elegido"),
 "sign.justaluckyblock.choose_this": ("press", "pulsar"), "sign.justaluckyblock.race_mode": ("RACE MODE", "MODO CARRERA"),
 "sign.justaluckyblock.keep_inv": ("KEEP INVENTORY", "CONSERVAR INV."), "sign.justaluckyblock.on": ("ON", "SÍ"), "sign.justaluckyblock.off": ("OFF", "NO"),
})

base.update({
 "board.justaluckyblock.mode": ("Mode: %s", "Modo: %s"), "board.justaluckyblock.mode_race": ("Race mode", "Race mode"),
 "board.justaluckyblock.mode_free": ("Normal mode", "Normal mode"),
 "msg.justaluckyblock.prep_start": ("⚔ Someone reached the preparation room: in 2 minutes EVERYONE goes to the arena, as they are!", "⚔ Alguien llegó a la sala de preparación: ¡en 2 minutos TODOS van a la arena, como estén!"),
 "msg.justaluckyblock.players_selected": ("Players: %s ✔ · press Regenerate to build the race", "Jugadores: %s ✔ · pulsa Re-generar para generar el circuito"),
 "board.justaluckyblock.players": ("Players: %s", "Jugadores: %s"),
 "msg.justaluckyblock.parkour_sub": ("Room %s · find the way out!", "Habitación %s · ¡encuentra la salida!"),
 "msg.justaluckyblock.dropper_sub": ("Fall into the water at the bottom!", "¡Cae en el agua del fondo!"),
 "msg.justaluckyblock.minigame_won": ("You made it!", "¡Lo lograste!"),
 "msg.justaluckyblock.minigame_timeout": ("Time's up!", "¡Se acabó el tiempo!"),
 "board.justaluckyblock.lobby": ("In the lobby", "En el lobby"),
 "board.justaluckyblock.opts": ("keepInventory %s · %s", "keepInventory %s · %s"),
 "msg.justaluckyblock.star_lane": ("★ %s broke every lucky block of their lane!", "★ ¡%s rompió todos los lucky blocks de su carril!"), "board.justaluckyblock.keep": ("Keep inventory: %s", "Keep inventory: %s"),
 "board.justaluckyblock.length": ("Length: %s blocks", "Largo: %s bloques"),
 "msg.justaluckyblock.race_wiping": ("Preparing chunks… %s", "Preparando chunks… %s"),
 "msg.justaluckyblock.gave_up": ("%s gave up and went back to the lobby", "%s se rindió y volvió al lobby"),
 "bar.justaluckyblock.prep": ("⚔ Arena in %s · get ready!", "⚔ Arena en %s · ¡prepárate!"),
})
for k, v in ev.items(): base["event.justaluckyblock." + k] = v
for k, v in gui.items(): base["gui.justaluckyblock." + k] = v
for k, (e, s) in base.items():
    for t in (e, s): assert "%" not in t.replace("%s", ""), k
def out(i):
    d = {k: v[i] for k, v in base.items()}
    for n in range(11, 256): d["enchantment.level.%d" % n] = str(n)   # niveles del modo loco
    return d
os.makedirs(B, exist_ok=True)
for name, i in (("en_us", 0), ("es_es", 1), ("es_mx", 1), ("es_ar", 1)):
    with open(B + name + ".json", "w", encoding="utf-8") as f: json.dump(out(i), f, ensure_ascii=False, indent=1)
print("claves:", len(base))
