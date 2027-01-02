// What authors publish, and what admins decide about it. The pages are in a private bucket, and only this worker can read it.
// A chapter says how large its pages are before the first one is sent, and that room is taken at once. So nothing can go over a limit:
// not the 500 MB of an author, and not the 10 GB that are free for all of them together.
import { answer, once, read, Refusal, spend } from "./accounts.js";
import { adminList, needs, superAdmin } from "./admin.js";
import { long, notice, who } from "./authors.js";
import { LEFT, STAYS } from "./leaving.js";
import { binMail, waitingMail, workMail } from "./mail.js";
import { kindOf } from "./pictures.js";
import { adultOpen, uploadsOpen } from "./plans.js";
import { genres, isGenre, LANGS } from "./shelves.js";

const MB = 1e6, DAY = 86400_000, KEEP = 30 * DAY;
const PAGE = 5 * MB, PAGES = 200, CHAPTER = 30 * MB, COVER = MB, AUTHOR = 500 * MB, SERIES = 20;
/** R2 has 10 GB for free, and has no way to stop at that itself. */
const EVERYTHING = 9000 * MB;
/** In pixels. Long strips are fine, as long as a phone can open them. */
const SIDE = 16383, PIXELS = 50e6;
/** Of the writes that everyone has for a day. Each picture takes two, so it's also at most half a million pictures a month, and R2 has a million for free. */
const WRITES = 35_000;

const wrong = (reason = "wrong") => new Refusal(400, reason);
const unknown = () => new Refusal(404, "unknown");
const number = (text) => (/^\d{1,9}$/.test(text ?? "") ? Number(text) : 0);
const asked = (request, name) => number(new URL(request.url).searchParams.get(name));
export const pageKey = (chapter, n) => `chapter/${chapter}/${n}`;
export const coverKey = (series) => `cover/${series}`;

/** A picture from the bucket. It can't do anything but be looked at. */
export async function picture(env, key, cache = "private, no-store") {
  const file = await env.PAGES.get(key);
  if (!file) throw unknown();
  return new Response(file.body, { headers: { "Content-Type": file.httpMetadata?.contentType ?? "application/octet-stream", "Content-Length": String(file.size), "Cache-Control": cache, "X-Content-Type-Options": "nosniff", "Content-Security-Policy": "default-src 'none'" } });
}

async function pictureIn(request, most) {
  if (!(Number(request.headers.get("Content-Length")) <= most)) throw new Refusal(413, "large");
  const data = new Uint8Array(await request.arrayBuffer());
  if (data.length > most) throw new Refusal(413, "large");
  return data;
}
function checked(data) {
  const kind = kindOf(data);
  if (!kind || kind.width > SIDE || kind.height > SIDE || kind.width * kind.height > PIXELS) throw wrong("picture");
  return { httpMetadata: { contentType: kind.type } };
}

// ---- What authors do ----

/** Who is asking, if they have been confirmed as an author. */
async function pen(request, env) {
  const { author } = await who(request, env, env.FAST);
  if (author.state !== "yes") throw new Refusal(403, "author");
  return author;
}
/** The same, for whatever adds something. */
async function publisher(request, env) {
  const author = await pen(request, env);
  if (!await uploadsOpen(env)) throw new Refusal(503, "closed");
  return author;
}
async function mine(env, author, id) {
  const found = Number.isInteger(id) && await env.ACCOUNTS.prepare("SELECT * FROM series WHERE id = ? AND author = ? AND state <> 'gone'").bind(id, author.id).first();
  if (!found) throw unknown();
  return found;
}
const myChapter = async (env, author, id) => {
  const found = Number.isInteger(id) && await env.ACCOUNTS.prepare("SELECT c.*, s.title, s.cover, s.state AS of FROM chapters c JOIN series s ON s.id = series WHERE c.id = ? AND author = ? AND c.state <> 'gone' AND s.state <> 'gone'").bind(id, author.id).first();
  if (!found) throw unknown();
  return found;
};

