"""
Мини-рендер моделей ресурспака (без Minecraft): читает resourcepack/ и рисует contact sheet.
Запуск:  python3 tools/preview.py [--pack resourcepack] [--out preview.png] [--yaw 225] [--pitch 30] [--only a,b]
Нужны numpy и Pillow. Это приближение (без освещения Minecraft), но форму/перекрытия/UV видно честно.
"""
import argparse, json, math, os
import numpy as np
from PIL import Image, ImageDraw

ap = argparse.ArgumentParser()
ap.add_argument("--pack", default="resourcepack")
ap.add_argument("--out", default="preview.png")
ap.add_argument("--yaw", type=float, default=225)
ap.add_argument("--pitch", type=float, default=30)
ap.add_argument("--only", default="")
ap.add_argument("--cell", type=int, default=300)
ap.add_argument("--cols", type=int, default=6)
ap.add_argument("--bg", default="#2b2d33")
ap.add_argument("--margin", type=float, default=0.9)
args = ap.parse_args()

ROOT = os.path.join(args.pack, "assets", "brewcraft")
_tex_cache = {}

def load_tex(ref):
    ref = ref.split(":", 1)[-1]
    if ref not in _tex_cache:
        p = os.path.join(ROOT, "textures", ref + ".png")
        _tex_cache[ref] = np.array(Image.open(p).convert("RGBA"))
    return _tex_cache[ref]

# грань: (нормаль, функция углов: from,to -> (O, Su, Sv)) — по стандартному UV Minecraft
def face_geom(f, t, name):
    fx, fy, fz = f; tx, ty, tz = t
    if name == "north": return (0, 0, -1), (tx, ty, fz), (-(tx - fx), 0, 0), (0, -(ty - fy), 0)
    if name == "south": return (0, 0, 1), (fx, ty, tz), (tx - fx, 0, 0), (0, -(ty - fy), 0)
    if name == "west": return (-1, 0, 0), (fx, ty, fz), (0, 0, tz - fz), (0, -(ty - fy), 0)
    if name == "east": return (1, 0, 0), (tx, ty, tz), (0, 0, -(tz - fz)), (0, -(ty - fy), 0)
    if name == "up": return (0, 1, 0), (fx, ty, fz), (tx - fx, 0, 0), (0, 0, tz - fz)
    return (0, -1, 0), (fx, fy, tz), (tx - fx, 0, 0), (0, 0, -(tz - fz))

def rot_mat(axis, deg):
    a = math.radians(deg); c, s = math.cos(a), math.sin(a)
    if axis == "x": return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])
    if axis == "y": return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])

def view_mat(yaw, pitch):
    return rot_mat("x", pitch) @ rot_mat("y", yaw)

def collect(model_name, kind):
    path = os.path.join(ROOT, "models", kind, model_name + ".json")
    m = json.load(open(path, encoding="utf-8"))
    return m

