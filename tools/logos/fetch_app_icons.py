"""Descarga de Google Play el icono de cada app de pago (las de domain/PaymentApps.kt) y lo guarda en
app/src/main/assets/apps/<paquete>.webp, para que vaya dentro de la app.

Uso: python3 tools/logos/fetch_app_icons.py [--all]
Por defecto solo baja los que faltan. Borra los de apps que ya no están en la lista.
"""
import html
import io
import re
import sys
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / "app/src/main/java/com/midinero/control/domain/PaymentApps.kt"
OUT = ROOT / "app/src/main/assets/apps"
SIZE = 96
HEADERS = {"User-Agent": "Mozilla/5.0", "Accept-Language": "es-ES,es;q=0.9"}
# No está en Google Play como app normal: en Ajustes se ve con un icono de la propia app
WITHOUT_ICON = {"com.google.android.gms"}


def fetch(url: str) -> bytes:
    with urllib.request.urlopen(urllib.request.Request(url, headers=HEADERS), timeout=20) as r:
        return r.read(5_000_000)


def icon(package: str) -> str:
    try:
        page = fetch(f"https://play.google.com/store/apps/details?id={package}&hl=es&gl=ES").decode("utf8", "replace")
        name = html.unescape(re.search(r"<title[^>]*>(.*?) - Aplicaciones en Google Play", page).group(1))
        url = re.search(r'<meta property="og:image" content="([^"=]+)', page).group(1)
        image = Image.open(io.BytesIO(fetch(url + "=s192"))).convert("RGBA").resize((SIZE, SIZE), Image.LANCZOS)
        image.save(OUT / f"{package}.webp", quality=88, method=6)
        return f"{package}: {name}"
    except Exception as e:  # noqa: BLE001 - se informa y se sigue con los demás
        return f"{package}: ERROR {e}"


def main() -> None:
    text = SOURCE.read_text(encoding="utf8")
    packages = set(re.findall(r'PaymentApp\("([\w.]+)"', text)) | {re.search(r'const val BIZUM = "([\w.]+)"', text).group(1)}
    packages -= WITHOUT_ICON
    OUT.mkdir(parents=True, exist_ok=True)
    for old in OUT.glob("*.webp"):
        if old.stem not in packages:
            old.unlink()
    wanted = sorted(p for p in packages if "--all" in sys.argv or not (OUT / f"{p}.webp").exists())
    with ThreadPoolExecutor(6) as pool:
        for line in pool.map(icon, wanted):
            print(line)
    missing = sorted(p for p in packages if not (OUT / f"{p}.webp").exists())
    print(f"{len(packages) - len(missing)} iconos; faltan: {missing or 'ninguno'}")
    sys.exit(1 if missing else 0)


if __name__ == "__main__":
    main()