/** The room an author has taken, or everyone together. Covers count as a whole megabyte, as they can be exchanged. */
const usedBy = (author) => `((SELECT COALESCE(SUM(size), 0) FROM chapters ${author ? `WHERE series IN (SELECT id FROM series WHERE author = ${author})` : ""}) + ${COVER} * (SELECT COUNT(*) FROM series ${author ? `WHERE author = ${author}` : ""}))`;
/** The same for an author, without what they deleted. */
const nowBy = (author) => `((SELECT COALESCE(SUM(size), 0) FROM chapters WHERE state <> 'gone' AND series IN (SELECT id FROM series WHERE author = ${author} AND state <> 'gone')) + ${COVER} * ${seriesOf(author)})`;
const seriesOf = (author) => `(SELECT COUNT(*) FROM series WHERE author = ${author} AND state <> 'gone')`;
/** Whether there is room for something. What was deleted stays a while, so together with that it can be twice as much, but not without end. */
const fits = (author, more) => `${nowBy(author)} + ${more} <= ${AUTHOR} AND ${usedBy(author)} + ${more} <= ${2 * AUTHOR} AND ${usedBy()} + ${more} <= ${EVERYTHING}`;
const labels = (one) => ({ ...one, genres: one.genres.split(",").filter(Boolean), adult: Boolean(one.adult), ai: Boolean(one.ai) });

async function works(request, env) {
  const { author } = await who(request, env, env.FAST), db = env.ACCOUNTS;
  const [{ results: series }, { results: chapters }, { results: [{ used }] }, { results: gone }] = await db.batch([
    db.prepare("SELECT id, title, about, lang, genres, status, direction, adult, ai, cover, state, note, updated FROM series WHERE author = ? AND state <> 'gone' ORDER BY updated DESC, id DESC").bind(author.id),
    db.prepare("SELECT id, series, number, name, state, note, json_array_length(sizes) AS pages, size, made, opened, reads FROM chapters WHERE state <> 'gone' AND series IN (SELECT id FROM series WHERE author = ? AND state <> 'gone') ORDER BY number DESC, id DESC").bind(author.id),
    db.prepare(`SELECT ${nowBy("?1")} AS used`).bind(author.id),
    db.prepare(binned("b.kind, b.id, s.title, c.number, c.name", "AND s.author = ?")).bind(author.id),
  ]);
  const [open, adult] = await Promise.all([uploadsOpen(env), adultOpen(env)]), lang = new URL(request.url).searchParams.get("lang");
  return answer(200, {
    open: open && author.state === "yes", adult, used, most: AUTHOR, limits: { page: PAGE, pages: PAGES, chapter: CHAPTER, cover: COVER, side: SIDE, pixels: PIXELS }, genres: genres(lang), langs: LANGS(), gone,
    series: series.map((one) => ({ ...labels(one), chapters: chapters.filter((chapter) => chapter.series === one.id) })),
  });
}

/** What was sent about a series, if all of it makes sense. */
async function described(env, sent, old) {
  const title = long(sent.title, 1, 100).replace(/\s+/g, " "), about = long(sent.about, 1, 2000), { genres: kinds, adult, ai } = sent;
  if (!LANGS().includes(sent.lang) || !["ongoing", "complete", "paused"].includes(sent.status) || !["rtl", "ltr", "strip"].includes(sent.direction)) throw wrong();
  if (!Array.isArray(kinds) || kinds.length > 6 || !kinds.every(isGenre) || typeof adult !== "boolean" || typeof ai !== "boolean") throw wrong();
  if (adult && !old?.adult && !await adultOpen(env)) throw new Refusal(403, "adult");
  // An admin may have put it there.
  if (!adult && old?.adult) throw new Refusal(403, "label");
  return [title, about, sent.lang, `,${[...new Set(kinds)].join()},`, sent.status, sent.direction, Number(adult), Number(ai), title.toLowerCase()];
}

async function add(request, env) {
  const author = await publisher(request, env), values = await described(env, await read(request, 12_000)), now = Date.now();
  await spend(env, 3, WRITES);
  const { results: [made] } = await env.ACCOUNTS.prepare(`INSERT INTO series (title, about, lang, genres, status, direction, adult, ai, find, author, since, made)
    SELECT ?, ?, ?, ?, ?, ?, ?, ?, ?, ?10, ?11, ?11 WHERE ${seriesOf("?10")} < ${SERIES} AND ${fits("?10", COVER)} RETURNING id`).bind(...values, author.id, now).all();
  if (!made) throw new Refusal(429, "most");
  return answer(200, { id: made.id });
}

