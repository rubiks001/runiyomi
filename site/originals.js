// What readers see of it: the manga that authors publish here, for the app's own source. Only what an admin has accepted, and nobody signs in.
import { answer, once, placeOf, quick, read, Refusal, spend, untilTomorrow } from "./accounts.js";
import { adminList } from "./admin.js";
import { long, notice } from "./authors.js";
import { today } from "./counts.js";
import { LEFT } from "./leaving.js";
import { reportMail } from "./mail.js";
import { adultOpen } from "./plans.js";
import { genreName, genres, isGenre } from "./shelves.js";
import { coverKey, pageKey, picture } from "./works.js";

const PAGE = 30, MOST_REPORTS = 500;
/** How many pages can be opened in a day. The worker has 100,000 requests a day for free, and signing in and updates need some too. */
const A_DAY = 60_000;
/** An opened chapter counts as at least this many, as it asks for the list and is written down. */
const LEAST = 20;
/** Everything that is written about a place is gone the day after, as in visits. */
const REASONS = { copied: "it’s copied from someone else", minors: "minors are shown sexually", people: "it shows a real person", label: "it should have an 18+ label", hate: "hate or threats", other: "something else" };

const asked = (request) => new URL(request.url).searchParams;
const whole = (text) => (/^\d{1,9}$/.test(text ?? "") ? Number(text) : 0);
const unknown = () => new Refusal(404, "unknown");
/** What readers can see at all. Looked up each time, so that whatever an admin takes away is gone at once. */
const FROM = "FROM series s JOIN authors a ON a.id = s.author", SEEN = `s.state = 'ok' AND a.state = 'yes' AND a.door NOT IN ${LEFT} AND (s.adult = 0 OR (SELECT value FROM settings WHERE name = 'adult') = 'true')`;
const OPEN = "EXISTS (SELECT 1 FROM chapters WHERE series = s.id AND state = 'open')";
const ORDERS = { updated: "s.updated DESC", new: "s.id DESC", title: "s.find", read: "(SELECT SUM(reads) FROM chapters WHERE series = s.id AND state = 'open') DESC" };

async function about(request, env) {
  const { results } = await env.ACCOUNTS.prepare(`SELECT DISTINCT s.lang ${FROM} WHERE ${SEEN} AND ${OPEN} AND s.adult = 0 ORDER BY s.lang`).all();
  return answer(200, { genres: genres(asked(request).get("in")), languages: results.map(({ lang }) => lang), adult: await adultOpen(env) }, { "Cache-Control": "public, max-age=3600" });
}

async function list(request, env) {
  const wanted = asked(request), page = Math.max(1, whole(wanted.get("page"))), q = (wanted.get("q") ?? "").normalize("NFC").trim().toLowerCase().slice(0, 100);
  const tests = [SEEN, OPEN], values = [], order = wanted.get("sort");
  if (!wanted.has("adult")) tests.push("s.adult = 0");
  if (q) { tests.push("(instr(s.find, ?) OR instr(lower(a.pen), ?))"); values.push(q, q); }
  if (wanted.get("lang")) { tests.push("s.lang = ?"); values.push(wanted.get("lang")); }
  for (const genre of wanted.getAll("genre").filter(isGenre)) { tests.push("instr(s.genres, ?)"); values.push(`,${genre},`); }
  const { results } = await env.ACCOUNTS.prepare(`SELECT s.id, s.title, a.pen, s.lang, s.adult, s.cover, s.updated ${FROM} WHERE ${tests.join(" AND ")}
    ORDER BY ${Object.hasOwn(ORDERS, String(order)) ? ORDERS[order] : ORDERS.updated}, s.id DESC LIMIT ${PAGE + 1} OFFSET ${(page - 1) * PAGE}`).bind(...values).all();
  return answer(200, { series: results.slice(0, PAGE).map((one) => ({ ...one, adult: Boolean(one.adult) })), more: results.length > PAGE }, { "Cache-Control": "public, max-age=60" });
}

async function series(request, env) {
  const id = whole(asked(request).get("id")), lang = asked(request).get("in"), db = env.ACCOUNTS;
  const [{ results: [found] }, { results: chapters }] = await db.batch([
    db.prepare(`SELECT s.id, s.title, a.pen, s.about, s.lang, s.genres, s.status, s.direction, s.adult, s.ai, s.cover, s.updated ${FROM} WHERE s.id = ? AND ${SEEN} AND ${OPEN}`).bind(id),
    db.prepare("SELECT id, number, name, opened AS at, json_array_length(sizes) AS pages FROM chapters WHERE series = ? AND state = 'open' ORDER BY number DESC").bind(id),
  ]);
  if (!found) throw unknown();
  return answer(200, { ...found, genres: found.genres.split(",").filter(isGenre).map((one) => genreName(one, lang)), adult: Boolean(found.adult), ai: Boolean(found.ai), chapters });
}

