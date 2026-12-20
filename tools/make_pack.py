"""
BrewCraft — генератор ресурспака с ОБЪЁМНЫМИ 3D-моделями.

Запуск:  python3 make_pack.py   ->  resourcepack/  и  BrewCraft-ResourcePack.zip (+ sha1)

Все предметы, растения и машины — настоящие модели из кубоидов ("elements"), а не плоские спрайты.
Текстуры рисуются здесь же (16x16, процедурно), так что никаких внешних файлов не нужно.
Превью моделей:  python3 tools/preview.py   (рисует contact sheet в preview.png)
"""
import os, json, zlib, struct, random, shutil, zipfile, hashlib, math

OUT = "resourcepack"
NS = "brewcraft"
shutil.rmtree(OUT, ignore_errors=True)
for d in ("items", "models/item", "models/block", "textures/item", "textures/block"):
    os.makedirs(f"{OUT}/assets/{NS}/{d}", exist_ok=True)

# =============================================================== PNG / текстуры
def write_png(path, rows):
    h, w = len(rows), len(rows[0])
    def px4(px):
        px = px or (0, 0, 0, 0)
        return tuple(px) + (255,) if len(px) == 3 else tuple(px)
    raw = b"".join(b"\x00" + bytes(v for px in row for v in px4(px)) for row in rows)
    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    open(path, "wb").write(png)

R = random.Random(2026)

def cl(v): return max(0, min(255, int(v)))
def shade(c, f): return (cl(c[0]*f), cl(c[1]*f), cl(c[2]*f), c[3] if len(c) > 3 else 255)
def jit(c, a):
    n = R.randint(-a, a)
    return (cl(c[0]+n), cl(c[1]+n), cl(c[2]+n), c[3] if len(c) > 3 else 255)
def mk(fn): return [[fn(x, y) for x in range(16)] for y in range(16)]

def T(path, grid):
    """Сохранить текстуру: path вида 'item/glass' или 'block/still_plate'."""
    write_png(f"{OUT}/assets/{NS}/textures/{path}.png", grid)
    return f"{NS}:{path}"

# ------------------------------------------------------------------ общие материалы предметов
def tex_glass():
    def f(x, y):
        c = (190, 218, 232)
        if x in (3, 4): c = (226, 241, 248)
        elif x in (12, 13): c = (150, 184, 204)
        if x in (0, 15) or y in (0, 15): c = (138, 170, 190)
        return jit(c, 4)
    return mk(f)

def tex_cork():
    def f(x, y):
        c = (174, 122, 74)
        if R.random() < 0.18: c = (130, 88, 52)
        return jit(c, 8)
    return mk(f)

def tex_foam(c):
    def f(x, y):
        base = c if (x * 7 + y * 13) % 5 else shade(c, 0.9)
        return jit(base, 3)
    return mk(f)

def tex_ice():
    def f(x, y):
        c = (200, 232, 246)
        if (x + y) % 7 == 0: c = (236, 248, 255)
        if x in (0, 15) or y in (0, 15): c = (164, 204, 226)
        return jit(c, 3)
    return mk(f)

def tex_cap(c):
    def f(x, y):
        v = c
        if x in (3, 4): v = shade(c, 1.25)
        if x in (12, 13): v = shade(c, 0.78)
        return jit(v, 4)
    return mk(f)

def tex_liquid(c):
    def f(x, y):
        v = c
        if x in (3, 4): v = shade(c, 1.3)
        elif x in (12, 13): v = shade(c, 0.76)
        elif x in (0, 15): v = shade(c, 0.86)
        if y < 2: v = shade(v, 1.12)
        return jit(v, 5)
    g = mk(f)
    for _ in range(5):  # пузырьки
        g[R.randint(3, 14)][R.randint(2, 13)] = shade(c, 1.45)
    return g

def tex_label(acc, paper=(240, 230, 198), ink=(62, 44, 36)):
    g = mk(lambda x, y: jit(paper, 3))
    for i in range(16):
        for k in (0, 15):
            g[k][i] = shade(paper, 0.78); g[i][k] = shade(paper, 0.78)
    for x in range(2, 14):
        for y in (2, 3): g[y][x] = acc
    for y in (6, 8, 10, 12):
        for x in range(3, 13):
            if R.random() < 0.8: g[y][x] = ink
    for (x, y) in ((7, 4), (8, 4)): g[y][x] = shade(acc, 0.8)
    return g

def tex_clay(base):
    def f(x, y):
        v = shade(base, 1.0 - y * 0.012)
        if x in (3, 4): v = shade(v, 1.18)
        elif x in (12, 13): v = shade(v, 0.8)
        return jit(v, 6)
    return mk(f)

def tex_mark(base, ink=(66, 38, 24)):
    g = tex_clay(base)
    for ox in (1, 6, 11):
        for (dx, dy) in ((0, 0), (2, 0), (1, 1), (0, 2), (2, 2)):
            g[5 + dy][ox + dx] = ink
    return g

def tex_cloth(base):
    def f(x, y):
        v = base if (x + y) % 2 else shade(base, 0.93)
        if x in (3, 4): v = shade(v, 1.1)
        elif x in (12, 13): v = shade(v, 0.85)
        return jit(v, 4)
    return mk(f)

def tex_rope():
    return mk(lambda x, y: jit((156, 118, 64) if (x + y) % 4 else (116, 84, 44), 5))

def tex_patch(cloth, dot):
    g = tex_cloth(cloth)
    for y in range(4, 12):
        for x in range(4, 12):
            if (x - 7.5) ** 2 + (y - 7.5) ** 2 <= 14: g[y][x] = dot
    g[5][5] = shade(dot, 1.5); g[5][6] = shade(dot, 1.35); g[6][5] = shade(dot, 1.35)
    return g

def tex_seed(c): return mk(lambda x, y: jit(c, 8))

def tex_berry(c):
    def f(x, y):
        v = shade(c, 1.0 - (y * 0.025))
        d = (x - 5) ** 2 + (y - 5) ** 2
        if d < 10: v = shade(c, 1.65)
        elif d < 22: v = shade(c, 1.25)
        if x > 11 or y > 11: v = shade(c, 0.72)
        return jit(v, 4)
    return mk(f)

def tex_wood(base, vertical=True):
    def f(x, y):
        k = x if vertical else y
        v = shade(base, 0.86) if k % 4 == 0 else base
        if (x * 3 + y * 5) % 11 == 0: v = shade(v, 0.8)
        return jit(v, 6)
    return mk(f)

