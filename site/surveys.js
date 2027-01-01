// Short questions that the app asks once. Admins write them, and the answers have no names: a random number for each phone and survey,
// kept in the other database, which knows nothing about accounts.
import { answer, read, Refusal } from "./accounts.js";
import { needs } from "./admin.js";
import { dayMark, MARK, today } from "./counts.js";
import { LANGUAGES } from "./worker.js";

const DAY = 86400_000, MOST = 50, LONGEST = 366, CUBES = 5, A_DAY = 20, EVERYONE = 10_000;
/** Eleven languages with the longest question and answers there can be. */
const LARGEST = 40_000;

/** One line of text that isn't too long, or nothing. */
export function line(text, most) {
  const clean = typeof text === "string" ? text.normalize("NFC").replace(/\s+/g, " ").replace(/[\p{Cc}\p{Cf}]/gu, (sign) => (/[\u200c\u200d]/.test(sign) ? sign : "")).trim() : "";
  return clean.length <= most ? clean : "";
}
/** Whether this is a day there is, such as 2027-01-31. */
export const isDay = (day) => /^\d{4}-\d{2}-\d{2}$/.test(day) && !Number.isNaN(Date.parse(day)) && new Date(day).toISOString().startsWith(day);

/** The words in every language they were written in. Each has as many answers as the English ones. */
function words(kind, sent) {
  if (!["choice", "cubes"].includes(kind) || !sent || typeof sent !== "object" || !Object.hasOwn(sent, "en")) throw new Refusal(400, "survey");
  const all = {};
  for (const [lang, one] of Object.entries(sent)) {
    const question = line(one?.question, 200), answers = kind === "cubes" ? [] : Array.isArray(one?.answers) ? one.answers.map((text) => line(text, 80)) : [];
    const few = kind === "choice" && (answers.length < 2 || answers.length > 6 || answers.length !== sent.en?.answers?.length);
    if (!LANGUAGES.includes(lang) || !question || few || answers.includes("")) throw new Refusal(400, "survey");
    all[lang] = { question, answers };
  }
  return all;
}

const begun = (survey) => survey.stopped !== null || survey.starts <= today();
const range = ({ starts, ends }) => `${starts} to ${ends}`;
const title = (survey) => JSON.parse(survey.words).en.question;
const find = (env, id) => env.ACCOUNTS.prepare("SELECT * FROM surveys WHERE id = ?").bind(id).first();
const log = (env, me, what, about, was, note) => env.ACCOUNTS.prepare("INSERT INTO activity (at, who, what, about, was, note) VALUES (?, ?, ?, ?, ?, ?)").bind(Date.now(), me.email, what, about, was, note);

/** A new survey, or a change to one. Once people answer, the question stays as it is. */
async function write(request, env) {
  const me = await needs(request, env, "surveys"), sent = await read(request, LARGEST), db = env.ACCOUNTS, day = today(), { id, starts, ends } = sent;
  const old = id === undefined ? null : Number.isInteger(id) ? await find(env, id) : undefined;
  if (old === undefined) throw new Refusal(400, "survey");
  if (id !== undefined && !old) throw new Refusal(409, "changed");
  const text = JSON.stringify(words(sent.kind, sent.words)), runs = old && begun(old);
  if (runs && (old.stopped !== null || old.ends < day || old.kind !== sent.kind || old.words !== text || old.starts !== starts)) throw new Refusal(409, "begun");
  if (!isDay(starts) || !isDay(ends) || ends < starts || ends < day || (!runs && starts < day) || Date.parse(ends) - Date.parse(starts) > LONGEST * DAY) throw new Refusal(400, "dates");
  const question = JSON.parse(text).en.question, now = range({ starts, ends });
  if (!old) {
    if ((await db.prepare("SELECT COUNT(*) AS n FROM surveys").first()).n >= MOST) throw new Refusal(429, "surveys");
    await db.batch([log(env, me, "survey-add", question, null, now), db.prepare("INSERT INTO surveys (kind, words, starts, ends, made, by) VALUES (?, ?, ?, ?, ?, ?)").bind(sent.kind, text, starts, ends, Date.now(), me.email)]);
    return answer(204);
  }
  if (old.kind === sent.kind && old.words === text && range(old) === now) return answer(204);
  // Only if nobody else changed it since it was read.
  const same = "id = ? AND words = ? AND starts = ? AND ends = ? AND stopped IS NULL", was = [id, old.words, old.starts, old.ends];
  const [, { results }] = await db.batch([
    db.prepare(`INSERT INTO activity (at, who, what, about, was, note) SELECT ?, ?, 'survey-change', ?, ?, ? FROM surveys WHERE ${same}`)
      .bind(Date.now(), me.email, question, range(old) === now ? null : range(old), old.words === text && old.kind === sent.kind ? now : `${now}, new words`, ...was),
    db.prepare(`UPDATE surveys SET kind = ?, words = ?, starts = ?, ends = ? WHERE ${same} RETURNING id`).bind(sent.kind, text, starts, ends, ...was),
  ]);
  if (!results.length) throw new Refusal(409, "changed");
  return answer(204);
}

const open = (survey) => survey.stopped === null && survey.starts <= today() && survey.ends >= today();

async function end(request, env) {
  const me = await needs(request, env, "surveys"), { id } = await read(request), survey = Number.isInteger(id) && await find(env, id), db = env.ACCOUNTS;
  if (!survey || !open(survey)) throw new Refusal(409, "changed");
  await db.batch([log(env, me, "survey-end", title(survey), range(survey), null), db.prepare("UPDATE surveys SET stopped = ? WHERE id = ? AND stopped IS NULL").bind(Date.now(), id)]);
  return answer(204);
}

