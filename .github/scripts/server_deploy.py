#!/usr/bin/env python3
"""Publica el servidor de los perfiles compartidos (carpeta server) en Cloudflare y comprueba que funciona.

    server_deploy.py NOMBRE          «midinero» en main; «midinero-pruebas» en las demás ramas
    server_deploy.py comprobar URL   solo la comprobación, contra un servidor ya en marcha

Necesita CLOUDFLARE_API_TOKEN (plantilla «Edit Cloudflare Workers»). Con FIREBASE_SERVICE_ACCOUNT_JSON, el servidor avisa además
a los otros móviles (hacen falta los paquetes google-auth y requests para comprobarla). En una cuenta sin estrenar reserva la dirección <algo>.workers.dev, que es pública: no lleva nada personal.
"""
import base64
import json
import os
import secrets
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request

API = os.environ.get("CLOUDFLARE_API", "https://api.cloudflare.com/client/v4")
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
SERVER = os.path.join(ROOT, "server")
NO_SUBDOMAIN = 10007


class Refused(Exception):
    def __init__(self, status, errors):
        super().__init__(f"{status}: " + "; ".join(f"{e.get('code')} {e.get('message')}" for e in errors))
        self.codes = {e.get("code") for e in errors}


def cloudflare(method, path, body=None):
    request = urllib.request.Request(API + path, method=method, data=None if body is None else json.dumps(body).encode(), headers={
        "Authorization": "Bearer " + os.environ["CLOUDFLARE_API_TOKEN"], "Content-Type": "application/json", "User-Agent": "deploy",
    })
    try:
        with urllib.request.urlopen(request, timeout=30) as r:
            return json.load(r)["result"]
    except urllib.error.HTTPError as e:
        raise Refused(e.code, json.loads(e.read() or b"{}").get("errors") or []) from None


def account():
    accounts = cloudflare("GET", "/accounts")
    if len(accounts) != 1:
        sys.exit(f"::error::La clave de Cloudflare da acceso a {len(accounts)} cuentas y tiene que ser a una: crea otra solo para la de MiDinero")
    return accounts[0]["id"]


def subdomain(account_id):
    """La dirección de la cuenta; si no tiene, la reserva."""
    try:
        return cloudflare("GET", f"/accounts/{account_id}/workers/subdomain")["subdomain"]
    except Refused as e:
        if NO_SUBDOMAIN not in e.codes:
            raise
    for name in ("midinero-app", "midinero-" + secrets.token_hex(3)):
        try:
            return cloudflare("PUT", f"/accounts/{account_id}/workers/subdomain", {"subdomain": name})["subdomain"]
        except Refused as e:
            print(f"«{name}» no está libre ({e})")
    sys.exit("::error::No se ha podido reservar la dirección workers.dev: elígela en Cloudflare → Workers")


def firebase_account():
    """La cuenta de servicio de Firebase, ya comprobada, o None si no está."""
    text = os.environ.get("FIREBASE_SERVICE_ACCOUNT_JSON", "").strip()
    if not text:
        return None
    try:
        account = json.loads(text)
        project, _ = account["project_id"], account["private_key"]
    except (ValueError, KeyError, TypeError):
        sys.exit("::error::FIREBASE_SERVICE_ACCOUNT_JSON no es la clave completa: hay que pegar el contenido entero del archivo que "
                 "descarga Firebase en Cuentas de servicio → Generar nueva clave privada")
    with open(os.path.join(ROOT, "app", "google-services.json"), encoding="utf-8") as f:
        expected = json.load(f)["project_info"]["project_id"]
    if project != expected:
        sys.exit(f"::error::La clave de Firebase es del proyecto {project}, pero la app usa {expected}")
    check_firebase(account)
    return account


