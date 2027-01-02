// The manga that authors publish: chapters that wait for an admin, what readers reported, and everything there is.
import { button, busy, call, choice, done, make, number, when } from "./admin-kit.js";
import { showPages } from "./pages.js";

const language = new Intl.DisplayNames("en", { type: "language" });
const REASONS = { copied: "Copied from someone else", minors: "Minors shown sexually", people: "Shows a real person", label: "Should have an 18+ label", hate: "Hate or threats", other: "Something else" };
const STATES = { open: "Readers see it", waiting: "Waiting for you", no: "Not shown" };
const size = (bytes) => (bytes >= 1e9 ? `${(bytes / 1e9).toFixed(1)} GB` : `${(bytes / 1e6).toFixed(1)} MB`);
const some = (n, what) => `${number(n)} ${what}${n === 1 ? "" : "s"}`;
const cover = ({ series, id, cover: version }) => make("img", { className: "jacket", alt: "", loading: "lazy", ...(version && { src: `/api/admin/cover?series=${series ?? id}&v=${version}` }) });
const facts = (one) => [`by ${one.pen}`, language.of(one.lang), one.adult && "18+", one.ai && "AI made some of the art"].filter(Boolean).join(" · ");
const reading = (one, chapter, pages, direction) => button("Read it", () => showPages(`${one.title} · ${number(chapter.number)}`, pages, async (n) => `/api/admin/page?chapter=${chapter.id}&n=${n}`, { close: "Close", direction }));
const note = (to) => { const box = make("textarea", { rows: 2, maxLength: 1000, placeholder: "Message to the author. Needed unless you accept." }); box.ariaLabel = `Message to ${to}`; return box; };
/** Does it, if there is a reason where one is needed. */
const act = (path, body, again, said, box) => busy(async () => {
  if (box && !box.value.trim()) { box.focus(); throw new Error("wrong"); }
  try { await call("POST", `/api/admin/works/${path}`, box ? { ...body, note: box.value } : body); } finally { await again(); }
  done(said);
});

function waiting(one, again) {
  const box = note(one.pen);
  return make("article", { className: "author" }, make("div", { className: "fronted" }, cover(one), make("div", {}, make("h3", { text: `${one.title}, chapter ${number(one.number)}${one.name ? `: ${one.name}` : ""}` }),
    make("p", { className: "hint", text: facts(one) }), make("p", { className: "hint", text: `${some(one.pages, "page")} · ${size(one.size)} · sent ${when(one.since)}${one.first ? " · New author" : ""}` }))),
  make("p", { className: "about", text: one.about }), box,
  make("p", { className: "actions" }, reading(one, one, one.pages), button("Accept", () => act("decide", { chapter: one.id, state: "open" }, again, `Done. Readers can see it now, and ${one.pen} gets an email.`), ""),
    button("Decline", () => act("decide", { chapter: one.id, state: "no" }, again, `Done. ${one.pen} gets an email.`, box))));
}

/** Only super admins get to see what authors deleted, and can take it away before the thirty days are over. */
const forGood = (body, name, again, more = "") => {
  const ask = button("Delete for good now", () => { ask.replaceWith(sure); }, "danger");
  const sure = make("div", { className: "sure" }, make("p", { text: `Delete ${name} for good? Nobody can bring it back after that, not even you.${more}` }), make("p", { className: "actions" },
    button("Yes, delete it", () => act("destroy", body, again, "It’s gone for good."), "danger"), button("Cancel", () => sure.replaceWith(ask))));
  return ask;
};
function deleted(one, again) {
  const isOne = one.kind === "chapter", name = isOne ? `${one.title}, chapter ${number(one.number)}${one.name ? `: ${one.name}` : ""}` : one.title;
  return make("li", {}, make("div", {}, make("strong", { text: name }), make("small", { text: `by ${one.pen} · ${isOne ? "" : "the whole manga · "}${some(one.pages, "page")} · ${size(one.size)} · its author can bring it back until ${when(one.until)}` })),
    make("p", { className: "actions" }, ...(isOne ? [reading(one, one, one.pages)] : []), forGood({ kind: one.kind, id: one.id }, `“${name}”`, again)));
}

function report(one, again, open) {
  return make("article", { className: "author" }, make("div", { className: "fronted" }, cover(one), make("div", {}, make("h3", { text: one.title }), make("p", { className: "hint", text: `by ${one.pen}${one.adult ? " · 18+" : ""}` }))),
    make("ul", { className: "entries" }, ...one.all.map((told) => make("li", {}, make("span", {}, make("b", { text: REASONS[told.reason] ?? told.reason }), told.number === null ? "" : ` · chapter ${number(told.number)}`, ...(told.note ? [make("q", { text: told.note })] : [])), make("small", { text: when(told.made) })))),
    make("p", { className: "actions" }, button("Look at it", () => open(one.series)), button("Nothing is wrong", () => act("reports", { series: one.series }, again, "The reports are closed."))));
}