async function change(request, env, context) {
  const author = await publisher(request, env), sent = await read(request, 12_000), old = await mine(env, author, sent.id), db = env.ACCOUNTS;
  if (old.state === "out") throw new Refusal(403, "out");
  const values = await described(env, sent, old), again = sent.adult && !old.adult;
  await spend(env, 3, WRITES);
  const [, { results }] = await db.batch([
    db.prepare("UPDATE series SET title = ?, about = ?, lang = ?, genres = ?, status = ?, direction = ?, adult = ?, ai = ?, find = ? WHERE id = ? AND state = 'ok'").bind(...values, old.id),
    // Every 18+ series is looked at by an admin, so this one starts over.
    db.prepare("UPDATE chapters SET state = 'waiting', since = ? WHERE ? AND series = ? AND state = 'open' RETURNING number").bind(Date.now(), Number(again), old.id),
    db.prepare("UPDATE bin SET was = 'waiting' WHERE ? AND kind = 'chapter' AND was = 'open' AND id IN (SELECT id FROM chapters WHERE series = ?)").bind(Number(again), old.id),
  ]);
  if (results.length) tellAdmin(env, context, { title: values[0], pen: author.pen, number: Math.min(...results.map((one) => one.number)) });
  return answer(204);
}

async function setCover(request, env) {
  const author = await publisher(request, env), { id, state } = await mine(env, author, asked(request, "series"));
  if (state === "out") throw new Refusal(403, "out");
  const data = await pictureIn(request, COVER), kind = checked(data);
  await spend(env, 1, WRITES);
  await env.PAGES.put(coverKey(id), data, kind);
  const { results } = await env.ACCOUNTS.prepare("UPDATE series SET cover = ? WHERE id = ? AND state = 'ok' RETURNING id").bind(Date.now(), id).all();
  if (!results.length) await env.PAGES.delete(coverKey(id));
  return answer(204);
}
async function myCover(request, env) {
  const { id } = await mine(env, await pen(request, env), asked(request, "series"));
  return picture(env, coverKey(id));
}

const numbered = (value) => {
  if (typeof value !== "number" || !(value >= 0 && value < 100_000) || Math.abs(Math.round(value * 100) - value * 100) > 1e-6) throw wrong("number");
  return Math.round(value * 100) / 100;
};
const named = (text) => long(text ?? "", 0, 80).replace(/\s+/g, " ");
/** Whether this number is taken. One that an admin refused can be sent again. */
const TAKEN = "EXISTS (SELECT 1 FROM chapters WHERE series = ?1 AND number = ?2 AND state NOT IN ('no', 'gone') AND id <> ?3)";
/** For a new chapter: one that was cut off while it was sent is no obstacle, the new one takes its place. */
const SENT = TAKEN.replace("'no', ", "'no', 'up', ");

/** Takes the room for a chapter. Its pages follow one by one, and then done. */
async function begin(request, env, context) {
  const author = await publisher(request, env), sent = await read(request, 4000), series = await mine(env, author, sent.series), db = env.ACCOUNTS, now = Date.now();
  if (series.state === "out") throw new Refusal(403, "out");
  const at = numbered(sent.number), name = named(sent.name), { sizes } = sent;
  if (!Array.isArray(sizes) || !sizes.length || !sizes.every((size) => Number.isInteger(size) && size > 0)) throw wrong();
  if (sizes.length > PAGES) throw new Refusal(413, "pages");
  const size = sizes.reduce((all, one) => all + one, 0);
  if (size > CHAPTER || sizes.some((one) => one > PAGE)) throw new Refusal(413, "large");
  if (await db.prepare(`SELECT 1 AS there WHERE ${SENT}`).bind(series.id, at, 0).first()) throw new Refusal(409, "there");
  await spend(env, 5, WRITES);
  await once(request, env, "chapter", { who: author.id, reason: "chapters" });
  const [{ results: [made] }, { results: old }] = await db.batch([
    db.prepare(`INSERT INTO chapters (series, number, name, sizes, size, made, since) SELECT ?1, ?2, ?4, ?6, ?5, ?7, ?7 WHERE NOT ${SENT} AND ${fits("?8", "?5")} RETURNING id`)
      .bind(series.id, at, 0, name, size, JSON.stringify(sizes), now, author.id),
    db.prepare(`UPDATE chapters SET state = 'gone' WHERE series = ?1 AND number = ?2 AND state = 'up'
      AND id < (SELECT MAX(id) FROM chapters WHERE series = ?1 AND number = ?2 AND state = 'up') RETURNING id`).bind(series.id, at),
  ]);
  if (old.length) context.waitUntil(emptyBin(env));
  if (made) return answer(200, { id: made.id });
  const { used } = await db.prepare(`SELECT ${nowBy("?1")} AS used`).bind(author.id).first();
  throw new Refusal(507, used + size > AUTHOR ? "room" : "full");
}

