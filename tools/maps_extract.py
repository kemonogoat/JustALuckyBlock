"""Corta mapas de dominio público en plantillas para los minijuegos del lucky block.
Uso: python3 tools/maps_extract.py <carpeta con los mapas descomprimidos>
- 100 Rooms Parkour: cada habitación en su propia plantilla (parkour/room_NNN.nbt), con su punto de inicio
  (junto a la puerta de entrada) y la puerta de entrada (se tapa con barreras al colocarla).
- The Furious Dropper 2 y Just The Beginning: cada nivel en su plantilla (dropper/<mapa>_NN.nbt), con el inicio arriba.
Escribe además data/justaluckyblock/minigames.json con todo lo necesario."""
import sys, os, gzip, json, collections
sys.path.insert(0, os.path.dirname(__file__)); import nbt

M = sys.argv[1]
OUT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/data/justaluckyblock")
os.makedirs(OUT + "/structure/parkour", exist_ok=True)
os.makedirs(OUT + "/structure/dropper", exist_ok=True)
AIR = ("minecraft:air", {})

def write_tpl(path, B, bes, x0, x1, y0, y1, z0, z1, dv, keep_air=True, extra=None):
    """Plantilla de estructura desde un diccionario de bloques (con sus block entities)."""
    tags = {}
    for be in bes:
        b = nbt.py(be); p = (b["x"], b["y"], b["z"])
        if not (x0 <= p[0] <= x1 and y0 <= p[1] <= y1 and z0 <= p[2] <= z1): continue
        t = dict(be[1]); [t.pop(k, None) for k in ("x", "y", "z")]
        tags[p] = ("c", t)
    pal = []; pidx = {}; blocks = []
    world = {}
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            for z in range(z0, z1 + 1):
                b = B.get((x, y, z), AIR)
                if b[0] in ("minecraft:cave_air", "minecraft:void_air"): b = AIR
                if b == AIR and not keep_air: continue
                world[(x, y, z)] = b
    if extra: world.update(extra)
    for (x, y, z), (name, props) in sorted(world.items(), key=lambda kv: (kv[0][1], kv[0][2], kv[0][0])):
        key = (name, tuple(sorted(props.items())))
        if key not in pidx:
            pidx[key] = len(pal); e = {"Name": (8, ("str", name))}
            if props: e["Properties"] = (10, ("c", {k: (8, ("str", str(v))) for k, v in props.items()}))
            pal.append(("c", e))
        ent = {"pos": (9, ("list", (3, [("i", x - x0), ("i", y - y0), ("i", z - z0)]))), "state": (3, ("i", pidx[key]))}
        if (x, y, z) in tags and name != "minecraft:air": ent["nbt"] = (10, tags[(x, y, z)])
        blocks.append(("c", ent))
    root = ("c", {"DataVersion": (3, ("i", dv)), "size": (9, ("list", (3, [("i", x1 - x0 + 1), ("i", y1 - y0 + 1), ("i", z1 - z0 + 1)]))),
                  "palette": (9, ("list", (10, pal))), "blocks": (9, ("list", (10, blocks))), "entities": (9, ("list", (10, [])))})
    open(path, "wb").write(gzip.compress(nbt.write(root)))
    return len(blocks)

meta = {"parkour": [], "dropper": []}

# =====================================================================
# 100 Rooms Parkour (1.17): cuadrícula 10x10, paredes cada 11 bloques desde x=-361, z=-176; suelo y=55, paredes hasta 66
# =====================================================================
W = M + "/100_Rooms_Parkour/100 rooms parkour"
X0, Z0, YF, YT = -361, -176, 55, 73
B, bes = nbt.blocks(W, X0, X0 + 110, YF, YT, Z0, Z0 + 110)
def nm(x, y, z): return B.get((x, y, z), AIR)[0]
def passable(x, y, z):
    n = nm(x, y, z)
    return n.endswith("air") or any(k in n for k in ("door", "sign", "torch", "button", "pressure", "carpet", "vine", "ladder", "lever", "rail"))
def opening(x, y, z): return passable(x, y, z)
def door(a, b):
    (c, r), (c2, r2) = sorted([a, b]); out = []
    if c2 == c + 1:
        wx = X0 + 11 * (c + 1)
        out = [(wx, y, z) for z in range(Z0 + 11 * r + 1, Z0 + 11 * r + 11) for y in range(56, 67) if opening(wx, y, z)]
    else:
        wz = Z0 + 11 * (r + 1)
        out = [(x, y, wz) for x in range(X0 + 11 * c + 1, X0 + 11 * c + 11) for y in range(56, 67) if opening(x, y, wz)]
    return out
adj = collections.defaultdict(list); doors = {}
for c in range(10):
    for r in range(10):
        for n2 in ((c + 1, r), (c, r + 1)):
            if n2[0] > 9 or n2[1] > 9: continue
            d = door((c, r), n2)
            if d: adj[(c, r)].append(n2); adj[n2].append((c, r)); doors[frozenset([(c, r), n2])] = d
ends = [k for k in adj if len(adj[k]) == 1]
def walk(a):
    path = [a]; prev = None
    while True:
        nx = [n for n in adj[path[-1]] if n != prev]
        if not nx: return path
        prev = path[-1]; path.append(nx[0])
first = walk((0, 9))   # la habitación 1 tiene el cartel "level 1"
rest_end = [e for e in ends if e not in first]
second = walk(next(e for e in rest_end if e != (2, 6)))   # termina en la 100 (cartel "level 100" en (2,6))
order = first + second
assert len(order) == 100, len(order)
def standable(x, y, z):
    below = nm(x, y - 1, z)
    return passable(x, y, z) and passable(x, y + 1, z) and not below.endswith("air") and "lava" not in below and "water" not in below \
        and not passable(x, y - 1, z)
