// Where the app crashed or stopped answering. The same crash from many phones is one entry. Only super admins see it.
import { busy, button, call, done, field, languages, make, number, tell, when } from "./admin-kit.js";

const WHAT = { crash: "Crash", freeze: "Freeze", native: "Crash below the app", memory: "Memory full" };
const TABS = [["open", "Open"], ["fixed", "Fixed"]];
const NONE = { open: "No crashes, as far as anyone sent one.", fixed: "What you tick off as fixed comes here. It opens again by itself when a newer version crashes the same way." };
const NAMES = { version: "Version", code: "Build", android: "Android", phone: "Phone", chip: "Chip", lang: "Language", layout: "Layout", memory: "Memory of the app", ram: "Free memory of the phone", space: "Free storage", screen: "Open page", reading: "In the reader", up: "Open for", took: "Frozen for", thread: "Thread" };
const shown = (name, value) => (name === "lang" ? languages.of(value) : name === "layout" ? `${value[0]}${value.slice(1).toLowerCase()}` : value);

let tab = "open";

/** Everything about one report as text, to paste somewhere. */
const whole = (crash, { about, text, log, steps }) => [`${WHAT[crash.what] ?? crash.what}: ${crash.title}`, `${number(crash.n)} times, versions ${crash.versions.join(", ")}`, "",
  ...Object.entries(NAMES).filter(([name]) => about[name]).map(([name, title]) => `${title}: ${shown(name, about[name])}`), ...(text ? ["", `They wrote: ${text}`] : []), "", log, ...(steps ? ["", "Before that:", steps] : [])].join("\n");

function report(crash, one) {
  const { about, text, log, steps, made } = one, copy = button("Copy everything", async () => {
    try { await navigator.clipboard.writeText(whole(crash, one)); copy.textContent = "Copied"; } catch { tell("Copying isn’t allowed here. Select the text instead.", true); }
  });
  return make("div", { className: "stack" }, make("p", { className: "about" }, make("b", { text: when(made) })), ...(text ? [make("p", { className: "said", text, dir: "auto" })] : []),
    make("dl", { className: "facts" }, ...Object.entries(NAMES).filter(([name]) => about[name]).map(([name, title]) => make("div", {}, make("dt", { text: title }), make("dd", { text: shown(name, about[name]), dir: "auto" })))),
    make("pre", { className: "log", text: log, tabIndex: 0, dir: "ltr" }), ...(steps ? [make("p", { className: "hint", text: "What happened before that:" }), make("pre", { className: "log", text: steps, tabIndex: 0, dir: "ltr" })] : []), make("p", { className: "actions" }, copy));
}

function card(crash, act) {
  const note = make("textarea", { rows: 2, maxLength: 1000, value: crash.note, dir: "auto" }), row = make("p", { className: "actions" }), below = make("p", { className: "actions" }), reports = make("div", { className: "stack" });
  const put = (body, said) => () => act("crash", { id: crash.id, ...body }, said);
  row.append(crash.state === "open" ? button("Fixed", put({ state: "fixed" }, "Ticked off."), "") : button("Open again", put({ state: "open" }, "It’s open again.")));
  const last = [button("Save note", () => act("crash", { id: crash.id, note: note.value }, "The note is saved.")), button("Remove", () => {
    const no = button("Cancel", () => below.replaceChildren(...last));
    below.replaceChildren(button("Yes, remove it with its reports", () => act("crash/remove", { id: crash.id }, "Removed."), "danger"), no);
    no.focus();
  })];
  below.append(...last);
  // The logs are long, so they come when someone wants them.
  const look = make("details", { ontoggle: async () => {
    if (!look.open || reports.childElementCount) return;
    reports.replaceChildren(make("p", { className: "hint", text: "One moment…" }));
    try { const all = (await call("GET", `/api/admin/crash?id=${crash.id}`)).reports; reports.replaceChildren(...all.map((one) => report(crash, one))); } catch { reports.replaceChildren(); look.open = false; tell("The reports didn’t load. Try again.", true); }
  } }, make("summary", { text: "Reports and logs" }), reports);
  const many = `${crash.n === 1 ? "Once" : `${number(crash.n)} times`} · ${crash.phones === 1 ? "1 phone" : `${number(crash.phones)} phones`}`;
  return make("article", { className: "author slim" },
    make("p", { className: "about" }, make("b", { text: WHAT[crash.what] ?? crash.what }), ` · ${many} · ${when(crash.since)}`),
    make("p", { className: "said trace", text: crash.title, dir: "ltr" }),
    make("p", { className: "hint", text: `${crash.versions.length > 1 ? "Versions" : "Version"} ${crash.versions.join(", ") || "unknown"}` }),
    ...(crash.came ? [make("p", { className: "hint", text: "You ticked it off, but a newer version crashed the same way." })] : []),
    ...crash.texts.slice(0, 3).map((text) => make("blockquote", { text, dir: "auto" })),
    row, look, make("details", {}, make("summary", { text: `Note and remove${crash.note ? " ✓" : ""}` }), field("Your own note", note, "Users never see it."), below));
}

export async function crashes({ again, badge }) {
  const { crashes: all } = await call("GET", "/api/admin/crashes"), of = (state) => all.filter((one) => one.state === state);
  badge("crashes", of("open").length);
  const act = (path, body, said) => busy(async () => { await call("POST", `/api/admin/${path}`, body); await again(); done(said); }), list = make("div", { className: "stack" });
  const tabs = make("div", { className: "tabs", role: "group", ariaLabel: "Which crashes" }, ...TABS.map(([id, name]) => make("button", { type: "button", value: id, onclick: () => { tab = id; draw(); } }, `${name}${of(id).length ? ` ${number(of(id).length)}` : ""}`)));
  const draw = () => {
    for (const one of tabs.children) one.ariaPressed = String(one.value === tab);
    const here = of(tab);
    list.replaceChildren(...(here.length ? here.map((one) => card(one, act)) : [make("p", { className: "hint", text: NONE[tab] })]));
  };
  draw();
  return [tabs, list, make("p", { className: "hint", text: "The app asks before it sends one. Reports are removed after half a year." })];
}
