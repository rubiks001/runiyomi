// Short messages from admins to everyone who uses the app. It shows each of them once, and keeps to itself which ones it has shown, so
// nobody can see who read one.
import { answer, read, Refusal } from "./accounts.js";
import { needs } from "./admin.js";
import { today } from "./counts.js";
import { isDay, line } from "./surveys.js";
import { LANGUAGES } from "./worker.js";
import { LOOKS } from "../website/message-words.js";

const DAY = 86400_000, MOST = 50, AT_ONCE = 5, LONGEST = 366, LARGEST = 60_000;

/** Text with line breaks in it that isn't too long, or nothing. */
export function lines(text, most) {
  const clean = typeof text === "string" ? text.replace(/\r\n?/g, "\n").split("\n").map((one) => line(one, most)).join("\n").replace(/\n{3,}/g, "\n\n").trim() : "";
  return clean.length <= most && typeof text === "string" && text.trim().length <= most ? clean : "";
}

function words(sent) {
  if (!sent || typeof sent !== "object" || !Object.hasOwn(sent, "en")) throw new Refusal(400, "message");
  return Object.fromEntries(Object.entries(sent).map(([lang, one]) => {
    const title = line(one?.title, 80), text = lines(one?.text, 1000);
    if (!LANGUAGES.includes(lang) || !title || !text) throw new Refusal(400, "message");
    return [lang, { title, text }];
  }));
}

/** Where the button of a message leads, or null without one. */
function website(text) {
  if (text === "" || text === undefined || text === null) return null;
  const link = typeof text === "string" ? text.trim() : "", url = link.length <= 300 && URL.canParse(link) && new URL(link);
  if (!url || url.protocol !== "https:" || !url.hostname.includes(".") || url.username || url.password) throw new Refusal(400, "link");
  return url.href;
}

const OPEN = "stopped IS NULL AND starts <= ?1 AND ends >= ?1";
const open = ({ stopped, starts, ends }) => stopped === null && starts <= today() && ends >= today();
const title = (one) => JSON.parse(one.words).en.title;
const find = (env, id) => (Number.isInteger(id) ? env.ACCOUNTS.prepare("SELECT * FROM messages WHERE id = ?").bind(id).first() : null);
const log = (env, me, what, about, note) => env.ACCOUNTS.prepare("INSERT INTO activity (at, who, what, about, note) VALUES (?, ?, ?, ?, ?)").bind(Date.now(), me.email, what, about, note);

async function write(request, env) {
  const me = await needs(request, env, "messages"), { words: sent, link, starts, ends, look = "plain" } = await read(request, LARGEST), db = env.ACCOUNTS, day = today();
  const text = words(sent), to = website(link);
  if (!LOOKS.some(([id]) => id === look)) throw new Refusal(400, "look");
  if (!isDay(starts) || !isDay(ends) || ends < starts || starts < day || Date.parse(ends) - Date.parse(starts) > LONGEST * DAY) throw new Refusal(400, "dates");
  const { all, now } = await db.prepare("SELECT COUNT(*) AS 'all', COUNT(CASE WHEN stopped IS NULL AND ends >= ? THEN 1 END) AS now FROM messages").bind(day).first();
  if (all >= MOST || now >= AT_ONCE) throw new Refusal(429, "messages");
  await db.batch([
    log(env, me, "message-add", text.en.title, `${starts} to ${ends}`),
    db.prepare("INSERT INTO messages (words, link, starts, ends, made, by) VALUES (?, ?, ?, ?, ?, ?)").bind(JSON.stringify(look === "plain" ? text : { ...text, look }), to, starts, ends, Date.now(), me.email),
  ]);
  return answer(204);
}

/** Nobody new sees it from now on. Also for one that hasn't started. */
async function end(request, env) {
  const me = await needs(request, env, "messages"), { id } = await read(request), one = await find(env, id), db = env.ACCOUNTS;
  if (!one || one.stopped !== null || one.ends < today()) throw new Refusal(409, "changed");
  await db.batch([log(env, me, "message-end", title(one), null), db.prepare("UPDATE messages SET stopped = ? WHERE id = ? AND stopped IS NULL").bind(Date.now(), id)]);
  return answer(204);
}

async function remove(request, env) {
  const me = await needs(request, env, "messages"), { id } = await read(request), one = await find(env, id), db = env.ACCOUNTS;
  if (!one) throw new Refusal(409, "changed");
  if (open(one)) throw new Refusal(409, "message-open");
  await db.batch([log(env, me, "message-remove", title(one), null), db.prepare("DELETE FROM messages WHERE id = ?").bind(id)]);
  return answer(204);
}

async function list(request, env) {
  await needs(request, env, "messages");
  const { results } = await env.ACCOUNTS.prepare("SELECT id, words, link, starts, ends, stopped, made, by FROM messages ORDER BY id DESC").all();
  return answer(200, { today: today(), messages: results.map((one) => { const { look = "plain", ...text } = JSON.parse(one.words); return { ...one, words: text, look, open: open(one) }; }) });
}

/** The open ones in this language, the oldest first. Each one that is missing is in English. */
export async function messages(env, lang) {
  const { results } = await env.ACCOUNTS.prepare(`SELECT id, words, link FROM messages WHERE ${OPEN} ORDER BY id`).bind(today()).all();
  return results.map(({ id, words: text, link }) => {
    const { look, ...all } = JSON.parse(text);
    return { id, ...(Object.hasOwn(all, lang) ? all[lang] : all.en), link, ...(look && { look }) };
  });
}

export const MESSAGE_ROUTES = { "GET /api/admin/messages": list, "POST /api/admin/message": write, "POST /api/admin/message/end": end, "POST /api/admin/message/remove": remove };
