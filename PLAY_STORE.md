# Publicar MiDinero en Google Play

Cada compilación de `main` publica en Releases los APK (para instalar a mano) y, si están los secretos de la clave
de subida, los **.aab** del móvil y del reloj (para subir a Play Console). Sin esos secretos `bundleRelease` falla a
propósito y el CI no genera los .aab: así nunca se sube a Play un paquete firmado con la clave de desarrollo.
Con la cuenta de servicio (apartado 8), además sube la versión a Play y pone al día la ficha de la tienda (apartado 3).

## 1. Clave de subida propia (obligatorio)

La clave `app/midinero.keystore` es de desarrollo y su contraseña es pública: **no la uses en Play**.

1. Crea una clave: `keytool -genkeypair -v -keystore upload.jks -alias midinero -keyalg RSA -keysize 4096 -validity 10000`
2. Guárdala en los secretos del repositorio (Settings → Secrets and variables → Actions):
   `MIDINERO_KEYSTORE_BASE64` (`base64 -w0 upload.jks`), `MIDINERO_KEYSTORE_PASSWORD`, `MIDINERO_KEY_ALIAS`, `MIDINERO_KEY_PASSWORD`.
3. En Play Console deja activada la **firma de apps de Google Play** y sube el .aab firmado con esa clave.

La versión de Play se firma con la clave de Google, así que no se instala encima del APK de Releases:
antes de pasar a la de Play, haz una copia en *Ajustes → Copia de seguridad* y restáurala después.

## 2. App del reloj (Wear OS)

La app del reloj ya no va dentro de la del móvil (Play no permite instalar APK por fuera de la tienda). Se publica en
la misma ficha:

1. Play Console → *Configuración avanzada → Factores de forma* → añade **Wear OS**.
2. Sube `MiDinero-Reloj-4.9.x.aab` en el canal de Wear OS (o en el mismo canal, según lo que pida Play Console).
   Su `versionCode` empieza en 100000 para no chocar con el del móvil: Play exige números distintos en cada bundle.
3. Las capturas del reloj (`images/wearScreenshots`) se suben con el resto de la ficha (apartado 3). Revisa los requisitos
   de calidad de Wear OS.

## 3. Ficha de la tienda

Textos, novedades, icono (512×512), gráfico destacado (1024×500) y capturas del móvil (1080×1920) y del reloj (450×450),
en español e inglés, en `fastlane/metadata/android/`. **Esa carpeta manda**: en cada fusión a `main`, después de subir la
app, el trabajo «Ficha de Google Play» del CI (`.github/scripts/play_listing.py`) deja la ficha de Play igual que la carpeta.

- Cambia los textos y las imágenes en la carpeta, **no en Play Console**: lo que se cambie allí se pierde en la siguiente fusión.
- Lo que está en Play y no en la carpeta (vídeo, otros idiomas, capturas de tablet) no se toca.
- Si una fusión solo cambia la ficha, la documentación, las herramientas o los tests, no se publica otra versión de la app.
  Para publicarla de todos modos: *Actions → Compilar APK → Run workflow* en `main`.
- Para ver antes qué cambiaría, sube la rama con `[ensayar ficha]` en el mensaje del commit: los cambios se hacen en una edición
  de prueba, Play la valida y se descarta. No lo hagas mientras `main` publica: Play solo admite una edición abierta.
- Si falla, la app ya se ha publicado. Corrige lo que diga el registro y usa *Re-run failed jobs*, que repite solo la ficha.

Si cambia el diseño, las imágenes se rehacen con las pantallas de verdad y los datos de ejemplo:

```
SCREENSHOTS=1 ./gradlew :app:testDebugUnitTest --tests '*StoreScreenshotTest' :wear:testDebugUnitTest --tests '*WatchScreenshotTest'
python3 tools/brand/brand.py
```

## 4. Política de privacidad