async function setPage(request, env) {
  const author = await publisher(request, env), data = await pictureIn(request, PAGE), n = asked(request, "n");
  // Looked up after the page has arrived, so that one sent slowly can't get into a chapter that an admin has seen by then.
  const chapter = await myChapter(env, author, asked(request, "chapter"));
  if (chapter.state !== "up") throw new Refusal(409, "changed");
  if (JSON.parse(chapter.sizes)[n - 1] !== data.length) throw wrong();
  const kind = checked(data), key = pageKey(chapter.id, n);
  await spend(env, 1, WRITES);
  await env.PAGES.put(key, data, kind);
  const still = await env.ACCOUNTS.prepare("SELECT state FROM chapters WHERE id = ?").bind(chapter.id).first();
  if (!still || still.state === "gone") { await env.PAGES.delete(key); throw new Refusal(409, "changed"); }
  return answer(204);
}
async function myPage(request, env) {
  const { id } = await myChapter(env, await pen(request, env), asked(request, "chapter"));
  return picture(env, pageKey(id, asked(request, "n")));
}

/** Whether readers already see something by this author, or in this series. Then an admin has looked at it before. */
const SEEN = (test) => `EXISTS (SELECT 1 FROM chapters c JOIN series s ON s.id = c.series WHERE c.state = 'open' AND s.state = 'ok' AND ${test})`;

/** Every page is there. Readers see the chapter now, or after an admin has looked at it. */
async function done(request, env, context) {
  const author = await publisher(request, env), chapter = await myChapter(env, author, (await read(request)).id), db = env.ACCOUNTS, now = Date.now();
  if (chapter.state !== "up") throw new Refusal(409, "changed");
  if (chapter.of === "out") throw new Refusal(403, "out");
  if (!chapter.cover) throw new Refusal(409, "cover");
  await spend(env, 4, WRITES);
  const { objects } = await env.PAGES.list({ prefix: `chapter/${chapter.id}/`, limit: PAGES });
  const there = new Map(objects.map((one) => [one.key, one.size]));
  if (!JSON.parse(chapter.sizes).every((size, at) => there.get(pageKey(chapter.id, at + 1)) === size)) throw new Refusal(409, "missing");
  const [{ results: [sent] }] = await db.batch([db.prepare(`UPDATE chapters SET since = ?2, state = CASE WHEN ${SEEN("s.author = ?3")} AND (NOT (SELECT adult FROM series WHERE id = ?4) OR ${SEEN("s.id = ?4")}) THEN 'open' ELSE 'waiting' END
    WHERE id = ?1 AND state = 'up' RETURNING state`).bind(chapter.id, now, author.id, chapter.series),
    opened(env, chapter.id, now, "AND state = 'open'"), db.prepare("UPDATE chapters SET opened = ?2 WHERE id = ?1 AND state = 'open' AND opened IS NULL").bind(chapter.id, now)]);
  if (!sent) throw new Refusal(409, "changed");
  if (sent.state !== "open") {
    const { n } = await db.prepare("SELECT COUNT(*) AS n FROM chapters c JOIN series s ON s.id = series WHERE c.state = 'waiting' AND author = ?").bind(author.id).first();
    if (n === 1) tellAdmin(env, context, { title: chapter.title, pen: author.pen, number: chapter.number });
  }
  return answer(200, { state: sent.state });
}
/** Readers see it for the first time, which puts the series at the top. */
const opened = (env, chapter, now, more = "") => env.ACCOUNTS.prepare(`UPDATE series SET updated = ?2 WHERE id = (SELECT series FROM chapters WHERE id = ?1 AND opened IS NULL ${more})`).bind(chapter, now);
function tellAdmin(env, context, about) {
  const [to] = adminList(env);
  if (to) context.waitUntil(notice(env, () => waitingMail(env, to, about)));
}

async function rename(request, env) {
  const author = await publisher(request, env), sent = await read(request), chapter = await myChapter(env, author, sent.id), at = numbered(sent.number);
  await spend(env, 1, WRITES);
  const { results } = await env.ACCOUNTS.prepare(`UPDATE chapters SET number = ?2, name = ?4 WHERE id = ?3 AND NOT ${TAKEN} RETURNING id`).bind(chapter.series, at, chapter.id, named(sent.name)).all();
  if (!results.length) throw new Refusal(409, "there");
  return answer(204);
}

// ---- Deleting ----

/** What was deleted and can come back, with when it's gone for good. A chapter of a deleted series comes back with that, so it isn't there itself. */
const binned = (what, more = "") => `SELECT ${what}, b.at + ${STAYS} AS until FROM bin b LEFT JOIN chapters c ON b.kind = 'chapter' AND c.id = b.id JOIN series s ON s.id = COALESCE(c.series, b.id) JOIN authors a ON a.id = s.author
  WHERE (b.kind = 'series' OR (c.id IS NOT NULL AND s.state <> 'gone')) ${more} ORDER BY b.at DESC, b.id DESC LIMIT 300`;
