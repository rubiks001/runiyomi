// What is the same for everyone. A change is saved at once.
import { busy, call, choice, done, make } from "./admin-kit.js";

export async function settings({ again }) {
  const { layout, paused, uploads, adult, layouts, best } = await call("GET", "/api/admin/settings"), named = (id) => layouts.find((one) => one.id === id)?.name;
  const set = (name, value, said) => busy(async () => { try { await call("POST", "/api/admin/setting", { name, value }); } finally { await again(); } done(said); });
  const closed = make("input", { type: "checkbox", checked: paused, onchange: () => set("paused", closed.checked, closed.checked ? "New authors can’t ask to publish for now." : "New authors can ask to publish again.") });
  const open = make("input", { type: "checkbox", checked: uploads, onchange: () => set("uploads", open.checked, open.checked ? "Authors can send chapters now." : "Uploading is closed. What is published stays.") });
  const grown = make("input", { type: "checkbox", checked: adult, onchange: () => set("adult", grown.checked, grown.checked ? "Authors can publish 18+ manga." : "18+ manga is hidden now, and nobody can add any.") });
  return [
    make("h3", { text: "Layout for new users" }),
    choice("New users start with", [["", "What the app has by itself"], ["BEST", `The highest rated one (${best ? `now ${named(best)}` : "not clear yet, so what the app has"})`], ...layouts.map(({ id, name }) => [id, name])], layout, (value) => set("layout", value, "The layout for new users is saved.")),
    make("p", { className: "hint", text: "Only for people who are new. Whoever uses the app already keeps their layout. This works from version 0.17.0 of the app." }),
    make("h3", { text: "Requests of authors" }), make("label", { className: "tick" }, closed, "Pause new requests"),
    make("p", { className: "hint", text: "New authors then see that requests are paused. Authors you asked something can still answer, and everyone can still sign in." }),
    make("h3", { text: "Manga of authors" }), make("label", { className: "tick" }, open, "Authors can upload"),
    make("p", { className: "hint", text: "While this is off, nobody can send or change anything. Readers still see what is published." }),
    make("label", { className: "tick" }, grown, "18+ manga is allowed"), make("p", { className: "hint", text: "Before you switch this on, check what Cloudflare and the payment provider allow. While it’s off, readers see no 18+ manga at all." }),
  ];
}
