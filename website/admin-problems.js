// What users say is broken, to tick off. Only super admins see it.
import { button, busy, call, choice, done, field, languages, make, number, when } from "./admin-kit.js";

const KINDS = { reading: "Reader", library: "Library", sources: "Extensions", downloads: "Downloads", video: "Videos", translate: "Translation", account: "Account", looks: "Layout", idea: "Idea or feedback", other: "Something else", server: "Website" };
const WHY = { links: "Put here by itself: it has several links.", noise: "Put here by itself: it doesn’t read like words.", again: "Put here by itself: this phone sent the same before.", sender: "Put here by itself: everything from this phone was spam so far.", you: "You put it here." };
const TABS = [["open", "Open"], ["fixed", "Fixed"], ["spam", "Spam"]];
const NONE = { open: "Nothing is broken, as far as anyone told you.", fixed: "What you tick off as fixed comes here, and is removed after half a year.", spam: "No spam. What looks like it comes here by itself, and is removed after 30 days." };
const from = ({ about: { version, android, phone, lang, layout } }) => [version, android && `Android ${android}`, phone, lang && languages.of(lang), layout && `${layout[0]}${layout.slice(1).toLowerCase()} layout`].filter(Boolean).join(" · ");

/** What is chosen stays while things are ticked off. */
let tab = "open", kind = "", sought = "";

function card(one, change, act) {
  const website = one.kind === "server", idea = one.kind === "idea", row = make("p", { className: "actions" }), put = (state, said) => () => change(one.id, { state }, said);
  const first = [one.state === "open" ? button(idea ? "Done" : "Fixed", put("fixed", "Ticked off."), "") : button("Open again", put("open", "It’s open again.")), ...(one.state === "open" && !website ? [button("Spam", put("spam", "Moved to the spam."))] : [])];
  row.append(...first);
  const answer = make("textarea", { rows: 2, maxLength: 500, value: one.answer, dir: "auto" }), note = make("textarea", { rows: 2, maxLength: 1000, value: one.note, dir: "auto" }), below = make("p", { className: "actions" });
  const block = button(one.blocked ? "Unblock this phone" : "Block this phone", () => {
    if (one.blocked) return act("problem/block", { id: one.id, block: false }, "It can send reports again.");
    const no = button("Cancel", () => below.replaceChildren(...last));
    below.replaceChildren(button("Yes, block it. It isn’t told so", () => act("problem/block", { id: one.id, block: true }, "The phone is blocked."), "danger"), no);
    no.focus();
  });
  const last = [button("Save note", () => change(one.id, { note: note.value }, "The note is saved.")), ...(one.mail ? [make("a", { className: "button plainly", href: `mailto:${one.mail}?subject=${encodeURIComponent(`Your ${idea ? "idea" : "report"} about Runiyomi`)}`, text: `Write to ${one.mail}` })] : []), ...(website ? [] : [block])];
  below.append(...last);
  const hint = (text) => make("p", { className: "hint", text });
  return make("article", { className: "author slim" },
    make("p", { className: "about" }, make("b", { text: KINDS[one.kind] ?? one.kind }), ` · ${one.n > 1 ? `${number(one.n)} times · ` : ""}${when(website ? one.since : one.made)}`),
    make("p", { className: "said", text: one.text, dir: "auto" }), ...(from(one) ? [hint(from(one))] : []),
    ...(one.state === "spam" ? [hint(WHY[one.why] ?? WHY.you)] : []), ...(one.blocked ? [hint("This phone is blocked.")] : []),
    ...(one.before ? [hint(`${one.before === 1 ? "1 report" : `${number(one.before)} reports`} came from this phone before.`)] : []),
    row,
    make("details", {}, make("summary", { text: [website ? "Note" : "Answer, note", one.log && "error log"].filter(Boolean).join(" and ") + (one.answer || one.note ? " ✓" : "") }),
      ...(website ? [] : [field("Answer", answer, "The phone that sent it shows this, as you write it."), make("p", { className: "actions" }, button("Send answer", () => change(one.id, { answer: answer.value }, "The answer is on its way.")), ...(one.state === "open" ? [button(idea ? "Answer and done" : "Answer and fixed", () => change(one.id, { answer: answer.value, state: "fixed" }, "Ticked off, with your answer."))] : []))]),
      field("Your own note", note, "Users never see it."), below,
      ...(one.log ? [make("pre", { className: "log", text: one.log, tabIndex: 0, dir: "ltr" })] : [])));
}

export async function problems({ again, badge }) {
  const { problems: all, aDay, choices } = await call("GET", "/api/admin/problems"), of = (state) => all.filter((one) => one.state === state);
  badge("problems", of("open").length);
  const act = (path, body, said) => busy(async () => { await call("POST", `/api/admin/${path}`, body); await again(); done(said); }), change = (id, body, said) => act("problem", { id, ...body }, said);
  const list = make("div", { className: "stack" }), filters = make("div", { className: "filters" }), exports = make("div", { className: "exports" });
  const tabs = make("div", { className: "tabs", role: "group", ariaLabel: "Which problems" }, ...TABS.map(([id, name]) => make("button", { type: "button", onclick: () => { tab = id; kind = sought = ""; draw(); } , value: id }, `${name}${of(id).length ? ` ${number(of(id).length)}` : ""}`)));
  const fill = () => {
    const words = sought.toLowerCase().trim().split(/\s+/), here = of(tab), shown = here.filter((one) => (!kind || one.kind === kind) && words.every((word) => [one.text, from(one), one.mail, one.note].some((text) => text.toLowerCase().includes(word))));
    list.replaceChildren(...(shown.length ? shown.map((one) => card(one, change, act)) : [make("p", { className: "hint", text: here.length ? "Nothing fits." : NONE[tab] })]));
  };
  const draw = () => {
    for (const one of tabs.children) one.ariaPressed = String(one.value === tab);
    const here = of(tab), kinds = [...new Set(here.map((one) => one.kind))];
    if (!kinds.includes(kind)) kind = "";
    // With a handful there is nothing to look for.
    filters.replaceChildren(...(here.length > 5 || kind || sought ? [field("Search", make("input", { type: "search", value: sought, oninput: (event) => { sought = event.target.value; fill(); } })), choice("About", [["", "Everything"], ...kinds.map((id) => [id, KINDS[id] ?? id])], kind, (value) => { kind = value; fill(); })] : []));
    const empty = button("Delete all spam", () => { const no = button("Cancel", () => exports.replaceChildren(empty)); exports.replaceChildren(button("Yes, delete it all", () => act("problems/empty", {}, "The spam is gone."), "danger"), no); no.focus(); });
    exports.replaceChildren(...(tab === "spam" && here.length ? [empty] : []));
    fill();
  };
  draw();
  const often = (n) => (n ? `${n} a day` : "None: reports are off"), least = make("details", { className: "keep" }, make("summary", { text: "How many a phone can send" }),
    choice("Reports from one phone", choices.map((n) => [String(n), often(n)]), String(aDay), (value) => act("problems/limit", { aDay: Number(value) }, "Saved.")),
    make("p", { className: "hint", text: "One home can send ten a day in all. When reports are off, people can still write you an email." }));
  return [tabs, filters, list, exports, least];
}