def tex_bark(base=(92, 64, 40)):
    return mk(lambda x, y: jit(shade(base, 0.8) if (x + y // 5) % 3 == 0 else base, 6))

def tex_bine(): return mk(lambda x, y: jit((72, 146, 48) if (x + y) % 3 else (50, 112, 34), 6))

def tex_cone(base):
    def f(x, y):
        row = y % 4
        off = 2 if (y // 4) % 2 else 0
        v = base
        if row == 3: v = shade(base, 0.7)
        elif row == 0: v = shade(base, 1.15)
        if (x + off) % 4 == 0: v = shade(v, 0.82)
        return jit(v, 4)
    return mk(f)

# ------------------------------------------------------------------ листья (прозрачные вырезы)
GREEN_D, GREEN_M, GREEN_L = (44, 108, 36), (66, 146, 46), (112, 190, 70)

def tex_leaf(kind):
    g = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
    cx, cy = 7.5, 8.5
    for y in range(16):
        for x in range(16):
            dx, dy = x - cx, cy - y
            r = math.hypot(dx, dy)
            a = math.atan2(dy, dx)
            if kind == "grape":
                lim = 6.6 * (0.74 + 0.26 * math.cos(5 * (a - math.pi / 2)))
                inside = r <= lim and y <= 13
            else:  # хмель: сердцевидный лист с зубчиками
                lim = 6.4 * (0.86 + 0.14 * math.cos(11 * a))
                inside = (dx / 0.9) ** 2 + (dy / 1.12) ** 2 <= lim ** 2 and y <= 13
            if inside:
                c = GREEN_M
                if (x + y) % 5 == 0: c = GREEN_D
                if dx < -1 and dy > 0: c = GREEN_L
                if abs(dx) < 0.6 or abs(abs(dx) - abs(dy) * 0.9) < 0.5: c = (96, 170, 60)
                g[y][x] = jit(c, 5)
    for y in (14, 15): g[y][7] = (84, 118, 44, 255); g[y][8] = (60, 92, 34, 255)
    return g

def tex_leaf_block(base):
    def f(x, y):
        if R.random() < 0.34: return (0, 0, 0, 0)
        v = base
        r = R.random()
        if r < 0.25: v = shade(base, 1.3)
        elif r < 0.5: v = shade(base, 0.75)
        return jit(v, 4)
    return mk(f)

# ------------------------------------------------------------------ текстуры бочки и аппарата
def tex_stave():
    cols = [(150, 102, 56), (140, 94, 50), (158, 110, 62), (132, 88, 46)]
    def f(x, y):
        v = cols[(x // 4) % 4]
        if x % 4 == 0: v = shade(v, 0.7)
        elif x % 4 == 3: v = shade(v, 1.08)
        return jit(v, 7)
    g = mk(f)
    g[5][5] = g[5][6] = g[6][5] = (96, 62, 34, 255)
    g[11][13] = g[12][13] = (96, 62, 34, 255)
    return g

def tex_head():
    def f(x, y):
        v = (158, 112, 64)
        if y % 4 == 0: v = shade(v, 0.74)
        if min(x, y, 15 - x, 15 - y) < 2: v = (92, 94, 104)
        if min(x, y, 15 - x, 15 - y) == 2: v = (66, 68, 78)
        return jit(v, 6)
    g = mk(f)
    return g

def tex_hoop():
    g = mk(lambda x, y: jit((70, 72, 82), 4))
    for x in range(16):
        g[0][x] = jit((138, 140, 150), 4); g[1][x] = jit((98, 100, 110), 3)
    for x in (2, 8, 13):
        g[1][x] = (170, 172, 182, 255)
    return g

def tex_bung(): return mk(lambda x, y: jit((70, 46, 28), 6))

def tex_plate():
    def f(x, y):
        v = (192, 114, 72)
        if x in (7, 8) or y in (7, 8): v = (150, 86, 54) if (x == 7 or y == 7) else (224, 142, 94)
        return jit(v, 7)
    g = mk(f)
    for (x, y) in ((1, 1), (6, 1), (9, 1), (14, 1), (1, 6), (6, 6), (9, 6), (14, 6),
                   (1, 9), (6, 9), (9, 9), (14, 9), (1, 14), (6, 14), (9, 14), (14, 14)):
        g[y][x] = (112, 64, 42, 255)
        if x + 1 < 16: g[y][x + 1] = (236, 164, 116, 255)
    return g

def tex_copper_dark(): return mk(lambda x, y: jit(shade((196, 112, 70), 0.62 if x % 8 else 0.5), 6))
def tex_strap():
    g = mk(lambda x, y: jit((156, 90, 56), 5))
    for x in range(16): g[0][x] = (214, 134, 88, 255)
    return g
def tex_iron(): return mk(lambda x, y: jit((76, 78, 86), 5))
def tex_ember():
    def f(x, y):
        d = math.hypot(x - 7.5, y - 8.5)
        if d < 3: v = (255, 226, 110)
        elif d < 5.5: v = (255, 160, 42)
        else: v = (214, 84, 24)
        return jit(v, 8)
    return mk(f)
def tex_copper():
    def f(x, y):
        v = (206, 126, 82)
        if (x * 3 + y * 5) % 7 == 0: v = shade(v, 1.16)
        elif (x * 5 + y * 3) % 9 == 0: v = shade(v, 0.84)
        if x in (3, 4): v = shade(v, 1.12)
        elif x in (12, 13): v = shade(v, 0.82)
        return jit(v, 5)
    return mk(f)
def tex_pipe():
    def f(x, y):
        v = (226, 148, 98)
        if x in (2, 3): v = shade(v, 1.18)
        elif x > 11: v = shade(v, 0.72)
        return jit(v, 4)
    return mk(f)

# =============================================================== модели (elements)
FACES = {"n": "north", "s": "south", "e": "east", "w": "west", "u": "up", "d": "down"}

def r4(v): return round(v + 0.0, 4)

def box(f, t, tex, faces=None, uv=None, rot=None):
    """Кубоид. tex — имя переменной текстуры (строка) или словарь {грань: имя};
    uv — список [u0,v0,u1,v1] для всех граней или словарь {грань: список}."""
    if faces is None:
        faces = "".join(tex.keys()) if isinstance(tex, dict) else "nsewud"
    el = {"from": [r4(v) for v in f], "to": [r4(v) for v in t], "faces": {}}
    for ch in faces:
        name = tex[ch] if isinstance(tex, dict) else tex
        face = {"texture": "#" + name}
        u = uv.get(ch) if isinstance(uv, dict) else uv
        if u: face["uv"] = list(u)
        el["faces"][FACES[ch]] = face
    if rot:
        angle, axis, origin = rot
        el["rotation"] = {"angle": angle, "axis": axis, "origin": [r4(v) for v in origin]}
    return el

def ring(cx, cz, w, d, y0, y1, tex, n=1.0, faces_ud="ud"):
    """«Круглое» сечение: прямоугольник w×d со срезанными на n углами (крест из 3 кубоидов без перекрытий)."""
    hx, hz = w / 2, d / 2
    n = min(n, hx - 0.2, hz - 0.2)
    out = [box([cx - hx, y0, cz - hz + n], [cx + hx, y1, cz + hz - n], tex)]
    out.append(box([cx - hx + n, y0, cz - hz], [cx + hx - n, y1, cz - hz + n], tex, "nweud"))
    out.append(box([cx - hx + n, y0, cz + hz - n], [cx + hx - n, y1, cz + hz], tex, "sweud"))
    return out

def rim(cx, cz, w, d, y0, y1, tex, t=0.6):
    """Тонкий ободок (4 стенки) — например, стеклянный край стакана; жидкость внутри остаётся видна сверху."""
    hx, hz = w / 2, d / 2
    return [box([cx - hx, y0, cz - hz], [cx + hx, y1, cz - hz + t], tex),
            box([cx - hx, y0, cz + hz - t], [cx + hx, y1, cz + hz], tex),
            box([cx - hx, y0, cz - hz + t], [cx - hx + t, y1, cz + hz - t], tex),
            box([cx + hx - t, y0, cz - hz + t], [cx + hx, y1, cz + hz - t], tex)]

def plates(cx, cz, ext_x, ext_z, y0, y1, tex, gap=0.06, sides="nsew"):
    """Плоские наклейки (этикетки) на четыре стороны. ext_* — половина ширины ПЛОСКОЙ части корпуса."""
    out = []
    full = [0, 0, 16, 16]
    if "n" in sides: out.append(box([cx - ext_x, y0, cz - ext_z - gap], [cx + ext_x, y1, cz - ext_z - gap], tex, "n", full))
    if "s" in sides: out.append(box([cx - ext_x, y0, cz + ext_z + gap], [cx + ext_x, y1, cz + ext_z + gap], tex, "s", full))
    if "w" in sides: out.append(box([cx - ext_x - gap, y0, cz - ext_z], [cx - ext_x - gap, y1, cz + ext_z], tex, "w", full))
    if "e" in sides: out.append(box([cx + ext_x + gap, y0, cz - ext_z], [cx + ext_x + gap, y1, cz + ext_z], tex, "e", full))
    return out

def leaf(x, y, z, size, tex="leaf", yaw=0):
    """Плоский лист на стебле в (x,y,z), смотрит вверх; yaw — поворот вокруг стебля (кратно 22.5)."""
    half = size / 2
    return box([x - half, y, z - size + 0.8], [x + half, y, z + 0.8], tex, "ud", [0, 0, 16, 16],
               rot=(yaw, "y", [x, y, z]) if yaw else None)

# ----------------------------------------------------------------- display-трансформации
DISPLAY_ITEM = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 1.2, 0], "scale": [0.86, 0.86, 0.86]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.5, 0.5, 0.5]},
    "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.75, 0.75, 0.75]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7], "scale": [1, 1, 1]},
    "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2.5, 1], "scale": [0.55, 0.55, 0.55]},
    "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 2.5, 1], "scale": [0.55, 0.55, 0.55]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 2, 0], "scale": [0.52, 0.52, 0.52]},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 2, 0], "scale": [0.52, 0.52, 0.52]},
}
DISPLAY_BLOCK = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.58, 0.58, 0.58]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
    "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
}
# аппарат выше блока (до ~29 px) — в интерфейсе и руках уменьшаем и опускаем
DISPLAY_TALL = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, -1.5, 0], "scale": [0.42, 0.42, 0.42]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.2, 0.2, 0.2]},
    "fixed": {"rotation": [0, 0, 0], "translation": [0, -2, 0], "scale": [0.3, 0.3, 0.3]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 1.5, 0], "scale": [0.24, 0.24, 0.24]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, -1, 0], "scale": [0.26, 0.26, 0.26]},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, -1, 0], "scale": [0.26, 0.26, 0.26]},
}

