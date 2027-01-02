// Signing in as an admin: /api/admin. With a code by email, or with the Google account of that address. The addresses in the secret ADMIN_EMAILS are super admins: they can
// add and remove admins, and say what each of them may do. Whoever asks for a code gets the same answer, at the same speed, so nobody can
// find out who is one.
import { address, ADMIN_LIMITS, answer, byCode, byTicket, countEmail, doorOf, emailOn, newCode, once, quick, random, read, Refusal, sha, ticketTo, TOKEN } from "./accounts.js";
import { codeMail, invitationMail, signedInMail } from "./mail.js";
import { agree, agreed, TERMS } from "./terms.js";

/** In seconds. A phone is one person's and has a lock, so the app asks less often than a browser does. */
const STAY = 12 * 3600, APP_STAY = 30 * 86400;
const MOST = 20, PAGE = 50, KEEP = 365 * 86400_000;
/** What an admin can be allowed to do. Super admins can do all of it, and only they can change who is an admin. */
const RIGHTS = ["authors", "analytics", "surveys", "messages", "schedule", "settings", "activity", "works"];
const split = (rights) => rights.split(", ").filter(Boolean);
const cookie = (value, age) => `__Secure-admin=${value}; Path=/api/admin; Max-Age=${age}; HttpOnly; Secure; SameSite=Strict`;
/** Gmail ignores dots and capitals, so both spellings are the same mailbox. */
const mailbox = (email) => email.replace(/^([^@]+)@g(?:oogle)?mail\.com$/, (_, name) => `${name.replaceAll(".", "")}@gmail.com`);
const door = (env, email) => doorOf(env, "admin", mailbox(email));

export function adminList(env) {
  return (env.ADMIN_EMAILS ?? "").split(/[\s,;]+/).filter(Boolean).flatMap((one) => { try { return address(one); } catch { return []; } });
}

/** @return the admin this door belongs to, or null. Looked up every time, so taking someone off works at once. */
async function adminAt(env, at) {
  for (const email of adminList(env)) if (await door(env, email) === at) return { email, super: true, rights: RIGHTS };
  const helper = await env.ACCOUNTS.prepare("SELECT email, rights FROM helpers WHERE door = ?").bind(at).first();
  return helper && { email: helper.email, super: false, rights: split(helper.rights) };
}

/** Browsers always say where a POST comes from, and the app isn't one. */
function here(request, app = false) {
  if (request.headers.get("Origin") !== (app ? null : new URL(request.url).origin)) throw new Refusal(403, "origin");
}

async function sendCode(request, env, context) {
  if (!emailOn(env)) throw new Refusal(503, "off");
  const sent = await read(request);
  here(request, sent.app === true);
  await quick(request, env);
  const email = address(sent.email);
  await once(request, env, "admin");
  // After the answer, so that how long it takes says nothing either.
  context.waitUntil((async () => {
    try {
      const at = await door(env, email), found = await adminAt(env, at);
      if (found) await codeMail(env, found.email, await newCode(env, at, ADMIN_LIMITS), "en", "in", "admin");
    } catch (error) { console.error("The admin's code:", error instanceof Refusal ? error.reason : error); }
  })());
  return answer(204);
}

/**
 * For google.js. Google only vouches for addresses it runs itself: Gmail, and companies that use Google (hd is their domain).
 * @return a ticket for the admin page, or null for someone who isn't an admin.
 */
export async function adminTicket(env, who, challenge) {
  if (who.email_verified !== true || typeof who.email !== "string") return null;
  const email = address(who.email), domain = email.split("@")[1];
  if (!["gmail.com", "googlemail.com"].includes(domain) && String(who.hd).toLowerCase() !== domain) return null;
  const at = await door(env, email);
  return await adminAt(env, at) ? ticketTo(env, at, challenge, "admin", ADMIN_LIMITS) : null;
}

