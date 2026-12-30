import { runInDurableObject } from "cloudflare:test";
import { env, exports } from "cloudflare:workers";
import { afterEach, beforeAll, expect, it, vi } from "vitest";
import { groupOf } from "../src/index.js";
import { sendPush } from "../src/push.js";

let account, publicKey;
const real = globalThis.fetch;
const pem = (buffer) => `-----BEGIN PRIVATE KEY-----\n${btoa(String.fromCharCode(...new Uint8Array(buffer))).match(/.{1,64}/g).join("\n")}\n-----END PRIVATE KEY-----\n`;
const unb64 = (s) => Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0));

beforeAll(async () => {
  const pair = await crypto.subtle.generateKey({ name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" }, true, ["sign", "verify"]);
  publicKey = pair.publicKey;
  account = JSON.stringify({ project_id: "midinero", client_email: "avisos@midinero.iam", private_key: pem(await crypto.subtle.exportKey("pkcs8", pair.privateKey)) });
});
afterEach(() => { globalThis.fetch = real; });

/** Google de mentira: anota lo que se le pide; los móviles de [gone] ya no existen. */
function google(gone = []) {
  const calls = { auth: [], sent: [] };
  globalThis.fetch = vi.fn(async (url, init) => {
    if (String(url).startsWith("https://oauth2.googleapis.com")) {
      calls.auth.push(init.body.get("assertion"));
      return Response.json({ access_token: "permiso", expires_in: 3599 });
    }
    const { message } = JSON.parse(init.body);
    calls.sent.push({ url: String(url), auth: init.headers.Authorization, message });
    return gone.includes(message.token)
      ? Response.json({ error: { code: 404, details: [{ errorCode: "UNREGISTERED" }] } }, { status: 404 })
      : Response.json({ name: "ok" });
  });
  return calls;
}

it("sin la cuenta de Firebase no avisa a nadie", async () => {
  const calls = google();
  expect(await sendPush({}, ["uno"])).toEqual([]);
  expect(calls.sent).toEqual([]);
});

it("firma bien, avisa sin decir de qué y reutiliza el permiso", async () => {
  const calls = google(["viejo"]);
  expect(await sendPush({ FIREBASE_SERVICE_ACCOUNT: account }, ["nuevo", "viejo"])).toEqual(["viejo"]);
  await sendPush({ FIREBASE_SERVICE_ACCOUNT: account }, ["nuevo"]);
  expect(calls.auth).toHaveLength(1);
  const [head, claims, signature] = calls.auth[0].split(".");
  expect(await crypto.subtle.verify("RSASSA-PKCS1-v1_5", publicKey, unb64(signature), new TextEncoder().encode(`${head}.${claims}`))).toBe(true);
  expect(JSON.parse(new TextDecoder().decode(unb64(claims)))).toMatchObject({ iss: "avisos@midinero.iam", scope: "https://www.googleapis.com/auth/firebase.messaging" });
  expect(calls.sent[0]).toEqual({
    url: "https://fcm.googleapis.com/v1/projects/midinero/messages:send",
    auth: "Bearer permiso",
    message: { token: "nuevo", data: { do: "sync" }, android: { priority: "HIGH", ttl: "86400s", collapse_key: "sync" } },
  });
});

it("al dejar un paquete avisa a los otros móviles y olvida los que ya no existen", async () => {
  const calls = google(["token-luis"]);
  const id = "avisos".padEnd(22, "0");
  const headers = (device) => ({ Authorization: `Bearer ${"s".repeat(43)}`, "X-Device": device });
  const join = (device, push) => exports.default.fetch(`https://x/v1/groups/${id}/device`, { method: "PUT", headers: headers(device), body: JSON.stringify({ create: true, push }) });
  await join("movil-ana", "token-ana");
  await join("movil-luis", "token-luis");
  await join("movil-eva", "token-eva");
  // Los móviles saben si se les va a avisar o tienen que preguntar
  const alerts = async () => (await exports.default.fetch(`https://x/v1/groups/${id}/packets?after=0`, { headers: headers("movil-eva") })).headers.get("X-Push");
  expect(await alerts()).toBe("0");
  env.FIREBASE_SERVICE_ACCOUNT = account;
  try {
    expect(await alerts()).toBe("1");
    const r = await exports.default.fetch(`https://x/v1/groups/${id}/packets`, { method: "POST", headers: headers("movil-ana"), body: "x" });
    // El que lo deja no recibe a quién se avisa
    expect(await r.json()).toEqual({ seq: 1 });
    await vi.waitFor(async () => {
      const left = await runInDurableObject(groupOf(env, id), (o) => o.sql.exec("SELECT push FROM devices WHERE push IS NOT NULL ORDER BY push").toArray());
      expect(left.map((d) => d.push)).toEqual(["token-ana", "token-eva"]);
    });
    expect(calls.sent.map((c) => c.message.token).sort()).toEqual(["token-eva", "token-luis"]);
  } finally {
    delete env.FIREBASE_SERVICE_ACCOUNT;
  }
});
