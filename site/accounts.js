// Signing in, and the library each reader keeps: /api. Signing in with Google is in google.js.
// Nothing here can overload the database: everything that writes has a limit for each person, for each place and for everyone together.
import { ADMIN_ROUTES, cleanActivity } from "./admin.js";
import { ANALYTICS_ROUTES } from "./analytics.js";
import { AUTHOR_ROUTES, cleanAuthors, notice } from "./authors.js";
import { bytes, hex, today } from "./counts.js";
import { googleOn } from "./google.js";
import { cleanLeaving, comeBack, goneAt, leave } from "./leaving.js";
import { codeMail, leavingMail, signedInMail } from "./mail.js";
import { DONATION_ROUTES } from "./donations.js";
import { MESSAGE_ROUTES } from "./messages.js";
import { PLAN_ROUTES } from "./plans.js";
import { cleanCrashes, CRASH_ROUTES } from "./crashes.js";
import { cleanProblems, own, PROBLEM_ROUTES } from "./problems.js";
import { ORIGINALS_ROUTES } from "./originals.js";
import { SURVEY_ROUTES } from "./surveys.js";
import { agree, agreed, TERMS } from "./terms.js";
import { cleanWorks, WORK_ROUTES } from "./works.js";

const SECOND = 1000, MINUTE = 60 * SECOND, DAY = 86400 * SECOND;
/** The largest library: more than 5,000 manga. */
const LARGEST = 256 * 1024;
const BETWEEN_SAVES = 55 * MINUTE;
/** An older copy is kept this long before the next one takes its place. */
const KEEP_OLDER = 7 * DAY;
/** Half of the 100,000 rows a day and most of the 500 MB that are free. */
const WRITES_A_DAY = 50_000, ROOM_FOR_NEW = 400e6;
export const ROOM = 450e6;
/** The mail service allows 100 a day and 3,000 a month. */
const EMAILS_A_DAY = 80, EMAILS_A_MONTH = 2700;
/** What is left for admins when everyone else has used up theirs. */
export const ADMIN_LIMITS = { writes: 90_000, aDay: 95, aMonth: 2950, perDoor: 20 };
/** From here on only codes are sent, as nobody gets in without them. */
export const NOTICES = { aDay: 60, aMonth: 2000 };
const CODE_LIFE = 10 * MINUTE, CODE_TRIES = 5, CODE_PAUSE = MINUTE, CODES_A_DAY = 5;
/** What one place, such as a home, can do in a day, and one author. */
const PLACE = { code: 10, account: 20, login: 60, admin: 10, report: 10, chapter: 30, problems: 10, crashes: 20 };
const READER_LIMITS = { writes: WRITES_A_DAY, aDay: EMAILS_A_DAY, aMonth: EMAILS_A_MONTH, perDoor: CODES_A_DAY };
const PHONES = 10, STAY = 180 * DAY, WEB_STAY = 60 * MINUTE, UNUSED = 2 * 365 * DAY;
export const TOKEN = /^[\w-]{43}$/;

/** Says no, and why. The app shows its own words for the reason. */
export class Refusal extends Error {
  constructor(status, reason, wait) { super(reason); Object.assign(this, { status, reason, wait }); }
}

