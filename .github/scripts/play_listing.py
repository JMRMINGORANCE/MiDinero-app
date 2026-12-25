"""Deja la ficha de Google Play como está en fastlane/metadata/android: textos, icono, gráfico destacado y capturas.

Uso: play_listing.py comprobar | ensayar | publicar
  comprobar  sin conexión: los textos y las imágenes cumplen lo que pide Play
  ensayar    hace los cambios en una edición de prueba, deja que Play los valide y la descarta: no publica nada
  publicar   envía a Play los cambios, si los hay
Variable: PLAY_SERVICE_ACCOUNT_JSON (clave de la cuenta de servicio, con permiso para gestionar la ficha).
Solo se sube lo que es distinto. Lo que está en Play y no en la carpeta (otro idioma, capturas de tablet…) no se toca.
"""
import hashlib
import struct
import sys
from difflib import unified_diff
from pathlib import Path

LANGUAGES = sorted(p for p in Path("fastlane/metadata/android").iterdir() if p.is_dir())
# Campo de la ficha → archivo y caracteres que admite Play
TEXTS = {
    "title": ("title.txt", 30),
    "shortDescription": ("short_description.txt", 80),
    "fullDescription": ("full_description.txt", 4000),
}
SCREENSHOTS = ("phoneScreenshots", "sevenInchScreenshots", "tenInchScreenshots", "wearScreenshots")
IMAGES = ("icon", "featureGraphic", *SCREENSHOTS)


def clean(text):
    return "\n".join(line.rstrip() for line in text.strip().splitlines())


def read(path):
    return clean(path.read_text(encoding="utf-8"))


def images(folder, kind):
    """Las imágenes de un tipo, en el orden en que se ven en la ficha."""
    if kind in SCREENSHOTS:
        return sorted((folder / "images" / kind).glob("*.png"), key=lambda p: (len(p.stem), p.stem))
    return list((folder / "images").glob(f"{kind}.png"))


def valid_image(kind, path):
    """Lo que pide Play de cada imagen: https://support.google.com/googleplay/android-developer/answer/9866151"""
    width, height, _, color = struct.unpack(">IIBB", path.read_bytes()[16:26])
    alpha = color in (4, 6)
    if kind == "icon":
        return (width, height) == (512, 512) and path.stat().st_size <= 1024 * 1024
    if kind == "featureGraphic":
        return (width, height) == (1024, 500) and not alpha
    if kind == "wearScreenshots":
        return width == height >= 384 and not alpha
    short, long = sorted((width, height))
    return short >= 320 and long <= min(3840, 2 * short) and not alpha


def verify():
    problems = []
    for folder in LANGUAGES:
        # play_upload.py corta las novedades a 500 caracteres: mejor enterarse antes
        for name, limit in (*TEXTS.values(), ("changelogs/default.txt", 500)):
            length = len(read(folder / name))
            if not 0 < length <= limit:
                problems.append((folder / name, f"tiene {length} caracteres y Play admite de 1 a {limit}"))
        for kind in IMAGES:
            files = images(folder, kind)
            problems += [(p, "no cumple las medidas o el formato que pide Play") for p in files if not valid_image(kind, p)]
            if len(files) > 8:
                problems.append((files[8], "Play admite 8 capturas como mucho"))
    for path, problem in problems:
        print(f"::error file={path}::{path}: {problem}")
    if problems:
        sys.exit(1)
    print("La ficha cumple lo que pide Google Play")


def sync(publish):
    import play_upload as play

    def check(response):
        if response.status_code == 403:
            print("::error::La cuenta de servicio no puede cambiar la ficha: dale en Play Console el permiso "
                  "«Gestionar la presencia en Play Store» (PLAY_STORE.md, apartado 8)")
        return play.check(response)

    session = play.play_session()
    edit = f"edits/{check(session.post(f'{play.API}/edits'))['id']}"
    listings = {it["language"]: it for it in check(session.get(f"{play.API}/{edit}/listings")).get("listings", [])}
    changes = 0

    for folder in LANGUAGES:
        lang = folder.name
        current = listings.pop(lang, {})
        wanted = {field: read(folder / name) for field, (name, _) in TEXTS.items()}
        different = [field for field in TEXTS if clean(current.get(field, "")) != wanted[field]]
        for field in different:
            print(f"{lang} · {field}: cambia")
            lines = unified_diff(clean(current.get(field, "")).splitlines(), wanted[field].splitlines(), n=0, lineterm="")
            print("\n".join(f"    {line}" for line in list(lines)[2:] if not line.startswith("@@")))
        if different:
            # Con lo que ya había, para no perder lo que no está en la carpeta (el vídeo)
            check(session.put(f"{play.API}/{edit}/listings/{lang}", json={**current, "language": lang, **wanted}))
        changes += len(different)

        for kind in IMAGES:
            place = f"{edit}/listings/{lang}/{kind}"

            def published():
                return [it["sha256"] for it in check(session.get(f"{play.API}/{place}")).get("images", [])]

            files, before = images(folder, kind), published()
            hashes = [hashlib.sha256(p.read_bytes()).hexdigest() for p in files]
            if not files:
                if before:
                    print(f"{lang} · {kind}: hay {len(before)} en Play que no están en la carpeta; no se tocan")
                continue
            if before == hashes:
                continue
            print(f"{lang} · {kind}: cambia ({len(before)} en Play, {len(files)} en la carpeta, {len(set(before) & set(hashes))} iguales)")
            # Al insistir tras un error de Play una captura puede quedar repetida: si no cuadran, se empieza de nuevo
            for _ in range(3):
                check(session.delete(f"{play.API}/{place}"))
                for path in files:
                    check(session.post(
                        f"{play.UPLOAD}/{place}", params={"uploadType": "media"}, data=path.read_bytes(),
                        headers={"Content-Type": "image/png"}, timeout=120,
                    ))
                if published() == hashes:
                    break
            else:
                sys.exit(f"{lang} · {kind}: lo que ha guardado Play no es lo que se ha subido")
            changes += 1

    for lang in listings:
        print(f"{lang}: está en Play y no en la carpeta; no se toca")
    if changes and publish:
        check(session.post(f"{play.API}/{edit}:commit"))
        print("Ficha enviada a Google Play")
        return
    if changes:
        check(session.post(f"{play.API}/{edit}:validate"))
    session.delete(f"{play.API}/{edit}")
    print("Ensayo correcto: Play da por buenos los cambios y no se ha publicado nada" if changes else "La ficha ya estaba al día")


if __name__ == "__main__":
    mode = sys.argv[1] if len(sys.argv) == 2 else ""
    if mode not in ("comprobar", "ensayar", "publicar"):
        sys.exit(__doc__)
    verify()
    if mode != "comprobar":
        sync(publish=mode == "publicar")
