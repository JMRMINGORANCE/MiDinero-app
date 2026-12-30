/**
 * Avisos a los móviles con Firebase Cloud Messaging. El aviso no lleva datos: solo dice que hay algo que recoger.
 * Sin el secreto FIREBASE_SERVICE_ACCOUNT no se envía ninguno y cada móvil pregunta de vez en cuando.
 */
const SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

/** El permiso de Google dura una hora: se reutiliza mientras este proceso siga vivo. */
let cached = { token: null, until: 0 };

/** Avisa a [tokens] y devuelve los que ya no existen. */
export async function sendPush(env, tokens) {
  if (!env.FIREBASE_SERVICE_ACCOUNT) return [];
  const account = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT);
  const access = await accessToken(account);
  const results = await Promise.all(tokens.map((token) => send(account.project_id, access, token)));
  return tokens.filter((_, i) => results[i] === "gone");
}

async function send(project, access, token) {
  const response = await fetch(`https://fcm.googleapis.com/v1/projects/${project}/messages:send`, {
    method: "POST",
    headers: { Authorization: `Bearer ${access}`, "Content-Type": "application/json" },
    body: JSON.stringify({ message: { token, data: { do: "sync" }, android: { priority: "HIGH", ttl: "86400s", collapse_key: "sync" } } }),
  });
  if (response.ok) return "sent";
  if (response.status === 401) cached = { token: null, until: 0 };
  const { error } = await response.json().catch(() => ({}));
  return error?.details?.some((d) => d.errorCode === "UNREGISTERED") ? "gone" : "failed";
}

async function accessToken(account) {
  const now = Math.floor(Date.now() / 1000);
  if (cached.token && cached.until > now + 60) return cached.token;
  const claims = { iss: account.client_email, scope: SCOPE, aud: "https://oauth2.googleapis.com/token", iat: now, exp: now + 3600 };
  const response = await fetch(claims.aud, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion: await sign(claims, account.private_key) }),
  });
  if (!response.ok) throw new Error(`Google no da permiso para avisar: ${response.status}`);
  const body = await response.json();
  cached = { token: body.access_token, until: now + body.expires_in };
  return cached.token;
}

/** Las credenciales firmadas (JWT, RS256) con la clave de la cuenta de servicio. */
async function sign(claims, pem) {
  const der = Uint8Array.from(atob(pem.replace(/-----[^-]+-----|\s/g, "")), (c) => c.charCodeAt(0));
  const key = await crypto.subtle.importKey("pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const text = [{ alg: "RS256", typ: "JWT" }, claims].map((part) => base64url(new TextEncoder().encode(JSON.stringify(part)))).join(".");
  const signature = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(text));
  return `${text}.${base64url(new Uint8Array(signature))}`;
}

const base64url = (bytes) => btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