def default_uv(frm, to, face):
    """Стандартный UV Minecraft для грани без явного uv (как в FaceBakery.defaultFaceUV)."""
    fx, fy, fz = frm; tx_, ty, tz = to
    return {
        "down": [fx, 16 - tz, tx_, 16 - fz], "up": [fx, fz, tx_, tz],
        "north": [16 - tx_, 16 - ty, 16 - fx, 16 - fy], "south": [fx, 16 - ty, tx_, 16 - fy],
        "west": [fz, 16 - ty, tz, 16 - fy], "east": [16 - tz, 16 - ty, 16 - fz, 16 - fy],
    }[face]

def fix_uvs(elements):
    """Явно прописываем uv везде, где авто-uv вышел бы за 0..16 (иначе «протекает» чужая текстура атласа)."""
    for el in elements:
        for name, face in el["faces"].items():
            if "uv" in face: continue
            u = default_uv(el["from"], el["to"], name)
            if min(u) < -1e-6 or max(u) > 16 + 1e-6:
                su, sv = abs(u[2] - u[0]), abs(u[3] - u[1])
                u = [0, 0, min(su, 16), min(sv, 16)]
            face["uv"] = [r4(v) for v in u]

def save_model(kind, name, elements, textures, display, item_def=True):
    """kind: 'item' | 'block'. Пишет models/<kind>/<name>.json и items/<name>.json."""
    tex = dict(textures)
    tex.setdefault("particle", next(iter(textures.values())))
    fix_uvs(elements)
    model = {"ambientocclusion": False, "parent": "minecraft:block/block",
             "textures": tex, "elements": elements, "display": display}
    json.dump(model, open(f"{OUT}/assets/{NS}/models/{kind}/{name}.json", "w"), indent=1)
    if item_def:
        json.dump({"model": {"type": "minecraft:model", "model": f"{NS}:{kind}/{name}"}},
                  open(f"{OUT}/assets/{NS}/items/{name}.json", "w"), indent=2)

# =============================================================== предметы
# ---- общие текстуры
P_GLASS = T("item/glass", tex_glass())
P_CORK = T("item/cork", tex_cork())
P_ICE = T("item/ice", tex_ice())
FOAM = {"beer": T("item/foam_beer", tex_foam((250, 246, 230))), "cider": T("item/foam_cider", tex_foam((255, 242, 196))),
        "stout": T("item/foam_stout", tex_foam((222, 198, 160))), "kvass": T("item/foam_kvass", tex_foam((226, 196, 150)))}
