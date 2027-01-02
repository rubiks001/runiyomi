// Authors: signing in, asking to publish, and what an admin decides: /api/author. An author's account has nothing to do with the
// account of a reader, even with the same address. Nobody can publish before an admin has confirmed them.
import { adminList, needs, superAdmin } from "./admin.js";
import { address, answer, byCode, byTicket, countEmail, doorOf, emailOn, left, maybe, newCode, NOTICES, once, quick, random, read, Refusal, returns, scramble, sha, spend, theirs, TOKEN } from "./accounts.js";
import { comeBack, forGood, GONE_AT, leave, LEFT } from "./leaving.js";
import { paused } from "./plans.js";
import { agree } from "./terms.js";
import { emptyBin } from "./works.js";
import { codeMail, decisionMail, known, requestMail, signedInMail } from "./mail.js";

/** How long someone stays signed in. A phone is one person's, so the app asks less often than a browser does. */
const DAY = 86400_000, STAY = DAY / 2, APP_STAY = 30 * DAY;
const TABS = 5, AGAIN = 30 * DAY, WAITING = 50, UNUSED = 90 * DAY;
/** The longest a request can be, in bytes. Some letters take up four. */
const LARGEST = 8000;
/** What an admin can decide, and from where. */
const DECISIONS = { yes: ["asked", "more", "no", "out"], more: ["asked"], no: ["asked", "more"], out: ["yes"] };

const at = (env, door) => env.ACCOUNTS.prepare("SELECT id FROM authors WHERE door = ?").bind(door).first();
const mailDoor = (env, email) => doorOf(env, "author email", email);
/** Before someone asked to publish, we don't have their address, and the account belongs to who can read its emails. */
const confirmDoor = (env, id, email) => doorOf(env, "author confirm", `${id} ${email}`);

async function sendCode(request, env) {
  if (!emailOn(env)) throw new Refusal(503, "off");
  await quick(request, env);
  const sent = await read(request), email = address(sent.email), door = await mailDoor(env, email);
  const code = await newCode(env, door, undefined, () => once(request, env, "code"));
  const kind = await at(env, door) ? (sent.new === true ? "have" : "in") : sent.new === true ? "up" : "none";
  if (!await codeMail(env, email, code, sent.lang, kind, "author")) throw new Refusal(502, "mail");
  return answer(204);
}

async function login(request, env, context) {
  await quick(request, env);
  if (!env.ACCOUNTS_KEY) throw new Refusal(503, "off");
  const sent = await read(request), db = env.ACCOUNTS, now = Date.now(), lang = known(sent.lang) ? sent.lang : "en";
  let proof = null;
  if (TOKEN.test(sent.ticket) && typeof sent.secret === "string") proof = await byTicket(env, sent, "author");
  else if (/^\d{6}$/.test(sent.code)) proof = await byCode(env, await mailDoor(env, address(sent.email)), sent);
  if (!proof) throw new Refusal(401, "code");

  let author = await at(env, proof.door);
  const made = !author;
  if (made && sent.new !== true) throw new Refusal(404, "none");
  const back = await returns(env, proof.door, sent);
  if (!await proof.use()) throw new Refusal(401, "code");
  await once(request, env, made ? "account" : "login");
  await spend(env, 11);
  if (made) {
    await db.prepare("INSERT OR IGNORE INTO authors (door, created, seen, lang) VALUES (?, ?, ?, ?)").bind(proof.door, now, now, lang).run();
    author = await at(env, proof.door);
  }
  const token = random();
  await db.batch([
    db.prepare("INSERT INTO author_sessions VALUES (?, ?, ?)").bind(await sha(token), author.id, now + (sent.app === true ? APP_STAY : STAY)),
    db.prepare(`DELETE FROM author_sessions WHERE author = ?1 AND token NOT IN (SELECT token FROM author_sessions WHERE author = ?1 ORDER BY expires DESC LIMIT ${TABS})`).bind(author.id),
    db.prepare("UPDATE authors SET seen = ?, lang = ? WHERE id = ?").bind(now, lang, author.id),
    // Also when it was deleted only just now: nobody can be signed in to an account that goes away.
    comeBack(env, proof.door),
  ]);
  if (sent.code && !sent.ticket && emailOn(env)) {
    context.waitUntil(notice(env, () => signedInMail(env, address(sent.email), lang, { made, device: sent.device, request, who: "author" })));
  }
  return answer(200, { token, made, back });
}

