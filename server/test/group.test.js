import { runDurableObjectAlarm, runInDurableObject } from "cloudflare:test";
import { env, exports } from "cloudflare:workers";
import { beforeEach, describe, expect, it } from "vitest";
import { LIMITS } from "../src/group.js";
import { groupOf } from "../src/index.js";

const DAY = 86_400_000;
const SECRET = "s".repeat(43);
let id;
let n = 0;
beforeEach(() => { id = `grupo${String(++n).padStart(17, "0")}`; });

const call = (method, what, device, { secret = SECRET, body } = {}) =>
  exports.default.fetch(`https://x/v1/groups/${id}/${what}`, { method, body, headers: { Authorization: `Bearer ${secret}`, "X-Device": device } });
const join = (device, { create = false, push = null, secret } = {}) => call("PUT", "device", device, { secret, body: JSON.stringify({ create, push }) });
const post = (device, text) => call("POST", "packets", device, { body: new TextEncoder().encode(text) });

/** Lee como lo hace la app: devuelve los textos y por dónde seguir. */
async function read(device, after = 0) {
  const r = await call("GET", `packets?after=${after}`, device);
  if (r.status !== 200) return { status: r.status };
  const bytes = await r.arrayBuffer();
  const view = new DataView(bytes);
  const texts = [];
  for (let at = 0; at < bytes.byteLength; at += 8 + view.getInt32(at + 4)) texts.push(new TextDecoder().decode(bytes.slice(at + 8, at + 8 + view.getInt32(at + 4))));
  return { texts, last: Number(r.headers.get("X-Last")), more: r.headers.get("X-More") === "1", gap: r.headers.get("X-Gap") === "1" };
}

const stub = () => groupOf(env, id);
const sql = (text, ...args) => runInDurableObject(stub(), (g) => g.sql.exec(text, ...args).toArray());

async function couple() {
  expect((await join("movil-ana", { create: true })).status).toBe(200);
  expect((await join("movil-luis")).status).toBe(200);
}

it("los datos se guardan en la Unión Europea", () => {
  const asked = [];
  const eu = { idFromName: (name) => `eu:${name}`, get: (x) => x };
  expect(groupOf({ GROUPS: { jurisdiction: (j) => { asked.push(j); return eu; } } }, "grupo")).toBe("eu:grupo");
  expect(asked).toEqual(["eu"]);
});

describe("entrar", () => {
  it("un grupo solo existe si alguien lo crea", async () => {
    expect((await join("movil-ana")).status).toBe(404);
    expect((await read("movil-ana")).status).toBe(404);
    expect(await sql("SELECT name FROM sqlite_master")).toEqual([]);
    expect((await join("movil-ana", { create: true })).status).toBe(200);
    expect(await (await join("movil-luis")).json()).toEqual({ last: 0, devices: 2 });
  });

  it("sin el secreto del grupo no se entra ni se lee", async () => {
    await couple();
    const other = "z".repeat(43);
    expect((await join("movil-otro", { secret: other })).status).toBe(403);
    expect((await call("GET", "packets?after=0", "movil-ana", { secret: other })).status).toBe(403);
    expect((await call("POST", "packets", "movil-ana", { secret: other, body: "x" })).status).toBe(403);
    expect((await call("DELETE", "device", "movil-ana", { secret: other })).status).toBe(403);
    // El secreto no se guarda, solo su resumen
    expect((await sql("SELECT auth FROM info"))[0].auth).not.toContain(SECRET);
  });

  it("rechaza lo que no tiene la forma esperada", async () => {
    const f = (path, init) => exports.default.fetch(`https://x${path}`, init).then((r) => r.status);
    expect(await f("/")).toBe(404);
    expect(await f("/v1/groups/corto/packets")).toBe(404);
    expect(await f(`/v1/groups/${id}/packets?after=0`)).toBe(401);
    expect((await call("GET", "packets?after=-1", "movil-ana")).status).toBe(400);
    expect((await call("PATCH", "packets", "movil-ana")).status).toBe(405);
    expect((await call("PUT", "device", "movil-ana", { body: "no es json" })).status).toBe(400);
  });

  it("caben los móviles justos", async () => {
    for (let i = 0; i < LIMITS.devices; i++) expect((await join(`movil-00${i}`, { create: true })).status).toBe(200);
    expect((await join("movil-uno-mas")).status).toBe(409);
    expect((await join("movil-000")).status).toBe(200);
  });

  it("un móvil perdido hace meses deja su sitio a otro", async () => {
    await join("movil-000", { create: true });
    for (let i = 1; i < LIMITS.devices; i++) await join(`movil-00${i}`);
    expect((await join("movil-nuevo")).status).toBe(409);
    await sql("UPDATE devices SET seen = seen - ? WHERE id = 'movil-003'", 91 * DAY);
    expect((await join("movil-nuevo")).status).toBe(200);
    // Si el perdido aparece, se le dice que ya no está, y vuelve a entrar si hay sitio
    expect((await read("movil-003")).status).toBe(404);
    expect((await read("movil-001")).texts).toEqual([]);
  });
});

