// Signing in as an admin: /api/admin. Only with a code by email. The addresses in the secret ADMIN_EMAILS are super admins: they can
// add and remove admins, who can do everything else. Whoever asks for a code gets the same answer, at the same speed, so nobody can
// find out who is one.
import { address, ADMIN_LIMITS, answer, byCode, countEmail, doorOf, emailOn, newCode, once, quick, random, read, Refusal, sha, TOKEN } from "./accounts.js";
import { requests } from "./authors.js";
import { codeMail, invitationMail, signedInMail } from "./mail.js";

const STAY = 12 * 3600, MOST = 20, PAGE = 50, KEEP = 365 * 86400_000;
const cookie = (value, age) => `__Secure-admin=${value}; Path=/api/admin; Max-Age=${age}; HttpOnly; Secure; SameSite=Strict`;
const door = (env, email) => doorOf(env, "admin", email);

export function adminList(env) {
  return (env.ADMIN_EMAILS ?? "").split(/[\s,;]+/).filter(Boolean).flatMap((one) => { try { return address(one); } catch { return []; } });
}

const helperAt = (env, at) => env.ACCOUNTS.prepare("SELECT email FROM helpers WHERE door = ?").bind(at).first();
const allowed = async (env, email, at) => adminList(env).includes(email) || Boolean(await helperAt(env, at));

/** Browsers always say where a POST comes from. */
export function here(request) {
  if (request.headers.get("Origin") !== new URL(request.url).origin) throw new Refusal(403, "origin");
}

async function sendCode(request, env, context) {
  here(request);
  if (!emailOn(env)) throw new Refusal(503, "off");
  await quick(request, env);
  const email = address((await read(request)).email);
  await once(request, env, "admin");
  // After the answer, so that how long it takes says nothing either.
  context.waitUntil((async () => {
    try {
      const at = await door(env, email);
      if (await allowed(env, email, at)) await codeMail(env, email, await newCode(env, at, ADMIN_LIMITS), "en", "in", "admin");
    } catch (error) { console.error("The admin's code:", error instanceof Refusal ? error.reason : error); }
  })());
  return answer(204);
}

async function login(request, env, context) {
  here(request);
  await quick(request, env);
  if (!env.ACCOUNTS_KEY) throw new Refusal(503, "off");
  const sent = await read(request), email = address(sent.email), at = await door(env, email);
  const proof = /^\d{6}$/.test(sent.code) ? await byCode(env, at, sent) : null;
  if (!proof || !await allowed(env, email, at) || !await proof.use()) throw new Refusal(401, "code");
  const token = random();
  await env.ACCOUNTS.batch([
    env.ACCOUNTS.prepare("INSERT INTO admins VALUES (?, ?, ?)").bind(await sha(token), at, Date.now() + STAY * 1000),
    env.ACCOUNTS.prepare("INSERT INTO activity (at, who, what) VALUES (?, ?, 'in')").bind(Date.now(), email),
  ]);
  context.waitUntil((async () => {
    try {
      if (await countEmail(env, ADMIN_LIMITS.aDay, ADMIN_LIMITS.aMonth)) await signedInMail(env, email, "en", { request, who: "admin" });
    } catch (error) { console.error("The email after an admin signed in:", error); }
  })());
  return answer(204, undefined, { "Set-Cookie": cookie(token, STAY) });
}

/** Who is asking. Looked up every time, so taking someone off works at once. */
export async function admin(request, env) {
  if (request.method !== "GET") here(request);
  const token = /(?:^|;\s*)__Secure-admin=([^;]+)/.exec(request.headers.get("Cookie") ?? "")?.[1];
  if (!TOKEN.test(token)) throw new Refusal(401, "signed-out");
  const hash = await sha(token), found = await env.ACCOUNTS.prepare("SELECT door FROM admins WHERE token = ? AND expires > ?").bind(hash, Date.now()).first();
  if (found) {
    for (const email of adminList(env)) if (await door(env, email) === found.door) return { email, hash, super: true };
    const helper = await helperAt(env, found.door);
    if (helper) return { email: helper.email, hash, super: false };
  }
  throw new Refusal(401, "signed-out");
}

