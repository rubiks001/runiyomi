// What every admin did in the last year.
import { button, busy, call, choice, date, make, paper, print, RIGHTS, save, when } from "./admin-kit.js";
import { csv } from "./report.js";

const names = (rights) => rights.split(", ").map((one) => RIGHTS[one]).filter(Boolean).join(", ") || "Nothing";
/** What happened, in words. The name of an author or an address comes after it. */
const DID = {
  in: ({ was }) => (was === "google" ? "signed in with Google" : "signed in"), terms: () => "accepted the terms of", "survey-add": () => "made the survey", "survey-change": () => "changed the survey", "survey-end": () => "ended the survey early", "survey-remove": () => "removed the survey", "message-add": () => "sent the message", "message-end": () => "stopped the message", "message-remove": () => "removed the message", event: () => "changed the yearly event",
  setting: () => "changed the setting", add: () => "added the admin", remove: () => "removed the admin", rights: () => "changed the privileges of",
  more: () => "asked a question to", no: () => "declined", out: () => "shut out", yes: ({ was }) => (was === "out" ? "let back in" : was === "no" ? "accepted after all" : "accepted"),
  "work-yes": ({ was }) => (was === "no" ? "gave back" : "accepted"), "work-no": ({ was }) => (was === "open" ? "took away" : "declined"), "work-out": () => "removed the manga", "work-back": () => "gave back the manga", "work-adult": ({ note }) => (note === "yes" ? "marked as 18+" : "took the 18+ label off"), "work-reports": () => "closed the reports about", "work-destroy": () => "deleted for good", destroy: () => "deleted for good the account of",
};
const ACTIONS = [["", "Everything"], ["in", "Signing in"], ["terms", "Accepted terms"], ["yes", "Accepted authors"], ["more", "Questions to authors"], ["no", "Declined authors"], ["out", "Authors shut out"], ["add", "Added admins"], ["remove", "Removed admins"], ["rights", "Changed privileges"], ["survey-add,survey-change,survey-end,survey-remove", "Surveys"], ["message-add,message-end,message-remove", "Messages"], ["work-yes,work-no", "Chapters"], ["work-out,work-back", "Manga removed or given back"], ["work-destroy,destroy", "Deleted for good"], ["work-adult,work-reports", "18+ labels and reports"], ["event", "Yearly event"], ["setting", "Settings"]];
/** These say how it was before, in front of how it is now. */
const CHANGES = ["event", "setting", "survey-change"];
const note = (one) => (one.what === "rights" ? `${names(one.was)} → ${names(one.note)}` : one.what === "work-adult" ? null : CHANGES.includes(one.what) && one.was ? `${one.was} → ${one.note}` : one.note);
/** Something newer than this page is still shown. */
const did = (one) => DID[one.what]?.(one) ?? one.what;

export const line = (one) => make("li", {}, make("span", {}, `${one.who} `, make("b", { text: did(one) }), one.about ? ` ${one.about}` : "", ...(note(one) ? [["yes", "more", "no", "out", "work-no", "work-out"].includes(one.what) ? make("q", { text: one.note }) : make("em", { text: note(one).replace(/\d{4}-\d\d-\d\d/g, date) })] : [])), make("small", { text: when(one.at) }));
export const read = (wanted) => call("GET", `/api/admin/log?${new URLSearchParams(Object.entries(wanted).filter(([, value]) => value))}`);

const wanted = { who: "", what: "", from: "", to: "" };
export async function activity() {
  const list = make("ol", { className: "entries" }), older = button("Show older", () => busy(() => more())), none = make("p", { className: "hint", text: "Nothing here fits." });
  let entries = [], people = [], left = false;
  const more = async (fresh) => {
    const seen = await read({ ...wanted, before: fresh ? "" : entries.at(-1)?.id });
    if (fresh) { entries = []; list.replaceChildren(); }
    entries.push(...seen.entries);
    list.append(...seen.entries.map(line));
    ({ people, more: left } = seen);
    older.hidden = !left;
    none.hidden = entries.length > 0;
  };
  const all = async () => { while (left) await more(); }, set = (key) => (value) => busy(async () => { wanted[key] = value; await more(true); });
  await more(true);
  const day = (key, label) => { const input = make("input", { type: "date", value: wanted[key], onchange: () => set(key)(input.value) }); return make("label", {}, label, input); };
  const today = () => new Date().toISOString().slice(0, 10), name = () => `runiyomi-activity-${today()}`;
  const about = () => [wanted.who || "Everyone", ACTIONS.find(([id]) => id === wanted.what)[1], wanted.from && `from ${wanted.from}`, wanted.to && `to ${wanted.to}`].filter(Boolean).join(" · ");
  const top = make("div");
  return [
    top, make("p", { className: "hint", text: "What every admin did in the last year." }),
    make("div", { className: "filters" }, choice("Who", [["", "Everyone"], ...people.map((one) => [one, one])], wanted.who, set("who")), choice("What", ACTIONS, wanted.what, set("what")), day("from", "From"), day("to", "To")),
    make("div", { className: "exports" },
      button("Save as PDF", () => busy(async () => { await all(); top.replaceChildren(paper("Activity", about())); print(name()); })),
      button("Save as table (CSV)", () => busy(async () => { await all(); save(`${name()}.csv`, csv([["When", "Who", "What", "About", "Note"], ...entries.map((one) => [new Date(one.at).toISOString(), one.who, did(one), one.about, note(one)])])); }))),
    list, none, older,
  ];
}