/** An email that nothing waits for, and that leaves enough for the codes. */
export async function notice(env, send) {
  try {
    if (emailOn(env) && await countEmail(env, NOTICES.aDay, NOTICES.aMonth)) await send();
  } catch (error) { console.error("An email about an author:", error); }
}

export async function who(request, env, limiter) {
  const token = /^Bearer (.*)$/.exec(request.headers.get("Authorization") ?? "")?.[1];
  if (!TOKEN.test(token)) throw new Refusal(401, "signed-out");
  const hash = await sha(token);
  await quick(request, env, hash, limiter);
  const found = await env.ACCOUNTS.prepare("SELECT authors.* FROM author_sessions JOIN authors ON id = author WHERE token = ? AND expires > ?").bind(hash, Date.now()).first();
  if (!found) throw new Refusal(401, "signed-out");
  return { author: found, hash };
}

async function logout(request, env) {
  const { author, hash } = await who(request, env), everywhere = new URL(request.url).searchParams.has("all");
  await env.ACCOUNTS.prepare(`DELETE FROM author_sessions WHERE ${everywhere ? "author" : "token"} = ?`).bind(everywhere ? author.id : hash).run();
  return answer(204);
}

/** Whether a request from here is a new one. Whoever was asked something can answer, also while new requests are paused. */
const starts = (state) => ["new", "no"].includes(state);

async function look(request, env) {
  const { state, email, pen, link, about, note, asked, decided } = (await who(request, env)).author;
  return answer(200, { state, email, pen, link, about, note, asked, again: state === "no" ? decided + AGAIN : null, paused: starts(state) && await paused(env) });
}

/** Deletes the account. Readers don't see its manga any more, and thirty days later everything is gone, see leaving.js. */
async function remove(request, env, context) {
  const { author } = await who(request, env), sent = await maybe(request), db = env.ACCOUNTS, { door } = author, used = author.state !== "new";
  const codes = [door, ...(author.email ? [await mailDoor(env, author.email), await confirmDoor(env, author.id, author.email)] : [])];
  await db.batch([
    ...codes.map((one) => db.prepare("DELETE FROM codes WHERE door = ?").bind(one)),
    db.prepare("DELETE FROM tickets WHERE door = ?").bind(door),
    db.prepare("DELETE FROM author_sessions WHERE author = ?").bind(author.id),
    used ? leave(env, door) : db.prepare("DELETE FROM authors WHERE id = ?").bind(author.id),
  ]);
  return used ? left(request, env, context, door, { lang: author.lang, ...sent }, author.email ?? await theirs(env, "author email", sent.email, door), "author") : answer(204);
}

// ---- Asking to publish ----

/** For who came with Google, as Google doesn't tell us an address. */
async function confirm(request, env) {
  if (!emailOn(env)) throw new Refusal(503, "off");
  const { author } = await who(request, env), sent = await read(request), email = address(sent.email);
  const code = await newCode(env, await confirmDoor(env, author.id, email), undefined, () => once(request, env, "code"));
  if (!await codeMail(env, email, code, sent.lang ?? author.lang, "confirm", "author")) throw new Refusal(502, "mail");
  return answer(204);
}

