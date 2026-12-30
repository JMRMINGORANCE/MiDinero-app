"""Envía a Google Play el formulario «Seguridad de los datos» con las respuestas de fastlane/data_safety.csv.

Variable: PLAY_SERVICE_ACCOUNT_JSON (clave de la cuenta de servicio, con permiso para gestionar las declaraciones de políticas).
El archivo tiene el formato con el que Play Console exporta e importa el formulario: una fila por cada respuesta posible, y solo
se rellena la columna «Response value». Lo que se envía sustituye al formulario entero; aquí no se puede consultar el que había.
"""
import csv
import sys
from pathlib import Path

import play_upload as play

FORM = Path("fastlane/data_safety.csv")


def main():
    form = FORM.read_text(encoding="utf-8")
    print("Se declara:")
    for _, _, value, _, label in list(csv.reader(form.splitlines(keepends=True)))[1:]:
        if value:
            print(f"  {' · '.join(label.splitlines())}: {value}")
    response = play.play_session().post(f"{play.API}/dataSafety", json={"safetyLabels": form}, timeout=60)
    if response.status_code == 403:
        print("::error::La cuenta de servicio no puede enviar el formulario: dale en Play Console el permiso "
              "«Gestionar declaraciones de políticas» (PLAY_STORE.md, apartado 8)")
    if not response.ok:
        sys.exit(f"Error de Google Play ({response.status_code}): {response.text}")
    print("Formulario enviado a Google Play")


if __name__ == "__main__":
    main()