for i, cell in enumerate(order):
    c, r = cell
    x0, z0 = X0 + 11 * c, Z0 + 11 * r
    prev = order[i - 1] if i > 0 else None
    entry = doors.get(frozenset([cell, prev]), []) if prev else []
    if entry: target = [sum(p[k] for p in entry) / len(entry) for k in range(3)]
    elif prev:   # entrada por encima de la pared: el centro de la pared compartida
        target = [(x0 + 5.5 + (X0 + 11 * prev[0] + 5.5)) / 2, 58, (z0 + 5.5 + (Z0 + 11 * prev[1] + 5.5)) / 2]
    else: target = [-358, 56, -71]   # cartel "level 1"
    best = None
    for x in range(x0 + 1, x0 + 11):
        for z in range(z0 + 1, z0 + 11):
            for y in range(56, 66):
                if standable(x, y, z):
                    d = (x + 0.5 - target[0]) ** 2 + (z + 0.5 - target[2]) ** 2 + 0.3 * (y - target[1]) ** 2
                    if best is None or d < best[0]: best = (d, (x, y, z))
    sx, sy, sz = best[1]
    name = "room_%03d" % (i + 1)
    n = write_tpl(OUT + "/structure/parkour/%s.nbt" % name, B, bes, x0, x0 + 11, YF, YT, z0, z0 + 11, 2724)
    meta["parkour"].append({"id": name, "start": [sx - x0, sy - YF, sz - z0], "seal": [[p[0] - x0, p[1] - YF, p[2] - z0] for p in entry],
                            "inner": [1, 1, 10, 10]})
print("parkour:", len(meta["parkour"]), "habitaciones")

# =====================================================================
# Droppers: cada nivel = pozo alrededor del punto de inicio (relleno de aire a varias alturas)
# =====================================================================
def shaft(W, sx, sy, sz, ybot, R):
    B, bes = nbt.blocks(W, sx - R, sx + R, ybot, sy + 8, sz - R, sz + R)
    solid = lambda x, y, z: not B.get((x, y, z), AIR)[0].endswith("air") and B.get((x, y, z), AIR)[0] != "minecraft:water"
    xs, zs = [], []
    for y in range(ybot + 3, sy, 6):
        if solid(sx, y, sz): continue
        seen = {(sx, sz)}; q = collections.deque([(sx, sz)]); leak = False
        while q:
            x, z = q.popleft()
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                n = (x + dx, z + dz)
                if n in seen or solid(n[0], y, n[1]): continue
                if abs(n[0] - sx) > R - 2 or abs(n[1] - sz) > R - 2: leak = True; continue
                seen.add(n); q.append(n)
        if leak: continue
        xs += [p[0] for p in seen]; zs += [p[1] for p in seen]
    x0, x1, z0, z1 = min(xs) - 1, max(xs) + 1, min(zs) - 1, max(zs) + 1
    # el fondo: la capa sólida más alta bajo el pozo (por debajo, todo lo demás sobra)
    ys = [y for (x, y, z), v in B.items() if x0 < x < x1 and z0 < z < z1 and not v[0].endswith("air")]
    floor = None
    for y in range(ybot, sy):
        n = sum(1 for x in range(x0 + 1, x1) for z in range(z0 + 1, z1) if solid(x, y, z) or B.get((x, y, z), AIR)[0] == "minecraft:water")
        if n >= 0.8 * (x1 - x0 - 1) * (z1 - z0 - 1): floor = y
        elif floor is not None: break
    return B, bes, x0, x1, z0, z1, floor

def droppers(world, tag, starts, ybot, R, dv):
    for k, (sx, sy, sz) in enumerate(starts):
        B, bes, x0, x1, z0, z1, floor = shaft(world, sx, sy, sz, ybot, R)
        y0, y1 = floor, sy + 6
        name = "%s_%02d" % (tag, k + 1)
        n = write_tpl(OUT + "/structure/dropper/%s.nbt" % name, B, bes, x0, x1, y0, y1, z0, z1, dv, keep_air=False)
        meta["dropper"].append({"id": name, "start": [sx - x0, sy - y0, sz - z0], "size": [x1 - x0 + 1, y1 - y0 + 1, z1 - z0 + 1],
                                "bottom": 4})
        print(" ", name, "caja", x1 - x0 + 1, y1 - y0 + 1, z1 - z0 + 1, "bloques", n)

FD = M + "/The-Furious-Dropper-2-EN/The Furious Dropper 2 [EN]"
droppers(FD, "furious", [(-41, 36, -74), (-41, 36, -59), (-41, 36, -44), (-41, 36, -29), (-41, 36, -14), (-41, 36, 0), (-41, 36, 15),
                         (-48, 36, 29), (-41, 36, 45), (-43, 36, 57), (-29, 36, 57), (-13, 36, 57), (2, 36, 64)], -64, 24, 3955)
JTB = M + "/just-the-beginning-52081/Just The Beginning - By Sn1ghtel"
droppers(JTB, "beginning", [(25, 251, -29), (194, 251, -22), (121, 251, -35), (265, 251, -18), (332, 251, -18)], -4, 50, 3465)
json.dump(meta, open(OUT + "/minigames.json", "w"), indent=1)
print("listo:", len(meta["parkour"]), "habitaciones,", len(meta["dropper"]), "droppers")