Play exige una URL pública y este repositorio es privado, así que `PRIVACY.md` se publica en el repositorio público
[midinero-legal](https://github.com/JMRMINGORANCE/midinero-legal) con GitHub Pages:

**https://jmrmingorance.github.io/midinero-legal/**

Esa es la URL de Play Console y la de `PRIVACY_URL` (`app/src/main/java/com/midinero/control/ui/screens/SettingsScreen.kt`),
que la app abre desde *Ajustes → Privacidad*. Si cambias `PRIVACY.md`, copia el cambio en `index.md` de midinero-legal.

## 5. Seguridad de los datos (Data safety)

Las respuestas están en `fastlane/data_safety.csv`, con el formato con el que Play Console exporta e importa el formulario (solo
se rellena la columna *Response value*). **Ese archivo manda**: cuando cambia en `main`, el trabajo «Seguridad de los datos» del
CI (`.github/scripts/play_data_safety.py`) lo envía a Play y sustituye al formulario entero, así que no lo cambies en Play Console.

- Si la app empieza a enviar algo nuevo o se añade una librería que lo haga, cambia el archivo en la misma fusión.
- Para enviarlo antes, sube la rama con `[enviar formulario]` en el mensaje del commit. No hay ensayo: se envía de verdad.
- Si Play rechaza una pregunta, seguramente han cambiado: en Play Console (*Contenido de la aplicación → Seguridad de los
  datos → Exportar a CSV*) está la plantilla al día. El mismo archivo se puede importar ahí a mano.

Lo que se declara, desde la 5.2 (la primera que usa Internet, para los perfiles compartidos):

- ¿Recoge o comparte datos? **Sí**, uno: *IDs de dispositivo o de otro tipo* → **recogido**, no compartido, no efímero,
  **opcional** (solo si se comparte un perfil), para **Funcionalidades de la aplicación**. Es el que da Firebase para recibir los avisos.
- Los movimientos de un perfil compartido van cifrados de extremo a extremo: el formulario dice expresamente que
  [no hay que declararlos](https://support.google.com/googleplay/android-developer/answer/10787469).
- Cifrado en tránsito: **sí**. Cuentas de usuario: **no tiene**, así que no hace falta el enlace para borrar la cuenta.
- ¿Se puede pedir que se borren los datos? **Sí**: «Dejar de compartir» borra el móvil del servidor; lo demás se borra desde
  la app o desinstalándola. El enlace que pide Play es el apartado *Borrar tus datos* de la política de privacidad.
- Los datos que solo se procesan en el móvil no cuentan como «recogidos», pero la app sí trata **información financiera**
  (compras, importes) y lee notificaciones: dilo así en la declaración de acceso a notificaciones y en la política.
- La copia de seguridad de Android (Google) incluye la base de datos: está explicado en la política de privacidad.

## 6. Declaraciones de permisos y contenido

- **Acceso a notificaciones** (`NotificationListenerService`): se usa solo para leer los pagos de las apps que el usuario elige.
  La app muestra un aviso destacado antes de pedirlo (paso 1 de la bienvenida). Explícalo igual en el formulario si Play lo pide,
  y graba un vídeo corto: bienvenida → «Aceptar y dar acceso» → pago detectado.
- Anuncios: **no**. Público objetivo: mayores de 18. Categoría: **Finanzas**.
- Cuestionario de apps financieras: es una app de **presupuesto y control de gastos personal**; no ofrece préstamos, inversión, pagos ni banca.
- Clasificación de contenido: rellena el cuestionario IARC (sin contenido sensible).

## 7. Pruebas

Las cuentas personales nuevas deben hacer una **prueba cerrada con 12 testers durante 14 días** antes de pasar a producción.
MiDinero ya la superó y tiene acceso a producción (noviembre de 2026): la app está publicada para todo el mundo en Play Store.

## 8. Subida automática a Play

Con una cuenta de servicio, cada compilación de `main` sube sola los dos .aab a Play (paso «Subir a Google Play» de
`build.yml`, script `.github/scripts/play_upload.py`): el del móvil al canal de **producción** (`production`) y el del reloj al de producción de Wear OS
(`wear:production`), publicados para todos los usuarios (tras la revisión de Google, si la hay) y con las notas de `fastlane/metadata/android/*/changelogs/default.txt`.
Después pone al día la ficha (apartado 3). Sin el secreto no se ejecuta nada de esto y hay que hacerlo a mano como antes.

Se configura una sola vez:

1. [Google Cloud Console](https://console.cloud.google.com/) → crea un proyecto (p. ej. «MiDinero») →
   *APIs y servicios → Biblioteca* → activa **Google Play Android Developer API**.
2. *IAM y administración → Cuentas de servicio → Crear cuenta de servicio* (p. ej. `github-play`), sin roles.
   Ábrela → *Claves → Añadir clave → JSON*: se descarga un archivo .json.
3. Play Console → *Usuarios y permisos → Invitar a usuarios* → el correo de la cuenta de servicio
   (`github-play@….iam.gserviceaccount.com`) → *Permisos de la aplicación* → MiDinero → marca
   **Lanzar a producción**, **Publicar en canales de prueba**, **Gestionar la presencia en Play Store**, que es el de la
   ficha, y **Gestionar declaraciones de políticas**, que es el del formulario del apartado 5 (y «Ver información de la
   aplicación») → Invitar.
4. GitHub → *Settings → Secrets and variables → Actions → New repository secret* → nombre `PLAY_SERVICE_ACCOUNT_JSON`,
   valor: el contenido completo del .json. Después borra el .json de tu equipo.

Para volver a subir a la prueba cerrada en vez de a producción, pon en *Variables* del repositorio `PLAY_TRACK=alpha`
y `PLAY_WEAR_TRACK=wear:Reloj - prueba cerrada` (o el canal que quieras); sin variables se usa producción.
Si un nombre no existe, el paso falla y muestra la lista de canales que hay.