/** Takes the answers with it. Not while the app still asks. */
async function remove(request, env) {
  const me = await needs(request, env, "surveys"), { id } = await read(request), survey = Number.isInteger(id) && await find(env, id), db = env.ACCOUNTS;
  if (!survey) throw new Refusal(409, "changed");
  if (open(survey)) throw new Refusal(409, "open");
  const { n } = await env.COUNTS.prepare("SELECT COUNT(*) AS n FROM answers WHERE survey = ?").bind(id).first();
  await db.batch([log(env, me, "survey-remove", title(survey), null, `${n} ${n === 1 ? "answer" : "answers"}`), db.prepare("DELETE FROM surveys WHERE id = ?").bind(id)]);
  await env.COUNTS.prepare("DELETE FROM answers WHERE survey = ?").bind(id).run();
  return answer(204);
}

async function list(request, env) {
  await needs(request, env, "surveys");
  const [{ results: surveys }, [chosen, days, languages]] = await Promise.all([
    env.ACCOUNTS.prepare("SELECT id, kind, words, starts, ends, stopped, made, by FROM surveys ORDER BY id DESC").all(),
    env.COUNTS.batch([
      env.COUNTS.prepare("SELECT survey, answer, COUNT(*) AS n FROM answers GROUP BY survey, answer"),
      env.COUNTS.prepare("SELECT survey, day, COUNT(*) AS n FROM answers GROUP BY survey, day ORDER BY day"),
      env.COUNTS.prepare("SELECT survey, lang, COUNT(*) AS n FROM answers GROUP BY survey, lang ORDER BY n DESC, lang"),
    ]).then((parts) => parts.map(({ results }) => results)),
  ]);
  const of = (rows, id) => rows.filter(({ survey }) => survey === id).map(({ survey: _, ...row }) => row);
  return answer(200, {
    today: today(), surveys: surveys.map((survey) => {
      const text = JSON.parse(survey.words), found = of(chosen, survey.id), answers = Array.from({ length: survey.kind === "cubes" ? CUBES : text.en.answers.length }, (_, i) => found.find((one) => one.answer === i + 1)?.n ?? 0);
      const n = answers.reduce((sum, one) => sum + one, 0), average = survey.kind === "cubes" && n ? answers.reduce((sum, one, i) => sum + one * (i + 1), 0) / n : null;
      return { ...survey, words: text, open: open(survey), results: { n, answers, average, days: of(days, survey.id), languages: of(languages, survey.id) } };
    }),
  });
}

/** Those that are open or still to come, for the schedule. */
export async function coming(env) {
  const { results } = await env.ACCOUNTS.prepare("SELECT id, words, starts, ends FROM surveys WHERE stopped IS NULL AND ends >= ? ORDER BY starts, id").bind(today()).all();
  return results.map(({ id, words: text, starts, ends }) => ({ id, question: JSON.parse(text).en.question, starts, ends }));
}

// ---- What the app gets and sends ----

/** The open ones in this language, the oldest first. Each part that is missing is in English. */
export async function asked(env, lang) {
  const day = today(), { results } = await env.ACCOUNTS.prepare("SELECT id, kind, words, ends FROM surveys WHERE stopped IS NULL AND starts <= ?1 AND ends >= ?1 ORDER BY starts, id").bind(day).all();
  return results.map(({ id, kind, words: text, ends }) => {
    const all = JSON.parse(text), { question, answers } = Object.hasOwn(all, lang) ? all[lang] : all.en;
    return { id, kind, question, answers, ends };
  });
}

/** The app sends no cookie and no token with it, so it can't be put together with an account. */
async function take(request, env) {
  if (request.headers.get("Origin")) throw new Refusal(403, "origin");
  const { success } = await env.LIMIT.limit({ key: `answer ${request.headers.get("CF-Connecting-IP")}` });
  if (!success) throw new Refusal(429, "quick", 60_000);
  const { survey: id, answer: chosen, mark, lang, version, test } = await read(request, 500);
  if (!Number.isInteger(id) || !Number.isInteger(chosen) || !MARK.test(mark) || !/^\d{1,5}(\.\d{1,5}){1,3}$/.test(version)) throw new Refusal(400, "wrong");
  const survey = await find(env, id);
  if (!survey || !open(survey)) throw new Refusal(409, "over");
  if (chosen < 1 || chosen > (survey.kind === "cubes" ? CUBES : JSON.parse(survey.words).en.answers.length)) throw new Refusal(400, "wrong");
  if (test === true) return answer(204);
  // Keeps one place from deciding it alone, and everyone together from filling the database. See raters in counts.sql.
  const day = today(), db = env.COUNTS, who = `answers ${await dayMark(request, db, day)}`, more = "INSERT INTO raters VALUES (?, ?, 1) ON CONFLICT DO UPDATE SET n = n + 1 RETURNING n";
  const [, { results: [own] }, { results: [all] }] = await db.batch([db.prepare("DELETE FROM raters WHERE day < ?").bind(day), db.prepare(more).bind(who, day), db.prepare(more).bind("answers of everyone", day)]);
  if (all.n > EVERYONE) throw new Refusal(429, "everyone", DAY - Date.now() % DAY);
  if (own.n > A_DAY) throw new Refusal(429, "place", DAY - Date.now() % DAY);
  await db.prepare("INSERT OR IGNORE INTO answers (survey, mark, answer, lang, version, day) VALUES (?, ?, ?, ?, ?, ?)").bind(id, mark, chosen, LANGUAGES.includes(lang) ? lang : null, version, day).run();
  return answer(204);
}

export const SURVEY_ROUTES = { "GET /api/admin/surveys": list, "POST /api/admin/survey": write, "POST /api/admin/survey/end": end, "POST /api/admin/survey/remove": remove, "POST /api/answer": take };
