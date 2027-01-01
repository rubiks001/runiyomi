// The admin page: signing in with a code, and deciding about authors. The server asks who it is every time, see site/admin.js.
import { cube } from "./plain.js";

const holder = document.getElementById("admin");
const [message, ask, enter, other, inside, who, out, groups, team, people, add, log, whose, entries, older] = ["message", "ask", "enter", "other", "inside", "who", "out", "groups", "team", "people", "add", "log", "whose", "entries", "older"].map((id) => document.getElementById(id));
const REASONS = {
  code: "This code isn’t right or is too old.", email: "That doesn’t look like an email address.", off: "Signing in isn’t set up yet.", changed: "This was changed in the meantime. Here is how it is now.",
  wrong: "Please write a message to the author first.", quick: "Too many tries. Wait a minute.", place: "Too many tries today.", there: "This address is an admin already.", most: "There is no room for more admins. Remove one first.", super: "Only a super admin can do that.",
};

function tell(text, wrong) {
  message.textContent = text ?? "";
  message.hidden = !text;
  message.classList.toggle("wrong", Boolean(wrong));
}
async function call(method, path, body) {
  const res = await fetch(path, { method, headers: body && { "Content-Type": "application/json" }, body: body && JSON.stringify(body) });
  if (res.ok) return res.status === 204 ? null : res.json();
  throw new Error((await res.json().catch(() => ({}))).error ?? "broken");
}
async function busy(work) {
  if (holder.ariaBusy === "true") return;
  holder.ariaBusy = "true";
  tell();
  try { await work(); } catch (error) {
    if (error.message === "signed-out") show(ask);
    else tell(REASONS[error.message] ?? "Something went wrong. Try again later.", true);
    if (error.message === "changed") await load();
  } finally { holder.ariaBusy = "false"; }
}
function show(part) {
  for (const one of [ask, enter, inside]) one.hidden = one !== part;
  document.body.classList.toggle("wide", part === inside);
}

/** What someone wrote only ever becomes text, never a part of the page. */
function make(tag, { text, ...more } = {}, ...inner) {
  const one = Object.assign(document.createElement(tag), more);
  if (text !== undefined) one.textContent = text;
  one.append(...inner);
  return one;
}
const day = (at) => new Intl.DateTimeFormat("en-GB", { dateStyle: "medium", timeStyle: "short" }).format(at);
const language = new Intl.DisplayNames("en", { type: "language" });
const GROUPS = [["asked", "Waiting for you"], ["more", "Waiting for an answer"], ["yes", "Authors"], ["no", "Declined"], ["out", "Shut out"]];
const CHOICES = {
  asked: [["yes", "Accept"], ["more", "Ask something"], ["no", "Decline"]], more: [["yes", "Accept"], ["no", "Decline"]],
  yes: [["out", "Shut out"]], no: [["yes", "Accept after all"]], out: [["yes", "Let back in"]],
};

function card(author) {
  const note = make("textarea", { rows: 2, maxLength: 1000, placeholder: "Message to the author. Needed unless you accept." }); note.ariaLabel = `Message to ${author.pen}`;
  const buttons = CHOICES[author.state].map(([state, text]) => make("button", {
    type: "button", className: `button ${state === "yes" ? "" : state === "out" ? "danger" : "plainly"}`, text,
    onclick: () => busy(async () => {
      if (state !== "yes" && !note.value.trim()) { note.focus(); throw new Error("wrong"); }
      await call("POST", "/api/admin/decide", { id: author.id, state, note: note.value });
      await load();
      cube.hop();
      tell(`Done. ${author.pen} gets an email.`);
    }),
  }));
  const facts = `${author.email} · ${language.of(author.lang)} · asked ${day(author.asked)}${author.decided && author.state !== "asked" ? ` · decided ${day(author.decided)}${author.by ? ` by ${author.by}` : ""}` : ""}`;
  return make("article", { className: "author" }, make("h3", { text: author.pen }), make("p", { className: "about", text: author.about }),
    make("p", {}, make("a", { href: author.link, text: author.link, target: "_blank", rel: "noopener noreferrer nofollow" })), make("p", { className: "hint", text: facts }),
    ...(author.note ? [make("blockquote", {}, make("strong", { text: "Last message to the author" }), make("span", { text: author.note }))] : []), note, make("p", { className: "actions" }, ...buttons));
}