/** The code from that email. The address counts from then on, so the request itself needs no code any more. */
async function confirmed(request, env) {
  const { author } = await who(request, env), sent = await read(request), email = address(sent.email);
  const proof = /^\d{6}$/.test(sent.code) ? await byCode(env, await confirmDoor(env, author.id, email), sent) : null;
  if (!proof) throw new Refusal(401, "code");
  await spend(env, 2);
  if (!await proof.use()) throw new Refusal(401, "code");
  await env.ACCOUNTS.prepare("UPDATE authors SET email = ? WHERE id = ?").bind(email, author.id).run();
  return answer(204);
}

export const long = (text, least, most) => {
  const clean = typeof text === "string" ? text.normalize("NFC").replace(/[\p{Cc}\p{Cf}]/gu, (sign) => (sign === "\n" || sign === "\u200d" || sign === "\u200c" ? sign : "")).trim() : "";
  if (clean.length < least || clean.length > most) throw new Refusal(400, "wrong");
  return clean;
};
function website(text) {
  const typed = long(text, 1, 300), link = /^[^/:]+\.[^/:]+(\/|$)/.test(typed) ? `https://${typed}` : typed, url = URL.canParse(link) && new URL(link);
  if (!url || url.protocol !== "https:" || !url.hostname.includes(".") || url.username || url.password) throw new Refusal(400, "link");
  return url.href;
}

const mayAsk = ({ state, decided }) => {
  if (state === "no" && decided > Date.now() - AGAIN) throw new Refusal(429, "later", decided + AGAIN - Date.now());
  if (!["new", "more", "no"].includes(state)) throw new Refusal(409, "changed");
};

async function ask(request, env, context) {
  const { author } = await who(request, env), sent = await read(request, LARGEST), db = env.ACCOUNTS, now = Date.now();
  mayAsk(author);
  if (starts(author.state) && await paused(env)) throw new Refusal(503, "paused");
  const pen = long(sent.pen, 1, 40).replace(/\s+/g, " "), link = website(sent.link), about = long(sent.about, 10, 1200), email = address(sent.email);
  if (sent.mine !== true) throw new Refusal(400, "wrong");
  const accepted = agree(env, author.door, sent.terms);
  let proof = null;
  if (email !== author.email && await mailDoor(env, email) !== author.door) {
    proof = /^\d{6}$/.test(sent.code) ? await byCode(env, await confirmDoor(env, author.id, email), sent) : null;
    if (!proof) throw new Refusal(401, "code");
  }
  const waiting = `(SELECT COUNT(*) FROM authors WHERE state = 'asked' AND door NOT IN ${LEFT}) < ${WAITING}`;
  if (!await db.prepare(`SELECT 1 AS room WHERE ${waiting}`).first()) throw new Refusal(429, "waiting");
  await spend(env, 5);
  if (proof && !await proof.use()) throw new Refusal(401, "code");
  // The state once more, so that two tabs can't ask twice and nobody can slip past a decision.
  const { results } = await db.prepare(`UPDATE authors SET state = 'asked', pen = ?, link = ?, about = ?, email = ?, asked = ? WHERE id = ? AND state = ? AND ${waiting} RETURNING id`)
    .bind(pen, link, about, email, now, author.id, author.state).all();
  if (!results.length) throw new Refusal(409, "changed");
  await accepted.run();
  const [to] = adminList(env);
  if (to) context.waitUntil(notice(env, () => requestMail(env, to, { pen, link, about })));
  return answer(204);
}

// ---- What an admin sees and decides ----

async function requests(request, env) {
  const me = await needs(request, env, "authors");
  const { results } = await env.ACCOUNTS.prepare(`SELECT id, state, email, pen, link, about, asked, note, decided, by, lang, ${GONE_AT} AS leaving FROM authors a WHERE state <> 'new' AND pen IS NOT NULL AND (state <> 'asked' OR door NOT IN ${LEFT})
    ORDER BY state <> 'asked', CASE state WHEN 'asked' THEN asked ELSE -decided END LIMIT 300`).all();
  // Who decided is only for super admins, like the activity.
  if (!me.super) for (const author of results) delete author.by;
  return answer(200, { authors: results, ...(me.super && { super: true }) });
}

