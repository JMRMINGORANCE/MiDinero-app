"""Genera la identidad de MiDinero: los iconos vectoriales de Android (móvil y reloj), el icono de la ficha de Google
Play (512×512), el gráfico de funciones (1024×500) y una hoja para revisarlos. Si se han pintado las vistas previas de
los widgets o de las tarjetas del reloj (`SCREENSHOTS=1 ./gradlew :app:testDebugUnitTest --tests '*OutsideAppTest'` y
`:wear:testDebugUnitTest --tests '*WatchScreenshotTest'`), las lleva a los recursos. Y si se han pintado las pantallas de la
ficha (`--tests '*StoreScreenshotTest'`), hace con ellas las capturas de Google Play (1080×1920).

La marca es una moneda hecha de cuatro teselas, con la última girada, como recién colocada. En la app la dibuja
`drawBrandMark` (shared, ui/theme/Motifs.kt) y el mural, `BrandWall`: si se cambia algo aquí, hay que cambiarlo allí.

Uso: python3 tools/brand/brand.py [carpeta para la hoja de revisión]      (necesita Pillow)
"""
import math
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "app/src/main/res"
WEAR = ROOT / "wear/src/main/res"
PLAY = ROOT / "fastlane/metadata/android"

COBALT = "#2B3BF0"
LIFTED = "#4655F7"  # el dibujo sobre el cobalto, como en las tarjetas protagonistas de la app
NAVY = "#11133A"
WHITE = "#FFFFFF"
SKY = "#BFD3FF"
PIECES = [WHITE, "#FFC94A", "#9FE8C6", SKY]

NOTE = "<!-- Generado con tools/brand/brand.py -->"


# ---------- Geometría de la marca ----------

def cells(start, cell, gap):
    """Las cuatro piezas en un cuadrado que empieza en [start]: (vértice, principio del arco, final del arco)."""
    a, b = start, start + cell + gap
    c = cell
    return [
        ((a + c, a + c), (a, a + c), (a + c, a)),
        ((b, a + c), (b, a), (b + c, a + c)),
        ((a + c, b), (a + c, b + c), (a, b)),
        # La girada: como la de arriba a la izquierda, con el vértice hacia fuera
        ((b + c, b + c), (b, b + c), (b + c, b)),
    ]


def n(v):
    return f"{v:.2f}".rstrip("0").rstrip(".")


def path(piece, cell):
    (vx, vy), (sx, sy), (ex, ey) = piece
    return f"M{n(vx)},{n(vy)}L{n(sx)},{n(sy)}A{n(cell)},{n(cell)} 0,0 1,{n(ex)},{n(ey)}Z"


def mark(side, center, gap=0.06):
    """Medidas de la marca de lado [side] centrada en [center]: comienzo, celda y junta."""
    g = side * gap
    return center - side / 2, (side - g) / 2, g


# ---------- Vectores de Android ----------

def vector(size, viewport, body, comment, extra=""):
    return f"""<?xml version="1.0" encoding="utf-8"?>
{NOTE}
<!-- {comment} -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"{extra}
    android:width="{size}dp"
    android:height="{size}dp"
    android:viewportWidth="{n(viewport)}"
    android:viewportHeight="{n(viewport)}">
{body}
</vector>
"""


def shape(data, color, indent=4):
    pad = " " * indent
    return f'{pad}<path\n{pad}    android:fillColor="{color}"\n{pad}    android:pathData="{data}" />'


def pieces(start, cell, gap, colors, indent=4):
    return "\n".join(shape(path(p, cell), color, indent) for p, color in zip(cells(start, cell, gap), colors))


def write(folder, name, text):
    (folder / "drawable" / name).write_text(text, encoding="utf-8")
    print("→", (folder / "drawable" / name).relative_to(ROOT))


ICON = mark(43, 54)  # dentro de la zona segura (66 de 108) también por la punta de la pieza girada