CAPS = {
    "cork": P_CORK,
    "brown": T("item/cap_brown", tex_cap((112, 90, 60))),
    "gold": T("item/cap_gold", tex_cap((218, 172, 44))),
    "green": T("item/cap_green", tex_cap((60, 140, 50))),
    "silver": T("item/cap_silver", tex_cap((216, 218, 224))),
    "red": T("item/cap_red", tex_cap((176, 38, 48))),
    "black": T("item/cap_black", tex_cap((44, 32, 38))),
    "purple": T("item/cap_purple", tex_cap((112, 44, 156))),
    "glow": T("item/cap_glow", tex_cap((250, 204, 70))),
}
P_CLAY = T("item/clay", tex_clay((178, 112, 66)))
P_CLAY_D = T("item/clay_dark", tex_clay((128, 78, 44)))
P_CLOTH = T("item/cloth", tex_cloth((198, 162, 106)))
P_CLOTH_D = T("item/cloth_dark", tex_cloth((160, 126, 78)))
P_ROPE = T("item/rope", tex_rope())
P_BARK = T("item/bark", tex_bark())
P_CONE = T("item/hop_cone", tex_cone((150, 198, 72)))
P_CONE2 = T("item/hop_cone_light", tex_cone((190, 224, 104)))
P_BERRY = T("item/grape_berry", tex_berry((100, 36, 132)))
P_LEAF_G = T("item/leaf_grape", tex_leaf("grape"))
P_LEAF_H = T("item/leaf_hop", tex_leaf("hop"))

# ---- форма: бутылка (вино, водка, тёмный ром)
def m_bottle(drink):
    E = []
    E += ring(8, 8, 7, 7, 0, 8.5, "liq", 1.2)
    E += ring(8, 8, 5, 5, 8.5, 10.5, "liq", 1.0)
    E.append(box([7, 10.5, 7], [9, 13.6, 9], "liq"))
    E.append(box([6.4, 13.4, 6.4], [9.6, 14.6, 9.6], "glass"))
    E.append(box([7, 14.6, 7], [9, 16, 9], "cork"))
    E += plates(8, 8, 2.4, 3.5, 2.4, 6.6, "label")
    return E

# ---- форма: кружка (пиво, сидр, медовуха)
def m_mug(foam):
    E = [box([3, 0, 4], [11, 1.5, 12], "glass")]
    E += ring(7, 8, 8, 8, 1.5, 9.4, "liq", 1.0)
    E.append(box([3, 9.4, 4], [11, 10, 12], "liq"))
    if foam:
        E += ring(7, 8, 8.6, 8.6, 10, 11.6, "foam", 1.0)
    else:
        E += rim(7, 8, 8.4, 8.4, 10, 10.8, "glass", 0.6)
    E.append(box([10.6, 7.2, 7], [13.8, 8.8, 9], "glass"))
    E.append(box([12.2, 3.2, 7], [13.8, 8.8, 9], "glass"))
    E.append(box([10.6, 3.2, 7], [13.8, 4.8, 9], "glass"))
    E += plates(7, 8, 2.6, 3.5, 3.6, 8.0, "label")
    return E

# ---- форма: колба (брага, спирты, кальвадос, белый ром)
def m_flask():
    E = []
    prof = [(0, 1, 6, 1.0), (1, 3, 9, 1.2), (3, 7, 11, 1.5), (7, 9, 9, 1.2), (9, 10.5, 6, 1.0)]
    for y0, y1, w, n in prof:
        E += ring(8, 8, w, w, y0, y1, "liq", n)
    E.append(box([6.8, 10.5, 6.8], [9.2, 12.4, 9.2], "liq"))
    E.append(box([6.8, 12.4, 6.8], [9.2, 13.6, 9.2], "glass"))
    E.append(box([6.2, 13.2, 6.2], [9.8, 14.2, 9.8], "glass"))
    E.append(box([6.9, 14.2, 6.9], [9.1, 15.8, 9.1], "cap"))
    E += plates(8, 8, 3, 5.5, 3.4, 6.8, "label")
    return E

# ---- форма: глиняный кувшин (самогон)
def m_jug():
    E = []
    E += ring(8, 8, 8, 8, 0, 1, "clay", 1.2)
    E += ring(8, 8, 11, 11, 1, 8, "clay", 1.6)
    E += ring(8, 8, 8, 8, 8, 10, "clay", 1.2)
    E.append(box([6, 10, 6], [10, 12.6, 10], "clay"))
    E.append(box([5.6, 12.2, 5.6], [10.4, 13.4, 10.4], "clay_d"))
    E.append(box([6.8, 13.4, 6.8], [9.2, 15.4, 9.2], "cork"))
    E.append(box([1.2, 8.2, 7], [4, 9.8, 9], "clay_d"))
    E.append(box([1.2, 3.6, 7], [2.8, 9.8, 9], "clay_d"))
    E.append(box([1.2, 3.6, 7], [4, 5.2, 9], "clay_d"))
    E += plates(8, 8, 2.5, 5.5, 3.2, 7.2, "mark")
    return E

# ---- форма: стакан (виски)
def m_tumbler(ice):
    E = [box([4, 0, 4], [12, 2, 12], "glass")]
    E += ring(8, 8, 8, 8, 2, 5, "liq", 1.0)
    E += ring(8, 8, 9, 9, 5, 8, "liq", 1.2)
    E += ring(8, 8, 10, 10, 8, 10.0, "liq", 1.3)
    E.append(box([3, 10, 3], [13, 10.6, 13], "liq"))
    E += rim(8, 8, 10.6, 10.6, 10.6, 11.6, "glass", 0.6)
    E.append(box([6, 9.6, 6], [9.2, 12.4, 9.2], "ice", rot=(22.5, "y", [7.6, 11, 7.6])) if ice else
             box([6, 9.6, 6], [6, 9.6, 6], "ice", "u"))
    return [e for e in E if e["from"] != e["to"]]

# ---- форма: бокал на ножке (глинтвейн, сангрия, хорусовое вино)
def m_goblet():
    E = [box([4.6, 0, 4.6], [11.4, 0.8, 11.4], "glass")]
    E.append(box([7.3, 0.8, 7.3], [8.7, 5.2, 8.7], "glass"))
    E += ring(8, 8, 5, 5, 5.2, 6.4, "liq", 1.0)
    E += ring(8, 8, 8, 8, 6.4, 9.6, "liq", 1.4)
    E += ring(8, 8, 10, 10, 9.6, 12.6, "liq", 1.6)
    E.append(box([3, 12.6, 3], [13, 13.0, 13], "liq"))
    E += rim(8, 8, 10, 10, 13.0, 14.0, "glass", 0.5)
    return E

# ---- форма: шампанское — широкая бутылка с золотой фольгой на горлышке
def m_champagne():
    E = []
    E += ring(8, 8, 8, 8, 0, 8.5, "liq", 1.4)
    E += ring(8, 8, 6, 6, 8.5, 11, "liq", 1.2)
    E.append(box([7, 11, 7], [9, 13.4, 9], "liq"))
    E.append(box([6.5, 12.4, 6.5], [9.5, 15, 9.5], "cap"))
    E.append(box([7, 15, 7], [9, 16, 9], "cork"))
    E += plates(8, 8, 2.8, 3.8, 2.2, 6.6, "label")
    return E

