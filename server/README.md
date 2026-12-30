# Servidor de los perfiles compartidos

Un buzón: cada móvil deja en él paquetes cifrados para los demás móviles que comparten el mismo perfil, y recoge los suyos.
No sabe qué contienen ni de quién son. Es un [Worker de Cloudflare](https://developers.cloudflare.com/workers/) con un
objeto con su propia base de datos por cada perfil compartido, guardado en la Unión Europea, y cabe en el plan gratuito.

| Fichero | Contenido |
|---|---|
| `src/index.js` | Comprueba cada petición y la pasa al buzón de su grupo |
| `src/group.js` | El buzón: quién está, qué falta por recoger, límites y cuándo se borra cada cosa |
| `src/push.js` | Avisa a los otros móviles con Firebase Cloud Messaging, si está su cuenta de servicio |

La parte del móvil está en `app/src/main/java/com/midinero/control/share`: `ShareKey` (la clave y el cifrado), `SharedData`
(juntar los cambios de varios móviles), `ShareApi` (estas peticiones) y `ShareSync` (cuándo se hace cada cosa).

## Peticiones

Todas llevan `Authorization: Bearer <secreto del grupo>` y `X-Device: <id del móvil>`. El grupo y su secreto salen de la clave
del código QR, que no llega nunca al servidor.

| Petición | Para qué |
|---|---|
| `PUT /v1/groups/{grupo}/device` | Entrar (`{"create": true}` si es el primero) y decir dónde recibe los avisos |
| `DELETE /v1/groups/{grupo}/device` | Salir. Al salir el último se borra todo |
| `POST /v1/groups/{grupo}/packets` | Dejar un paquete para los demás |
| `GET /v1/groups/{grupo}/packets?after=N` | Recoger los de los demás a partir del N; también dice que los anteriores ya están guardados |

## Probarlo y publicarlo

```bash
npm ci
npm test        # en el mismo motor que usa Cloudflare
npm run dev     # en http://localhost:8787 (desde un emulador de Android, http://10.0.2.2:8787)
```

Lo publica GitHub Actions (trabajo «Servidor» de `build.yml`) con estos secretos del repositorio:

- `CLOUDFLARE_API_TOKEN`: clave de Cloudflare con la plantilla «Edit Cloudflare Workers». Sin ella no se publica nada.
- `FIREBASE_SERVICE_ACCOUNT_JSON` (opcional): cuenta de servicio de Firebase, para los avisos, del mismo proyecto que
  `app/google-services.json` (ese fichero no es secreto). Sin ella los móviles se ponen al día al abrir la app y cada 15 minutos.
