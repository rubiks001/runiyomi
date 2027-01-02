// The worker with a throwaway database, a pretend Google and a pretend mail service. Time only moves when a test moves it.
import { DatabaseSync } from "node:sqlite";
import { readFileSync } from "node:fs";
import { createHash } from "node:crypto";
import { mock } from "node:test";
import { TERMS } from "../terms.js";
import worker from "../worker.js";

Uint8Array.prototype.toHex ??= function () { return Buffer.from(this).toString("hex"); };
Uint8Array.fromHex ??= (text) => new Uint8Array(Buffer.from(text, "hex"));

export const MINUTE = 60_000, HOUR = 60 * MINUTE, DAY = 24 * HOUR;
export const sha = (text) => createHash("sha256").update(text).digest("hex");

/** What D1 does, as far as the worker uses it: the statements of a batch happen together or not at all. */
function d1(sqlite) {
  const run = (sql, values) => {
    const prepared = sqlite.prepare(sql);
    const results = prepared.all(...values);
    return { results, meta: { changes: sqlite.prepare("SELECT changes() AS n").get().n } };
  };
  const statement = (sql, values = []) => ({
    bind: (...next) => statement(sql, next),
    now: () => run(sql, values),
    all: async () => run(sql, values),
    run: async () => run(sql, values),
    first: async () => run(sql, values).results[0] ?? null,
  });
  return {
    prepare: (sql) => statement(sql),
    batch: async (all) => {
      sqlite.exec("BEGIN");
      try {
        const done = all.map((one) => one.now());
        sqlite.exec("COMMIT");
        return done;
      } catch (error) { sqlite.exec("ROLLBACK"); throw error; }
    },
  };
}

/** What R2 does, as far as the worker uses it. */
function r2() {
  const files = new Map();
  return {
    files,
    async put(key, data, { httpMetadata } = {}) { files.set(key, { data: new Uint8Array(data), httpMetadata }); },
    async head(key) {
      const file = files.get(key);
      return file ? { size: file.data.length, httpMetadata: file.httpMetadata, httpEtag: `"${sha(file.data)}"` } : null;
    },
    async get(key, { range } = {}) {
      const file = files.get(key);
      if (!file) return null;
      const { offset = 0, length = file.data.length } = range ?? {};
      return { ...await this.head(key), body: file.data.slice(offset, offset + length) };
    },
    async list({ prefix }) { return { objects: [...files].filter(([key]) => key.startsWith(prefix)).map(([key, file]) => ({ key, size: file.data.length })), truncated: false }; },
    async delete(keys) { for (const key of [keys].flat()) files.delete(key); },
  };
}