def android():
    leaves = leaf_background(108)
    write(APP, "ic_launcher_background.xml", vector(108, 108, shape("M0,0h108v108h-108z", COBALT) + "\n" + leaves, "Fondo del icono adaptativo: cobalto con el azulejo de la app, muy suave"))
    write(APP, "ic_launcher_foreground.xml", vector(108, 108, pieces(*ICON, PIECES), "Icono: una moneda de cuatro teselas, con la última girada"))
    write(APP, "ic_launcher_monochrome.xml", vector(108, 108, pieces(*ICON, ["#FFFFFFFF"] * 4), "Icono temático (Android 13+): el sistema lo tiñe con los colores del usuario"))
    write(APP, "ic_stat_money.xml", vector(24, 24, pieces(2.2, 8.9, 1.8, ["#FFFFFFFF"] * 4), "Icono de los avisos y del mosaico de ajustes rápidos"))
    write(APP, "ic_splash.xml", splash())
    circle = "M54,0a54,54 0,1 1,0 108a54,54 0,1 1,0 -108z"
    write(WEAR, "ic_launcher.xml", vector(108, 108, shape(circle, COBALT) + "\n" + pieces(*mark(58, 54), PIECES), "Icono del reloj: la marca sobre un círculo de cobalto"))
    write(WEAR, "ic_brand.xml", vector(24, 24, pieces(2.2, 8.9, 1.8, ["#FFFFFFFF"] * 4), "Icono de la tarjeta, la complicación y los avisos"))
    write(WEAR, "ic_coin.xml", vector(48, 48, pieces(*mark(48, 24), PIECES), "La moneda de la marca en las tarjetas del reloj, sobre negro"))


def leaf_background(side):
    """Las cuatro hojas del azulejo, en un cobalto un poco más claro."""
    c = side / 2
    s, d = n(side), n(c)
    data = (
        f"M0,0A{d},{d} 0,0 1,{d},{d}A{d},{d} 0,0 1,0,0Z"
        f"M{s},0A{d},{d} 0,0 1,{d},{d}A{d},{d} 0,0 1,{s},0Z"
        f"M0,{s}A{d},{d} 0,0 1,{d},{d}A{d},{d} 0,0 1,0,{s}Z"
        f"M{s},{s}A{d},{d} 0,0 1,{d},{d}A{d},{d} 0,0 1,{s},{s}Z"
    )
    return shape(data, LEAF)


LEAF = "#3444F4"


def splash():
    start, cell, gap = ICON
    p = cells(start, cell, gap)
    b = start + cell + gap
    # La última pieza sale formando la moneda entera y gira hasta su sitio
    whole = ((b, b), (b + cell, b), (b, b + cell))
    middle = n(b + cell / 2)
    body = "\n".join(shape(path(piece, cell), color, 12) for piece, color in list(zip(p, PIECES))[:3])
    return f"""<?xml version="1.0" encoding="utf-8"?>
{NOTE}
<!-- Pantalla de arranque (Android 12+): la última tesela de la moneda gira hasta su sitio -->
<animated-vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt">
    <aapt:attr name="android:drawable">
        <vector
            android:width="108dp"
            android:height="108dp"
            android:viewportWidth="108"
            android:viewportHeight="108">
{body}
            <group
                android:name="last"
                android:pivotX="{middle}"
                android:pivotY="{middle}">
{shape(path(whole, cell), PIECES[3], 16)}
            </group>
        </vector>
    </aapt:attr>
    <target android:name="last">
        <aapt:attr name="android:animation">
            <objectAnimator
                android:duration="520"
                android:interpolator="@android:interpolator/fast_out_slow_in"
                android:propertyName="rotation"
                android:startOffset="80"
                android:valueFrom="0"
                android:valueTo="180"
                android:valueType="floatType" />
        </aapt:attr>
    </target>
</animated-vector>
"""


# ---------- Imágenes (se dibujan a 4× y se reducen) ----------

S = 4


def arc(cx, cy, r, a0, a1, steps=240):
    return [(cx + r * math.cos(math.radians(a0 + (a1 - a0) * i / steps)), cy + r * math.sin(math.radians(a0 + (a1 - a0) * i / steps))) for i in range(steps + 1)]


def quarter_polygon(piece, cell):
    (vx, vy), (sx, sy), _ = piece
    a0 = math.degrees(math.atan2(sy - vy, sx - vx))
    return [(vx, vy)] + arc(vx, vy, cell, a0, a0 + 90)


def draw_mark(d, x, y, start, cell, gap, colors=PIECES):
    for piece, color in zip(cells(start, cell, gap), colors):
        d.polygon([((x + px) * S, (y + py) * S) for px, py in quarter_polygon(piece, cell)], fill=color)