const KINDS = { series: "series", chapter: "chapters" };
const inBin = (kind, id) => `EXISTS (SELECT 1 FROM bin WHERE kind = '${kind}' AND id = ${id})`;

/** Takes it from readers at once, and from us in thirty days. What an admin had refused or removed has had some of them already. */
async function toBin(env, kind, id) {
  const table = KINDS[kind], db = env.ACCOUNTS, [{ results: [kept] }] = await db.batch([
    db.prepare(`INSERT OR IGNORE INTO bin SELECT '${kind}', id, state, CASE WHEN state IN ('no', 'out') THEN since ELSE ${Date.now()} END FROM ${table} WHERE id = ? AND state NOT IN ('up', 'gone') RETURNING at`).bind(id),
    db.prepare(`UPDATE ${table} SET state = 'gone' WHERE id = ?`).bind(id),
  ]);
  return kept && kept.at + STAYS;
}
/** Also works while uploading is closed: what someone made is theirs to take back. */
async function dropChapter(request, env, context) {
  const { id } = await myChapter(env, await pen(request, env), asked(request, "id"));
  const until = await toBin(env, "chapter", id);
  if (until) return answer(200, { until });
  context.waitUntil(emptyBin(env));
  return answer(204);
}
async function dropSeries(request, env, context) {
  const { id, title } = await mine(env, await pen(request, env), asked(request, "id")), until = await toBin(env, "series", id);
  if (!until) throw unknown();
  const to = await env.ACCOUNTS.prepare(AUTHOR_OF).bind(id).first();
  // In case it was someone else.
  if (to?.email) context.waitUntil(notice(env, () => binMail(env, to.email, to.lang, { title, until })));
  return answer(200, { until });
}

/** Brings back what its author deleted, as it was. */
async function back(request, env) {
  const author = await pen(request, env), { kind, id } = await read(request), db = env.ACCOUNTS;
  if (!Object.hasOwn(KINDS, String(kind)) || !Number.isInteger(id)) throw wrong();
  const one = await db.prepare(kind === "series" ? `SELECT (SELECT COALESCE(SUM(size), 0) FROM chapters WHERE series = s.id AND state <> 'gone') + ${COVER} AS size FROM series s WHERE id = ? AND author = ? AND state = 'gone' AND ${inBin(kind, "s.id")}`
    : `SELECT c.size, c.series, c.number, b.was FROM chapters c JOIN series s ON s.id = c.series JOIN bin b ON b.kind = 'chapter' AND b.id = c.id WHERE c.id = ? AND s.author = ? AND c.state = 'gone' AND s.state <> 'gone'`).bind(id, author.id).first();
  if (!one) throw unknown();
  await spend(env, 3, WRITES);
  const table = KINDS[kind], room = `${nowBy("?4")} + ?5 <= ${AUTHOR}`, free = kind === "series" ? `${seriesOf("?4")} < ${SERIES}` : one.was === "no" ? "?1 = ?1 AND ?2 = ?2" : `NOT ${TAKEN}`;
  const [{ results: [done] }] = await db.batch([
    db.prepare(`UPDATE ${table} SET state = (SELECT was FROM bin WHERE kind = '${kind}' AND id = ?3) WHERE id = ?3 AND state = 'gone' AND ${inBin(kind, "?3")} AND ${room} AND ${free} RETURNING id`)
      .bind(one.series ?? 0, one.number ?? 0, id, author.id, one.size),
    db.prepare(`DELETE FROM bin WHERE kind = '${kind}' AND id = ?1 AND EXISTS (SELECT 1 FROM ${table} WHERE id = ?1 AND state <> 'gone')`).bind(id),
  ]);
  if (done) return answer(204);
  const { fit } = await db.prepare(`SELECT ${nowBy("?1")} + ?2 <= ${AUTHOR} AS fit`).bind(author.id, one.size).first();
  throw !fit ? new Refusal(507, "room") : kind === "series" ? new Refusal(429, "most") : new Refusal(409, "there");
}