def check_firebase(account):
    """Pregunta a Google si con esta cuenta se podría enviar un aviso. No envía ninguno (validate_only)."""
    from google.auth.exceptions import GoogleAuthError
    from google.auth.transport.requests import AuthorizedSession
    from google.oauth2 import service_account

    try:
        credentials = service_account.Credentials.from_service_account_info(account, scopes=["https://www.googleapis.com/auth/firebase.messaging"])
        r = AuthorizedSession(credentials).post(
            f"https://fcm.googleapis.com/v1/projects/{account['project_id']}/messages:send",
            json={"validate_only": True, "message": {"topic": "prueba", "data": {"do": "sync"}}}, timeout=30,
        )
    except (GoogleAuthError, ValueError) as e:
        sys.exit(f"::error::Google no acepta la clave de Firebase ({type(e).__name__}): genera otra y vuelve a guardarla")
    if r.status_code != 200:
        sys.exit(f"::error::Firebase no deja enviar avisos con esta clave: {r.status_code} {r.json().get('error', {}).get('message', '')}")
    print("Firebase: la clave vale para enviar avisos")


def deploy(name):
    firebase = firebase_account()
    account_id = account()
    url = f"https://{name}.{subdomain(account_id)}.workers.dev"
    command = ["npx", "wrangler", "deploy", "--name", name]
    env = dict(os.environ, CLOUDFLARE_ACCOUNT_ID=account_id)
    env.pop("FIREBASE_SERVICE_ACCOUNT_JSON", None)
    with tempfile.TemporaryDirectory() as folder:
        if firebase:
            file = os.path.join(folder, "secretos.json")
            with open(os.open(file, os.O_WRONLY | os.O_CREAT, 0o600), "w") as f:
                json.dump({"FIREBASE_SERVICE_ACCOUNT": json.dumps(firebase)}, f)
            command += ["--secrets-file", file]
        subprocess.run(command, cwd=SERVER, env=env, check=True)
    check(url)
    print(f"::notice::Servidor publicado en {url}" + ("" if firebase else " (sin avisos de Firebase)"))


def check(url, wait=300):
    """Dos móviles inventados comparten un grupo: uno deja un paquete y el otro lo recoge. Al salir no queda nada."""
    group, secret = (base64.urlsafe_b64encode(secrets.token_bytes(n)).decode().rstrip("=") for n in (16, 32))
    packet = secrets.token_bytes(500)

    def call(method, what, device, body=None):
        request = urllib.request.Request(f"{url}/v1/groups/{group}/{what}", method=method, data=body, headers={
            "Authorization": f"Bearer {secret}", "X-Device": device, "User-Agent": "deploy", "Content-Type": "application/octet-stream",
        })
        with urllib.request.urlopen(request, timeout=20) as r:
            return r.read()

    # Una dirección recién estrenada tarda un poco en responder
    end = time.time() + wait
    while True:
        try:
            call("PUT", "device", "prueba-uno", b'{"create": true, "push": null}')
            break
        except (urllib.error.URLError, TimeoutError) as e:
            detail = f"{e} {e.read()[:300]}" if isinstance(e, urllib.error.HTTPError) else str(e)
            if time.time() > end:
                sys.exit(f"::error::El servidor no responde bien en {url}: {detail}")
            print("Aún no responde:", detail)
            time.sleep(10)
    call("PUT", "device", "prueba-dos", b'{"create": false, "push": null}')
    call("POST", "packets", "prueba-uno", packet)
    got = call("GET", "packets?after=0", "prueba-dos")
    if got[8:] != packet:
        sys.exit("::error::El paquete no ha llegado como salió")
    for device in ("prueba-uno", "prueba-dos"):
        call("DELETE", "device", device)
    try:
        call("GET", "packets?after=0", "prueba-dos")
        sys.exit("::error::Al salir los dos, el grupo tendría que haberse borrado")
    except urllib.error.HTTPError as e:
        if e.code != 404:
            raise
    print("El servidor funciona: entrar, dejar, recoger y borrar")


if __name__ == "__main__":
    if sys.argv[1] == "comprobar":
        check(sys.argv[2], wait=0)
    else:
        try:
            deploy(sys.argv[1])
        except Refused as e:
            sys.exit(f"::error::Cloudflare no acepta la clave o la petición: {e}")
