import { Group, LIMITS } from "./group.js";
import { sendPush } from "./push.js";

export { Group };

/**
 * Servidor de los perfiles compartidos de MiDinero: un buzón por grupo (una pareja) por el que sus móviles se pasan
 * los cambios. Llegan cifrados con una clave que solo tienen ellos, así que aquí no se puede leer nada.
 *
 *   PUT    /v1/groups/{grupo}/device           entrar en el grupo (o crearlo) y decir dónde recibir los avisos
 *   DELETE /v1/groups/{grupo}/device           salir; al salir el último se borra todo
 *   POST   /v1/groups/{grupo}/packets          dejar un paquete para los demás
 *   GET    /v1/groups/{grupo}/packets?after=N  recoger los que siguen al N (y dar por recibidos los anteriores)
 *
 * Cada petición lleva «Authorization: Bearer <secreto del grupo>» y «X-Device: <id del móvil>».
 */
export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    const [, id, what] = url.pathname.match(/^\/v1\/groups\/([\w-]{22})\/(device|packets)$/) ?? [];
    if (!id) return reply(404, { error: "not_found" });
    const secret = request.headers.get("Authorization")?.match(/^Bearer ([\w-]{43})$/)?.[1];
    const device = request.headers.get("X-Device")?.match(/^[\w-]{8,32}$/)?.[0];
    if (!secret || !device) return reply(401, { error: "unauthorized" });
    if (await tooMany(env, request)) return reply(429, { error: "slow_down" });

    const group = groupOf(env, id);
    const auth = await sha256(secret);

    switch (`${request.method} ${what}`) {
      case "PUT device": {
        const body = await request.json().catch(() => null);
        if (!body || typeof body !== "object") return reply(400, { error: "bad_request" });
        const push = typeof body.push === "string" && body.push.length <= 4096 ? body.push : null;
        return answer(await group.join(auth, device, push, body.create === true));
      }
      case "DELETE device":
        return answer(await group.leave(auth, device));
      case "POST packets": {
        if (Number(request.headers.get("Content-Length")) > LIMITS.packetBytes) return reply(413, { error: "too_big" });
        const data = await request.arrayBuffer();
        const { push, ...result } = await group.post(auth, device, data);
        if (push?.length) ctx.waitUntil(notify(env, group, push));
        return answer(result);
      }
      case "GET packets": {
        const after = Number(url.searchParams.get("after"));
        if (!Number.isSafeInteger(after) || after < 0) return reply(400, { error: "bad_request" });
        const { status, error, packets, last, more, gap } = await group.read(auth, device, after);
        if (error) return reply(status, { error });
        return new Response(frame(packets), {
          headers: {
            "Content-Type": "application/octet-stream", "X-Last": last, "X-More": more ? "1" : "0", "X-Gap": gap ? "1" : "0",
            // Si se avisa de lo nuevo; si no, cada móvil tiene que preguntar más a menudo
            "X-Push": env.FIREBASE_SERVICE_ACCOUNT ? "1" : "0",
          },
        });
      }
      default:
        return reply(405, { error: "method_not_allowed" });
    }
  },
};

/** Si esta conexión (su IP, que no se guarda) está haciendo demasiadas peticiones. Entrar en grupos se limita más. */
async function tooMany(env, request) {
  const ip = request.headers.get("CF-Connecting-IP");
  const limiter = request.method === "PUT" ? env.JOINS : env.REQUESTS;
  return Boolean(ip && limiter) && !(await limiter.limit({ key: ip })).success;
}

/** El buzón del grupo. Sus datos se guardan siempre dentro de la Unión Europea (en local, LOCAL=1, eso no existe). */
export function groupOf(env, id) {
  const groups = env.LOCAL === "1" ? env.GROUPS : env.GROUPS.jurisdiction("eu");
  return groups.get(groups.idFromName(id));
}

/** Avisa a los otros móviles de que hay algo nuevo (sin decir qué) y olvida los que ya no existen. */
async function notify(env, group, tokens) {
  const gone = await sendPush(env, tokens);
  if (gone.length) await group.forgetPush(gone);
}

/** Los paquetes seguidos: número (4 bytes), tamaño (4 bytes) y contenido de cada uno. */
function frame(packets) {
  const out = new Uint8Array(packets.reduce((n, p) => n + 8 + p.data.byteLength, 0));
  const view = new DataView(out.buffer);
  let at = 0;
  for (const p of packets) {
    view.setInt32(at, p.seq);
    view.setInt32(at + 4, p.data.byteLength);
    out.set(new Uint8Array(p.data), at + 8);
    at += 8 + p.data.byteLength;
  }
  return out;
}

const reply = (status, body) => Response.json(body, { status });
const answer = ({ status, ...body }) => reply(status, body);

async function sha256(text) {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}