async function login(request, env, context) {
  const sent = await read(request), app = sent.app === true;
  here(request, app);
  await quick(request, env);
  if (!env.ACCOUNTS_KEY) throw new Refusal(503, "off");
  const google = TOKEN.test(sent.ticket) && typeof sent.secret === "string";
  const proof = google ? await byTicket(env, sent, "admin") : /^\d{6}$/.test(sent.code) ? await byCode(env, await door(env, address(sent.email)), sent) : null;
  const found = proof && await adminAt(env, proof.door);
  if (!found || !await proof.use()) throw new Refusal(401, "code");
  const { email } = found, at = proof.door;
  const token = random();
  await env.ACCOUNTS.batch([
    env.ACCOUNTS.prepare("INSERT INTO admins VALUES (?, ?, ?)").bind(await sha(token), at, Date.now() + (app ? APP_STAY : STAY) * 1000),
    env.ACCOUNTS.prepare("INSERT INTO activity (at, who, what, was) VALUES (?, ?, 'in', ?)").bind(Date.now(), email, google ? "google" : null),
  ]);
  context.waitUntil((async () => {
    try {
      if (await countEmail(env, ADMIN_LIMITS.aDay, ADMIN_LIMITS.aMonth)) await signedInMail(env, email, "en", { request, who: "admin", device: sent.device });
    } catch (error) { console.error("The email after an admin signed in:", error); }
  })());
  return app ? answer(200, { token }) : answer(204, undefined, { "Set-Cookie": cookie(token, STAY) });
}

/** Who is asking. */
export async function admin(request, env) {
  // The app sends its token with each request. No other website can make a browser do that, unlike with a cookie.
  const own = request.headers.get("Authorization");
  if (!own && request.method !== "GET") here(request);
  const token = own ? own.replace(/^Bearer /, "") : /(?:^|;\s*)__Secure-admin=([^;]+)/.exec(request.headers.get("Cookie") ?? "")?.[1];
  if (!TOKEN.test(token)) throw new Refusal(401, "signed-out");
  const hash = await sha(token), found = await env.ACCOUNTS.prepare("SELECT door FROM admins WHERE token = ? AND expires > ?").bind(hash, Date.now()).first();
  const me = found && await adminAt(env, found.door);
  if (!me) throw new Refusal(401, "signed-out");
  return { ...me, hash, door: found.door, agreed: await agreed(env, found.door) };
}

async function logout(request, env) {
  const { hash } = await admin(request, env);
  await env.ACCOUNTS.prepare("DELETE FROM admins WHERE token = ?").bind(hash).run();
  return answer(204, undefined, { "Set-Cookie": cookie("", 0) });
}

async function overview(request, env) {
  const { email, super: first, rights, agreed: yes } = await admin(request, env);
  return answer(200, { email, super: first, rights, agreed: yes, terms: TERMS });
}

/** Nothing else opens before an admin has accepted the terms, as they say how to handle what others wrote. */
async function accept(request, env) {
  const { email, door: at } = await admin(request, env), { terms } = await read(request), statement = agree(env, at, terms);
  await env.ACCOUNTS.batch([env.ACCOUNTS.prepare("INSERT INTO activity (at, who, what, note) VALUES (?, ?, 'terms', ?)").bind(Date.now(), email, terms), statement]);
  return answer(204);
}
async function ready(request, env) {
  const me = await admin(request, env);
  if (!me.agreed) throw new Refusal(403, "terms");
  return me;
}

/** Who is asking, if they may do this. */
export async function needs(request, env, right) {
  const me = await ready(request, env);
  if (!me.rights.includes(right)) throw new Refusal(403, "right");
  return me;
}

// ---- Only for super admins ----

export async function superAdmin(request, env) {
  const me = await ready(request, env);
  if (!me.super) throw new Refusal(403, "super");
  return me;
}

