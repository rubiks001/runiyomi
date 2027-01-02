// Authors who asked to publish, and what an admin decides about them.
import { button, busy, call, choice, done, make, when } from "./admin-kit.js";

const language = new Intl.DisplayNames("en", { type: "language" });
const GROUPS = [["asked", "Waiting for you"], ["more", "Waiting for an answer"], ["yes", "Authors"], ["no", "Declined"], ["out", "Shut out"]];
const CHOICES = {
  asked: [["yes", "Accept"], ["more", "Ask something"], ["no", "Decline"]], more: [["yes", "Accept"], ["no", "Decline"]],
  yes: [["out", "Shut out"]], no: [["yes", "Accept after all"]], out: [["yes", "Let back in"]],
};
/** What an author reads when it isn't a yes. */
const REASON = { more: "What do you want to ask?", no: "Why not? The author gets this by email.", out: "Why? The author gets this by email." };
let shown = "all", sought = "";

/** Only for super admins: takes a deleted account away before its thirty days are over. */
function forGood(author, again) {
  const ask = button("Delete for good now", () => ask.replaceWith(sure), "danger");
  const sure = make("div", { className: "sure" }, make("p", { text: `Delete the account of ${author.pen} and all their manga for good? Nobody can bring it back after that, not even you.` }), make("p", { className: "actions" },
    button("Yes, delete it", () => busy(async () => { await call("POST", "/api/admin/author/destroy", { id: author.id }); await again(); done("It’s gone for good."); }), "danger"), button("Cancel", () => sure.replaceWith(ask))));
  return ask;
}

function card(author, again, first) {
  const note = make("textarea", { rows: 3, maxLength: 1000 }), asking = make("label", { hidden: true }, make("span"), note), row = make("p", { className: "actions" });
  const send = (state) => busy(async () => {
    if (state !== "yes" && !note.value.trim()) { note.focus(); throw new Error("wrong"); }
    await call("POST", "/api/admin/decide", { id: author.id, state, note: state === "yes" ? "" : note.value });
    await again();
    done(`Done. ${author.pen} gets an email.`);
  });
  // Only a yes needs no words, so the field for them comes when it's something else.
  const choose = () => { asking.hidden = true; row.replaceChildren(...CHOICES[author.state].map(([state, text]) => button(text, () => (state === "yes" ? send(state) : explain(state, text)), state === "yes" ? "" : state === "out" ? "danger" : "plainly"))); };
  const explain = (state, text) => {
    asking.firstChild.textContent = REASON[state];
    asking.hidden = false;
    row.replaceChildren(button(state === "more" ? "Send" : text, () => send(state), state === "out" ? "danger" : ""), button("Cancel", choose));
    note.focus();
  };
  choose();
  const facts = `${author.email} · ${language.of(author.lang)} · asked ${when(author.asked)}${author.decided && author.state !== "asked" ? ` · decided ${when(author.decided)}${author.by ? ` by ${author.by}` : ""}` : ""}`;
  const inner = [...(author.leaving ? [make("p", { className: "message", text: `This account was deleted. It comes back if they sign in before ${when(author.leaving)}. Until then readers don’t see their manga.` }), ...(first ? [forGood(author, again)] : [])] : []), make("p", { className: "about", text: author.about }),
    make("p", {}, make("a", { href: author.link, text: author.link, target: "_blank", rel: "noopener noreferrer nofollow" })), make("p", { className: "hint", text: facts }),
    ...(author.note ? [make("blockquote", {}, make("strong", { text: "Last message to the author" }), make("span", { text: author.note }))] : []), asking, row];
  // Who is decided about is one line, until someone wants to know more.
  return author.state === "asked" ? make("article", { className: "author" }, make("h3", { text: author.pen }), ...inner) : make("details", { className: "author" }, make("summary", { text: author.pen }), ...inner);
}

export async function authors({ badge, again }) {
  const { authors: all, super: first } = await call("GET", "/api/admin/authors"), count = (state) => all.filter((one) => one.state === state).length;
  badge("authors", count("asked"));
  if (!all.length) return [make("p", { className: "hint", text: "Nobody has asked to publish yet. You get an email when someone does." })];
  const list = make("div", { className: "stack" });
  const fill = () => {
    const words = sought.trim().toLowerCase(), some = all.filter((one) => [one.pen, one.email, one.link, one.about].some((text) => text?.toLowerCase().includes(words)));
    const groups = GROUPS.filter(([state]) => shown === "all" || shown === state).flatMap(([state, title]) => {
      const here = some.filter((one) => one.state === state);
      return here.length ? [make("h3", { text: `${title} (${here.length})` }), ...here.map((one) => card(one, again, first))] : [];
    });
    list.replaceChildren(...groups.length ? groups : [make("p", { className: "hint", text: words ? "No author fits what you typed." : shown === "asked" ? "Nobody is waiting. You get an email when an author asks to publish." : "There is nobody here." })]);
  };
  const search = make("input", { type: "search", value: sought, placeholder: "Name, address or link", oninput: () => { sought = search.value; fill(); } });
  fill();
  return [make("div", { className: "filters" }, make("label", {}, "Search", search),
    choice("Show", [["all", `Everyone (${all.length})`], ...GROUPS.map(([state, title]) => [state, `${title} (${count(state)})`])], shown, (value) => { shown = value; fill(); })), list];
}
