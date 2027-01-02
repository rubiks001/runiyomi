// What users say is broken, told from inside the app, and a page for the super admins to tick it off. The app sends two random numbers:
// one for the report, to ask later whether it's fixed, and one for the phone, to notice someone who sends nonsense over and over.
import { address, answer, once, quick, read, Refusal, sha, spend, untilTomorrow } from "./accounts.js";
import { superAdmin } from "./admin.js";
import { MARK } from "./counts.js";
import { lines } from "./messages.js";
import { stored } from "./plans.js";
import { line } from "./surveys.js";

const DAY = 86400_000, LONGEST = 2000, LOG = 12_000, LARGEST = 60_000;
/** Crashes are written by the app, when someone taps "Send". */
export const KINDS = ["reading", "library", "sources", "downloads", "video", "translate", "account", "looks", "other", "crash"];
const ABOUT = ["version", "android", "phone", "lang", "layout"];
/** Room for this many open ones. The page shows the newest of each kind. */
const MOST_OPEN = 1000, SHOWN = 300, MOST_SERVER = 50;
/** How many one phone can send in a day, and as many crashes besides. The super admins choose. With 0 nobody can. */
const A_DAY = [0, 1, 2, 3, 5, 10], USUAL = 3, aDay = (env) => stored(env, "reports", USUAL);
const KEEP_SPAM = 30 * DAY, KEEP_FIXED = 180 * DAY;

/** The same words, however they're written. */
const plain = (text) => text.toLowerCase().replace(/[^\p{L}\p{N}]/gu, "");

/** Whether it reads like nobody meant it. @return why, or null. */
export function smells(text) {
  const links = text.match(/https?:\/\/|www\./gi)?.length ?? 0, letters = plain(text);
  if (links > 1) return "links";
  if (/(.)\1{11}/u.test(text.replace(/\s/g, "")) || new Set(letters).size < 4) return "noise";
  return null;
}

function check(sent) {
  const { mark, sender, kind, about = {}, log = "", mail = "" } = sent, text = lines(sent.text, LONGEST);
  if (!MARK.test(mark) || !MARK.test(sender) || !KINDS.includes(kind) || text.length < 10) throw new Refusal(400, "wrong");
  const known = Object.fromEntries(ABOUT.filter((name) => typeof about?.[name] === "string").map((name) => [name, line(about[name].slice(0, 80), 80)]).filter(([, value]) => value));
  // The start of a crash says what happened.
  const clean = typeof log === "string" ? log.slice(0, LOG).replace(/[^\P{Cc}\n\t]/gu, "") : "";
  return { mark, sender, kind, text, about: JSON.stringify(known), log: clean, mail: mail === "" ? "" : address(mail) };
}

async function tell(request, env) {
  const one = check(await read(request, LARGEST)), db = env.ACCOUNTS, now = Date.now(), who = one.sender;
  await quick(request, env);
  const [{ results: [there] }, { results: [blocked] }, { results: before }] = await db.batch([
    db.prepare("SELECT id FROM problems WHERE mark = ?").bind(one.mark),
    db.prepare("SELECT sender FROM blocked WHERE sender = ?").bind(who),
    db.prepare("SELECT text, state FROM problems WHERE sender = ? ORDER BY id DESC LIMIT 20").bind(who),
  ]);
  // It got here before, and only the answer was lost. Who is blocked isn't told so.
  if (there || blocked) return answer(204);
  const most = await aDay(env);
  if (!most) throw new Refusal(503, "off");
  await once(request, env, one.kind === "crash" ? "crash" : "problem", { who, reason: "phone", most });
  await once(request, env, "problems");
  await spend(env, 6);
  const isCrash = one.kind === "crash", why = before.length && before.every(({ state }) => state === "spam") ? "sender"
    : isCrash ? null : before.some(({ text }) => plain(text) === plain(one.text)) ? "again" : smells(one.text);
  const { results } = await db.prepare(`INSERT INTO problems (mark, sender, kind, text, about, log, mail, state, why, made, since)
    SELECT ?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?10 WHERE (SELECT COUNT(*) FROM problems WHERE state <> 'fixed') < ${MOST_OPEN} ON CONFLICT DO NOTHING RETURNING id`)
    .bind(one.mark, who, one.kind, one.text, one.about, one.log, one.mail, why ? "spam" : "open", why, now).all();
  if (!results.length) throw new Refusal(429, "everyone", untilTomorrow());
  return answer(204);
}

/** How the ones that this phone sent are going. Only who has the random number of a report can ask. */
async function news(request, env) {
  const { marks } = await read(request);
  if (!Array.isArray(marks) || marks.length > 20 || !marks.every((mark) => MARK.test(mark))) throw new Refusal(400, "wrong");
  await quick(request, env);
  const { results } = await env.ACCOUNTS.prepare("SELECT mark, state, answer FROM problems WHERE mark IN (SELECT value FROM json_each(?)) ORDER BY id DESC").bind(JSON.stringify(marks)).all();
  return answer(200, { problems: results.map(({ mark, state, answer: said }) => ({ mark, state: state === "fixed" ? "fixed" : "open", answer: said })) });
}

// ---- Only for super admins ----

