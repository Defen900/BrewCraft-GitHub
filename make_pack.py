import os, json, zlib, struct, random, shutil, zipfile, hashlib

OUT = "resourcepack"
NS = "brewcraft"
shutil.rmtree(OUT, ignore_errors=True)
for d in ("items", "models/item", "models/block", "textures/item", "textures/block"):
    os.makedirs(f"{OUT}/assets/{NS}/{d}", exist_ok=True)

# ---------------------------------------------------------------- PNG
def write_png(path, rows):
    h, w = len(rows), len(rows[0])
    raw = b"".join(b"\x00" + bytes(v for px in row for v in (px or (0, 0, 0, 0))) for row in rows)
    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    open(path, "wb").write(png)

def new(): return [[None]*16 for _ in range(16)]
def fill(g, x0, y0, x1, y1, c):
    for y in range(y0, y1+1):
        for x in range(x0, x1+1):
            g[y][x] = c
def shade(c, f):
    return (max(0,min(255,int(c[0]*f))), max(0,min(255,int(c[1]*f))), max(0,min(255,int(c[2]*f))), c[3] if len(c)>3 else 255)
def rgba(r,g,b,a=255): return (r,g,b,a)
def outline(g, col=(35,22,20,255)):
    pts = []
    for y in range(16):
        for x in range(16):
            if g[y][x] is None:
                for dx,dy in ((1,0),(-1,0),(0,1),(0,-1)):
                    nx, ny = x+dx, y+dy
                    if 0<=nx<16 and 0<=ny<16 and g[ny][nx] is not None and g[ny][nx] != col:
                        pts.append((x,y)); break
    for x,y in pts: g[y][x] = col

GLASS = rgba(196,222,232,235)
CORK = rgba(160,108,62)

# ---------------------------------------------------------------- shapes
def wine(liquid, label=(236,226,190,255)):
    g = new()
    fill(g,7,1,8,1,CORK)
    fill(g,7,2,8,4,GLASS)
    fill(g,7,3,8,4,liquid)
    fill(g,6,5,9,5,liquid)
    fill(g,5,6,10,14,liquid)
    fill(g,5,9,10,11,label)
    fill(g,7,10,8,10,shade(label,0.75))
    fill(g,6,7,6,8,shade(liquid,1.45)); fill(g,6,12,6,13,shade(liquid,1.3))
    fill(g,10,6,10,8,shade(liquid,0.7)); fill(g,10,12,10,14,shade(liquid,0.7))
    outline(g); return g

def mug(liquid, foam=None):
    g = new()
    wall = rgba(205,225,235,255)
    fill(g,3,4,10,14,wall)
    fill(g,4,5,9,13,liquid)
    if foam: fill(g,4,4,9,5,foam)
    fill(g,11,6,12,6,wall); fill(g,12,7,12,11,wall); fill(g,11,12,12,12,wall)
    fill(g,5,7,5,11,shade(liquid,1.4))
    fill(g,4,13,9,13,shade(liquid,0.7))
    outline(g); return g

def flask(liquid, cap=CORK):
    g = new()
    fill(g,7,1,8,1,cap)
    fill(g,7,2,8,3,GLASS)
    fill(g,6,4,9,4,liquid); fill(g,5,5,10,5,liquid)
    fill(g,4,6,11,11,liquid)
    fill(g,5,12,10,12,liquid); fill(g,6,13,9,13,liquid)
    fill(g,5,7,5,9,shade(liquid,1.5)); fill(g,6,6,6,6,shade(liquid,1.4))
    fill(g,10,9,11,11,shade(liquid,0.7)); fill(g,7,13,9,13,shade(liquid,0.75))
    outline(g); return g

def jug(clay, mark=(70,40,25,255)):
    g = new()
    dark = shade(clay,0.7)
    fill(g,7,1,8,1,CORK)
    fill(g,6,2,9,3,clay)
    fill(g,5,4,10,4,clay); fill(g,4,5,11,12,clay); fill(g,5,13,10,13,clay)
    fill(g,2,5,3,5,dark); fill(g,2,6,2,8,dark); fill(g,2,9,3,9,dark)
    fill(g,5,6,5,10,shade(clay,1.25))
    fill(g,10,8,11,12,dark); fill(g,6,13,10,13,dark)
    for (x,y) in ((6,7),(9,7),(7,8),(8,8),(7,9),(8,9),(6,10),(9,10)):
        g[y][x] = mark
    outline(g); return g