# ---- мешочек с семенами
def m_pouch():
    E = []
    E += ring(8, 8, 8, 7, 0, 1.5, "cloth", 1.2)
    E += ring(8, 8, 11, 9, 1.5, 6, "cloth", 1.5)
    E += ring(8, 8, 9, 7.5, 6, 8, "cloth", 1.2)
    E += ring(8, 8, 5.5, 5, 8, 9.4, "cloth_d", 1.0)
    E += ring(8, 8, 6.4, 5.8, 8.4, 9.2, "rope", 1.0)
    E.append(box([6, 9.4, 6], [10, 11.8, 10], "cloth_d", rot=(22.5, "y", [8, 10, 8])))
    E.append(box([5.4, 11, 7.4], [8, 12.4, 8.6], "cloth_d", rot=(22.5, "z", [8, 11, 8])))
    E += plates(8, 8, 2.8, 4.5, 2.4, 5.6, "patch")
    for (x, z, r) in ((11.2, 10.4, 22.5), (12.4, 5.2, 0), (2.4, 9.8, 45), (3.4, 4.6, 22.5)):
        E.append(box([x, 0, z], [x + 1.6, 1.4, z + 1.6], "seed", rot=(r, "y", [x + .8, 0, z + .8]) if r else None))
    return E

# ---- гроздь винограда
def berry(cx, y0, cz, s=3.0, rot=0):
    h = s / 2
    return box([cx - h, y0, cz - h], [cx + h, y0 + s, cz + h], "berry", uv=[0, 0, 16, 16],
               rot=(rot, "y", [cx, y0, cz]) if rot else None)

def m_grapes():
    E = []
    for i, (x, z) in enumerate(((8, 8), (5.2, 8), (10.8, 8), (8, 5.2), (8, 10.8))):
        E.append(berry(x, 10.2, z, 3.0, 22.5 if i else 0))
    for i, (x, z) in enumerate(((6.4, 6.4), (9.6, 6.4), (6.4, 9.6), (9.6, 9.6))):
        E.append(berry(x, 7.4, z, 3.0, 22.5 * (i % 2)))
    for (x, z) in ((7, 7.6), (9.2, 8.8), (7.4, 9.4)):
        E.append(berry(x, 4.6, z, 2.8, 22.5))
    E.append(berry(8, 2, 8, 2.8, 22.5))
    E.append(box([7.2, 13, 7.2], [8.8, 15.2, 8.8], "bark"))
    E.append(leaf(8.4, 14.2, 8, 9, "leaf", 22.5))
    E.append(leaf(7.6, 13.6, 8, 7, "leaf", -45))
    return E

# ---- шишка хмеля
def m_hops():
    E = []
    layers = [(1.5, 3.2, 3.0), (3.2, 5.2, 5.0), (5.2, 8.0, 6.6), (8.0, 10.6, 6.0), (10.6, 12.6, 4.2), (12.6, 14.2, 2.6)]
    for i, (y0, y1, w) in enumerate(layers):
        E += ring(8, 8, w, w, y0, y1, "cone", min(1.0, w / 4.2))
        s = w * 0.85
        E.append(box([8 - s / 2, y0 + 0.3, 8 - s / 2], [8 + s / 2, y1 - 0.1, 8 + s / 2], "cone2" if i % 2 else "cone",
                     rot=(45, "y", [8, y0, 8])))
    E.append(box([7.3, 14.2, 7.3], [8.7, 15.8, 8.7], "bark"))
    E.append(leaf(8.2, 14.4, 8, 8, "leaf", -22.5))
    return E

LIQ = {
 "wine_red": (126, 22, 56), "wine_white": (238, 214, 104), "beer": (224, 150, 28),
 "cider": (214, 168, 58), "mead": (236, 176, 40), "mash_potato": (156, 138, 86),
 "mash_cane": (170, 152, 72), "samogon": (190, 150, 96), "vodka": (222, 238, 248),
 "brandy_raw": (176, 82, 28), "cognac": (140, 60, 16), "whiskey_raw": (206, 142, 42),
 "whiskey": (176, 92, 22), "calvados": (204, 112, 32), "rum_white": (236, 242, 236),
 "rum": (104, 42, 14),
 # --- вторая волна
 "kvass": (120, 66, 22), "stout": (46, 28, 20), "berry_wine": (150, 40, 110), "schnapps": (208, 96, 150),
 "champagne": (240, 222, 130), "port": (92, 20, 58), "gin": (206, 232, 226), "absinthe": (128, 222, 92),
 "honey_liqueur": (236, 170, 38), "glow_liqueur": (255, 198, 66), "mash_cactus": (132, 168, 84),
 "tequila_blanco": (232, 238, 226), "tequila": (222, 164, 44), "mash_melon": (176, 206, 104),
 "melon_vodka": (170, 232, 132), "nether_ale": (176, 40, 30), "hellfire": (232, 62, 20),
 "chorus_wine": (186, 124, 214), "ender_spirit": (92, 30, 124), "mulled_wine": (150, 34, 40),
 "sangria": (176, 42, 52), "grog": (178, 100, 30), "yorsh": (214, 176, 64),
}
LABEL_ACC = {"wine_red": (150, 30, 50), "wine_white": (190, 150, 50), "vodka": (60, 100, 190), "rum": (200, 60, 40),
             "beer": (190, 120, 30), "cider": (170, 150, 40), "mead": (190, 130, 30),
             "mash_potato": (130, 110, 70), "mash_cane": (130, 120, 60), "brandy_raw": (150, 80, 30),
             "cognac": (200, 160, 40), "calvados": (80, 140, 60), "rum_white": (60, 130, 150),
             "kvass": (170, 110, 40), "stout": (90, 60, 40), "berry_wine": (170, 50, 120), "schnapps": (220, 100, 160),
             "champagne": (214, 174, 60), "port": (120, 30, 80), "gin": (60, 130, 120), "absinthe": (60, 160, 60),
             "honey_liqueur": (210, 140, 20), "glow_liqueur": (230, 180, 40), "mash_cactus": (90, 140, 60),
             "tequila_blanco": (90, 150, 70), "mash_melon": (100, 170, 70), "melon_vodka": (80, 170, 90),
             "nether_ale": (180, 50, 30), "hellfire": (60, 20, 20), "ender_spirit": (100, 40, 140),
             "grog": (160, 90, 30)}