const chapterAt = async (env, id) => {
  const found = await env.ACCOUNTS.prepare(`SELECT c.id, json_array_length(c.sizes) AS pages ${FROM} JOIN chapters c ON c.series = s.id WHERE c.id = ? AND c.state = 'open' AND ${SEEN}`).bind(id).first();
  if (!found) throw unknown();
  return found;
};

/** Opening a chapter. Each place counts once a day for it, and only the number is kept. */
async function pages(request, env) {
  await quick(request, env, undefined, env.FAST);
  const { id, pages: n } = await chapterAt(env, whole(asked(request).get("chapter"))), db = env.ACCOUNTS, day = today();
  const { results } = await db.prepare(`INSERT INTO visits VALUES ('', ?1, 'pages', ?2) ON CONFLICT DO UPDATE SET n = n + ?2 WHERE n < ${A_DAY} RETURNING n`).bind(day, Math.max(LEAST, n)).all();
  if (!results.length) throw new Refusal(429, "everyone", untilTomorrow());
  const { results: [first] } = await db.prepare("INSERT INTO visits VALUES (?, ?, ?, 1) ON CONFLICT DO NOTHING RETURNING n").bind(await placeOf(request, env), day, `read ${id}`).all();
  if (first) await db.prepare("UPDATE chapters SET reads = reads + 1 WHERE id = ?").bind(id).run();
  return answer(200, { pages: n });
}

async function page(request, env) {
  const { id, pages: most } = await chapterAt(env, whole(asked(request).get("chapter"))), n = whole(asked(request).get("n"));
  if (!n || n > most) throw unknown();
  return picture(env, pageKey(id, n), "private, max-age=3600");
}
async function cover(request, env) {
  const id = whole(asked(request).get("series"));
  if (!await env.ACCOUNTS.prepare(`SELECT 1 AS there ${FROM} WHERE s.id = ? AND ${SEEN} AND ${OPEN}`).bind(id).first()) throw unknown();
  return picture(env, coverKey(id), "private, max-age=86400");
}

async function report(request, env, context) {
  const sent = await read(request, 4000), note = long(sent.note ?? "", 0, 500), db = env.ACCOUNTS;
  if (!Number.isInteger(sent.series) || !Object.hasOwn(REASONS, String(sent.reason))) throw new Refusal(400, "wrong");
  await quick(request, env);
  const found = await db.prepare(`SELECT s.title, a.pen ${FROM} WHERE s.id = ? AND ${SEEN} AND ${OPEN}`).bind(sent.series).first();
  if (!found) throw unknown();
  const chapter = Number.isInteger(sent.chapter) ? await db.prepare("SELECT id FROM chapters WHERE id = ? AND series = ?").bind(sent.chapter, sent.series).first() : null;
  await once(request, env, "report");
  await spend(env, 4);
  const { results: [first] } = await db.prepare("INSERT INTO visits VALUES (?, ?, ?, 1) ON CONFLICT DO NOTHING RETURNING n").bind(await placeOf(request, env), today(), `report ${sent.series}`).all();
  if (!first) return answer(204);
  const { results: [made] } = await db.prepare(`INSERT INTO reports (series, chapter, reason, note, made) SELECT ?1, ?2, ?3, ?4, ?5 WHERE (SELECT COUNT(*) FROM reports WHERE closed IS NULL) < ${MOST_REPORTS}
    RETURNING (SELECT COUNT(*) FROM reports WHERE series = ?1 AND closed IS NULL AND (?3 <> 'minors' OR reason = 'minors')) AS n`).bind(sent.series, chapter?.id ?? null, sent.reason, note, Date.now()).all();
  const [to] = adminList(env);
  // One email for each series until an admin has looked, and always one for the worst.
  if (to && made && made.n <= 1) context.waitUntil(notice(env, () => reportMail(env, to, { ...found, reason: REASONS[sent.reason], note })));
  return answer(204);
}

export const ORIGINALS_ROUTES = {
  "GET /api/originals/about": about, "GET /api/originals": list, "GET /api/originals/series": series, "GET /api/originals/pages": pages, "GET /api/originals/page": page,
  "GET /api/originals/cover": cover, "POST /api/originals/report": report,
};