/** Deletes the files first and what we know about them last, so that files still count for as long as they're there. */
export async function emptyBin(env) {
  const db = env.ACCOUNTS, remove = (table, ids, more = "") => db.prepare(`DELETE FROM ${table} WHERE ${more}id IN (SELECT value FROM json_each(?))`).bind(JSON.stringify(ids));
  try {
    for (let round = 0; round < 4; round++) {
      const { results } = await db.prepare(`SELECT c.id, json_array_length(sizes) AS pages FROM chapters c LEFT JOIN series s ON s.id = series WHERE s.id IS NULL OR (c.state = 'gone' AND NOT ${inBin("chapter", "c.id")}) OR (s.state = 'gone' AND NOT ${inBin("series", "s.id")}) LIMIT 50`).all();
      if (!results.length) break;
      const keys = results.flatMap(({ id, pages }) => Array.from({ length: pages }, (_, at) => pageKey(id, at + 1)));
      for (let at = 0; at < keys.length; at += 1000) await env.PAGES.delete(keys.slice(at, at + 1000));
      const ids = results.map((one) => one.id);
      await db.batch([remove("chapters", ids), remove("bin", ids, "kind = 'chapter' AND ")]);
    }
    const { results } = await db.prepare(`SELECT id FROM series WHERE state = 'gone' AND NOT ${inBin("series", "series.id")} AND NOT EXISTS (SELECT 1 FROM chapters WHERE series = series.id) LIMIT 500`).all(), ids = results.map((one) => one.id);
    if (!ids.length) return;
    await env.PAGES.delete(ids.map(coverKey));
    await db.batch([db.prepare("DELETE FROM reports WHERE series IN (SELECT value FROM json_each(?))").bind(JSON.stringify(ids)), remove("series", ids)]);
  } catch (error) { console.error("Deleting from the bucket, tried again tomorrow:", error); }
}

/** Once a day, see accounts.js. */
export async function cleanWorks(env) {
  const now = Date.now(), db = env.ACCOUNTS, old = now - KEEP;
  await db.batch([
    db.prepare("DELETE FROM bin WHERE at <= ?1 OR (kind = 'series' AND id IN (SELECT s.id FROM series s LEFT JOIN authors a ON a.id = s.author WHERE a.id IS NULL OR (a.state = 'out' AND decided <= ?1)))").bind(now - STAYS),
    db.prepare("UPDATE chapters SET state = 'gone' WHERE (state = 'up' AND made <= ?) OR (state = 'no' AND since <= ?)").bind(now - DAY, old),
    db.prepare("UPDATE series SET state = 'gone' WHERE state <> 'gone' AND ((state = 'out' AND since <= ?1) OR NOT EXISTS (SELECT 1 FROM authors WHERE id = author AND (state <> 'out' OR decided > ?1)))").bind(old),
    db.prepare("DELETE FROM reports WHERE closed <= ?").bind(old),
  ]);
  await emptyBin(env);
}

// ---- What admins see and decide ----

const OF_BIN = (sum) => `(SELECT COALESCE(${sum}, 0) FROM chapters WHERE CASE b.kind WHEN 'chapter' THEN id = b.id ELSE series = b.id AND state <> 'gone' END)`;
const ABOUT = "s.title, s.adult, s.ai, s.lang, s.cover, a.pen";
async function desk(request, env) {
  const me = await needs(request, env, "works"), db = env.ACCOUNTS;
  const [{ results: waiting }, { results: told }, { results: series }, { results: [{ used }] }, { results: gone }] = await db.batch([
    db.prepare(`SELECT c.id, c.number, c.name, json_array_length(c.sizes) AS pages, c.size, c.since, s.id AS series, s.about, ${ABOUT}, NOT ${SEEN("s.author = a.id")} AS first
      FROM chapters c JOIN series s ON s.id = c.series JOIN authors a ON a.id = s.author WHERE c.state = 'waiting' AND s.state = 'ok' AND a.state = 'yes' AND a.door NOT IN ${LEFT} ORDER BY s.id, c.number LIMIT 200`),
    db.prepare(`SELECT r.id, r.series, r.reason, r.note, r.made, c.number, r.chapter, s.state, ${ABOUT} FROM reports r JOIN series s ON s.id = r.series JOIN authors a ON a.id = s.author LEFT JOIN chapters c ON c.id = r.chapter WHERE closed IS NULL AND s.state <> 'gone' ORDER BY r.id LIMIT 300`),
    db.prepare(`SELECT s.id, s.state, s.note, s.updated, ${ABOUT}, CASE WHEN a.door IN ${LEFT} THEN 'leaving' ELSE a.state END AS author, COUNT(c.id) AS chapters, COALESCE(SUM(c.reads), 0) AS reads, COALESCE(SUM(c.size), 0) AS size
      FROM series s JOIN authors a ON a.id = s.author LEFT JOIN chapters c ON c.series = s.id AND c.state <> 'gone' WHERE s.state <> 'gone' GROUP BY s.id ORDER BY s.updated DESC, s.id DESC LIMIT 300`),
    db.prepare(`SELECT ${usedBy()} AS used`),
    db.prepare(binned(`b.kind, b.id, s.title, a.pen, c.number, c.name, ${OF_BIN("SUM(json_array_length(sizes))")} AS pages, ${OF_BIN("SUM(size)")} AS size`)),
  ]);
  const flags = (one) => ({ ...one, adult: Boolean(one.adult), ai: Boolean(one.ai) });
  const reports = Object.values(Object.groupBy(told, (one) => one.series)).map((all) => {
    const { series: id, title, pen: by, state, adult, cover } = all[0];
    return { series: id, title, pen: by, state, adult: Boolean(adult), cover, all: all.map(({ id: report, reason, note, made, number: at, chapter }) => ({ id: report, reason, note, made, number: at, chapter })) };
  });
  return answer(200, { waiting: waiting.map((one) => ({ ...flags(one), first: Boolean(one.first) })), reports, series: series.map(flags), used, most: EVERYTHING, open: await uploadsOpen(env), adult: await adultOpen(env), ...(me.super && { gone }) });
}

