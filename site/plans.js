// What admins decide for everyone: when the yearly event is, and the settings. And what the app asks for each day: /api/today.
import { answer, read, Refusal } from "./accounts.js";
import { needs } from "./admin.js";
import { today } from "./counts.js";
import { messages } from "./messages.js";
import { best, LAYOUTS, rank, sums } from "./ratings.js";
import { asked, coming, isDay, line } from "./surveys.js";

const EVENT = { on: true, name: "", from: "12-01", to: "12-31" };

export async function stored(env, name, otherwise) {
  const found = await env.ACCOUNTS.prepare("SELECT value FROM settings WHERE name = ?").bind(name).first();
  return found ? JSON.parse(found.value) : otherwise;
}
/** Together with who did it. Nothing is written when nothing changes. */
export async function store(env, me, { name, value, old, what, about = null, say }) {
  const text = JSON.stringify(value), db = env.ACCOUNTS;
  if (text !== JSON.stringify(old)) {
    await db.batch([
      db.prepare("INSERT INTO activity (at, who, what, about, was, note) VALUES (?, ?, ?, ?, ?, ?)").bind(Date.now(), me.email, what, about, say(old), say(value)),
      db.prepare("INSERT INTO settings VALUES (?, ?) ON CONFLICT DO UPDATE SET value = excluded.value").bind(name, text),
    ]);
  }
  return answer(204);
}

// ---- The yearly event ----

/** When it is next, or when it began if it's open now. It can go on into the next year. Days are in UTC. */
function season({ from, to }, day) {
  const year = Number(day.slice(0, 4));
  for (const start of [year - 1, year, year + 1]) {
    const starts = `${start}-${from}`, ends = `${to < from ? start + 1 : start}-${to}`;
    if (ends >= day) return { open: starts <= day, starts, ends };
  }
}

async function schedule(request, env) {
  await needs(request, env, "schedule");
  const event = await stored(env, "event", EVENT), next = season(event, today());
  return answer(200, { today: today(), event: { ...event, ...next, open: event.on && next.open }, surveys: await coming(env) });
}

const named = (day) => new Intl.DateTimeFormat("en-GB", { day: "numeric", month: "long", timeZone: "UTC" }).format(Date.parse(`2027-${day}`));

async function plan(request, env) {
  const me = await needs(request, env, "schedule"), { on, name, from, to } = await read(request), clean = line(name, 40);
  // In a year without a 29 February, so that it's there every year.
  if (typeof on !== "boolean" || !isDay(`2027-${from}`) || !isDay(`2027-${to}`)) throw new Refusal(400, "dates");
  if (!clean && name !== "") throw new Refusal(400, "name");
  return store(env, me, { name: "event", value: { on, name: clean, from, to }, old: await stored(env, "event", EVENT), what: "event", say: (one) => `${named(one.from)} to ${named(one.to)}, ${one.name || "no name"}, ${one.on ? "on" : "off"}` });
}

// ---- The settings ----

const SETTINGS = {
  layout: { start: "", fits: (value) => value === "" || value === "BEST" || Object.hasOwn(LAYOUTS, value), about: "Layout for new users", say: (value) => (value === "BEST" ? "The highest rated" : LAYOUTS[value] ?? "As in the app") },
  paused: { start: false, fits: (value) => typeof value === "boolean", about: "Requests of authors", say: (value) => (value ? "Paused" : "Open") },
  uploads: { start: false, fits: (value) => typeof value === "boolean", about: "Uploading manga", say: (value) => (value ? "Open" : "Closed") },
  adult: { start: false, fits: (value) => typeof value === "boolean", about: "18+ manga", say: (value) => (value ? "Allowed" : "Not allowed") },
};
/** Whether new authors can ask to publish, see authors.js. */
export const paused = (env) => stored(env, "paused", SETTINGS.paused.start);
/** Whether authors can send chapters, and whether there can be 18+ ones, see works.js. */
export const uploadsOpen = (env) => stored(env, "uploads", SETTINGS.uploads.start);
export const adultOpen = (env) => stored(env, "adult", SETTINGS.adult.start);
const highest = async (env) => best(rank(await sums(env.COUNTS, false)));

async function settings(request, env) {
  await needs(request, env, "settings");
  const [layout, closed, uploads, adult, leader] = await Promise.all([stored(env, "layout", SETTINGS.layout.start), paused(env), uploadsOpen(env), adultOpen(env), highest(env)]);
  return answer(200, { layout, paused: closed, uploads, adult, best: leader, layouts: Object.entries(LAYOUTS).map(([id, name]) => ({ id, name })) });
}

async function set(request, env) {
  const me = await needs(request, env, "settings"), { name, value } = await read(request);
  const one = Object.hasOwn(SETTINGS, String(name)) && SETTINGS[name];
  if (!one || !one.fits(value)) throw new Refusal(400, "wrong");
  return store(env, me, { name, value, old: await stored(env, name, one.start), what: "setting", about: one.about, say: one.say });
}

// ---- What the app asks for each day ----

/** In seconds. The app asks again after this while it's open. With very many people it can be longer, so that the free plan is enough. */
const AGAIN = 900;

/** Nothing of an event is in here before it opens. */
async function daily(request, env) {
  const lang = new URL(request.url).searchParams.get("lang") ?? "en", [layout, event, surveys, open] = await Promise.all([stored(env, "layout", ""), stored(env, "event", EVENT), asked(env, lang), messages(env, lang)]);
  const { open: isOn, starts, ends } = season(event, today());
  return answer(200, { layout: (layout === "BEST" ? await highest(env) : layout) || null, event: event.on && isOn ? { name: event.name, starts, ends } : null, surveys, messages: open, again: AGAIN }, { "Cache-Control": "public, max-age=600" });
}

export const PLAN_ROUTES = { "GET /api/admin/schedule": schedule, "POST /api/admin/event": plan, "GET /api/admin/settings": settings, "POST /api/admin/setting": set, "GET /api/today": daily };