async function logout(request, env) {
  const { hash } = await admin(request, env);
  await env.ACCOUNTS.prepare("DELETE FROM admins WHERE token = ?").bind(hash).run();
  return answer(204, undefined, { "Set-Cookie": cookie("", 0) });
}

async function overview(request, env) {
  const { email, super: first } = await admin(request, env), seen = { email, super: first, authors: await requests(env) };
  // Who decided is only for super admins, like the activity.
  if (!first) for (const author of seen.authors) delete author.by;
  if (first) {
    seen.supers = adminList(env);
    seen.admins = (await env.ACCOUNTS.prepare("SELECT id, email, added, by FROM helpers ORDER BY id").all()).results;
  }
  return answer(200, seen);
}

// ---- Only for super admins ----

async function superAdmin(request, env) {
  const me = await admin(request, env);
  if (!me.super) throw new Refusal(403, "super");
  return me;
}

async function add(request, env) {
  const me = await superAdmin(request, env), email = address((await read(request)).email), db = env.ACCOUNTS;
  if (adminList(env).includes(email)) throw new Refusal(409, "there");
  const at = await door(env, email), now = Date.now(), room = `(SELECT COUNT(*) FROM helpers) < ${MOST}`;
  const [, { results }] = await db.batch([
    db.prepare(`INSERT INTO activity (at, who, what, about) SELECT ?1, ?2, 'add', ?3 WHERE ${room} AND NOT EXISTS (SELECT 1 FROM helpers WHERE door = ?4)`).bind(now, me.email, email, at),
    db.prepare(`INSERT INTO helpers (door, email, added, by) SELECT ?, ?, ?, ? WHERE ${room} ON CONFLICT DO NOTHING RETURNING id`).bind(at, email, now, me.email),
  ]);
  if (!results.length) throw await helperAt(env, at) ? new Refusal(409, "there") : new Refusal(429, "most");
  const mailed = emailOn(env) && await countEmail(env, ADMIN_LIMITS.aDay, ADMIN_LIMITS.aMonth) && await invitationMail(env, email, me.email);
  return answer(200, { mailed: Boolean(mailed) });
}

async function remove(request, env) {
  const me = await superAdmin(request, env), { id } = await read(request), db = env.ACCOUNTS;
  if (!Number.isInteger(id)) throw new Refusal(400, "wrong");
  const [, { results: [gone] }] = await db.batch([
    db.prepare("INSERT INTO activity (at, who, what, about) SELECT ?, ?, 'remove', email FROM helpers WHERE id = ?").bind(Date.now(), me.email, id),
    db.prepare("DELETE FROM helpers WHERE id = ? RETURNING door").bind(id),
  ]);
  if (!gone) throw new Refusal(409, "changed");
  await db.batch(["admins", "codes"].map((table) => db.prepare(`DELETE FROM ${table} WHERE door = ?`).bind(gone.door)));
  return answer(204);
}

/** What every admin did, super admins included, newest first. */
async function activity(request, env) {
  await superAdmin(request, env);
  const asked = new URL(request.url).searchParams, who = asked.get("who"), before = Number(asked.get("before")) || Number.MAX_SAFE_INTEGER, db = env.ACCOUNTS;
  const [{ results }, { results: people }] = await db.batch([
    db.prepare(`SELECT id, at, who, what, about, was, note FROM activity WHERE id < ?1 ${who ? "AND who = ?2" : ""} ORDER BY id DESC LIMIT ${PAGE + 1}`).bind(...(who ? [before, who] : [before])),
    db.prepare("SELECT DISTINCT who FROM activity ORDER BY who"),
  ]);
  return answer(200, { entries: results.slice(0, PAGE), more: results.length > PAGE, people: people.map((one) => one.who) });
}

/** Once a day, see accounts.js. */
export const cleanActivity = (env) => env.ACCOUNTS.prepare("DELETE FROM activity WHERE at < ?").bind(Date.now() - KEEP);

export const ADMIN_ROUTES = { "POST /api/admin/code": sendCode, "POST /api/admin/login": login, "POST /api/admin/logout": logout, "GET /api/admin": overview,
  "POST /api/admin/add": add, "POST /api/admin/remove": remove, "GET /api/admin/log": activity };