def motif(name, side):
    """Contornos de un azulejo de lado [side], en orden: los pares se pintan con el dibujo y los impares, con el fondo."""
    c = side / 2
    full = lambda r: arc(c, c, r, 0, 360, 720)
    if name == "sail":
        def q(col, row, corner):
            x, y = col * c, row * c
            cx, cy = [(x, y), (x + c, y), (x + c, y + c), (x, y + c)][corner]
            return [(cx, cy)] + arc(cx, cy, c, corner * 90, corner * 90 + 90)
        return [[q(0, 0, 0), q(1, 0, 3), q(0, 1, 1), q(1, 1, 0)]]
    if name == "flower":
        def leaf(col, row, falling):
            x, y = col * c, row * c
            return arc(x, y + c, c, -90, 0) + arc(x + c, y, c, 90, 180) if falling else arc(x, y, c, 0, 90) + arc(x + c, y + c, c, 180, 270)
        return [[leaf(0, 0, True), leaf(1, 0, False), leaf(0, 1, False), leaf(1, 1, True)]]
    if name == "pinwheel":
        s = side
        return [[[(0, 0), (c, 0), (c, c)], [(s, 0), (s, c), (c, c)], [(s, s), (c, s), (c, c)], [(0, s), (0, c), (c, c)]]]
    if name == "ring":
        return [[full(c * 0.86)], [full(c * 0.40)]]
    if name == "scales":
        return [[arc(col * c + c / 2, row * c + c / 2, c / 2, 180, 360) for row in (0, 1) for col in (0, 1)]]
    if name == "diamond":
        return [[[(c, c - c * k), (c + c * k, c), (c, c + c * k), (c - c * k, c)]] for k in (0.96, 0.42)]
    if name == "ripple":
        return [[arc(side, 0, side * k / 4, 0, 360, 720)] for k in (4, 3, 2, 1)]
    if name == "star":
        return [[arc(side, 0, c, 180, 90) + arc(side, side, c, -90, -180) + arc(0, side, c, 0, -90) + arc(0, 0, c, 90, 0)]]
    raise ValueError(name)


CORAL, BLUSH, MINT, PINE, SUN, CREAM, LILAC, VIOLET = "#FF7A66", "#FFC9BF", "#9FE8C6", "#0E7C5A", "#FFC94A", "#FFE9B8", "#D3CCFF", "#7C67F5"
WALL = [
    ("flower", COBALT, SKY), ("ripple", BLUSH, CORAL), ("sail", MINT, PINE), ("ring", SUN, NAVY), ("star", SKY, COBALT), ("pinwheel", LILAC, VIOLET),
    ("scales", NAVY, CORAL), ("diamond", CREAM, SUN), ("sail", CORAL, CREAM), ("flower", LILAC, COBALT), ("ring", MINT, COBALT), ("ripple", COBALT, VIOLET),
]


def wall_tile(tile, side, radius):
    """Un azulejo del mural, con sus esquinas redondeadas."""
    name, container, figure = tile
    im = Image.new("RGBA", (round(side * S), round(side * S)), container)
    d = ImageDraw.Draw(im)
    for layer, contours in enumerate(motif(name, side)):
        for points in contours:
            d.polygon([(x * S, y * S) for x, y in points], fill=figure if layer % 2 == 0 else container)
    mask = Image.new("L", im.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, im.width - 1, im.height - 1], radius * S, fill=255)
    im.putalpha(mask)
    return im


def canvas(w, h, color):
    im = Image.new("RGBA", (w * S, h * S), color)
    return im, ImageDraw.Draw(im)


