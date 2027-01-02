// The page with questions and answers: searching in them, and links that open one of them.
import { words } from "./plain.js";
import { finder } from "./faq-find.js";

const at = (id) => document.getElementById(id);
const form = at("seek"), field = form.q, hits = at("hits"), groups = at("groups"), found = at("found");
const asks = [...groups.querySelectorAll(".ask")], places = new Map(asks.map((ask) => [ask, ask.parentElement]));
const find = finder(asks.map((ask) => ({ id: ask.id, q: ask.querySelector("h3").textContent, a: ask.querySelector("p").textContent, k: words.k[ask.id] })), document.documentElement.lang);

/** Shows what fits the text, the best first, or everything by topic. */
const show = (text) => {
  const ids = text && find(text);
  // Every question goes back to its topic first, so that they stay in order.
  for (const [ask, place] of places) if (ids || hits.contains(ask)) place.append(ask);
  if (ids) {
    asks.forEach((ask) => { ask.open = false; });
    hits.append(...ids.map(at));
    if (ids.length === 1) at(ids[0]).open = true;
    found.querySelector("h2").textContent = (ids.length ? words.found : words.none).replace("{n}", ids.length).replace("{text}", text);
    found.querySelector("p").hidden = ids.length > 0;
  }
  found.hidden = hits.hidden = !ids;
  groups.hidden = !!ids;
};

const type = (text) => {
  show(text);
  const address = new URL(location);
  if (text) address.searchParams.set("q", text); else address.searchParams.delete("q");
  address.hash = "";
  history.replaceState(null, "", address.href.replace(/#$/, ""));
};
field.addEventListener("input", () => type(field.value.trim()));
form.addEventListener("submit", (event) => {
  event.preventDefault();
  // Puts a phone's keyboard away, which covers what was found.
  field.blur();
});
form.hidden = false;

/** A link to a question opens it, and one to a topic ends the search. */
const open = () => {
  const one = location.hash && at(decodeURIComponent(location.hash.slice(1)));
  if (!one || !groups.contains(one) && !hits.contains(one)) return;
  if (!groups.hidden || !hits.contains(one)) {
    field.value = "";
    show("");
  }
  if (one.matches(".ask")) one.open = true;
  one.scrollIntoView();
};
addEventListener("hashchange", open);
// Tapping the topic that is already in the address changes nothing there.
document.querySelector(".topics").addEventListener("click", () => setTimeout(open));

const asked = new URLSearchParams(location.search).get("q")?.trim().slice(0, 100);
if (asked && !location.hash) show(field.value = asked);
open();

// Marks the topic someone is at.
const links = new Map([...document.querySelectorAll(".topics a")].map((link) => [at(link.hash.slice(1)), link]));
const watch = new IntersectionObserver((seen) => {
  for (const { target, isIntersecting } of seen) links.get(target).toggleAttribute("data-here", isIntersecting);
}, { rootMargin: "-20% 0% -65%" });
for (const group of links.keys()) watch.observe(group);
