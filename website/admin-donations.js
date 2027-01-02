// How people can donate, on the website and in the app. Every change is saved at once.
import { button, busy, call, choice, done, field, make } from "./admin-kit.js";

const OWN = "own", OTHER = "other";

/** For a new way, or to change one. keep gets what was filled in. */
function form(one, { brands, buttons }, keep, close) {
  const box = make("form", { className: "survey stack", noValidate: true });
  const link = make("input", { type: "url", maxLength: 300, dir: "ltr", value: one?.link ?? "" }), name = make("input", { type: "text", maxLength: 40, value: one?.name ?? "" }), own = make("input", { type: "text", maxLength: 40, value: one?.own ?? "", dir: "auto" }), on = make("input", { type: "checkbox", checked: one?.on ?? true });
  const naming = field("Its name", name, "What people read under the button"), saying = field("Your own words", own, "At most 40 letters. Everyone sees them as you write them, in every language.");
  const service = choice("Service", brands.map(({ id, name: text }) => [id, text]), one?.brand ?? brands[0].id, () => show()), words = choice("What the button says", [...buttons.map(({ id, text }) => [id, text]), [OWN, "My own words…"]], one?.words ?? buttons[0].id, () => show());
  const chosen = (label) => label.querySelector("select").value;
  const show = () => {
    naming.hidden = chosen(service) !== OTHER;
    saying.hidden = chosen(words) !== OWN;
    link.placeholder = brands.find(({ id }) => id === chosen(service)).example;
  };
  show();
  box.onsubmit = (event) => {
    event.preventDefault();
    const brand = chosen(service), says = chosen(words);
    keep({ brand, link: link.value, words: says, on: on.checked, ...(brand === OTHER && { name: name.value }), ...(says === OWN && { own: own.value }) });
  };
  box.append(make("h3", { text: one ? "Change this way" : "New way to donate" }), service, naming, field("Your link there", link, "Your own page on that service. Copy it from the browser."), words, saying,
    make("label", { className: "tick" }, on, "Show it to everyone"), make("p", { className: "actions" }, make("button", { className: "button", text: "Save" }), button("Cancel", close)));
  return box;
}

export async function donations({ again }) {
  const all = await call("GET", "/api/admin/donations"), { ways, brands, buttons, most } = all, writing = make("div");
  const save = (next, said) => busy(async () => {
    await call("POST", "/api/admin/donations", { ways, note: all.note, seen: all.seen, ...next });
    await again();
    done(said);
  });
  const close = () => { writing.replaceChildren(); add.hidden = ways.length >= most; };
  const open = (one, keep) => {
    add.hidden = true;
    writing.replaceChildren(form(one, all, keep, close));
    writing.scrollIntoView({ block: "start" });
    writing.querySelector("select").focus({ preventScroll: true });
  };
  const add = button("Add a way to donate", () => open(null, (made) => save({ ways: [...ways, made] }, made.on ? "Saved. Everyone can see it now." : "Saved. Nobody sees it until you show it.")), "");
  add.hidden = ways.length >= most;
  const moved = (at, to) => { const next = [...ways]; next.splice(to, 0, ...next.splice(at, 1)); return next; };
  const card = (one, at) => {
    const named = one.name ?? brands.find(({ id }) => id === one.brand).name, row = make("p", { className: "actions" }), shown = make("input", { type: "checkbox", checked: one.on, onchange: () => save({ ways: ways.with(at, { ...one, on: shown.checked }) }, shown.checked ? "Everyone can see it now." : "Nobody sees it any more.") });
    const first = [button("Change", () => open(one, (made) => save({ ways: ways.with(at, made) }, "Saved."))), ...(at ? [button("Move up", () => save({ ways: moved(at, at - 1) }, "Moved up."))] : []), ...(at < ways.length - 1 ? [button("Move down", () => save({ ways: moved(at, at + 1) }, "Moved down."))] : []),
      button("Remove", () => { const no = button("Cancel", () => row.replaceChildren(...first)); row.replaceChildren(button("Yes, remove it", () => save({ ways: ways.toSpliced(at, 1) }, "Removed."), "danger"), no); no.focus(); })];
    row.append(...first);
    return make("article", { className: "author" }, make("h3", { text: one.own ?? buttons.find(({ id }) => id === one.words).text }), make("p", { text: named }), make("p", {}, make("a", { href: one.link, text: one.link, target: "_blank", rel: "noopener noreferrer" })),
      make("label", { className: "tick" }, shown, "Show it to everyone"), row);
  };
  const note = make("textarea", { rows: 3, maxLength: 300, value: all.note, dir: "auto" }), message = make("form", { className: "stack", noValidate: true, onsubmit: (event) => { event.preventDefault(); save({ note: note.value }, "The message is saved."); } },
    field("Message above the buttons", note, "Say something nice or funny, or leave it empty. Everyone sees it as you write it, in every language."), make("p", { className: "actions" }, make("button", { className: "button plainly", text: "Save message" })));
  return [
    make("p", { className: "hint" }, "People find this under “Support the developer”, in the app and ", make("a", { href: "/donate/", text: "on the website", target: "_blank" }), ". A change is there at once. They pay on the website of the service, and the money goes straight to your account there."),
    make("div", { className: "stack" }, ...(ways.length ? ways.map(card) : [make("p", { className: "hint", text: "There is no way to donate yet. The page is there already, and says so." })])),
    make("div", { className: "exports" }, add), writing, make("h3", { text: "Your message" }), message,
  ];
}
