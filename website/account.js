// See what a reader's account holds, or delete it. Signing in is in door.js.
import { begin, lang, say } from "./door.js";
import { date, words } from "./plain.js";

const saved = document.getElementById("saved");
begin({
  name: "account", api: "/api", me: "/api/account", to: "web",
  open({ saved: save }) {
    const size = save && new Intl.NumberFormat(lang, { maximumFractionDigits: 1 }).format(Math.max(save.size / 1000, 0.1));
    saved.textContent = save ? say(words.saved, { date: date(save.at), size }) : words.nothing;
  },
});