def tumbler(liquid):
    g = new()
    wall = rgba(205,225,235,255)
    for y in range(5,14):
        l, r = (3,12) if y<9 else ((4,11) if y<13 else (5,10))
        fill(g,l,y,r,y,wall)
        if y>=7:
            fill(g,l+1,y,r-1,y,liquid)
    fill(g,5,8,5,11,shade(liquid,1.5))
    fill(g,5,12,10,12,shade(liquid,0.75))
    fill(g,3,5,12,5,rgba(235,245,250,255))
    outline(g); return g

def pouch(dot):
    g = new()
    tan = rgba(196,160,104)
    fill(g,5,5,10,13,tan); fill(g,4,7,11,12,tan); fill(g,6,13,9,13,tan)
    fill(g,6,3,9,4,shade(tan,0.8)); fill(g,5,4,10,4,rgba(120,80,40))
    fill(g,6,6,6,12,shade(tan,1.2)); fill(g,11,8,11,11,shade(tan,0.75))
    for (x,y) in ((6,8),(8,9),(7,11),(9,7),(9,11)):
        g[y][x] = dot; 
    outline(g); return g

def grapes():
    g = new()
    purple = rgba(104,40,128)
    centers = [(5,6),(8,6),(11,6),(6,9),(9,9),(7,12),(10,12)]
    for (cx,cy) in centers:
        for dx,dy in ((0,0),(1,0),(-1,0),(0,1),(0,-1)):
            g[cy+dy][cx+dx] = purple
        g[cy-1][cx-1] = shade(purple,1.6)
    fill(g,8,13,8,14,rgba(60,120,40))
    fill(g,7,2,8,4,rgba(100,70,40))
    fill(g,9,2,12,3,rgba(60,150,50)); g[4][12]=rgba(60,150,50)
    outline(g); return g

def hops():
    g = new()
    for i,y in enumerate(range(4,14)):
        half = [1,2,3,3,3,3,2,2,1,1][i]
        c = rgba(110,170,60) if i%2==0 else rgba(80,140,45)
        fill(g,8-half,y,7+half,y,c)
    fill(g,7,2,8,3,rgba(100,80,40))
    fill(g,9,1,12,2,rgba(70,150,50))
    fill(g,6,5,6,9,rgba(160,210,100))
    outline(g); return g

LIQ = {
 "wine_red": (126,22,56), "wine_white": (238,214,104), "beer": (224,150,28),
 "cider": (214,168,58), "mead": (236,176,40), "mash_potato": (156,138,86),
 "mash_cane": (170,152,72), "samogon": (170,122,72), "vodka": (222,238,248),
 "brandy_raw": (176,82,28), "cognac": (140,60,16), "whiskey_raw": (206,142,42),
 "whiskey": (176,92,22), "calvados": (204,112,32), "rum_white": (236,242,236),
 "rum": (104,42,14),
}
SHAPES = {
 "wine_red": lambda c: wine(c), "wine_white": lambda c: wine(c),
 "beer": lambda c: mug(c, rgba(250,248,235)), "cider": lambda c: mug(c, rgba(255,245,200)),
 "mead": lambda c: mug(c),
 "mash_potato": lambda c: flask(c, rgba(110,90,60)), "mash_cane": lambda c: flask(c, rgba(110,90,60)),
 "samogon": lambda c: jug(c), "vodka": lambda c: wine(c, (240,244,255,255)),
 "brandy_raw": lambda c: flask(c), "cognac": lambda c: flask(c, rgba(214,170,40)),
 "whiskey_raw": lambda c: tumbler(c), "whiskey": lambda c: tumbler(c),
 "calvados": lambda c: flask(c, rgba(60,140,50)), "rum_white": lambda c: flask(c, rgba(220,220,220)),
 "rum": lambda c: wine(c, (60,30,20,255)),
}

def save_item(name, grid):
    write_png(f"{OUT}/assets/{NS}/textures/item/{name}.png", grid)
    json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/{name}"}},
              open(f"{OUT}/assets/{NS}/models/item/{name}.json", "w"), indent=2)
    json.dump({"model": {"type": "minecraft:model", "model": f"{NS}:item/{name}"}},
              open(f"{OUT}/assets/{NS}/items/{name}.json", "w"), indent=2)

for name, col in LIQ.items():
    save_item(name, SHAPES[name](rgba(*col)))
save_item("grape_seeds", pouch(rgba(104,40,128)))
save_item("hop_seeds", pouch(rgba(70,150,50)))
save_item("grapes", grapes())
save_item("hops", hops())