/** One series with everything an admin can do about it. */
async function inside(id, again, open) {
  const one = await call("GET", `/api/admin/work?series=${id}`), box = note(one.pen), out = one.state === "out";
  const label = make("input", { type: "checkbox", checked: one.adult, onchange: () => act("adult", { series: id, adult: label.checked }, again, label.checked ? "It’s marked as 18+." : "The 18+ label is gone.") });
  const rows = one.chapters.map((chapter) => {
    const reason = note(one.pen), line = make("li", {}), ask = button("Take it away", () => { if (!reason.isConnected) { line.append(reason); reason.focus(); } else act("decide", { chapter: chapter.id, state: "no" }, again, `Done. ${one.pen} gets an email.`, reason); });
    line.append(make("div", {}, make("strong", { text: `${number(chapter.number)}${chapter.name ? `: ${chapter.name}` : ""}` }), make("em", { className: `state is-${chapter.state}`, text: STATES[chapter.state] }), make("small", { text: `${some(chapter.pages, "page")} · ${size(chapter.size)} · ${some(chapter.reads, "reader")}` })),
      ...(chapter.note ? [make("blockquote", {}, make("strong", { text: "Message to the author" }), make("span", { text: chapter.note }))] : []),
      make("p", { className: "actions" }, reading(one, chapter, chapter.pages, one.direction), ...(chapter.state === "open" ? [] : [button("Accept", () => act("decide", { chapter: chapter.id, state: "open" }, again, "Done. Readers can see it now."), "")]), ...(chapter.state === "no" ? [] : [ask])));
    return line;
  });
  return [
    make("p", {}, button("← All manga", () => open(null))),
    make("div", { className: "fronted" }, cover(one), make("div", {}, make("h3", { text: one.title }), make("p", { className: "hint", text: facts(one) }), make("p", { className: "hint", text: one.genres.join(", ") }))),
    make("p", { className: "about", text: one.about }),
    ...(out ? [make("blockquote", {}, make("strong", { text: "Removed. Message to the author" }), make("span", { text: one.note })), button("Give it back to readers", () => act("series", { series: id, state: "ok" }, again, "Readers can see it again."), ""), ...(one.super ? [forGood({ kind: "series", id }, `“${one.title}”`, again)] : [])]
      : [box, button("Remove this manga", () => act("series", { series: id, state: "out" }, again, `Readers can’t see it any more, and ${one.pen} gets an email.`, box), "danger")]),
    make("p", { className: "hint", text: out ? "30 days after it was removed it’s deleted for good." : "It disappears at once. You can give it back within 30 days." }),
    make("label", { className: "tick" }, label, "Only for adults (18+)"), make("h3", { text: "Chapters" }), make("ul", { className: "chapters" }, ...rows),
  ];
}

let at = null, sought = "", order = "updated";
const ORDERS = { updated: ["Last updated", (a, b) => b.updated - a.updated], reads: ["Most read", (a, b) => b.reads - a.reads], size: ["Largest", (a, b) => b.size - a.size], title: ["Title", (a, b) => a.title.localeCompare(b.title)] };
export async function works({ badge, again }) {
  const open = (id) => { at = id; busy(again); };
  if (at) { try { return await inside(at, again, open); } catch (error) { at = null; if (error.message !== "unknown") throw error; } }
  const all = await call("GET", "/api/admin/works"), list = make("div", { className: "mangas" });
  badge("works", all.waiting.length + all.reports.length);
  const fill = () => {
    const words = sought.trim().toLowerCase(), fit = all.series.filter((one) => `${one.title} ${one.pen}`.toLowerCase().includes(words)).sort(ORDERS[order][1]);
    list.replaceChildren(...fit.map((one) => make("button", { type: "button", onclick: () => open(one.id) }, cover(one), make("span", {}, make("strong", { text: one.title }), make("small", { text: facts(one) }), make("small", { text: `${some(one.chapters, "chapter")} · ${some(one.reads, "reader")} · ${size(one.size)}` }),
      ...(one.state === "out" || one.author !== "yes" ? [make("em", { className: "state is-no", text: one.state === "out" ? "Removed" : one.author === "leaving" ? "Its author deleted their account" : "Its author is shut out" })] : [])))), ...(fit.length ? [] : [make("p", { className: "hint", text: words ? "No manga fits what you typed." : "No author has added a manga yet." })]));
  };
  const search = make("input", { type: "search", value: sought, placeholder: "Title or author", oninput: () => { sought = search.value; fill(); } });
  fill();
  return [
    ...(all.open ? [] : [make("p", { className: "hint", text: "Uploading is closed. You can open it under Settings." })]),
    ...(all.waiting.length ? [make("h3", { text: `Waiting for you (${all.waiting.length})` }), ...all.waiting.map((one) => waiting(one, again))] : []),
    ...(all.reports.length ? [make("h3", { text: `Reported by readers (${all.reports.length})` }), ...all.reports.map((one) => report(one, again, open))] : []),
    ...(all.waiting.length || all.reports.length ? [] : [make("p", { className: "calm", text: "No chapters are waiting, and nothing is reported." })]),
    make("h3", { text: `All manga (${all.series.length})` }), make("div", { className: "filters" }, make("label", {}, "Search", search), choice("Order", Object.entries(ORDERS).map(([id, [name]]) => [id, name]), order, (value) => { order = value; fill(); })), list,
    ...(all.gone?.length ? [make("h3", { text: `Deleted by their authors (${all.gone.length})` }), make("p", { className: "hint", text: "Each stays for 30 days in case it was a mistake. Only you and the other super admins see this list." }), make("ul", { className: "chapters" }, ...all.gone.map((one) => deleted(one, again)))] : []),
    make("p", { className: "hint", text: `${size(all.used)} of ${size(all.most)} used by all authors together.` }),
  ];
}
