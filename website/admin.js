// The admin page: signing in with Google or a code, and the sections behind it. The server asks who it is every time, see site/admin.js.
import { activity } from "./admin-activity.js";
import { analytics } from "./admin-analytics.js";
import { authors } from "./admin-authors.js";
import { busy, call, make, on, tell, working } from "./admin-kit.js";
import { crashes } from "./admin-crashes.js";
import { donations } from "./admin-donations.js";
import { messages } from "./admin-messages.js";
import { overview } from "./admin-overview.js";
import { problems } from "./admin-problems.js";
import { schedule } from "./admin-schedule.js";
import { settings } from "./admin-settings.js";
import { surveys } from "./admin-surveys.js";
import { team } from "./admin-team.js";
import { works } from "./admin-works.js";
import { cube, words } from "./plain.js";

const [ask, enter, agree, leave, other, inside, who, out, menu, part, google, or] = ["ask", "enter", "agree", "leave", "other", "inside", "who", "out", "menu", "part", "google", "or"].map((id) => document.getElementById(id));
/** Each has an address of its own, and is only loaded when it's opened. */
const SECTIONS = { overview: ["Overview", overview], authors: ["Authors", authors], works: ["Manga", works], analytics: ["Analytics", analytics], surveys: ["Surveys", surveys], messages: ["Messages", messages], schedule: ["Schedule", schedule], settings: ["Settings", settings], problems: ["Problems", problems], crashes: ["Crashes", crashes], donations: ["Donations", donations], activity: ["Activity", activity], team: ["Admins", team] };
/** What belongs together, in the menu. */
const GROUPS = [["", ["overview"]], ["Publishing", ["authors", "works"]], ["Readers", ["surveys", "messages", "schedule"]], ["Runiyomi", ["analytics", "problems", "crashes", "donations", "settings"]], ["Team", ["team", "activity"]]];

function show(step) {
  for (const one of [ask, enter, agree, inside]) one.hidden = one !== step;
  google.hidden = or.hidden = step !== ask || !offers?.google;
  document.body.classList.toggle("desk", step === inside);
}

/** The first step. Google sends people back with a ticket that only works together with the secret in this tab. */
let offers;
async function door() {
  show(ask);
  offers ??= await call("GET", "/api/options").catch(() => ({}));
  google.hidden = or.hidden = !offers.google;
  const hex = (buffer) => [...new Uint8Array(buffer)].map((byte) => byte.toString(16).padStart(2, "0")).join("");
  const secret = hex(crypto.getRandomValues(new Uint8Array(32)));
  google.href = `/auth/google?challenge=${hex(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(secret)))}&to=admin`;
  google.onclick = () => { try { sessionStorage.setItem("admin-secret", secret); } catch { /* Then the code by email is left. */ } };
}

// ---- The sections ----

let me;
/** Only for super admins. */
const SUPER = ["team", "donations", "problems", "crashes"];
const can = (id) => id === "overview" || (SUPER.includes(id) ? me.super : me.rights.includes(id));
/** How many are waiting, behind the name of a section. */
function badge(id, n) {
  const count = menu.querySelector(`[href="#${id}"] span`);
  if (count) { count.textContent = n || ""; count.ariaLabel = n ? `${n} waiting` : null; }
}

async function open() {
  const asked = location.hash.slice(1), id = Object.hasOwn(SECTIONS, asked) && can(asked) ? asked : "overview", [title, draw] = SECTIONS[id];
  for (const link of menu.querySelectorAll("a")) link.ariaCurrent = link.hash === `#${id}` ? "page" : null;
  const shown = await draw({ me, badge, again: open, ready: Object.keys(SECTIONS).filter((one) => one !== "overview" && !SUPER.includes(one)) });
  part.replaceChildren(make("h2", { text: title }), ...shown);
  // On a phone the menu is only there on the first page, and the others lead back to it.
  inside.dataset.at = id;
  document.title = `${title} | Runiyomi admin`;
}

async function load() {
  me = await call("GET", "/api/admin");
  // Everyone accepts the terms once, and again when they have changed.
  if (!me.agreed) { agree.reset(); return show(agree); }
  who.textContent = `${me.email} · Admin`;
  menu.replaceChildren(...GROUPS.map(([name, ids]) => [name, ids.filter(can)]).filter(([, ids]) => ids.length).map(([name, ids]) =>
    make("div", {}, ...(name ? [make("b", { text: name })] : []), ...ids.map((id) => make("a", { href: `#${id}`, text: SECTIONS[id][0] }, make("span"))))));
  show(inside);
  await open();
  if (can("authors") && !["", "#overview", "#authors"].includes(location.hash)) badge("authors", (await call("GET", "/api/admin/authors")).authors.filter(({ state }) => state === "asked").length);
  if (can("problems") && !["#overview", "#problems"].includes(location.hash || "#overview")) badge("problems", (await call("GET", "/api/admin/problems")).problems.filter(({ state }) => state === "open").length);
  if (can("crashes") && !["#overview", "#crashes"].includes(location.hash || "#overview")) badge("crashes", (await call("GET", "/api/admin/crashes")).crashes.filter(({ state }) => state === "open").length);
  if (can("works") && !["#overview", "#works"].includes(location.hash || "#overview")) { const { waiting, reports } = await call("GET", "/api/admin/works"); badge("works", waiting.length + reports.length); }
}
on.signedOut = () => { part.replaceChildren(); return door(); };
on.changed = load;
const go = () => {
  // What was asked for while something else was going on still happens after it.
  if (working()) setTimeout(go, 50);
  else if (!inside.hidden) busy(async () => { await open(); part.focus({ preventScroll: true }); if (part.getBoundingClientRect().top < 0) inside.scrollIntoView(); });
};
addEventListener("hashchange", go);

ask.onsubmit = (event) => {
  event.preventDefault();
  busy(async () => { await call("POST", "/api/admin/code", { email: ask.email.value }); enter.reset(); show(enter); enter.code.focus(); });
};
enter.onsubmit = (event) => {
  event.preventDefault();
  busy(async () => { await call("POST", "/api/admin/login", { email: ask.email.value, code: enter.code.value }); await load(); cube.hop(); });
};
enter.code.oninput = () => {
  enter.code.value = enter.code.value.replace(/\D/g, "");
  if (enter.code.value.length === 6) enter.requestSubmit();
};
other.onclick = () => { tell(); show(ask); ask.email.focus(); };
agree.onsubmit = (event) => {
  event.preventDefault();
  if (!agree.yes.checked) { tell("Please tick the box first.", true); return agree.yes.focus(); }
  busy(async () => { await call("POST", "/api/admin/agree", { terms: words.terms }); await load(); cube.hop(); });
};
leave.onclick = out.onclick = () => busy(async () => { await call("POST", "/api/admin/logout"); await on.signedOut(); });
const back = /^#google=([\w-]+)$/.exec(location.hash)?.[1];
if (back) history.replaceState(null, "", location.pathname);
busy(async () => {
  if (!back) return load();
  let secret = "";
  try { secret = sessionStorage.getItem("admin-secret") ?? ""; sessionStorage.removeItem("admin-secret"); } catch { /* Said below. */ }
  try {
    if (back.length !== 43) { if (back !== "cancelled") throw new Error(back); return await door(); }
    await call("POST", "/api/admin/login", { ticket: back, secret }).catch((error) => { throw new Error(error.message === "code" ? "failed" : error.message); });
    await load();
    cube.hop();
  } catch (error) { await door(); throw error; }
});
