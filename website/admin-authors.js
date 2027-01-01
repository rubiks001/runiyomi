// Authors who asked to publish, and what an admin decides about them.
import { button, busy, call, choice, done, make, when } from "./admin-kit.js";

const language = new Intl.DisplayNames("en", { type: "language" });
const GROUPS = [["asked", "Waiting for you"], ["more", "Waiting for an answer"], ["yes", "Authors"], ["no", "Declined"], ["out", "Shut out"]];
const CHOICES = {
  asked: [["yes", "Accept"], ["more", "Ask something"], ["no", "Decline"]], more: [["yes", "Accept"], ["no", "Decline"]],
  yes: [["out", "Shut out"]], no: [["yes", "Accept after all"]], out: [["yes", "Let back in"]],
};
let shown = "all", sought = "";

function card(author, again) {
  const note = make("textarea", { rows: 2, maxLength: 1000, placeholder: "Message to the author. Needed unless you accept." }); note.ariaLabel = `Message to ${author.pen}`;
  const buttons = CHOICES[author.state].map(([state, text]) => button(text, () => busy(async () => {
    if (state !== "yes" && !note.value.trim()) { note.focus(); throw new Error("wrong"); }
    await call("POST", "/api/admin/decide", { id: author.id, state, note: note.value });
    await again();
    done(`Done. ${author.pen} gets an email.`);
  }), state === "yes" ? "" : state === "out" ? "danger" : "plainly"));
  const facts = `${author.email} · ${language.of(author.lang)} · asked ${when(author.asked)}${author.decided && author.state !== "asked" ? ` · decided ${when(author.decided)}${author.by ? ` by ${author.by}` : ""}` : ""}`;
  return make("article", { className: "author" }, make("h3", { text: author.pen }), make("p", { className: "about", text: author.about }),
    make("p", {}, make("a", { href: author.link, text: author.link, target: "_blank", rel: "noopener noreferrer nofollow" })), make("p", { className: "hint", text: facts }),
    ...(author.note ? [make("blockquote", {}, make("strong", { text: "Last message to the author" }), make("span", { text: author.note }))] : []), note, make("p", { className: "actions" }, ...buttons));
}

export async function authors({ badge, again }) {
  const { authors: all } = await call("GET", "/api/admin/authors"), count = (state) => all.filter((one) => one.state === state).length;
  badge("authors", count("asked"));
  if (!all.length) return [make("p", { className: "hint", text: "Nobody has asked to publish yet. You get an email when someone does." })];
  const list = make("div", { className: "stack" });
  const fill = () => {
    const words = sought.trim().toLowerCase(), some = all.filter((one) => [one.pen, one.email, one.link, one.about].some((text) => text?.toLowerCase().includes(words)));
    const groups = GROUPS.filter(([state]) => shown === "all" || shown === state).flatMap(([state, title]) => {
      const here = some.filter((one) => one.state === state);
      return here.length ? [make("h3", { text: `${title} (${here.length})` }), ...here.map((one) => card(one, again))] : [];
    });
    list.replaceChildren(...groups.length ? groups : [make("p", { className: "hint", text: words ? "No author fits what you typed." : shown === "asked" ? "Nobody is waiting. You get an email when an author asks to publish." : "There is nobody here." })]);
  };
  const search = make("input", { type: "search", value: sought, placeholder: "Name, address or link", oninput: () => { sought = search.value; fill(); } });
  fill();
  return [make("div", { className: "filters" }, make("label", {}, "Search", search),
    choice("Show", [["all", `Everyone (${all.length})`], ...GROUPS.map(([state, title]) => [state, `${title} (${count(state)})`])], shown, (value) => { shown = value; fill(); })), list];
}
