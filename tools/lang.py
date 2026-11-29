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
})
base.update({
 "msg.justaluckyblock.tick_fast": ("Time runs 25 times faster until the next lucky block!", "¡El tiempo va 25 veces más rápido hasta el próximo lucky block!"),
 "msg.justaluckyblock.tick_normal": ("Time is back to normal", "El tiempo vuelve a la normalidad"),
 "msg.justaluckyblock.race_start": ("Building a new race for %s players…", "Generando un circuito nuevo para %s jugadores…"),
 "msg.justaluckyblock.race_building": ("Building the race… %s", "Generando el circuito… %s"),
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