async function add(request, env) {
  const me = await superAdmin(request, env), email = address((await read(request)).email), db = env.ACCOUNTS;
  const at = await door(env, email), now = Date.now();
  if (await adminAt(env, at)) throw new Refusal(409, "there");
  const room = `(SELECT COUNT(*) FROM helpers) < ${MOST}`;
  const [, { results }] = await db.batch([
    db.prepare(`INSERT INTO activity (at, who, what, about) SELECT ?1, ?2, 'add', ?3 WHERE ${room} AND NOT EXISTS (SELECT 1 FROM helpers WHERE door = ?4)`).bind(now, me.email, email, at),
    db.prepare(`INSERT INTO helpers (door, email, added, by) SELECT ?, ?, ?, ? WHERE ${room} ON CONFLICT DO NOTHING RETURNING id`).bind(at, email, now, me.email),
  ]);
  if (!results.length) throw await adminAt(env, at) ? new Refusal(409, "there") : new Refusal(429, "most");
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
  await db.batch(["admins", "codes", "agreed"].map((table) => db.prepare(`DELETE FROM ${table} WHERE door = ?`).bind(gone.door)));
  return answer(204);
}

async function team(request, env) {
  await superAdmin(request, env);
  const { results } = await env.ACCOUNTS.prepare("SELECT id, email, added, by, rights FROM helpers ORDER BY id").all();
  return answer(200, { supers: adminList(env), admins: results.map((one) => ({ ...one, rights: split(one.rights) })) });
}

/** What an admin may do from now on, in place of what it was. Adding admins is not among it. */
async function change(request, env) {
  const me = await superAdmin(request, env), { id, rights } = await read(request), db = env.ACCOUNTS;
  if (!Number.isInteger(id) || !Array.isArray(rights) || !rights.every((one) => RIGHTS.includes(one))) throw new Refusal(400, "wrong");
  const now = RIGHTS.filter((one) => rights.includes(one)).join(", ");
  const [, { results }] = await db.batch([
    db.prepare("INSERT INTO activity (at, who, what, about, was, note) SELECT ?1, ?2, 'rights', email, rights, ?3 FROM helpers WHERE id = ?4 AND rights <> ?3").bind(Date.now(), me.email, now, id),
    db.prepare("UPDATE helpers SET rights = ? WHERE id = ? RETURNING id").bind(now, id),
  ]);
  if (!results.length) throw new Refusal(409, "changed");
  return answer(204);
}

// ---- What every admin did ----

const DATE = /^\d{4}-\d{2}-\d{2}$/;
/** The start of a day, or nothing when it isn't one. */
const start = (day) => (DATE.test(day) ? Date.parse(day) : NaN) || undefined;

/** Super admins included, newest first. Days are in UTC, and both ends count. */
async function activity(request, env) {
  await needs(request, env, "activity");
  const asked = new URL(request.url).searchParams, to = start(asked.get("to")), db = env.ACCOUNTS;
  const wanted = [["who = ?", asked.get("who")], ["at >= ?", start(asked.get("from"))], ["at < ?", to && to + 86400_000], ["id < ?", Number(asked.get("before"))]].filter(([, value]) => value);
  // One kind, or several with a comma in between.
  const kinds = (asked.get("what") ?? "").split(",").filter(Boolean).slice(0, 10);
  if (kinds.length) wanted.push([`what IN (${kinds.map(() => "?")})`, kinds]);
  const [{ results }, { results: people }] = await db.batch([
    db.prepare(`SELECT id, at, who, what, about, was, note FROM activity ${wanted.length ? `WHERE ${wanted.map(([test]) => test).join(" AND ")}` : ""} ORDER BY id DESC LIMIT ${PAGE + 1}`).bind(...wanted.flatMap(([, value]) => value)),
    db.prepare("SELECT DISTINCT who FROM activity ORDER BY who"),
  ]);
  return answer(200, { entries: results.slice(0, PAGE), more: results.length > PAGE, people: people.map((one) => one.who) });
}

/** Once a day, see accounts.js. */
export const cleanActivity = (env) => env.ACCOUNTS.prepare("DELETE FROM activity WHERE at < ?").bind(Date.now() - KEEP);

export const ADMIN_ROUTES = { "POST /api/admin/code": sendCode, "POST /api/admin/login": login, "POST /api/admin/logout": logout, "GET /api/admin": overview, "POST /api/admin/agree": accept,
  "POST /api/admin/add": add, "POST /api/admin/remove": remove, "POST /api/admin/rights": change, "GET /api/admin/team": team, "GET /api/admin/log": activity };