/** Asks once more before someone loses access. */
function person({ id, email, added, by }) {
  const row = make("li"), ask = make("button", { type: "button", className: "quiet", text: "Remove", onclick: () => { row.replaceChildren(make("span", { text: `Remove ${email}?` }), yes, no); no.focus(); } });
  const yes = make("button", { type: "button", className: "quiet", text: "Yes, remove", onclick: () => busy(async () => { await call("POST", "/api/admin/remove", { id }); await load(); tell(`${email} isn’t an admin any more.`); }) });
  const no = make("button", { type: "button", className: "quiet", text: "Cancel", onclick: () => { row.replaceChildren(...first); ask.focus(); } });
  const first = [make("span", {}, email, make("small", { text: `Admin · added ${day(added)} by ${by}` })), ask];
  row.append(...first);
  return row;
}

/** What happened, in words. The name of an author or an address comes after it. */
const DID = {
  in: () => "signed in", add: () => "added the admin", remove: () => "removed the admin", more: () => "asked a question to", no: () => "declined", out: () => "shut out",
  yes: ({ was }) => (was === "out" ? "let back in" : was === "no" ? "accepted after all" : "accepted"),
};
let last;
async function activity(further) {
  const seen = await call("GET", `/api/admin/log?${new URLSearchParams({ ...(whose.value && { who: whose.value }), ...(further && { before: last }) })}`), chosen = whose.value;
  whose.replaceChildren(make("option", { value: "", text: "Everyone" }), ...seen.people.map((one) => make("option", { value: one, text: one })));
  whose.value = chosen;
  const rows = seen.entries.map((one) => make("li", {}, make("span", {}, `${one.who} `, make("b", { text: DID[one.what](one) }), one.about ? ` ${one.about}` : "", ...(one.note ? [make("q", { text: one.note })] : [])), make("small", { text: day(one.at) })));
  if (!further) entries.replaceChildren();
  entries.append(...rows);
  last = seen.entries.at(-1)?.id;
  older.hidden = !seen.more;
}
whose.onchange = () => busy(() => activity());
older.onclick = () => busy(() => activity(true));

async function load() {
  const { email, super: first, authors, supers, admins } = await call("GET", "/api/admin");
  who.textContent = `${email} · ${first ? "Super admin" : "Admin"}`;
  team.hidden = log.hidden = !first;
  if (first) await activity();
  if (first) people.replaceChildren(...supers.map((one) => make("li", {}, make("span", {}, one, make("small", { text: one === email ? "Super admin · you" : "Super admin" })))), ...admins.map(person));
  groups.replaceChildren(...GROUPS.flatMap(([state, title]) => {
    const some = authors.filter((author) => author.state === state);
    if (!some.length && state !== "asked") return [];
    return [make("h2", { text: `${title} (${some.length})` }), ...(some.length ? some.map(card) : [make("p", { className: "hint", text: "Nobody is waiting. You get an email when an author asks to publish." })])];
  }));
  show(inside);
}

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
add.onsubmit = (event) => {
  event.preventDefault();
  busy(async () => {
    const email = add.email.value.trim(), { mailed } = await call("POST", "/api/admin/add", { email });
    add.reset();
    await load();
    cube.hop();
    tell(mailed ? `${email} is an admin now, and gets an email about it.` : `${email} is an admin now, but the email couldn’t be sent. Please tell them yourself.`);
  });
};
out.onclick = () => busy(async () => { await call("POST", "/api/admin/logout"); show(ask); });
busy(load);