# ---------------------------------------------------------------- block textures
random.seed(7)
def barrel_side():
    wood = [(150,102,56),(140,94,50),(158,110,62),(132,88,46)]
    g = [[None]*16 for _ in range(16)]
    for x in range(16):
        base = wood[(x//4) % 4]
        for y in range(16):
            n = random.randint(-8,8)
            g[y][x] = (base[0]+n, base[1]+n, base[2]+n//2, 255)
        if x%4==0:
            for y in range(16): g[y][x] = shade(g[y][x], 0.7)
    for ys in ((2,3),(12,13)):
        for y in ys:
            for x in range(16):
                g[y][x] = (96,98,108,255) if y==ys[0] else (66,68,78,255)
            for x in (3,8,13): g[y][x] = (150,152,160,255)
    return g
def barrel_top():
    g = [[None]*16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            n = random.randint(-8,8)
            g[y][x] = (156+n, 110+n, 62+n//2, 255)
            if y%4==0: g[y][x] = shade(g[y][x], 0.75)
    for i in range(16):
        for k in (0,1,15,14):
            g[k][i] = (88,90,100,255); g[i][k] = (88,90,100,255)
    for (x,y) in ((7,7),(8,7),(7,8),(8,8)): g[y][x] = (60,40,25,255)
    return g
def copper():
    g = [[None]*16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            n = random.randint(-10,10)
            g[y][x] = (196+n, 114+n, 72+n//2, 255)
    for x in range(16):
        g[7][x] = (150,86,54,255); g[8][x] = (222,140,92,255)
    for (x,y) in ((2,2),(6,2),(10,2),(13,2),(2,12),(6,12),(10,12),(13,12)):
        g[y][x] = (120,70,45,255); g[y][x+1 if x<15 else x] = (230,160,110,255)
    for y in range(16):
        g[y][0] = shade(g[y][0],0.8); g[y][15] = shade(g[y][15],0.8)
    return g

write_png(f"{OUT}/assets/{NS}/textures/block/barrel_side.png", barrel_side())
write_png(f"{OUT}/assets/{NS}/textures/block/barrel_top.png", barrel_top())
write_png(f"{OUT}/assets/{NS}/textures/block/still_copper.png", copper())

json.dump({"parent": "minecraft:block/cube_bottom_top",
           "textures": {"top": f"{NS}:block/barrel_top", "bottom": f"{NS}:block/barrel_top",
                        "side": f"{NS}:block/barrel_side", "particle": f"{NS}:block/barrel_side"}},
          open(f"{OUT}/assets/{NS}/models/block/ferment_barrel.json", "w"), indent=2)

def cube(frm, to):
    f = {k: {"texture": "#copper"} for k in ("north","south","east","west","up","down")}
    return {"from": frm, "to": to, "faces": f}
json.dump({"parent": "minecraft:block/block",
           "textures": {"copper": f"{NS}:block/still_copper", "particle": f"{NS}:block/still_copper"},
           "elements": [
               cube([1,0,1],[15,9,15]),       # котёл
               cube([3,9,3],[13,12,13]),      # купол
               cube([6,12,6],[10,15,10]),     # горловина
               cube([10,13,7],[15.9,15,9]),   # трубка вбок
               cube([14,2,7],[15.9,13,9]),    # трубка вниз
               cube([13,0,6],[15.9,3,10]),    # приёмник
           ]},
          open(f"{OUT}/assets/{NS}/models/block/still.json", "w"), indent=2)
for nm, mdl in (("ferment_barrel","block/ferment_barrel"),("still","block/still")):
    json.dump({"model": {"type": "minecraft:model", "model": f"{NS}:{mdl}"}},
              open(f"{OUT}/assets/{NS}/items/{nm}.json", "w"), indent=2)

json.dump({"pack": {"description": "BrewCraft: модели алкоголя, растений и машин (MC 26.3)",
                    "min_format": [97, 0], "max_format": [97, 1]}},
          open(f"{OUT}/pack.mcmeta", "w"), indent=2, ensure_ascii=False)

# ---------------------------------------------------------------- zip
zpath = "BrewCraft-ResourcePack.zip"
if os.path.exists(zpath): os.remove(zpath)
with zipfile.ZipFile(zpath, "w", zipfile.ZIP_DEFLATED) as z:
    for root, _, files in os.walk(OUT):
        for f in sorted(files):
            full = os.path.join(root, f)
            z.write(full, os.path.relpath(full, OUT))
print("sha1:", hashlib.sha1(open(zpath, "rb").read()).hexdigest())