export function start({ time = Date.UTC(2027, 0, 10, 8), limit = Infinity, env: more = {}, agreed = true } = {}) {
  mock.timers.reset();
  mock.timers.enable({ apis: ["Date"], now: time });
  const sqlite = new DatabaseSync(":memory:");
  for (const file of ["accounts", "counts"]) sqlite.exec(readFileSync(new URL(`../${file}.sql`, import.meta.url), "utf8"));
  // Most tests are about admins who have accepted the terms.
  if (agreed) sqlite.exec(`CREATE TRIGGER accepts AFTER INSERT ON admins BEGIN INSERT OR IGNORE INTO agreed VALUES (NEW.door, '${TERMS}', 1); END`);
  const mails = [], asked = new Map(), server = { sqlite, mails, mailWorks: true, limit, people: {} };
  const env = {
    ACCOUNTS: d1(sqlite), COUNTS: d1(sqlite), ACCOUNTS_KEY: "k".repeat(64), GOOGLE_ID: "test-app", GOOGLE_SECRET: "test-secret", MAIL_KEY: "mail-key",
    PAGES: r2(), FAST: { limit: async () => ({ success: true }) },
    ASSETS: { fetch: async () => new Response("a file") },
    LIMIT: { limit: async ({ key }) => { asked.set(key, (asked.get(key) ?? 0) + 1); return { success: asked.get(key) <= server.limit }; } },
    ...more,
  };
  // Google's "code" is the number of the account it stands for. What Google knows about it is in people.
  globalThis.fetch = async (url, init) => {
    if (String(url).startsWith("https://api.resend.com/")) {
      if (!server.mailWorks) return new Response("{}", { status: 500 });
      mails.push({ key: init.headers.Authorization, ...JSON.parse(init.body) });
      return Response.json({ id: "1" });
    }
    const sent = new URLSearchParams(init.body), code = sent.get("code");
    if (sent.get("client_secret") !== "test-secret" || !sent.get("code_verifier")) return Response.json({ error: "bad" }, { status: 400 });
    const claims = { iss: "https://accounts.google.com", aud: code === "other" ? "other-app" : "test-app", sub: code, exp: Date.now() / 1000 + 60, ...server.people[code] };
    return Response.json({ id_token: `x.${Buffer.from(JSON.stringify(claims)).toString("base64url")}.x` });
  };
  Object.assign(server, {
    env,
    wait: (ms) => mock.timers.tick(ms),
    count: (table) => sqlite.prepare(`SELECT COUNT(*) AS n FROM ${table}`).get().n,
    day: () => sqlite.prepare("SELECT * FROM days ORDER BY day DESC LIMIT 1").get(),
    clean: () => worker.scheduled({}, env, {}),
    /** Does this right before the next statements that belong together, as if it happened at the same moment. */
    before(what) {
      const db = env.ACCOUNTS;
      env.ACCOUNTS = { ...db, batch: async (all) => { env.ACCOUNTS = db; await what(); return db.batch(all); } };
    },
    async call(path, { method = "GET", body, token, ip = "1.1.1.1", headers = {}, cf } = {}) {
      const raw = body instanceof Uint8Array || typeof body === "string", sent = raw || body === undefined ? body : JSON.stringify(body);
      const length = sent === undefined ? {} : { "Content-Length": String(Buffer.byteLength(sent)) };
      const request = new Request(`https://runiyomi.rubiks.website${path}`, {
        method, body: sent, redirect: "manual", headers: { "CF-Connecting-IP": ip, ...length, ...(token && { Authorization: `Bearer ${token}` }), ...headers },
      }), later = [];
      if (cf) Object.defineProperty(request, "cf", { value: cf });
      const res = await worker.fetch(request, env, { waitUntil: (work) => later.push(work) });
      await Promise.all(later);
      return res;
    },
    post: (path, body, more) => server.call(path, { method: "POST", body, ...more }),
    lastCode: () => mails.findLast((mail) => /\d{6}/.test(mail.subject)).subject.match(/\d{6}/)[0],
    /** Signs in, and makes the account if there is none yet. */
    async email(address, more) {
      const res = await server.post("/api/code", { email: address, new: true }, more);
      if (res.status !== 204) throw new Error(`no code: ${res.status}`);
      return (await (await server.post("/api/login", { email: address, code: server.lastCode(), new: true }, more)).json()).token;
    },
    /** Everything up to the ticket that Google's answer leads to. */
    async google(id, { secret = "my secret", where = "app", ip } = {}) {
      const out = await server.call(`/auth/google?challenge=${sha(secret)}&to=${where}`, { ip });
      const cookie = out.headers.get("Set-Cookie").split(";")[0], state = new URL(out.headers.get("Location")).searchParams.get("state");
      return server.call(`/auth/callback?state=${state}&code=${id}`, { ip, headers: { Cookie: cookie } });
    },
    async person(id, more = {}) {
      const back = await server.google(id, more), ticket = /[\w-]{43}/.exec(await back.text())[0];
      const res = await server.post("/api/login", { ticket, secret: "my secret", new: true }, more);
      return (await res.json()).token;
    },
    save: (token, on, data = library(100), more) => server.call(`/api/library?on=${on}`, { method: "PUT", body: data, token, ...more }),
  });
  return server;
}

/** Looks like a library to the server: compressed data of this many bytes. */
export function library(size, fill = 7) {
  const data = new Uint8Array(size).fill(fill);
  data.set([0x1f, 0x8b]);
  return data;
}