async function decide(request, env, context) {
  const me = await needs(request, env, "authors"), { id, state, note } = await read(request, LARGEST);
  if (!Number.isInteger(id) || !Object.hasOwn(DECISIONS, String(state))) throw new Refusal(400, "wrong");
  const reason = long(note ?? "", state === "yes" ? 0 : 1, 1000);
  const from = DECISIONS[state].map((one) => `'${one}'`).join();
  const db = env.ACCOUNTS, now = Date.now(), here = `id = ?5 AND pen IS NOT NULL AND state IN (${from})`, values = [state, reason || null, now, me.email, id];
  // First what is about to happen, in one step with it: neither is there without the other.
  const [, { results: [done] }] = await db.batch([
    db.prepare(`INSERT INTO activity (at, who, what, about, was, note) SELECT ?3, ?4, ?1, pen, state, ?2 FROM authors WHERE ${here}`).bind(...values),
    db.prepare(`UPDATE authors SET state = ?1, note = ?2, decided = ?3, by = ?4 WHERE ${here} RETURNING email, lang`).bind(...values),
  ]);
  if (!done) throw new Refusal(409, "changed");
  context.waitUntil(notice(env, () => decisionMail(env, done.email, done.lang, state, reason)));
  return answer(204);
}

/** Takes away a deleted account, with everything in it, before its thirty days are over. */
async function destroy(request, env, context) {
  const me = await superAdmin(request, env), { id } = await read(request), db = env.ACCOUNTS;
  if (!Number.isInteger(id)) throw new Refusal(400, "wrong");
  const author = await db.prepare(`SELECT door FROM authors WHERE id = ? AND door IN ${LEFT}`).bind(id).first();
  if (!author) throw new Refusal(409, "changed");
  // Each of them asks again whether it's still deleted, as its owner may be coming back right now.
  const [{ results: [done] }] = await db.batch([
    db.prepare(`INSERT INTO activity (at, who, what, about, was) SELECT ?, ?, 'destroy', pen, state FROM authors WHERE id = ? AND door IN ${LEFT} RETURNING id`).bind(Date.now(), me.email, id),
    db.prepare("DELETE FROM bin WHERE EXISTS (SELECT 1 FROM leaving WHERE door = ?2) AND ((kind = 'series' AND id IN (SELECT id FROM series WHERE author = ?1)) OR (kind = 'chapter' AND id IN (SELECT id FROM chapters WHERE series IN (SELECT id FROM series WHERE author = ?1))))").bind(id, author.door),
    ...forGood(env, `door = '${author.door}'`),
  ]);
  if (!done) throw new Refusal(409, "changed");
  context.waitUntil(emptyBin(env));
  return answer(204);
}

const unused = "FROM authors WHERE state IN ('new', 'more', 'no') AND seen < ?1 AND COALESCE(decided, 0) < ?1 ORDER BY id LIMIT 300";
/** Once a day, see accounts.js. Who was shut out stays known, without anything about them. */
export const cleanAuthors = (env) => [
  env.ACCOUNTS.prepare("DELETE FROM author_sessions WHERE expires <= ?").bind(Date.now()),
  env.ACCOUNTS.prepare(`DELETE FROM agreed WHERE door IN (SELECT door ${unused})`).bind(Date.now() - UNUSED),
  env.ACCOUNTS.prepare(`DELETE FROM authors WHERE id IN (SELECT id ${unused})`).bind(Date.now() - UNUSED),
];

export const AUTHOR_ROUTES = {
  "POST /api/author/code": sendCode, "POST /api/author/login": login, "POST /api/author/logout": logout, "GET /api/author": look, "DELETE /api/author": remove,
  "POST /api/author/confirm": confirm, "PUT /api/author/confirm": confirmed, "PUT /api/author/request": ask, "GET /api/admin/authors": requests, "POST /api/admin/decide": decide, "POST /api/admin/author/destroy": destroy,
};