async function one(request, env) {
  const me = await needs(request, env, "works");
  const db = env.ACCOUNTS, id = asked(request, "series");
  const [{ results: [series] }, { results: chapters }] = await db.batch([
    db.prepare(`SELECT s.id, s.about, s.genres, s.status, s.direction, s.state, s.note, ${ABOUT} FROM series s JOIN authors a ON a.id = s.author WHERE s.id = ? AND s.state <> 'gone'`).bind(id),
    db.prepare("SELECT id, number, name, state, note, json_array_length(sizes) AS pages, size, since, reads FROM chapters WHERE series = ? AND state NOT IN ('gone', 'up') ORDER BY number DESC, id DESC").bind(id),
  ]);
  if (!series) throw unknown();
  return answer(200, { ...labels(series), chapters, ...(me.super && { super: true }) });
}
async function adminPage(request, env) {
  await needs(request, env, "works");
  return picture(env, pageKey(asked(request, "chapter"), asked(request, "n")));
}
async function adminCover(request, env) {
  await needs(request, env, "works");
  return picture(env, coverKey(asked(request, "series")));
}

const log = (env, me, what) => `INSERT INTO activity (at, who, what, about, was, note) SELECT ${Date.now()}, ?1, '${what}'`;
const AUTHOR_OF = "SELECT s.title, a.email, a.lang FROM series s JOIN authors a ON a.id = s.author WHERE s.id = ?";
async function tellAuthor(env, context, series, kind, more = {}) {
  const found = await env.ACCOUNTS.prepare(AUTHOR_OF).bind(series).first();
  if (found?.email) context.waitUntil(notice(env, () => workMail(env, found.email, found.lang, kind, { title: found.title, ...more })));
}

/** Lets readers see a chapter, or not, or not any more. */
async function decide(request, env, context) {
  const me = await needs(request, env, "works"), { chapter, state, note } = await read(request, 8000), yes = state === "open", db = env.ACCOUNTS, now = Date.now();
  if (!Number.isInteger(chapter) || !["open", "no"].includes(state)) throw wrong();
  const reason = yes ? null : long(note, 1, 1000);
  // Another one with its number may have taken its place since it was refused.
  const here = `chapters.id = ?2 AND chapters.state IN (${yes ? "'waiting', 'no'" : "'waiting', 'open'"}) AND NOT EXISTS (SELECT 1 FROM chapters o WHERE o.series = chapters.series AND o.number = chapters.number AND o.id <> chapters.id AND o.state NOT IN ('no', 'gone'))`;
  const results = await db.batch([
    db.prepare(`${log(env, me, yes ? "work-yes" : "work-no")}, (SELECT title FROM series WHERE id = chapters.series) || ', chapter ' || printf('%.9g', number), state, ?3 FROM chapters WHERE ${here}`).bind(me.email, chapter, reason),
    ...(yes ? [opened(env, chapter, now)] : []),
    db.prepare(`UPDATE chapters SET state = ?1, note = ?3, since = ${now}, opened = ${yes ? `COALESCE(opened, ${now})` : "opened"} WHERE ${here} RETURNING series, number`).bind(state, chapter, reason),
  ]);
  const [changed] = results.at(-1).results;
  if (!changed) throw new Refusal(409, "changed");
  await tellAuthor(env, context, changed.series, yes ? "work_yes" : "work_no", { number: changed.number, note: reason });
  return answer(204);
}

