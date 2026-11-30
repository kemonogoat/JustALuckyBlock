import sys, gzip, collections; sys.path.insert(0, sys.argv[1]); import nbt  # argv[1] = carpeta con nbt.py (tools/)
# Guarda la sala de preparación tal como está en un mundo (hecha a mano) como plantilla de estructura:
#   python3 tools/room_build.py tools "<carpeta del mundo>" src/main/resources/data/justaluckyblock/structure/prep_room.nbt
# Caja: la misma que borra y protege el mod (sala en 0 100 -100: x -20..20, y 99..115, z -115..-85).
# Se guardan todos los bloques (también el aire, así al colocarla queda limpia), los de otros mods y sus datos (barriles
# con su contenido, carteles, cabezas, estandartes, mesas de mods...). Si un mod no está instalado, sus bloques no se ponen.
W, OUT = sys.argv[2], sys.argv[3]
X0, X1, Y0, Y1, Z0, Z1 = -20, 20, 99, 115, -115, -85
bl, bes = nbt.blocks(W, X0, X1, Y0, Y1, Z0, Z1)
AIR = ("minecraft:air", {})
world = {(x, y, z): bl.get((x, y, z), AIR) for x in range(X0, X1 + 1) for y in range(Y0, Y1 + 1) for z in range(Z0, Z1 + 1)}
tags = {}
for be in bes:
    tag = be[1]; b = nbt.py(be); pos = (b["x"], b["y"], b["z"])
    if pos not in world: continue
    for key in ("x", "y", "z"): tag.pop(key, None)
    tags[pos] = be
pal = []; pidx = {}; blocks = []
for (x, y, z), (name, props) in sorted(world.items(), key=lambda kv: (kv[0][1], kv[0][2], kv[0][0])):
    key = (name, tuple(sorted(props.items())))
    if key not in pidx:
        pidx[key] = len(pal); e = {"Name": (8, ("str", name))}
        if props: e["Properties"] = (10, ("c", {k: (8, ("str", v)) for k, v in props.items()}))
        pal.append(("c", e))
    ent = {"pos": (9, ("list", (3, [("i", x - X0), ("i", y - Y0), ("i", z - Z0)]))), "state": (3, ("i", pidx[key]))}
    if (x, y, z) in tags and name != "minecraft:air": ent["nbt"] = (10, tags[(x, y, z)])
    blocks.append(("c", ent))
root = ("c", {"DataVersion": (3, ("i", 3955)), "size": (9, ("list", (3, [("i", X1 - X0 + 1), ("i", Y1 - Y0 + 1), ("i", Z1 - Z0 + 1)]))),
              "palette": (9, ("list", (10, pal))), "blocks": (9, ("list", (10, blocks))), "entities": (9, ("list", (10, [])))})
open(OUT, "wb").write(gzip.compress(nbt.write(root)))
mods = collections.Counter(n.split(":")[0] for (n, p) in world.values() if not n.startswith("minecraft:"))
print("bloques:", len(blocks), "paleta:", len(pal), "con datos:", len(tags), "de mods:", dict(mods),
      "magnetita:", [p for p, b in world.items() if b[0] == "minecraft:lodestone"])
