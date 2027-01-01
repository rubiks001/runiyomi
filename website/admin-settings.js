// What is the same for everyone. A change is saved at once.
import { busy, call, choice, done, make } from "./admin-kit.js";

export async function settings({ again }) {
  const { layout, paused, layouts, best } = await call("GET", "/api/admin/settings"), named = (id) => layouts.find((one) => one.id === id)?.name;
  const set = (name, value, said) => busy(async () => { try { await call("POST", "/api/admin/setting", { name, value }); } finally { await again(); } done(said); });
  const closed = make("input", { type: "checkbox", checked: paused, onchange: () => set("paused", closed.checked, closed.checked ? "New authors can’t ask to publish for now." : "New authors can ask to publish again.") });
  return [
    make("h3", { text: "Layout for new users" }),
    choice("New users start with", [["", "What the app has by itself"], ["BEST", `The highest rated one (${best ? `now ${named(best)}` : "not clear yet, so what the app has"})`], ...layouts.map(({ id, name }) => [id, name])], layout, (value) => set("layout", value, "The layout for new users is saved.")),
    make("p", { className: "hint", text: "Only for people who are new. Whoever uses the app already keeps their layout. This works from version 0.17.0 of the app." }),
    make("h3", { text: "Requests of authors" }), make("label", { className: "tick" }, closed, "Pause new requests"),
    make("p", { className: "hint", text: "New authors then see that requests are paused. Authors you asked something can still answer, and everyone can still sign in." }),
  ];
}