SHAPE = {
 "wine_red": ("bottle",), "wine_white": ("bottle",), "vodka": ("bottle",), "rum": ("bottle",),
 "beer": ("mug", "beer"), "cider": ("mug", "cider"), "mead": ("mug", None),
 "mash_potato": ("flask", "brown"), "mash_cane": ("flask", "brown"), "brandy_raw": ("flask", "cork"),
 "cognac": ("flask", "gold"), "calvados": ("flask", "green"), "rum_white": ("flask", "silver"),
 "samogon": ("jug",), "whiskey_raw": ("tumbler", False), "whiskey": ("tumbler", True),
 # --- вторая волна
 "kvass": ("mug", "kvass"), "stout": ("mug", "stout"), "nether_ale": ("mug", None), "grog": ("mug", None),
 "berry_wine": ("bottle",), "port": ("bottle",), "gin": ("bottle",), "absinthe": ("bottle",), "melon_vodka": ("bottle",),
 "champagne": ("champagne",),
 "schnapps": ("flask", "red"), "honey_liqueur": ("flask", "gold"), "glow_liqueur": ("flask", "glow"),
 "mash_cactus": ("flask", "brown"), "mash_melon": ("flask", "brown"), "tequila_blanco": ("flask", "cork"),
 "hellfire": ("flask", "black"), "ender_spirit": ("flask", "purple"),
 "mulled_wine": ("goblet",), "sangria": ("goblet",), "chorus_wine": ("goblet",),
 "yorsh": ("tumbler", False), "tequila": ("tumbler", False),
}

for name, col in LIQ.items():
    shape = SHAPE[name]
    tx = {"liq": T(f"item/liq_{name}", tex_liquid(col)), "glass": P_GLASS, "cork": P_CORK}
    if name in LABEL_ACC:
        tx["label"] = T(f"item/label_{name}", tex_label(LABEL_ACC[name]))
    kind = shape[0]
    if kind == "bottle": E = m_bottle(name)
    elif kind == "mug":
        E = m_mug(shape[1]); 
        if shape[1]: tx["foam"] = FOAM[shape[1]]
    elif kind == "flask":
        E = m_flask(); tx["cap"] = CAPS[shape[1]]
    elif kind == "goblet":
        E = m_goblet()
    elif kind == "champagne":
        E = m_champagne(); tx["cap"] = CAPS["gold"]
    elif kind == "jug":
        E = m_jug(); tx.update(clay=P_CLAY, clay_d=P_CLAY_D, mark=T("item/mark_samogon", tex_mark((178, 112, 66))))
    else:
        E = m_tumbler(shape[1]); tx["ice"] = P_ICE
    save_model("item", name, E, tx, DISPLAY_ITEM)

for nm, dot in (("grape_seeds", (104, 40, 128)), ("hop_seeds", (70, 150, 50))):
    tx = {"cloth": P_CLOTH, "cloth_d": P_CLOTH_D, "rope": P_ROPE,
          "patch": T(f"item/patch_{nm}", tex_patch((198, 162, 106), dot)),
          "seed": T(f"item/seed_{nm}", tex_seed(dot))}
    save_model("item", nm, m_pouch(), tx, DISPLAY_ITEM)

save_model("item", "grapes", m_grapes(), {"berry": P_BERRY, "bark": P_BARK, "leaf": P_LEAF_G}, DISPLAY_ITEM)
save_model("item", "hops", m_hops(), {"cone": P_CONE, "cone2": P_CONE2, "bark": P_BARK, "leaf": P_LEAF_H}, DISPLAY_ITEM)

# =============================================================== бродильная бочка (3D)
# ВАЖНО: под моделью лежит ванильный блок. Бочка — полный куб по габаритам (торцы 16x16),
# а «пузо» и обручи выступают наружу, поэтому ванильный блок полностью закрыт.
def m_barrel():
    E = []
    W = [0, 0, 16, 2]      # узкая полоска текстуры для боковин торцов и обручей
    F = [0, 0, 16, 16]
    # днище и крышка: полный размер блока
    E.append(box([0, 0, 0], [16, 2, 16],
                 {"n": "stave", "s": "stave", "e": "stave", "w": "stave", "d": "head", "u": "stave"},
                 uv={"n": [0, 0, 16, 2], "s": [0, 0, 16, 2], "e": [0, 0, 16, 2], "w": [0, 0, 16, 2], "d": F, "u": F}))
    E.append(box([0, 14, 0], [16, 16, 16],
                 {"n": "stave", "s": "stave", "e": "stave", "w": "stave", "u": "head", "d": "stave"},
                 uv={"n": [0, 14, 16, 16], "s": [0, 14, 16, 16], "e": [0, 14, 16, 16], "w": [0, 14, 16, 16], "u": F, "d": F}))
    # «пузо» бочки — три ступени, выступают за границы блока
    def stave_band(y0, y1, o):
        side_uv = [0, y0, 16, y1]
        return box([-o, y0, -o], [16 + o, y1, 16 + o], "stave",
                   uv={"n": side_uv, "s": side_uv, "e": side_uv, "w": side_uv, "u": F, "d": F})
    E.append(stave_band(2, 5, 0.25))
    E.append(stave_band(5, 11, 0.65))
    E.append(stave_band(11, 14, 0.25))
    # железные обручи
    def hoop(y0, y1, o):
        return box([-o, y0, -o], [16 + o, y1, 16 + o], "hoop", uv=W)
    E.append(hoop(1.0, 2.6, 0.55))
    E.append(hoop(13.4, 15.0, 0.55))
    E.append(hoop(4.6, 5.8, 0.95))
    E.append(hoop(10.2, 11.4, 0.95))
    # пробка на крышке
    E.append(box([6.5, 16, 6.5], [9.5, 16.8, 9.5], "bung", uv=F))
    E.append(box([7.2, 16.8, 7.2], [8.8, 17.4, 8.8], "bung", uv=F))
    return E

tx = {"stave": T("block/barrel_stave", tex_stave()), "head": T("block/barrel_head", tex_head()),
      "hoop": T("block/barrel_hoop", tex_hoop()), "bung": T("block/barrel_bung", tex_bung())}
save_model("block", "ferment_barrel", m_barrel(), tx, DISPLAY_BLOCK)