async function list(request, env) {
  await superAdmin(request, env);
  const { results } = await env.ACCOUNTS.prepare(`SELECT p.id, kind, text, about, log, mail, state, why, note, answer, n, made, p.since, b.sender IS NOT NULL AS blocked,
    CASE WHEN kind = 'server' THEN 0 ELSE (SELECT COUNT(*) FROM problems o WHERE o.sender = p.sender AND o.id < p.id) END AS before
    FROM (SELECT *, ROW_NUMBER() OVER (PARTITION BY state ORDER BY since DESC, id DESC) AS place FROM problems) p LEFT JOIN blocked b ON b.sender = p.sender WHERE place <= ${SHOWN} ORDER BY p.since DESC, p.id DESC`).all();
  return answer(200, { aDay: await aDay(env), choices: A_DAY, problems: results.map((one) => ({ ...one, about: JSON.parse(one.about), blocked: Boolean(one.blocked) })) });
}

/** Changes what was sent along: the state, the own note, or the answer that the phone shows. */
async function change(request, env) {
  await superAdmin(request, env);
  const { id, state, note, answer: said } = await read(request, 8000), text = (value, most) => {
    if (value === undefined) return null;
    const clean = lines(value, most);
    if (!clean && String(value).trim()) throw new Refusal(400, "problem");
    return clean;
  };
  if (!Number.isInteger(id) || ![undefined, "open", "fixed", "spam"].includes(state)) throw new Refusal(400, "wrong");
  const { results } = await env.ACCOUNTS.prepare(`UPDATE problems SET since = CASE WHEN COALESCE(?2, state) = state THEN since ELSE ?5 END, why = CASE ?2 WHEN 'spam' THEN 'you' WHEN 'open' THEN NULL ELSE why END,
    state = COALESCE(?2, state), note = COALESCE(?3, note), answer = COALESCE(?4, answer) WHERE id = ?1 RETURNING id`).bind(id, state ?? null, text(note, 1000), text(said, 500), Date.now()).all();
  if (!results.length) throw new Refusal(409, "changed");
  return answer(204);
}

/** Nothing from this phone arrives any more, and what is open goes to the spam. */
async function block(request, env) {
  await superAdmin(request, env);
  const { id, block: on } = await read(request), db = env.ACCOUNTS, now = Date.now();
  const one = Number.isInteger(id) && await db.prepare("SELECT sender FROM problems WHERE id = ? AND kind <> 'server'").bind(id).first();
  if (!one) throw new Refusal(409, "changed");
  await db.batch(on ? [
    db.prepare("INSERT OR IGNORE INTO blocked VALUES (?, ?)").bind(one.sender, now),
    db.prepare("UPDATE problems SET state = 'spam', why = 'you', since = ? WHERE sender = ? AND state = 'open'").bind(now, one.sender),
  ] : [db.prepare("DELETE FROM blocked WHERE sender = ?").bind(one.sender)]);
  return answer(204);
}

async function limit(request, env) {
  await superAdmin(request, env);
  const { aDay: value } = await read(request);
  if (!A_DAY.includes(value)) throw new Refusal(400, "wrong");
  await env.ACCOUNTS.prepare("INSERT INTO settings VALUES ('reports', ?) ON CONFLICT DO UPDATE SET value = excluded.value").bind(JSON.stringify(value)).run();
  return answer(204);
}

async function empty(request, env) {
  await superAdmin(request, env);
  await env.ACCOUNTS.prepare("DELETE FROM problems WHERE state = 'spam'").run();
  return answer(204);
}

/** Writes down what went wrong on the server itself: once for each kind, and then how often. Must never make things worse. */
export async function own(env, where, error) {
  try {
    const text = `${where}\n${String(error?.message ?? error).slice(0, 300)}`, mark = `server ${(await sha(text)).slice(0, 32)}`, now = Date.now();
    await env.ACCOUNTS.prepare(`INSERT INTO problems (mark, sender, kind, text, about, log, mail, state, made, since)
      SELECT ?1, 'server', 'server', ?2, '{}', ?3, '', 'open', ?4, ?4 WHERE (SELECT COUNT(*) FROM problems WHERE kind = 'server' AND state = 'open') < ${MOST_SERVER}
      ON CONFLICT (mark) DO UPDATE SET n = n + 1, since = ?4, state = CASE state WHEN 'fixed' THEN 'open' ELSE state END WHERE since < ?4 - 1000 OR n < 100`).bind(mark, text, String(error?.stack ?? "").slice(0, 3000), now).run();
  } catch (again) { console.error("Couldn't be written down:", again); }
}

export const cleanProblems = (env) => [
  env.ACCOUNTS.prepare("DELETE FROM problems WHERE state = 'spam' AND since <= ?").bind(Date.now() - KEEP_SPAM),
  env.ACCOUNTS.prepare("DELETE FROM problems WHERE state = 'fixed' AND since <= ?").bind(Date.now() - KEEP_FIXED),
];

export const PROBLEM_ROUTES = {
  "POST /api/problem": tell, "POST /api/problem/news": news, "GET /api/admin/problems": list, "POST /api/admin/problem": change, "POST /api/admin/problem/block": block, "POST /api/admin/problems/empty": empty, "POST /api/admin/problems/limit": limit,
};
