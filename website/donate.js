// The ways to donate, as they are chosen on the admin page, see site/donations.js. Paying happens on the website of the service.
import { make } from "./make.js";
import { words } from "./plain.js";

const [give, note, ways, nothing, retry] = ["give", "note", "ways", "nothing", "retry"].map((id) => document.getElementById(id));

async function load() {
  retry.hidden = nothing.hidden = true;
  give.ariaBusy = "true";
  try {
    const res = await fetch(`/api/donations?lang=${document.documentElement.lang.slice(0, 2)}`);
    if (!res.ok) throw new Error(res.status);
    const all = await res.json();
    note.textContent = all.note;
    note.hidden = !all.note;
    ways.replaceChildren(...all.ways.map(({ link, text, name }) => make("li", {}, make("a", { className: "button", href: link, target: "_blank", rel: "noopener noreferrer", dir: "auto", text }), make("span", { text: name, dir: "auto" }))));
    nothing.textContent = words.empty;
    nothing.hidden = all.ways.length > 0;
  } catch (error) {
    console.error(error);
    nothing.textContent = words.failed;
    nothing.hidden = retry.hidden = false;
  } finally { give.ariaBusy = "false"; }
}
retry.onclick = load;
load();
