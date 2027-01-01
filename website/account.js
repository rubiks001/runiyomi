// Accept the terms once, see what a reader's account holds, or delete it. Signing in is in door.js.
import { begin, busy, call, lang, say, signedIn, tell } from "./door.js";
import { cube, date, words } from "./plain.js";

const [saved, terms, all] = ["saved", "terms", "all"].map((id) => document.getElementById(id));
terms.onsubmit = (event) => {
  event.preventDefault();
  if (!terms.yes.checked) { tell(words.terms_first, true); return terms.yes.focus(); }
  busy(async () => { await call("POST", "/api/agree", { terms: words.terms }); await signedIn(); cube.hop(); });
};
begin({
  name: "account", api: "/api", me: "/api/account", to: "web",
  open({ saved: save, agreed }) {
    terms.hidden = agreed;
    saved.hidden = all.hidden = !agreed;
    terms.reset();
    const size = save && new Intl.NumberFormat(lang, { maximumFractionDigits: 1 }).format(Math.max(save.size / 1000, 0.1));
    saved.textContent = save ? say(words.saved, { date: date(save.at), size }) : words.nothing;
    return agreed ? null : words.agree_title;
  },
});