it("frena a quien hace demasiadas peticiones, y solo a él", async () => {
  await couple();
  const from = (ip, method, what, body) => exports.default.fetch(`https://x/v1/groups/${id}/${what}`, {
    method, body, headers: { Authorization: `Bearer ${SECRET}`, "X-Device": "movil-ana", "CF-Connecting-IP": ip },
  }).then((r) => r.status);
  const reads = [];
  for (let i = 0; i < 130; i++) reads.push(await from("203.0.113.7", "GET", "packets?after=0"));
  expect(reads.slice(0, 100)).toEqual(Array(100).fill(200));
  expect(reads.at(-1)).toBe(429);
  expect(await from("203.0.113.8", "GET", "packets?after=0")).toBe(200);
  const joins = [];
  for (let i = 0; i < 14; i++) joins.push(await from("203.0.113.9", "PUT", "device", '{"create": true}'));
  expect(joins[0]).toBe(200);
  expect(joins.at(-1)).toBe(429);
});

describe("paquetes", () => {
  it("cada móvil recibe los de los demás, en orden y sin los suyos", async () => {
    await couple();
    await post("movil-ana", "a1");
    await post("movil-luis", "l1");
    await post("movil-ana", "a2");
    expect(await read("movil-luis")).toEqual({ texts: ["a1", "a2"], last: 3, more: false, gap: false });
    expect(await read("movil-ana")).toEqual({ texts: ["l1"], last: 3, more: false, gap: false });
    expect((await read("movil-luis", 3)).texts).toEqual([]);
  });

  it("quien no ha entrado no puede dejar ni recoger", async () => {
    await couple();
    expect((await post("movil-otro", "x")).status).toBe(404);
    expect((await read("movil-otro")).status).toBe(404);
  });

  it("si no caben en una respuesta, se siguen pidiendo y no se pierde ninguno", async () => {
    await couple();
    const big = (c) => c.repeat(LIMITS.packetBytes);
    const sent = ["a", "b", "c", "d", "e", "f"];
    for (const c of sent) expect((await post("movil-ana", big(c))).status).toBe(201);
    const got = [];
    let after = 0, rounds = 0;
    for (;;) {
      const r = await read("movil-luis", after);
      got.push(...r.texts.map((t) => t[0]));
      after = r.last;
      rounds++;
      if (!r.more) break;
    }
    expect(got).toEqual(sent);
    expect(rounds).toBe(2);
  });

  it("pone límites", async () => {
    await couple();
    expect((await post("movil-ana", "x".repeat(LIMITS.packetBytes + 1))).status).toBe(413);
    expect((await post("movil-ana", "")).status).toBe(400);
    await sql("WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < ?) INSERT INTO packets (seq, device, at, data) SELECT i, 'movil-ana', ?, x'00' FROM n", LIMITS.packetsPerDay, Date.now());
    expect((await post("movil-ana", "x")).status).toBe(429);
    // Al día siguiente se puede otra vez
    await sql("UPDATE packets SET at = at - ?", DAY + 1000);
    expect((await post("movil-ana", "x")).status).toBe(201);
  });
});