def render(m, size, yaw, pitch, scale=None, center=(8, 8, 8), ss=2):
    """Возвращает RGBA-картинку size×size. Ортографическая камера, z-буфер, текстуры «ближайший сосед»."""
    S = size * ss
    img = np.zeros((S, S, 4), np.uint8)
    zbuf = np.full((S, S), -1e9)
    V = view_mat(yaw, pitch)
    quads = []
    for el in m["elements"]:
        f, t = el["from"], el["to"]
        R = None
        if "rotation" in el:
            r = el["rotation"]; R = (rot_mat(r["axis"], r["angle"]), np.array(r["origin"], float))
        for name, face in el["faces"].items():
            n, O, Su, Sv = face_geom(f, t, name)
            O, Su, Sv, n = (np.array(v, float) for v in (O, Su, Sv, n))
            if R:
                M, org = R
                O = M @ (O - org) + org; Su = M @ Su; Sv = M @ Sv; n = M @ n
            uv = face.get("uv")
            if uv is None:
                fx, fy, fz = f; tx, ty, tz = t
                uv = {"down": [fx, 16 - tz, tx, 16 - fz], "up": [fx, fz, tx, tz],
                      "north": [16 - tx, 16 - ty, 16 - fx, 16 - fy], "south": [fx, 16 - ty, tx, 16 - fy],
                      "west": [fz, 16 - ty, tz, 16 - fy], "east": [16 - tz, 16 - ty, 16 - fz, 16 - fy]}[name]
            tex = load_tex(m["textures"][face["texture"][1:]])
            quads.append((O, Su, Sv, n, uv, tex))
    pts = np.array([q[0] for q in quads] + [q[0] + q[1] + q[2] for q in quads]) - np.array(center)
    sc = scale
    ctr = np.array(center, float)
    L = np.array([-0.35, 0.8, 0.5]); L /= np.linalg.norm(L)
    for (O, Su, Sv, n, uv, tex) in quads:
        o = V @ (O - ctr) * sc; a = V @ Su * sc; b = V @ Sv * sc
        nv = V @ n
        if abs(np.linalg.norm(a)) < 1e-9 and abs(np.linalg.norm(b)) < 1e-9: continue
        # экран: x вправо, y вниз; камера смотрит с +z (ближе = больше z)
        P = lambda p: (S / 2 + p[0], S / 2 - p[1])
        ox, oy = P(o); ax, ay = a[0], -a[1]; bx, by = b[0], -b[1]
        det = ax * by - ay * bx
        if abs(det) < 1e-6: continue  # ребро (ребром к камере)
        if nv[2] < 0 and abs(nv[2]) > 1e-6:  # задняя грань: отбрасываем (как в игре — без двусторонности)
            continue
        xs = [ox, ox + ax, ox + bx, ox + ax + bx]; ys = [oy, oy + ay, oy + by, oy + ay + by]
        x0, x1 = max(0, int(math.floor(min(xs)))), min(S - 1, int(math.ceil(max(xs))))
        y0, y1 = max(0, int(math.floor(min(ys)))), min(S - 1, int(math.ceil(max(ys))))
        if x1 < x0 or y1 < y0: continue
        gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
        dx, dy = gx - ox, gy - oy
        s = (dx * by - dy * bx) / det
        tt = (ax * dy - ay * dx) / det
        ok = (s >= 0) & (s <= 1) & (tt >= 0) & (tt <= 1)
        if not ok.any(): continue
        z = o[2] + s * a[2] + tt * b[2]
        u = uv[0] + s * (uv[2] - uv[0]); v = uv[1] + tt * (uv[3] - uv[1])
        th, tw = tex.shape[:2]
        ui = np.clip((u / 16 * tw).astype(int), 0, tw - 1); vi = np.clip((v / 16 * th).astype(int), 0, th - 1)
        col = tex[vi, ui].astype(float)
        light = 0.58 + 0.42 * max(0.0, float(nv @ L))
        # лёгкая «контактная» тень от направления вниз
        rgb = col[..., :3] * light
        alpha = col[..., 3]
        ok &= alpha >= 128
        sub = zbuf[y0:y1 + 1, x0:x1 + 1]
        take = ok & (z > sub + 1e-6)
        sub[take] = z[take]
        region = img[y0:y1 + 1, x0:x1 + 1]
        region[take, :3] = np.clip(rgb[take], 0, 255).astype(np.uint8)
        region[take, 3] = 255
    im = Image.fromarray(img, "RGBA").resize((size, size), Image.LANCZOS)
    return im

def fit_scale(m, yaw, pitch, size, margin=0.9):
    V = view_mat(yaw, pitch)
    c = np.array([8, 8, 8], float)
    pts = []
    for el in m["elements"]:
        f, t = np.array(el["from"], float), np.array(el["to"], float)
        for x in (f[0], t[0]):
            for y in (f[1], t[1]):
                for z in (f[2], t[2]): pts.append(V @ (np.array([x, y, z]) - c))
    pts = np.array(pts)
    ext = max(np.abs(pts[:, 0]).max(), np.abs(pts[:, 1]).max()) * 2
    return size * margin / ext

def main():
    names = []
    for kind in ("item", "block"):
        d = os.path.join(ROOT, "models", kind)
        for f in sorted(os.listdir(d)):
            names.append((kind, f[:-5]))
    if args.only:
        want = set(args.only.split(","))
        names = [n for n in names if n[1] in want]
    cell, cols = args.cell, args.cols
    rows = math.ceil(len(names) / cols)
    sheet = Image.new("RGB", (cols * cell, rows * (cell + 24)), args.bg)
    dr = ImageDraw.Draw(sheet)
    for i, (kind, name) in enumerate(names):
        m = collect(name, kind)
        sc = fit_scale(m, args.yaw, args.pitch, cell, args.margin)
        im = render(m, cell, args.yaw, args.pitch, sc)
        x, y = (i % cols) * cell, (i // cols) * (cell + 24)
        sheet.paste(im, (x, y + 24), im)
        dr.text((x + 8, y + 6), f"{kind}/{name}  ({len(m['elements'])} el)", fill="#e8e8e8")
    sheet.save(args.out)
    print("saved", args.out, sheet.size)

main()
