// What the app writes down when it crashes or stops answering. It asks before it sends that, unless someone said "always". The same crash
// from many phones is one entry with a count, for the super admins alone.
import { answer, once, quick, read, Refusal, sha, spend } from "./accounts.js";
import { superAdmin } from "./admin.js";
import { MARK } from "./counts.js";
import { lines } from "./messages.js";
import { line } from "./surveys.js";

const DAY = 86400_000, LARGEST = 120_000, LOG = 16_000, STEPS = 4000, TEXT = 1000;
/** crash: an error that nobody caught. freeze: the screen stopped answering. native: an error below the app. memory: Android needed the room. */
const KINDS = ["crash", "freeze", "native", "memory"];
const ABOUT = ["version", "code", "android", "phone", "chip", "lang", "layout", "memory", "ram", "space", "screen", "reading", "up", "took", "thread"];
/** How many a phone can send in a day, how many entries there can be, and how many reports of each are kept. */
const A_DAY = 10, MOST = 200, KEPT = 12, KEEP = 180 * DAY;
const OURS = /^(runiyomi|eu\.kanade|tachiyomi|mihon)\./;

/** "at a.b.Screen$open$1.invokeSuspend(Screen.kt:3)" is Screen.open. Null for what the compiler made. */
function frame(text) {
  const [, path] = /^\s*at ([^\s(]+)\(/.exec(text) ?? [], parts = path?.split(".") ?? [];
  if (parts.length < 2 || parts.some((part) => !part) || path.includes("SyntheticLambda")) return null;
  const [name, ...inner] = parts.at(-2).split("$"), around = inner.find((part) => /^[a-z]\w*$/.test(part) && part !== "lambda"), method = parts.at(-1).split("$")[0];
  if (!name || !method) return null;
  return { name: `${name}.${around ?? method}`, ours: OURS.test(path) };
}

/** What it's called, and what makes two of them the same: neither the line numbers nor the words of the error. */
export function place(what, log, about) {
  if (what === "memory") return { title: `Memory full in ${about.screen || "the app"}`, same: about.screen ?? "" };
  if (what === "native") {
    const where = /\blib[\w.+-]+\.so\b/.exec(log)?.[0];
    return { title: where ? `Native crash in ${where}` : "Native crash", same: where ?? "" };
  }
  // The screen's own thread comes first, and the cause of an error last.
  const part = what === "freeze" ? log.split(/\n\s*\n/)[0] : log.slice(Math.max(0, log.lastIndexOf("Caused by: ")));
  const all = part.split("\n").map(frame).filter(Boolean), ours = all.filter((one) => one.ours);
  const known = ours.length ? ours : what === "freeze" ? [] : log.split("\n").map(frame).filter((one) => one?.ours);
  const spots = [...new Set((known.length ? known : all).map(({ name }) => name))].slice(0, what === "freeze" ? 2 : 3);
  if (what === "freeze") return { title: spots.length ? `Stuck in ${spots[0]}` : "Stuck", same: spots.join(" ") };
  const error = part.replace(/^Caused by: /, "").split(/[\s:]/)[0].split(".").at(-1) || "Error";
  return { title: spots.length ? `${error} in ${spots[0]}` : error, same: [error, ...spots].join(" ") };
}

/** Whether version a is newer than b: 1.0.10 is newer than 1.0.9. */
const numbers = (version) => String(version ?? "").split("-")[0].split(".").map((part) => Number.parseInt(part, 10) || 0);
const newer = (a, b) => { const [x, y] = [numbers(a), numbers(b)]; for (let n = 0; n < 4; n++) if ((x[n] ?? 0) !== (y[n] ?? 0)) return (x[n] ?? 0) > (y[n] ?? 0); return false; };

const clean = (text) => (typeof text === "string" ? text.replace(/\r\n?/g, "\n").replace(/[^\P{Cc}\n\t]/gu, "") : "");
/** What happened is at the start of an error, and why it did often at its end. */
const short = (text) => (text.length <= LOG ? text : `${text.slice(0, LOG - 5100)}\n…\n${text.slice(-5000)}`);

function check(sent) {
  const { mark, sender, what, about } = sent, log = short(clean(sent.log).trim());
  if (!MARK.test(mark) || !MARK.test(sender) || !KINDS.includes(what) || !log) throw new Refusal(400, "wrong");
  const known = Object.fromEntries(ABOUT.filter((name) => typeof about?.[name] === "string").map((name) => [name, line(about[name].slice(0, 120), 120)]).filter(([, value]) => value));
  return { mark, sender, what, about: known, log, steps: clean(sent.steps).slice(0, STEPS), text: lines(clean(sent.text).slice(0, TEXT), TEXT) ?? "" };
}

async function tell(request, env) {
  const one = check(await read(request, LARGEST)), db = env.ACCOUNTS, now = Date.now(), who = one.sender;
  await quick(request, env);
  const [{ results: [there] }, { results: [blocked] }] = await db.batch([
    db.prepare("SELECT id FROM crash_reports WHERE mark = ?").bind(one.mark),
    db.prepare("SELECT sender FROM blocked WHERE sender = ?").bind(who),
  ]);
  // It got here before, and only the answer was lost. Who is blocked isn't told so.
  if (there || blocked) return answer(204);
  await once(request, env, "crash", { who, reason: "phone", most: A_DAY });
  await once(request, env, "crashes");
  await spend(env, 12);
  const { title, same } = place(one.what, one.log, one.about), spot = (await sha(`${one.what} ${same}`)).slice(0, 32), version = one.about.version ?? "";
  const old = await db.prepare("SELECT id, state, until FROM crashes WHERE spot = ?").bind(spot).first(), isBack = old?.state === "fixed" && newer(version, old.until);
  await db.batch([
    db.prepare(`INSERT INTO crashes (spot, what, title, state, made, since) SELECT ?1, ?2, ?3, 'open', ?4, ?4
      WHERE EXISTS (SELECT 1 FROM crashes WHERE spot = ?1) OR (SELECT COUNT(*) FROM crashes WHERE state = 'open') < ${MOST}
      ON CONFLICT (spot) DO UPDATE SET n = n + 1, since = ?4, state = CASE WHEN ?5 THEN 'open' ELSE state END,
        phones = phones + NOT EXISTS (SELECT 1 FROM crash_reports WHERE crash = crashes.id AND sender = ?6)`).bind(spot, one.what, title, now, isBack ? 1 : 0, who),
    db.prepare(`INSERT INTO crash_reports (crash, mark, sender, text, about, steps, log, made) SELECT id, ?2, ?3, ?4, ?5, ?6, ?7, ?8 FROM crashes WHERE spot = ?1`).bind(spot, one.mark, who, one.text, JSON.stringify(one.about), one.steps, one.log, now),
    db.prepare(`DELETE FROM crash_reports WHERE crash = (SELECT id FROM crashes WHERE spot = ?1) AND id NOT IN
      (SELECT id FROM crash_reports WHERE crash = (SELECT id FROM crashes WHERE spot = ?1) ORDER BY id DESC LIMIT ${KEPT})`).bind(spot),
  ]);
  return answer(204);
}

// ---- Only for super admins ----

async function list(request, env) {
  await superAdmin(request, env);
  const { results } = await env.ACCOUNTS.prepare(`SELECT id, what, title, state, note, until, n, phones, made, since,
    (SELECT json_group_array(json_object('text', text, 'version', json_extract(about, '$.version'))) FROM (SELECT text, about FROM crash_reports WHERE crash = crashes.id ORDER BY id DESC)) AS told FROM crashes ORDER BY since DESC, id DESC`).all();
  return answer(200, { crashes: results.map(({ told, until, ...one }) => {
    const all = JSON.parse(told), versions = [...new Set(all.map(({ version }) => version).filter(Boolean))].sort((a, b) => (newer(a, b) ? -1 : 1));
    return { ...one, came: one.state === "open" && until !== "", versions, texts: all.map(({ text }) => text).filter(Boolean) };
  }) });
}

async function one(request, env) {
  await superAdmin(request, env);
  const id = Number(new URL(request.url).searchParams.get("id"));
  if (!Number.isInteger(id)) throw new Refusal(400, "wrong");
  const { results } = await env.ACCOUNTS.prepare("SELECT text, about, steps, log, made FROM crash_reports WHERE crash = ? ORDER BY id DESC").bind(id).all();
  return answer(200, { reports: results.map((report) => ({ ...report, about: JSON.parse(report.about) })) });
}

/** The newest version that someone can have when a crash is ticked off as fixed. Only a newer one can show that it isn't. */
async function newest(request, env, id) {
  const { results } = await env.ACCOUNTS.prepare("SELECT json_extract(about, '$.version') AS version FROM crash_reports WHERE crash = ?").bind(id).all();
  const offered = await env.ASSETS.fetch(new Request(new URL("/releases.json", request.url))).then((res) => res.json()).catch(() => null);
  return [...results.map(({ version }) => version), offered?.version].filter((version) => typeof version === "string").reduce((a, b) => (newer(b, a) ? b : a), "0");
}

async function change(request, env) {
  await superAdmin(request, env);
  const { id, state, note } = await read(request, 8000), words = note === undefined ? null : lines(String(note), 1000);
  if (!Number.isInteger(id) || ![undefined, "open", "fixed"].includes(state)) throw new Refusal(400, "wrong");
  if (words === "" && String(note).trim()) throw new Refusal(400, "problem");
  const until = state === "fixed" ? await newest(request, env, id) : state === "open" ? "" : null;
  const { results } = await env.ACCOUNTS.prepare("UPDATE crashes SET state = COALESCE(?2, state), note = COALESCE(?3, note), until = COALESCE(?4, until) WHERE id = ?1 RETURNING id").bind(id, state ?? null, words, until).all();
  if (!results.length) throw new Refusal(409, "changed");
  return answer(204);
}

async function remove(request, env) {
  await superAdmin(request, env);
  const { id } = await read(request);
  if (!Number.isInteger(id)) throw new Refusal(400, "wrong");
  const [, { results }] = await env.ACCOUNTS.batch([env.ACCOUNTS.prepare("DELETE FROM crash_reports WHERE crash = ?").bind(id), env.ACCOUNTS.prepare("DELETE FROM crashes WHERE id = ? RETURNING id").bind(id)]);
  if (!results.length) throw new Refusal(409, "changed");
  return answer(204);
}

export const cleanCrashes = (env) => [
  env.ACCOUNTS.prepare("DELETE FROM crash_reports WHERE made <= ?").bind(Date.now() - KEEP),
  env.ACCOUNTS.prepare("DELETE FROM crashes WHERE since <= ?").bind(Date.now() - KEEP),
];

export const CRASH_ROUTES = { "POST /api/crash": tell, "GET /api/admin/crashes": list, "GET /api/admin/crash": one, "POST /api/admin/crash": change, "POST /api/admin/crash/remove": remove };