# =============================================================== самогонный аппарат (3D)
# Нижняя часть — медный «котёл-печь» полным кубом 16x16x16 (закрывает ванильную печь),
# сверху — перегонный куб, «лебединая шея» и змеевик в банку. Высота ~1.8 блока: над аппаратом нужен воздух.
def m_still():
    E = []
    full = [0, 0, 16, 16]
    # корпус — полный куб
    E.append(box([0, 0, 0], [16, 16, 16], {"n": "plate", "s": "plate", "e": "plate", "w": "plate", "u": "plate", "d": "plate"}, uv=full))
    # угловые стойки
    for (x0, z0) in ((0, 0), (14, 0), (0, 14), (14, 14)):
        ox = -0.4 if x0 == 0 else 0
        oz = -0.4 if z0 == 0 else 0
        E.append(box([x0 + ox, 0, z0 + oz], [x0 + 2 + (0.4 if x0 else 0), 16, z0 + 2 + (0.4 if z0 else 0)], "post"))
    # пояса
    for (y0, y1) in ((2.5, 4), (12, 13.5)):
        E.append(box([2, y0, -0.35], [14, y1, 0], "strap", "nsewu"))
        E.append(box([2, y0, 16], [14, y1, 16.35], "strap", "nsewu"))
        E.append(box([-0.35, y0, 2], [0, y1, 14], "strap", "nsewu"))
        E.append(box([16, y0, 2], [16.35, y1, 14], "strap", "nsewu"))
    # топочные окошки на всех четырёх сторонах (аппарат без «лица»)
    for side in "nsew":
        if side == "n":
            E.append(box([4, 5, -0.6], [12, 11, 0], "iron", "nsewu"))
            E.append(box([5.2, 6.1, -0.9], [10.8, 9.9, -0.6], "ember", "nsewu", [0, 0, 16, 16]))
        elif side == "s":
            E.append(box([4, 5, 16], [12, 11, 16.6], "iron", "nsewu"))
            E.append(box([5.2, 6.1, 16.6], [10.8, 9.9, 16.9], "ember", "nsewu", [0, 0, 16, 16]))
        elif side == "w":
            E.append(box([-0.6, 5, 4], [0, 11, 12], "iron", "nsewu"))
            E.append(box([-0.9, 6.1, 5.2], [-0.6, 9.9, 10.8], "ember", "nsewu", [0, 0, 16, 16]))
        else:
            E.append(box([16, 5, 4], [16.6, 11, 12], "iron", "nsewu"))
            E.append(box([16.6, 6.1, 5.2], [16.9, 9.9, 10.8], "ember", "nsewu", [0, 0, 16, 16]))
    # воротник
    E += ring(7, 8, 12, 12, 16, 17.2, "post", 1.0)
    # котёл-куб
    E += ring(7, 8, 10, 10, 17.2, 22, "copper", 1.4)
    E += ring(7, 8, 10.7, 10.7, 18.6, 19.3, "strap", 1.4)
    E += ring(7, 8, 10.7, 10.7, 20.4, 21.1, "strap", 1.4)
    E += ring(7, 8, 8, 8, 22, 24, "copper", 1.2)
    E += ring(7, 8, 5.4, 5.4, 24, 25.8, "copper", 1.0)
    E.append(box([5.8, 25.8, 6.8], [8.2, 28.6, 9.2], "pipe"))
    E.append(box([5.4, 28.6, 6.4], [8.6, 29.6, 9.6], "post"))
    # лебединая шея → змеевик
    E.append(box([8.2, 26.4, 7.1], [14.8, 28, 8.9], "pipe"))
    E.append(box([13.2, 19.4, 7.1], [14.8, 28, 8.9], "pipe"))
    # банка-приёмник с дистиллятом
    E += ring(14, 8, 3.4, 3.4, 16, 19.6, "liq", 0.6)
    E.append(box([12.2, 19.2, 6.2], [15.8, 20.2, 9.8], "glass"))
    return E

tx = {"plate": T("block/still_plate", tex_plate()), "post": T("block/still_post", tex_copper_dark()),
      "strap": T("block/still_strap", tex_strap()), "iron": T("block/still_iron", tex_iron()),
      "ember": T("block/still_ember", tex_ember()), "copper": T("block/still_copper", tex_copper()),
      "pipe": T("block/still_pipe", tex_pipe()), "liq": T("block/still_liquid", tex_liquid((190, 150, 96))),
      "glass": T("block/still_glass", tex_glass())}
save_model("block", "still", m_still(), tx, DISPLAY_TALL)

# =============================================================== растения (3D, 4 стадии)
# Виноград и хмель показываются через ItemDisplay с item_model brewcraft:<культура>_stage<N>.
#   виноград: 0 побег, 1 лоза на опоре, 2 зреет (можно собирать), 3 спелые тёмные грозди
#   хмель:    0 росток, 1 лоза у шеста, 2 лоза с листьями, 3 шишки (спелый)
G = {"bark": T("block/vine_bark", tex_bark((98, 68, 42))), "post": T("block/vine_post", tex_wood((130, 92, 54))),
     "leaf": T("block/grape_leaf", tex_leaf("grape")), "lblock": T("block/grape_leaf_block", tex_leaf_block((58, 132, 42))),
     "berry": T("block/grape_berry_ripe", tex_berry((92, 30, 126))),
     "unripe": T("block/grape_berry_unripe", tex_berry((158, 72, 112)))}
H = {"pole": T("block/hop_pole", tex_wood((128, 90, 52))), "bine": T("block/hop_bine", tex_bine()),
     "leaf": T("block/hop_leaf", tex_leaf("hop")), "lblock": T("block/hop_leaf_block", tex_leaf_block((70, 150, 48))),
     "cone": T("block/hop_cone_plant", tex_cone((156, 204, 74))), "bud": T("block/hop_bud", tex_cone((120, 170, 56)))}

def lcube(x, y, z, s, tex="lblock", rot=0):
    h = s / 2
    return box([x - h, y, z - h], [x + h, y + s, z + h], tex, uv=[0, 0, 16, 16],
               rot=(rot, "y", [x, y, z]) if rot else None)

def bunch(cx, top, cz, tex, big=1.0):
    """Свисающая гроздь из ягод-кубиков; top — верх грозди."""
    s = 2.2 * big
    E = []
    for i, (dx, dz) in enumerate(((-1.1, 0), (1.1, 0), (0, -1.1), (0, 1.1))):
        E.append(berry_t(cx + dx * big, top - s, cz + dz * big, s, tex, 22.5 * (i % 2)))
    for (dx, dz) in ((-0.55, -0.55), (0.55, 0.55)):
        E.append(berry_t(cx + dx * big, top - 2 * s, cz + dz * big, s, tex, 22.5))
    E.append(berry_t(cx, top - 3 * s + 0.2, cz, s * 0.9, tex, 0))
    return E

def berry_t(cx, y0, cz, s, tex, rot=0):
    h = s / 2
    return box([cx - h, y0, cz - h], [cx + h, y0 + s, cz + h], tex, uv=[0, 0, 16, 16],
               rot=(rot, "y", [cx, y0, cz]) if rot else None)