export const random = () => btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(32)))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=/g, "");
export const sha = async (text) => hex(await crypto.subtle.digest("SHA-256", bytes(text)));
export async function scramble(env, text) {
  const key = await crypto.subtle.importKey("raw", bytes(env.ACCOUNTS_KEY), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return hex(await crypto.subtle.sign("HMAC", key, bytes(text)));
}
export const emailOn = (env) => Boolean(env.ACCOUNTS_KEY && env.MAIL_KEY);
export const untilTomorrow = () => DAY - Date.now() % DAY;
export const answer = (status, body, headers) => new Response(body === undefined ? null : JSON.stringify(body), {
  status, headers: { ...(body !== undefined && { "Content-Type": "application/json" }), "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff", ...headers },
});

// ---- Limits ----

/** Takes these writes from what everyone together has for today. Nothing is written once it's used up. */
export async function spend(env, writes, limit = WRITES_A_DAY) {
  const { results } = await env.ACCOUNTS.prepare(`INSERT INTO days (day, writes) VALUES (?1, ?2)
    ON CONFLICT (day) DO UPDATE SET writes = writes + ?2 WHERE writes < ?3 RETURNING writes`).bind(today(), writes + 1, limit).all();
  if (!results.length) throw new Refusal(429, "everyone", untilTomorrow());
}

/** The start of an address, as everyone at home has the same one. Newer addresses come in blocks of millions. */
function network(address) {
  if (!address.includes(":")) return address;
  const [start, end] = address.toLowerCase().split("::").map((part) => part.split(":").filter(Boolean));
  const all = end ? [...start, ...Array(Math.max(0, 8 - start.length - end.length)).fill("0"), ...end] : start;
  return all.slice(0, 4).join(":");
}

/** Where a request comes from, scrambled, and differently each day. */
export const placeOf = (request, env) => scramble(env, `place ${today()} ${network(request.headers.get("CF-Connecting-IP") ?? "")}`);

export async function once(request, env, what, { who, reason = "place", most = PLACE[what] } = {}) {
  const day = today(), place = who ? `${what} ${who}` : await placeOf(request, env);
  const { results } = await env.ACCOUNTS.prepare(`INSERT INTO visits VALUES (?1, ?2, ?3, 1)
    ON CONFLICT DO UPDATE SET n = n + 1 WHERE n < ?4 RETURNING n`).bind(place, day, what, most).all();
  if (!results.length) throw new Refusal(429, reason, untilTomorrow());
}

/** env.FAST is for pages, which come many at a time. */
export async function quick(request, env, key, limiter = env.LIMIT) {
  const { success } = await limiter.limit({ key: `account ${key ?? request.headers.get("CF-Connecting-IP")}` });
  if (!success) throw new Refusal(429, "quick", MINUTE);
}

export async function read(request, most = 2000) {
  if (!(Number(request.headers.get("Content-Length")) <= most)) throw new Refusal(413, "large");
  const text = await request.text();
  try {
    const sent = text.length <= most && JSON.parse(text);
    if (sent && typeof sent === "object") return sent;
  } catch { /* Said below. */ }
  throw new Refusal(400, "wrong");
}

// ---- Signing in ----

export const doorOf = (env, kind, who) => scramble(env, `${kind} ${who}`);

export function address(email) {
  const clean = typeof email === "string" ? email.trim().toLowerCase().normalize("NFC") : "";
  if (clean.length > 254 || !/^[^\s@,;:<>()[\]\\"]+@[^\s@,;:<>()[\]\\"]+\.[^\s@,;:<>()[\]\\".]{2,}$/.test(clean)) throw new Refusal(400, "email");
  return clean;
}

/** @return whether one more can be sent today and this month. */
export async function countEmail(env, aDay, aMonth) {
  const day = today();
  const { results } = await env.ACCOUNTS.prepare(`UPDATE days SET emails = emails + 1 WHERE day = ?1 AND emails < ?3
    AND (SELECT SUM(emails) FROM days WHERE day >= ?2) < ?4 RETURNING emails`).bind(day, `${day.slice(0, 7)}-01`, aDay, aMonth).all();
  return results.length > 0;
}

const accountAt = (env, door) => env.ACCOUNTS.prepare("SELECT id FROM accounts WHERE door = ?").bind(door).first();

/** A new code for this door, in place of the last one. The mail still has to be sent. */
export async function newCode(env, door, limits = READER_LIMITS, before) {
  const db = env.ACCOUNTS, now = Date.now(), day = today();
  const last = await db.prepare("SELECT sent, day, n FROM codes WHERE door = ?").bind(door).first();
  if (last && last.sent > now - CODE_PAUSE) throw new Refusal(429, "code", last.sent + CODE_PAUSE - now);
  if (last?.day === day && last.n >= limits.perDoor) throw new Refusal(429, "codes", untilTomorrow());
  await before?.();
  await spend(env, 12, limits.writes);
  if (!await countEmail(env, limits.aDay, limits.aMonth)) throw new Refusal(429, "emails", untilTomorrow());

  const code = String(crypto.getRandomValues(new Uint32Array(1))[0] % 1e6).padStart(6, "0");
  // Asked again, in case the same address asked twice at the same moment.
  const { results } = await db.prepare(`INSERT INTO codes VALUES (?1, ?2, 0, ?3, ?4, 1) ON CONFLICT DO UPDATE
    SET code = ?2, tries = 0, sent = ?3, n = CASE day WHEN ?4 THEN n + 1 ELSE 1 END, day = ?4 WHERE sent <= ?5 RETURNING n`)
    .bind(door, await scramble(env, `code ${door} ${code}`), now, day, now - CODE_PAUSE).all();
  if (!results.length) throw new Refusal(429, "code", CODE_PAUSE);
  return code;
}

/** The answer is always the same. Only the email says whether there is an account, so nobody can find out about someone else. */
async function sendCode(request, env) {
  if (!emailOn(env)) throw new Refusal(503, "off");
  await quick(request, env);
  const sent = await read(request), email = address(sent.email), door = await doorOf(env, "email", email);
  const code = await newCode(env, door, READER_LIMITS, () => once(request, env, "code"));
  const kind = await accountAt(env, door) ? (sent.new === true ? "have" : "in") : sent.new === true ? "up" : "none";
  if (!await codeMail(env, email, code, sent.lang, kind)) throw new Refusal(502, "mail");
  return answer(204);
}

/** @return the door the code opens, and how to use the code up. Counts the try first, so that guessing at the same moment doesn't help. */
export async function byCode(env, door, sent) {
  const db = env.ACCOUNTS;
  const found = await db.prepare(`UPDATE codes SET tries = tries + 1 WHERE door = ? AND tries < ${CODE_TRIES} AND sent > ? RETURNING code`).bind(door, Date.now() - CODE_LIFE).first();
  // Both are scrambled, so the time it takes to compare them says nothing.
  if (!found || found.code !== await scramble(env, `code ${door} ${sent.code}`)) return null;
  return { door, use: () => db.prepare("UPDATE codes SET code = '', tries = 99 WHERE door = ? AND code = ? RETURNING door").bind(door, found.code).first() };
}

/** @param where what the ticket is for: nothing for readers, author or admin. A ticket for one doesn't open the other. */
export async function byTicket(env, { ticket, secret }, where = "") {
  const hash = await sha(ticket), use = () => env.ACCOUNTS.prepare("DELETE FROM tickets WHERE ticket = ? RETURNING door").bind(hash).first();
  const found = await env.ACCOUNTS.prepare("SELECT door, challenge, expires FROM tickets WHERE ticket = ?").bind(hash).first();
  if (found && found.expires > Date.now() && found.challenge === where + await sha(secret)) return { door: found.door, use };
  // Whoever has the ticket without its secret stole it.
  if (found) await use();
  return null;
}

/** For google.js, when someone comes back from there. */
export const newTicket = async (env, id, challenge, where = "") => ticketTo(env, await doorOf(env, `${where && `${where} `}google`, id), challenge, where);

export async function ticketTo(env, door, challenge, where, limits = READER_LIMITS) {
  await spend(env, 4, limits.writes);
  const ticket = random();
  await env.ACCOUNTS.prepare("INSERT INTO tickets VALUES (?, ?, ?, ?)").bind(await sha(ticket), door, where + challenge, Date.now() + CODE_LIFE).run();
  return ticket;
}

async function login(request, env, context) {
  await quick(request, env);
  if (!env.ACCOUNTS_KEY) throw new Refusal(503, "off");
  const sent = await read(request), db = env.ACCOUNTS, now = Date.now();
  let proof = null;
  if (TOKEN.test(sent.ticket) && typeof sent.secret === "string") proof = await byTicket(env, sent);
  else if (/^\d{6}$/.test(sent.code)) proof = await byCode(env, await doorOf(env, "email", address(sent.email)), sent);
  if (!proof) throw new Refusal(401, "code");

  let account = await accountAt(env, proof.door);
  const made = !account;
  // Nobody gets an account without having asked for one. The code stays good, so that they can still do so.
  if (made && sent.new !== true) throw new Refusal(404, "none");
  const back = await returns(env, proof.door, sent);
  if (!await proof.use()) throw new Refusal(401, "code");
  await once(request, env, account ? "login" : "account");
  await spend(env, 11);
  if (!account) {
    await db.prepare("INSERT OR IGNORE INTO accounts (door, created, seen) VALUES (?, ?, ?)").bind(proof.door, now, now).run();
    account = await accountAt(env, proof.door);
  }
  const token = random(), web = sent.web === true;
  await db.batch([
    db.prepare("INSERT INTO sessions VALUES (?, ?, ?, ?)").bind(await sha(token), account.id, now + (web ? WEB_STAY : STAY), web ? 1 : 0),
    db.prepare(`DELETE FROM sessions WHERE account = ?1 AND token NOT IN (SELECT token FROM sessions WHERE account = ?1 ORDER BY expires DESC LIMIT ${PHONES})`).bind(account.id),
    // Also when it was deleted only just now: nobody can be signed in to an account that goes away.
    comeBack(env, proof.door),
  ]);
  // Google doesn't tell us the address, so there is nowhere to send it then.
  if (sent.code && !sent.ticket && emailOn(env)) context.waitUntil(tellAbout(request, env, sent, made));
  return answer(200, { token, made, back, agreed: await agreed(env, proof.door) });
}

/** @return whether signing in brings a deleted account back. Whoever can ask the person does so first. Apps before 1.0.0 can't, and just get it back. */
export async function returns(env, door, { back }) {
  const gone = await goneAt(env, door);
  if (gone && back === false) throw new Refusal(410, "leaving", Math.max(gone - Date.now(), SECOND));
  return Boolean(gone);
}

/** The email after signing in. Signing in itself never waits for it or fails because of it. */
async function tellAbout(request, env, sent, made) {
  try {
    if (await countEmail(env, NOTICES.aDay, NOTICES.aMonth)) await signedInMail(env, address(sent.email), sent.lang, { made, device: sent.device, request });
  } catch (error) { console.error("The email after signing in:", error); }
}

/** Who is asking. Stays signed in for as long as it's used. */
async function who(request, env) {
  const token = /^Bearer (.*)$/.exec(request.headers.get("Authorization") ?? "")?.[1];
  if (!TOKEN.test(token)) throw new Refusal(401, "signed-out");
  const hash = await sha(token), now = Date.now(), db = env.ACCOUNTS;
  await quick(request, env, hash);
  const session = await db.prepare("SELECT account, expires, web FROM sessions WHERE token = ? AND expires > ?").bind(hash, now).first();
  if (!session) throw new Refusal(401, "signed-out");
  // Once a week is enough to know that someone is still there.
  if (!session.web && session.expires < now + STAY - 7 * DAY) {
    await spend(env, 3);
    await db.batch([
      db.prepare("UPDATE sessions SET expires = ? WHERE token = ?").bind(now + STAY, hash),
      db.prepare("UPDATE accounts SET seen = ? WHERE id = ?").bind(now, session.account),
    ]);
  }
  return { account: session.account, hash };
}

async function logout(request, env) {
  const { account, hash } = await who(request, env), everywhere = new URL(request.url).searchParams.has("all");
  await env.ACCOUNTS.prepare(`DELETE FROM sessions WHERE ${everywhere ? "account" : "token"} = ?`).bind(everywhere ? account : hash).run();
  return answer(204);
}

// ---- The account and its library ----

async function account(request, env) {
  const { account } = await who(request, env), db = env.ACCOUNTS;
  const save = await db.prepare("SELECT version, saved, length(data) AS size, older_saved FROM saves WHERE account = ?").bind(account).first();
  return answer(200, { saved: save && { version: save.version, at: save.saved, size: save.size }, older: save?.older_saved ?? null, agreed: await agreed(env, await doorAt(env, account)) });
}

/** Deletes the account, and everything in it thirty days later, see leaving.js. */
async function remove(request, env, context) {
  const { account } = await who(request, env), sent = await maybe(request), db = env.ACCOUNTS;
  const { door, used } = await db.prepare(`SELECT door, EXISTS (SELECT 1 FROM agreed WHERE agreed.door = accounts.door) OR EXISTS (SELECT 1 FROM saves WHERE account = id) AS used
    FROM accounts WHERE id = ?`).bind(account).first();
  await db.batch([
    db.prepare("DELETE FROM codes WHERE door = ?").bind(door), db.prepare("DELETE FROM tickets WHERE door = ?").bind(door), db.prepare("DELETE FROM sessions WHERE account = ?").bind(account),
    // Nothing is in it yet, as when someone changes their mind about the terms.
    used ? leave(env, door) : db.prepare("DELETE FROM accounts WHERE id = ?").bind(account),
  ]);
  return used ? left(request, env, context, door, sent, await theirs(env, "email", sent.email, door)) : answer(204);
}

/** What was sent along, if anything was. Apps before 1.0.0 send nothing. */
export const maybe = (request) => (Number(request.headers.get("Content-Length")) > 0 ? read(request) : {});
/** The address, but only if it's the one behind this door: nobody can have an email sent to someone else. */
export async function theirs(env, kind, email, door) {
  try { return await doorOf(env, kind, address(email)) === door ? address(email) : null; } catch { return null; }
}
/** Says until when it stays, here and by email, as it may have been someone else. */
export async function left(request, env, context, door, { lang, device }, email, who = "reader") {
  const until = await goneAt(env, door);
  if (email) context.waitUntil(notice(env, () => leavingMail(env, email, lang, { until, device, request, who })));
  return answer(200, { until });
}

const doorAt = async (env, account) => (await env.ACCOUNTS.prepare("SELECT door FROM accounts WHERE id = ?").bind(account).first())?.door;

async function accept(request, env) {
  const { account } = await who(request, env), { terms } = await read(request), statement = agree(env, await doorAt(env, account), terms);
  await spend(env, 1);
  await statement.run();
  return answer(204);
}

const whole = (text) => (/^\d{1,9}$/.test(text ?? "") ? Number(text) : null);

async function load(request, env) {
  const { account } = await who(request, env), asked = new URL(request.url).searchParams, db = env.ACCOUNTS;
  const older = asked.has("older"), have = whole(asked.get("have"));
  const save = await db.prepare(older ? "SELECT version, older_saved AS saved, hex(older) AS data FROM saves WHERE account = ? AND older IS NOT NULL"
    : "SELECT version, saved, CASE version WHEN ?2 THEN NULL ELSE hex(data) END AS data FROM saves WHERE account = ?1").bind(...(older ? [account] : [account, have])).first();
  // So that a phone can tell whether it's still the same account, also after one was deleted and made again.
  const which = { "X-Account": (await scramble(env, `account ${account}`)).slice(0, 16) };
  if (!save) return answer(204, undefined, which);
  const headers = { ...which, "X-Version": String(save.version), "X-Saved": String(save.saved), "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff" };
  if (save.data === null) return new Response(null, { status: 304, headers });
  return new Response(Uint8Array.fromHex(save.data), { headers: { "Content-Type": "application/octet-stream", ...headers } });
}

/** Why this can't be saved now, if there is a reason. */
async function check(env, account, on, size) {
  const now = Date.now();
  const at = await env.ACCOUNTS.prepare(`SELECT version, saved, length(data) AS size, room.bytes, (SELECT writes FROM days WHERE day = ?) AS writes
    FROM room LEFT JOIN saves ON account = ?`).bind(today(), account).first();
  if ((at.version ?? 0) !== on) throw new Refusal(409, "changed");
  if (at.saved > now - BETWEEN_SAVES) throw new Refusal(429, "soon", at.saved + BETWEEN_SAVES - now);
  if (at.writes >= WRITES_A_DAY) throw new Refusal(429, "everyone", untilTomorrow());
  if (on ? size > at.size && at.bytes + size - at.size > ROOM : at.bytes + size > ROOM_FOR_NEW) throw new Refusal(507, "full");
}

async function save(request, env) {
  const { account } = await who(request, env), db = env.ACCOUNTS, now = Date.now();
  const on = whole(new URL(request.url).searchParams.get("on")), told = request.headers.get("Content-Length");
  if (on === null) throw new Refusal(400, "wrong");
  if (!told) throw new Refusal(411, "wrong");
  if (!(Number(told) <= LARGEST)) throw new Refusal(413, "large");
  await check(env, account, on, Number(told));
  const data = new Uint8Array(await request.arrayBuffer()), size = data.length;
  if (size > LARGEST) throw new Refusal(413, "large");
  if (size < 20 || data[0] !== 0x1f || data[1] !== 0x8b) throw new Refusal(400, "wrong");

  // Every limit once more, this time together with the save, so that many at the same moment can't slip through.
  const allowed = `COALESCE((SELECT writes FROM days WHERE day = ?4), 0) < ${WRITES_A_DAY}`, old = `older IS NULL OR older_saved <= ?3 - ${KEEP_OLDER}`;
  const { results } = await (on
    ? db.prepare(`UPDATE saves SET version = version + 1, data = unhex(?2), saved = ?3,
        older = CASE WHEN ${old} THEN data ELSE older END, older_saved = CASE WHEN ${old} THEN saved ELSE older_saved END
        WHERE account = ?1 AND version = ?6 AND saved <= ?3 - ${BETWEEN_SAVES} AND ${allowed}
        AND (?5 <= length(data) OR (SELECT bytes FROM room) + ?5 - length(data) <= ${ROOM}) RETURNING version`).bind(account, data.toHex(), now, today(), size, on)
    : db.prepare(`INSERT INTO saves (account, version, data, saved) SELECT ?1, 1, unhex(?2), ?3
        WHERE ${allowed} AND (SELECT bytes FROM room) + ?5 <= ${ROOM_FOR_NEW} ON CONFLICT DO NOTHING RETURNING version`).bind(account, data.toHex(), now, today(), size)).all();
  if (results.length) return answer(200, { version: results[0].version, at: now });
  await check(env, account, on, size);
  throw new Refusal(409, "changed");
}

const ROUTES = () => ({
  "GET /api/options": (_, env) => answer(200, { google: googleOn(env), email: emailOn(env), terms: TERMS }),
  "POST /api/code": sendCode, "POST /api/login": login, "POST /api/logout": logout, "POST /api/agree": accept,
  "GET /api/account": account, "DELETE /api/account": remove, "GET /api/library": load, "PUT /api/library": save, ...ADMIN_ROUTES, ...ANALYTICS_ROUTES, ...AUTHOR_ROUTES, ...CRASH_ROUTES, ...DONATION_ROUTES, ...MESSAGE_ROUTES, ...ORIGINALS_ROUTES, ...PLAN_ROUTES, ...PROBLEM_ROUTES, ...SURVEY_ROUTES, ...WORK_ROUTES,
});

export async function accounts(request, env, context) {
  const url = new URL(request.url), origin = request.headers.get("Origin");
  try {
    const routes = ROUTES(), name = `${request.method} ${url.pathname}`, route = Object.hasOwn(routes, name) && routes[name];
    if (!route) throw new Refusal(404, "unknown");
    if (origin && origin !== url.origin) throw new Refusal(403, "origin");
    return await route(request, env, context);
  } catch (error) {
    if (error instanceof Refusal) return answer(error.status, { error: error.reason }, error.wait && { "Retry-After": String(Math.ceil(error.wait / SECOND)) });
    console.error("accounts", error);
    await own(env, `${request.method} ${url.pathname}`, error);
    return answer(503, { error: "broken" });
  }
}

/** Once a day. Takes away a few hundred accounts at most, so that this can't use up a day's writes either. */
export async function clean(env) {
  const db = env.ACCOUNTS, now = Date.now(), day = today(), unused = `(SELECT id FROM accounts WHERE seen < ${now - UNUSED} ORDER BY seen, id LIMIT 300)`;
  await db.batch([
    db.prepare("DELETE FROM sessions WHERE expires <= ?").bind(now),
    db.prepare("DELETE FROM admins WHERE expires <= ?").bind(now),
    db.prepare("DELETE FROM tickets WHERE expires <= ?").bind(now),
    db.prepare("DELETE FROM codes WHERE day < ?").bind(day),
    db.prepare("DELETE FROM visits WHERE day < ?").bind(day),
    db.prepare(`DELETE FROM agreed WHERE door IN (SELECT door FROM accounts WHERE id IN ${unused})`),
    db.prepare(`DELETE FROM saves WHERE account IN ${unused}`),
    db.prepare(`DELETE FROM sessions WHERE account IN ${unused}`),
    db.prepare(`DELETE FROM accounts WHERE id IN ${unused}`),
    ...cleanLeaving(env), ...cleanAuthors(env), cleanActivity(env), ...cleanProblems(env), ...cleanCrashes(env),
  ]);
  await cleanWorks(env);
}
