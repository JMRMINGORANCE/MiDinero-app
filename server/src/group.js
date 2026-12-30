import { DurableObject } from "cloudflare:workers";

const DAY = 86_400_000;

/** Lo que admite un grupo: de sobra para una pareja y poco para quien quiera abusar. */
export const LIMITS = {
  devices: 6,
  packetBytes: 128 * 1024,
  packetsPerDay: 2_000,
  /** Todo lo que espera a que lo recojan. */
  groupBytes: 8 * 1024 * 1024,
  /** Lo que se entrega de una vez; el resto, en la siguiente petición. */
  replyBytes: 512 * 1024,
};

/** Lo recogido por todos se conserva unos días, por si un móvil lo pierde antes de guardarlo. */
const KEEP = 7 * DAY;
/** Un móvil que no aparece en este tiempo ya no cuenta: si vuelve, pedirá los datos enteros a los demás. */
const ABSENT = 90 * DAY;
/** Un grupo que nadie usa se borra. */
const ABANDONED = 180 * DAY;
/** Cada cuánto se limpia un grupo aunque nadie lo use, para que esos plazos se cumplan siempre. */
const CLEANING = 7 * DAY;

/** El buzón de un grupo, con su propia base de datos. */
export class Group extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.sql = ctx.storage.sql;
  }

  /** Entra en el grupo o, si ya estaba, actualiza dónde recibe los avisos. Con [create], el primero lo crea. */
  async join(auth, device, push, create) {
    const now = Date.now();
    if (!this.exists()) {
      if (!create) return { status: 404, error: "no_group" };
      this.sql.exec(`
        CREATE TABLE info (auth TEXT NOT NULL, pruned INTEGER NOT NULL DEFAULT 0);
        CREATE TABLE devices (id TEXT PRIMARY KEY, push TEXT, acked INTEGER NOT NULL, seen INTEGER NOT NULL) WITHOUT ROWID;
        CREATE TABLE packets (seq INTEGER PRIMARY KEY, device TEXT NOT NULL, at INTEGER NOT NULL, data BLOB NOT NULL);
      `);
      this.sql.exec("INSERT INTO info (auth) VALUES (?)", auth);
      await this.ctx.storage.setAlarm(now + CLEANING);
    }
    if (this.info().auth !== auth) return { status: 403, error: "forbidden" };
    if (!this.device(device) && this.count() >= LIMITS.devices) {
      // Los móviles que se perdieron o se cambiaron sin salir del grupo no quitan el sitio a otros
      this.sql.exec("DELETE FROM devices WHERE seen < ?", now - ABSENT);
      if (this.count() >= LIMITS.devices) return { status: 409, error: "full" };
    }
    this.sql.exec(
      "INSERT INTO devices (id, push, acked, seen) VALUES (?, ?, 0, ?) ON CONFLICT (id) DO UPDATE SET push = excluded.push, seen = excluded.seen",
      device, push, now,
    );
    return { status: 200, last: this.last(), devices: this.count() };
  }

  /** Guarda un paquete para los demás. Devuelve también a quién hay que avisar. */
  async post(auth, device, data) {
    const denied = this.check(auth, device);
    if (denied) return denied;
    if (data.byteLength === 0) return { status: 400, error: "bad_request" };
    if (data.byteLength > LIMITS.packetBytes) return { status: 413, error: "too_big" };
    const now = Date.now();
    this.prune(now);
    const { bytes, today } = this.sql
      .exec("SELECT COALESCE(SUM(LENGTH(data)), 0) AS bytes, COALESCE(SUM(at > ?), 0) AS today FROM packets", now - DAY).one();
    if (today >= LIMITS.packetsPerDay || bytes + data.byteLength > LIMITS.groupBytes) return { status: 429, error: "too_much" };
    const seq = this.last() + 1;
    this.sql.exec("INSERT INTO packets (seq, device, at, data) VALUES (?, ?, ?, ?)", seq, device, now, data);
    this.seen(device, now);
    const push = this.sql.exec("SELECT push FROM devices WHERE id <> ? AND push IS NOT NULL", device).toArray().map((d) => d.push);
    return { status: 201, seq, push };
  }

  /**
   * Los paquetes de los demás después del [after]. Pedir a partir de uno es decir que los anteriores ya están guardados.
   * «gap» avisa de que ya se han borrado algunos que este móvil no llegó a recoger.
   */
  async read(auth, device, after) {
    const denied = this.check(auth, device);
    if (denied) return denied;
    const now = Date.now();
    const end = this.last();
    const acked = Math.min(after, end);
    if (acked > this.device(device).acked) this.sql.exec("UPDATE devices SET acked = ?, seen = ? WHERE id = ?", acked, now, device);
    else this.seen(device, now);
    this.prune(now);

    const packets = [];
    let bytes = 0;
    let last = end;
    let more = false;
    for (const row of this.sql.exec("SELECT seq, device, data FROM packets WHERE seq > ? ORDER BY seq", after)) {
      if (row.device === device) continue;
      if (bytes > 0 && bytes + row.data.byteLength > LIMITS.replyBytes) {
        last = row.seq - 1;
        more = true;
        break;
      }
      packets.push({ seq: row.seq, data: row.data });
      bytes += row.data.byteLength;
    }
    return { status: 200, packets, last, more, gap: after < this.info().pruned };
  }

  /** Sale del grupo. Al salir el último no queda nada. */
  async leave(auth, device) {
    const denied = this.check(auth, device);
    if (denied) return denied.status === 404 ? { status: 200 } : denied;
    this.sql.exec("DELETE FROM devices WHERE id = ?", device);
    if (this.count() === 0) await this.erase();
    return { status: 200 };
  }

  /** Estos avisos ya no llegan a ningún móvil (app desinstalada, datos borrados…). */
  async forgetPush(tokens) {
    if (this.exists()) for (const t of tokens) this.sql.exec("UPDATE devices SET push = NULL WHERE push = ?", t);
  }

  async alarm() {
    if (!this.exists()) return;
    const now = Date.now();
    const seen = this.sql.exec("SELECT COALESCE(MAX(seen), 0) AS t FROM devices").one().t;
    if (seen + ABANDONED <= now) return this.erase();
    this.prune(now);
    await this.ctx.storage.setAlarm(now + CLEANING);
  }

  // ---------- Por dentro ----------

  /** Sin crear nada: así, preguntar por un grupo que no existe no gasta. */
  exists() {
    return this.sql.exec("SELECT 1 FROM sqlite_master WHERE name = 'info'").toArray().length > 0;
  }

  info() {
    return this.sql.exec("SELECT auth, pruned FROM info").one();
  }

  count() {
    return this.sql.exec("SELECT COUNT(*) AS n FROM devices").one().n;
  }

  device(id) {
    return this.sql.exec("SELECT acked, seen FROM devices WHERE id = ?", id).toArray()[0];
  }

  /** Por qué no puede pasar este móvil, o null si puede. */
  check(auth, device) {
    if (!this.exists()) return { status: 404, error: "no_group" };
    if (this.info().auth !== auth) return { status: 403, error: "forbidden" };
    return this.device(device) ? null : { status: 404, error: "not_member" };
  }

  /** Número del último paquete, aunque ya se haya borrado: no se repiten. */
  last() {
    return Math.max(this.sql.exec("SELECT COALESCE(MAX(seq), 0) AS seq FROM packets").one().seq, this.info().pruned);
  }

  /** Apunta que el móvil sigue ahí, como mucho una vez al día. */
  seen(device, now) {
    this.sql.exec("UPDATE devices SET seen = ? WHERE id = ? AND seen < ?", now, device, now - DAY);
  }

  /** Borra lo que ya tienen todos (pasados unos días) y lo que lleva demasiado tiempo esperando. */
  prune(now) {
    const acked = this.sql.exec("SELECT MIN(acked) AS seq FROM devices WHERE seen > ?", now - ABSENT).one().seq ?? 0;
    const old = this.sql.exec("SELECT MAX(seq) AS seq FROM packets WHERE (seq <= ? AND at < ?) OR at < ?", acked, now - KEEP, now - ABSENT).one().seq;
    if (old === null) return;
    this.sql.exec("DELETE FROM packets WHERE seq <= ?", old);
    this.sql.exec("UPDATE info SET pruned = ?", old);
  }

  async erase() {
    await this.ctx.storage.deleteAlarm();
    await this.ctx.storage.deleteAll();
  }
}