describe("limpieza", () => {
  const age = (days) => sql("UPDATE packets SET at = at - ?", days * DAY);

  it("borra lo que ya tienen todos, pasados unos días, y sigue la numeración", async () => {
    await couple();
    await post("movil-ana", "a1");
    await post("movil-ana", "a2");
    await read("movil-luis", 2);
    await read("movil-ana", 2);
    expect(await sql("SELECT seq FROM packets")).toHaveLength(2);
    await age(8);
    await read("movil-ana", 2);
    expect(await sql("SELECT seq FROM packets")).toEqual([]);
    expect(await (await post("movil-ana", "a3")).json()).toEqual({ seq: 3 });
    // Quien ya los tenía sigue sin más; quien llega ahora sabe que le falta el principio
    expect(await read("movil-luis", 2)).toEqual({ texts: ["a3"], last: 3, more: false, gap: false });
    await join("movil-nuevo");
    expect(await read("movil-nuevo", 0)).toEqual({ texts: ["a3"], last: 3, more: false, gap: true });
  });

  it("espera a quien aún no los ha recogido, salvo que lleve meses sin aparecer", async () => {
    await couple();
    await post("movil-ana", "a1");
    await read("movil-ana", 1);
    await age(30);
    await read("movil-ana", 1);
    expect((await read("movil-luis")).texts).toEqual(["a1"]);

    await sql("UPDATE devices SET seen = seen - ? WHERE id = 'movil-luis'", 100 * DAY);
    await read("movil-ana", 1);
    expect(await sql("SELECT seq FROM packets")).toEqual([]);
    expect(await read("movil-luis")).toEqual({ texts: [], last: 1, more: false, gap: true });
  });

  it("al salir el último no queda nada", async () => {
    await couple();
    await post("movil-ana", "a1");
    expect((await call("DELETE", "device", "movil-ana")).status).toBe(200);
    expect((await read("movil-luis")).texts).toEqual(["a1"]);
    expect((await call("DELETE", "device", "movil-luis")).status).toBe(200);
    expect(await sql("SELECT name FROM sqlite_master WHERE name NOT LIKE '\\_cf%' ESCAPE '\\'")).toEqual([]);
    // Salir dos veces no es un error
    expect((await call("DELETE", "device", "movil-luis")).status).toBe(200);
  });

  it("cada semana borra lo que ya no hace falta, aunque nadie lo use", async () => {
    await couple();
    await post("movil-ana", "viejo");
    await post("movil-ana", "nuevo");
    await sql("UPDATE packets SET at = at - ? WHERE seq = 1", 91 * DAY);
    await runDurableObjectAlarm(stub());
    expect(await sql("SELECT seq FROM packets")).toEqual([{ seq: 2 }]);
    const next = await runInDurableObject(stub(), (g, s) => s.storage.getAlarm());
    expect(Math.round((next - Date.now()) / DAY)).toBe(7);
    // A quien no llegó a recogerlo se le dice que le falta algo
    expect(await read("movil-luis")).toMatchObject({ texts: ["nuevo"], gap: true });
  });

  it("un grupo abandonado se borra solo; uno en uso, no", async () => {
    await couple();
    await runDurableObjectAlarm(stub());
    expect(await sql("SELECT id FROM devices")).toHaveLength(2);
    await sql("UPDATE devices SET seen = seen - ?", 181 * DAY);
    await runDurableObjectAlarm(stub());
    expect((await read("movil-ana")).status).toBe(404);
  });
});
