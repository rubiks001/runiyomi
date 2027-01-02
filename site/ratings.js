// What people think of the layouts: 1 to 5 cubes, sent by the app when someone rates one. No names and no addresses are kept.
import { dayMark, MARK, today } from "./counts.js";

export const LAYOUTS = { SPOTLIGHT: "Spotlight", CLASSIC: "Classic", PANELS: "Panels", SHELF: "Shelf", POSTER: "Poster", INDEX: "Index", DECK: "Deck", GLASS: "Glass", BOOKCASE: "Bookcase", MOSAIC: "Mosaic", MAGAZINE: "Magazine" };
/** A layout only counts as the highest rated with this many ratings and this much of a lead. */
export const ENOUGH = 50, LEAD = 0.2;
// A few ratings say little, so each layout starts with this many average ones.
const CAUTION = 10;
const A_DAY = 20;

/** @return the rating in what the app sent, or null when it isn't one. */
export function read(text) {
  let sent;
  try { sent = JSON.parse(text); } catch { return null; }
  const { layout, cubes, version, mark, test } = sent ?? {};
  if (!Object.hasOwn(LAYOUTS, layout) || !Number.isInteger(cubes) || cubes < 1 || cubes > 5) return null;
  if (!/^\d{1,5}(\.\d{1,5}){1,3}$/.test(version) || !MARK.test(mark)) return null;
  return { layout, cubes, version, mark, test: test === true };
}

/** @param rows layout, n and total for each layout that was rated. @return all layouts, the best one first. */
export function rank(rows) {
  const all = rows.reduce((sum, row) => sum + row.n, 0), mean = all ? rows.reduce((sum, row) => sum + row.total, 0) / all : 0;
  return Object.keys(LAYOUTS).map((layout) => {
    const { n = 0, total = 0 } = rows.find((row) => row.layout === layout) ?? {};
    return { layout, n, average: n ? total / n : 0, score: (total + CAUTION * mean) / (n + CAUTION) };
  }).sort((a, b) => b.score - a.score || b.n - a.n);
}

/** The highest rated layout, or null while that isn't clear. */
export function best(ranked) {
  const [first, second] = ranked;
  return first.n >= ENOUGH && first.score - second.score >= LEAD ? first.layout : null;
}

const SUMS = "SELECT layout, COUNT(*) AS n, SUM(cubes) AS total FROM ratings WHERE day >= ? AND day < ? GROUP BY layout";

/** Ratings of the last year. Without this month's, the answer changes once a month at most. */
export async function sums(db, withThisMonth) {
  const now = today(), year = `${now.slice(0, 4) - 1}${now.slice(4)}`;
  const { results } = await db.prepare(SUMS).bind(year, withThisMonth ? "9999" : `${now.slice(0, 7)}-01`).all();
  return results;
}

const answer = (status, body, headers) => new Response(body && JSON.stringify(body), { status, headers: { "Content-Type": "application/json", "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff", ...headers } });

export async function ratings(request, env) {
  try {
    if (request.method === "GET") return answer(200, { best: best(rank(await sums(env.COUNTS, false))) }, { "Cache-Control": "public, max-age=3600" });
    // The app doesn't send an origin, other websites do.
    if (request.method !== "POST" || request.headers.get("Origin")) return answer(405);
    const address = request.headers.get("CF-Connecting-IP");
    if (!(await env.LIMIT.limit({ key: `rating ${address}` })).success) return answer(429);
    if (!(Number(request.headers.get("Content-Length")) <= 500)) return answer(400);
    const rating = read(await request.text());
    if (!rating) return answer(400);
    if (rating.test) return answer(204);

    // Keeps one address from deciding it alone. Kept apart from the ratings, and gone the day after.
    const day = today(), who = await dayMark(request, env.COUNTS, day);
    const [, { results }] = await env.COUNTS.batch([
      env.COUNTS.prepare("DELETE FROM raters WHERE day < ?").bind(day),
      env.COUNTS.prepare("INSERT INTO raters VALUES (?, ?, 1) ON CONFLICT DO UPDATE SET n = n + 1 RETURNING n").bind(who, day),
    ]);
    if (results[0].n > A_DAY) return answer(429);
    // Whoever changes their mind replaces what they sent before.
    await env.COUNTS.prepare("INSERT INTO ratings VALUES (?, ?, ?, ?, ?) ON CONFLICT DO UPDATE SET cubes = excluded.cubes, version = excluded.version, day = excluded.day")
      .bind(rating.mark, rating.layout, rating.cubes, rating.version, day).run();
    return answer(204);
  } catch (error) {
    console.error("rating failed", error);
    return answer(503);
  }
}