const close = (env, series) => env.ACCOUNTS.prepare("UPDATE reports SET closed = ? WHERE series = ? AND closed IS NULL").bind(Date.now(), series);

/** Takes a whole series away from readers at once, or gives it back. */
async function decideSeries(request, env, context) {
  const me = await needs(request, env, "works"), { series, state, note } = await read(request, 8000), out = state === "out", db = env.ACCOUNTS;
  if (!Number.isInteger(series) || !["ok", "out"].includes(state)) throw wrong();
  const reason = out ? long(note, 1, 1000) : null, from = out ? "ok" : "out";
  const [, { results: [changed] }] = await db.batch([
    db.prepare(`${log(env, me, out ? "work-out" : "work-back")}, title, state, ?3 FROM series WHERE id = ?2 AND state = '${from}'`).bind(me.email, series, reason),
    db.prepare(`UPDATE series SET state = ?1, note = ?3, since = ${Date.now()} WHERE id = ?2 AND state = '${from}' RETURNING id`).bind(state, series, reason),
    ...(out ? [close(env, series)] : []),
  ]);
  if (!changed) throw new Refusal(409, "changed");
  await tellAuthor(env, context, series, out ? "work_out" : "work_back", { note: reason });
  return answer(204);
}

async function label(request, env) {
  const me = await needs(request, env, "works"), { series, adult } = await read(request), db = env.ACCOUNTS;
  if (!Number.isInteger(series) || typeof adult !== "boolean") throw wrong();
  await db.batch([
    db.prepare(`${log(env, me, "work-adult")}, title, '${adult ? "no" : "yes"}', '${adult ? "yes" : "no"}' FROM series WHERE id = ?2 AND adult <> ?3`).bind(me.email, series, Number(adult)),
    db.prepare("UPDATE series SET adult = ? WHERE id = ?").bind(Number(adult), series),
  ]);
  return answer(204);
}

async function closeReports(request, env) {
  const me = await needs(request, env, "works"), { series } = await read(request), db = env.ACCOUNTS;
  if (!Number.isInteger(series)) throw wrong();
  await db.batch([
    db.prepare(`${log(env, me, "work-reports")}, title, NULL, NULL FROM series WHERE id = ?2 AND EXISTS (SELECT 1 FROM reports WHERE series = ?2 AND closed IS NULL)`).bind(me.email, series),
    close(env, series),
  ]);
  return answer(204);
}

/** Deletes something for good now, which its author or an admin had taken from readers before. */
async function destroy(request, env, context) {
  const me = await superAdmin(request, env), { kind, id } = await read(request), db = env.ACCOUNTS;
  if (!Object.hasOwn(KINDS, String(kind)) || !Number.isInteger(id)) throw wrong();
  const table = KINDS[kind], here = `id = ?2 AND (${inBin(kind, "?2")}${kind === "series" ? " OR state = 'out'" : ""})`;
  const name = kind === "series" ? "title" : "(SELECT title FROM series WHERE id = chapters.series) || ', chapter ' || printf('%.9g', number)";
  const [, { results: [done] }] = await db.batch([
    db.prepare(`${log(env, me, "work-destroy")}, ${name}, state, NULL FROM ${table} WHERE ${here}`).bind(me.email, id),
    db.prepare(`UPDATE ${table} SET state = 'gone' WHERE ${here.replaceAll("?2", "?1")} RETURNING id`).bind(id),
    db.prepare(`DELETE FROM bin WHERE kind = '${kind}' AND id = ?`).bind(id),
  ]);
  if (!done) throw new Refusal(409, "changed");
  context.waitUntil(emptyBin(env));
  return answer(204);
}

export const WORK_ROUTES = {
  "GET /api/author/works": works, "POST /api/author/series": add, "PUT /api/author/series": change, "DELETE /api/author/series": dropSeries, "GET /api/author/cover": myCover, "PUT /api/author/cover": setCover,
  "POST /api/author/chapter": begin, "PUT /api/author/chapter": rename, "DELETE /api/author/chapter": dropChapter, "GET /api/author/page": myPage, "PUT /api/author/page": setPage, "POST /api/author/done": done, "POST /api/author/back": back,
  "GET /api/admin/works": desk, "GET /api/admin/work": one, "GET /api/admin/page": adminPage, "GET /api/admin/cover": adminCover,
  "POST /api/admin/works/decide": decide, "POST /api/admin/works/series": decideSeries, "POST /api/admin/works/adult": label, "POST /api/admin/works/reports": closeReports, "POST /api/admin/works/destroy": destroy,
};