def save(im, mode, *targets):
    im = im.resize((im.width // S, im.height // S), Image.LANCZOS)
    for t in targets:
        im.convert(mode).save(t, optimize=True)
        print("→", t)


def font(name, size):
    return ImageFont.truetype(str(APP / f"font/{name}.ttf"), round(size * S))


def launcher(d, im, x, y, size, shape_name):
    """El icono como lo enseña el lanzador: 72 de los 108 del lienzo, con su máscara."""
    k = size / 72
    layer, ld = canvas(round(size), round(size), COBALT)
    for contours in motif("flower", 108 * k)[0]:
        ld.polygon([((px - 18 * k) * S, (py - 18 * k) * S) for px, py in contours], fill=LEAF)
    start, cell, gap = ICON
    draw_mark(ld, 0, 0, (start - 18) * k, cell * k, gap * k)
    mask = Image.new("L", layer.size, 0)
    md = ImageDraw.Draw(mask)
    box = [0, 0, layer.width - 1, layer.height - 1]
    md.ellipse(box, fill=255) if shape_name == "circle" else md.rounded_rectangle(box, size * (0.28 if shape_name == "squircle" else 0) * S, fill=255)
    im.paste(layer, (round(x * S), round(y * S)), mask)


def play_icon():
    im, d = canvas(512, 512, COBALT)
    for contours in motif("flower", 512)[0]:
        d.polygon([(x * S, y * S) for x, y in contours], fill=LEAF)
    start, cell, gap = mark(320, 256)
    draw_mark(d, 0, 0, start, cell, gap)
    save(im, "RGBA", *[PLAY / lang / "images/icon.png" for lang in ("es-ES", "en-US")])


def feature(lang, title, line1, line2):
    im, d = canvas(1024, 500, COBALT)
    # El mural ocupa la derecha y sale por los bordes; las piezas de cobalto se funden con el fondo
    side, gap, x0, y0 = 118, 7, 582, -48
    for row in range(5):
        for col in range(4):
            tile = WALL[(row * 5 + col * 7 + (row // 2) * 3) % len(WALL)]
            x, y = x0 + col * (side + gap), y0 + row * (side + gap)
            piece = wall_tile(tile, side, 20)
            im.paste(piece, (round(x * S), round(y * S)), piece)
    d = ImageDraw.Draw(im)
    # Marca en una tesela blanca y, debajo, el nombre y qué hace
    d.rounded_rectangle([64 * S, 74 * S, 168 * S, 178 * S], 30 * S, fill=WHITE)
    start, cell, gap = mark(62, 52)
    draw_mark(d, 64, 74, start, cell, gap, [COBALT, "#FFC94A", "#5FD3A4", NAVY])
    d.text((60 * S, 206 * S), title, font=font("gabarito_extrabold", 92), fill=WHITE)
    d.text((64 * S, 322 * S), line1, font=font("gabarito_bold", 38), fill=WHITE)
    d.text((64 * S, 378 * S), line2, font=font("figtree_medium", 25), fill="#D5DEFF")
    save(im, "RGB", PLAY / lang / "images/featureGraphic.png")  # Play no admite transparencia aquí


STORE = [
    # Fondo, dibujo, color de la letra y titular en español y en inglés
    (COBALT, "flower", LIFTED, WHITE, ("Tus gastos se", "apuntan solos"), ("Your spending", "logs itself")),
    ("#FFE9B8", "ring", "#FFD67A", NAVY, ("Mira en qué", "se va tu dinero"), ("See where your", "money goes")),
    ("#FFDACF", "diamond", "#FFC3B3", NAVY, ("Lleva la casa", "con tu pareja"), ("Run your home", "as a couple")),
    ("#C9F2DF", "sail", "#9FE8C6", NAVY, ("Límites que", "avisan a tiempo"), ("Limits that warn", "you in time")),
    ("#D5E2FF", "star", "#AFC8FF", NAVY, ("Cada día,", "de un vistazo"), ("Every day", "at a glance")),
    ("#E2DDFF", "pinwheel", "#C6BDFF", NAVY, ("Viajes, metas,", "casa y coche"), ("Trips, goals,", "home and car")),
    (NAVY, "scales", "#1C1F52", WHITE, ("Precioso", "también de noche"), ("Just as good", "in the dark")),
]


def store(lang, folder):
    """Capturas de la ficha: una pantalla de verdad en su marco, con el titular y un azulejo gigante detrás."""
    source = ROOT / "app/build/screenshots"
    target = PLAY / folder / "images/phoneScreenshots"
    for i, (color, name, figure, ink, spanish, english) in enumerate(STORE, 1):
        shot = source / f"tienda_{lang}_{i}.png"
        if not shot.exists():
            continue
        target.mkdir(parents=True, exist_ok=True)
        k, w, h = 2, 1080, 1920
        im = Image.new("RGB", (w * k, h * k), color)
        d = ImageDraw.Draw(im)
        side = 620
        for layer, contours in enumerate(motif(name, side)):
            for points in contours:
                d.polygon([((w - side + 60 + x) * k, (y - 90) * k) for x, y in points], fill=figure if layer % 2 == 0 else color)
        face = ImageFont.truetype(str(APP / "font/gabarito_extrabold.ttf"), 104 * k)
        for line, text in enumerate(spanish if lang == "es" else english):
            d.text((72 * k, (64 + line * 112) * k), text, font=face, fill=ink)
        # El móvil: la pantalla con sus esquinas y un marco fino
        width, top, frame, radius = 700, 336, 14, 64
        screen = Image.open(shot).convert("RGB")
        height = round(screen.height * width / screen.width)
        x = (w - width) // 2
        d.rounded_rectangle([(x - frame) * k, (top - frame) * k, (x + width + frame) * k, (top + height + frame) * k], (radius + frame) * k, fill="#2A2E66" if color == NAVY else NAVY)
        mask = Image.new("L", (width * k, height * k), 0)
        ImageDraw.Draw(mask).rounded_rectangle([0, 0, mask.width - 1, mask.height - 1], radius * k, fill=255)
        im.paste(screen.resize(mask.size, Image.LANCZOS), (x * k, top * k), mask)
        out = target / f"{i}.png"
        im.resize((w, h), Image.LANCZOS).quantize(256, dither=Image.Dither.NONE).convert("RGB").save(out, optimize=True)
        print("→", out.relative_to(ROOT))


def watch_store(lang, folder):
    """Las del reloj van tal cual: Google Play las pide cuadradas, sin marco y sin letreros."""
    for shot in sorted((ROOT / "app/build/screenshots").glob(f"tienda_reloj_{lang}_*.png")):
        out = PLAY / folder / "images/wearScreenshots" / f"{shot.stem[-1]}.png"
        out.parent.mkdir(parents=True, exist_ok=True)
        Image.open(shot).convert("RGB").save(out, optimize=True)
        print("→", out.relative_to(ROOT))


def review(folder):
    folder.mkdir(parents=True, exist_ok=True)
    im, d = canvas(980, 260, "#E9EAF1")
    for i, s in enumerate(("circle", "squircle", "square")):
        launcher(d, im, 24 + i * 200, 30, 180, s)
    for i, size in enumerate((64, 48, 36, 24)):
        launcher(d, im, 640 + i * 78, 40, size, "circle")
    # Avisos y barra de estado, sobre oscuro
    d.rounded_rectangle([640 * S, 140 * S, 950 * S, 210 * S], 20 * S, fill="#202124")
    for i, size in enumerate((48, 24, 18)):
        k = size / 24
        draw_mark(d, 664 + i * 80, 175 - size / 2, 2.2 * k, 8.9 * k, 1.8 * k, [WHITE] * 4)
    save(im, folder / "revision.png")


def previews(folder, resources, side=None):
    """Vistas previas del selector de widgets o de tarjetas, en español, en inglés y (los widgets) de día y de noche."""
    for image in sorted((ROOT / folder).glob("*/*.png")):
        target = resources / image.parent.name / f"{image.stem}.{'png' if side else 'webp'}"
        target.parent.mkdir(exist_ok=True)
        im = Image.open(image)
        if side:
            # Las del reloj, en PNG y de al menos 384 px (lo comprueba lint); con paleta ocupan la cuarta parte
            im = im.resize((side, side), Image.LANCZOS)
            im = im.quantize(256, Image.Quantize.FASTOCTREE) if im.getextrema()[-1][0] < 255 else im.convert("RGB").quantize(256)
            im.save(target, optimize=True)
        else:
            im.save(target, lossless=True, quality=100, method=6)
        print("→", target.relative_to(ROOT))


if __name__ == "__main__":
    android()
    previews("app/build/widget_previews", APP)
    previews("wear/build/tile_previews", WEAR, 384)
    play_icon()
    feature("es-ES", "MiDinero", "Tus gastos se apuntan solos.", "Sin cuentas ni anuncios. También en pareja.")
    feature("en-US", "MiDinero", "Your spending logs itself.", "No account. No ads. For couples too.")
    store("es", "es-ES")
    store("en", "en-US")
    watch_store("es", "es-ES")
    watch_store("en", "en-US")
    if len(sys.argv) > 1:
        review(Path(sys.argv[1]))