def grape_stage(n):
    E = []
    post_h = {0: 7, 1: 11, 2: 14, 3: 14}[n]
    E.append(box([6.6, 0, 6.6], [8.2, post_h, 8.2], "post"))
    t = {0: 1.2, 1: 1.4, 2: 1.8, 3: 2.0}[n]
    trunk_top = {0: 3.5, 1: 8, 2: 11, 3: 12}[n]
    segs = [(0, 0.3), (0.3, 0.8), (0.8, 0.3), (0.3, 0.6)]
    ys = [trunk_top * k / 4 for k in range(5)]
    for k in range(4):
        off = segs[k][1] - 0.3
        E.append(box([8.2 + off, ys[k], 7.4], [8.2 + off + t, ys[k + 1] + 0.1, 7.4 + t], "bark"))
    if n == 0:
        E.append(lcube(8.8, 3.3, 8, 2.8))
        E.append(leaf(8.8, 2.6, 7.6, 5, "leaf", 22.5))
        E.append(leaf(8.8, 4.2, 8.4, 4, "leaf", -45))
    if n >= 1:
        E.append(box([3.5, post_h - 1.6, 7.0], [12.5, post_h - 0.5, 8.4], "post"))
    if n == 1:
        for (x, y, z, s, yaw) in ((9.8, 3.4, 8, 6, 0), (7.6, 5.4, 8, 6, 45), (9.6, 7.2, 8.2, 6, -22.5), (7.8, 9.0, 8, 5, 22.5)):
            E.append(leaf(x, y, z, s, "leaf", yaw))
        E.append(lcube(5.6, 8.2, 7.6, 3.2)); E.append(lcube(11.2, 8.8, 7.8, 3.2, rot=22.5))
    if n >= 2:
        pts = [(5, 8.2, 7.6, 4.4, 0), (11, 8.6, 8.2, 4.4, 22.5), (4.4, 11.6, 7.8, 4, 22.5), (11.6, 11.8, 7.6, 4, 0),
               (8, 12.4, 8.2, 4.8, 22.5), (6.6, 10.6, 9.8, 3.6, 0), (9.8, 10.2, 6.4, 3.6, 22.5)]
        if n == 3: pts += [(8.2, 8.4, 10.2, 3.6, 0), (6.2, 8, 5.6, 3.4, 22.5)]
        for (x, y, z, s, r) in pts: E.append(lcube(x, y, z, s, rot=r))
        for (x, y, z, s, yaw) in ((9.8, 5.0, 8, 6, 0), (7.4, 6.4, 8, 6, 45), (10.4, 7.2, 8, 7, -22.5)):
            E.append(leaf(x, y, z, s, "leaf", yaw))
        tex = "unripe" if n == 2 else "berry"
        big = 0.9 if n == 2 else 1.15
        E += bunch(5.2, 9.0, 8.6, tex, big)
        E += bunch(11.0, 9.0, 8.0, tex, big)
        if n == 3:
            E += bunch(8.2, 9.2, 5.0, tex, big)
            E += bunch(7.0, 7.8, 11.2, tex, big * 0.9)
    return E

def hop_stage(n):
    E = []
    pole_h = {0: 6, 1: 11, 2: 16, 3: 16}[n]
    pw = 1.0 if n == 0 else 1.8
    E.append(box([8 - pw / 2, 0, 8 - pw / 2], [8 + pw / 2, pole_h, 8 + pw / 2], "pole"))
    bine_top = {0: 4, 1: 9, 2: 15, 3: 15}[n]
    offs = [(1.3, 0), (0, 1.3), (-1.3, 0), (0, -1.3)]
    k = 0
    y = 0
    while y < bine_top:
        dx, dz = offs[k % 4]
        if n == 0: dx, dz = dx * 0.5, dz * 0.5
        E.append(box([8 + dx - 0.6 - (0.2 if n else 0), y, 8 + dz - 0.6], [8 + dx + 0.6, min(bine_top, y + 3.2), 8 + dz + 0.6], "bine"))
        y += 2.4; k += 1
    if n == 0:
        E.append(leaf(8.6, 3.4, 8, 4.5, "leaf", 22.5)); E.append(leaf(7.4, 2.0, 8, 4, "leaf", -45))
    if n == 1:
        for (x, y, z, s, yaw) in ((9.6, 3.0, 8, 5.5, 0), (6.4, 5.4, 8.5, 5.5, 45), (9.8, 7.4, 8.2, 5.5, -22.5)):
            E.append(leaf(x, y, z, s, "leaf", yaw))
    if n >= 2:
        for (x, y, z, s, yaw) in ((10, 2.8, 8, 6, 0), (6.2, 4.6, 8.5, 6, 45), (10.4, 6.6, 8, 6.5, -22.5),
                                   (5.6, 8.6, 8.4, 6.5, 22.5), (10.6, 10.6, 8, 6.5, 0), (5.8, 12.4, 8.2, 6, -45),
                                   (9.8, 14.2, 8, 5.5, 22.5)):
            E.append(leaf(x, y, z, s, "leaf", yaw))
        for (x, y, z, s, r) in ((5.4, 6.0, 7.4, 3.4, 0), (11.0, 8.4, 8.6, 3.4, 22.5), (5.2, 10.6, 8.8, 3.2, 22.5),
                                 (10.8, 12.6, 7.4, 3.2, 0), (8.2, 14.6, 8.4, 3.0, 22.5)):
            E.append(lcube(x, y, z, s, "lblock", r))
    if n == 2:
        for (x, y, z) in ((5.6, 8.0, 6.0), (10.8, 10.4, 9.8), (6.4, 12.4, 10.0)):
            E += hop_cone(x, y, z, 0.7, "bud")
    if n == 3:
        for (x, y, z) in ((4.6, 9.6, 6.2), (11.4, 11.0, 9.6), (5.0, 6.0, 10.0), (11.2, 6.6, 5.6),
                          (6.0, 12.8, 11.0), (10.2, 13.6, 5.4), (4.2, 12.8, 7.4)):
            E += hop_cone(x, y, z, 1.0, "cone")
    return E

def hop_cone(cx, top, cz, k, tex):
    """Маленькая висячая шишка хмеля: top — точка подвеса."""
    E = [box([cx - 0.35, top, cz - 0.35], [cx + 0.35, top + 0.9, cz + 0.35], "bine")]
    layers = [(-1.6, 0, 1.5), (-3.2, -1.6, 2.6), (-4.8, -3.2, 3.2), (-6.2, -4.8, 2.4), (-7.2, -6.2, 1.4)]
    for (y0, y1, w) in layers:
        w *= k
        E.append(box([cx - w / 2, top + y0 * k, cz - w / 2], [cx + w / 2, top + y1 * k, cz + w / 2], tex, uv=[0, 0, 16, 16]))
    return E

for n in range(4):
    save_model("block", f"grape_stage{n}", grape_stage(n), G, DISPLAY_BLOCK)
    save_model("block", f"hop_stage{n}", hop_stage(n), H, DISPLAY_BLOCK)

# =============================================================== pack.mcmeta и zip
json.dump({"pack": {"description": "BrewCraft: объёмные 3D-модели алкоголя, растений и машин (MC 26.3)",
                    "min_format": [97, 0], "max_format": [97, 1]}},
          open(f"{OUT}/pack.mcmeta", "w"), indent=2, ensure_ascii=False)

zpath = "BrewCraft-ResourcePack.zip"
if os.path.exists(zpath): os.remove(zpath)
with zipfile.ZipFile(zpath, "w", zipfile.ZIP_DEFLATED) as z:
    for root, _, files in os.walk(OUT):
        for f in sorted(files):
            full = os.path.join(root, f)
            z.write(full, os.path.relpath(full, OUT))
print("sha1:", hashlib.sha1(open(zpath, "rb").read()).hexdigest())
