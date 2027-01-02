// What authors publish on Runiyomi: a shelf to look through, and a page for each manga with ?manga=. Reading happens in the app.
import { make } from "./make.js";
import { words } from "./plain.js";

const [shelf, picks, gallery, manga, nothing, further, more] = ["shelf", "picks", "gallery", "manga", "nothing", "further", "more"].map((id) => document.getElementById(id));
const lang = document.documentElement.lang.slice(0, 2), home = lang === "en" ? "/" : `/${lang}/`, here = new URLSearchParams(location.search), fields = picks.elements;
const say = (text, values) => text.replace(/\{(\w+)\}/g, (_, key) => values[key]);
const languages = new Intl.DisplayNames(document.documentElement.lang, { type: "language" }), plain = new Intl.NumberFormat(lang, { useGrouping: false, maximumFractionDigits: 2, numberingSystem: "latn" });
const named = (code) => { const name = languages.of(code); return name.charAt(0).toLocaleUpperCase(lang) + name.slice(1); };
const day = new Intl.DateTimeFormat(lang === "en" ? "en-GB" : lang, { dateStyle: "medium" });

async function ask(path) {
  const res = await fetch(`/api/originals${path}`);
  if (!res.ok) throw new Error((await res.json().catch(() => ({}))).error ?? "broken");
  return res.json();
}
/** What someone wrote can run the other way than the page. */
const written = (tag, text, more) => make(tag, { text, dir: "auto", ...more });
const jacket = (one) => make("img", { className: "jacket", src: `/api/originals/cover?series=${one.id}&v=${one.cover}`, alt: "", loading: "lazy" });
const button = (text, onclick) => make("button", { type: "button", className: "button plainly", text, onclick });

function tell(title, text, ...does) {
  nothing.replaceChildren(...(title ? [make("h2", { text: title })] : []), ...(text ? [make("p", { text })] : []), ...does);
  nothing.hidden = false;
}

// ---- The shelf ----

const chosen = () => ({ q: fields.q.value.trim(), sort: fields.sort.value, in: fields.in.value, genre: fields.genre.value });
let page = 1, latest = 0;
/** Only the newest answer counts, as someone can type faster than answers come. */
async function list(next) {
  const mine = ++latest, { q, sort, in: spoken, genre } = chosen(), asked = new URLSearchParams({ sort, page: next ? page + 1 : 1 });
  for (const [key, value] of [["q", q], ["lang", spoken], ["genre", genre]]) if (value) asked.set(key, value);
  shelf.ariaBusy = "true";
  try {
    const found = await ask(`?${asked}`);
    if (mine !== latest) return;
    page = next ? page + 1 : 1;
    const cards = found.series.map((one) => make("li", {}, make("a", { href: `?manga=${one.id}` }, jacket(one), written("strong", one.title), written("small", one.pen))));
    if (next) { gallery.append(...cards); cards[0]?.firstChild.focus(); } else gallery.replaceChildren(...cards);
    further.hidden = !found.more;
    nothing.hidden = true;
    const isSearch = Boolean(q || spoken || genre), isEmpty = !next && !found.series.length;
    // Without any manga there is nothing to look through either.
    picks.hidden = isEmpty && !isSearch;
    if (isEmpty) isSearch ? tell(null, words.nothing, button(words.clear, () => { picks.reset(); list(); remember(); })) : tell(words.empty_title, words.empty);
  } catch (error) {
    console.error(error);
    if (mine === latest) tell(null, words.error, button(words.retry, () => list(next)));
  } finally { if (mine === latest) shelf.ariaBusy = "false"; }
}
/** So that going back leads to the same shelf. */
function remember() {
  const kept = new URLSearchParams(Object.entries(chosen()).filter(([key, value]) => value && !(key === "sort" && value === "updated")));
  history.replaceState(null, "", kept.size ? `?${kept}` : location.pathname);
}

let typing;
picks.oninput = ({ target }) => { clearTimeout(typing); typing = setTimeout(() => { remember(); list(); }, target === fields.q ? 350 : 0); };
picks.onsubmit = (event) => { event.preventDefault(); clearTimeout(typing); remember(); list(); };
more.onclick = () => list(true);

async function overview() {
  // The shelf doesn't need to wait for what can be chosen, unless something is chosen already.
  const choices = ask(`/about?in=${lang}`).then(({ genres, languages: there }) => {
    fields.genre.append(...genres.map(({ id, name }) => make("option", { value: id, text: name })));
    fields.in.append(...there.map((id) => make("option", { value: id, text: named(id) })).sort((a, b) => a.text.localeCompare(b.text, lang)));
  }).catch(() => {});
  if (here.get("in") || here.get("genre")) await choices;
  for (const name of ["q", "sort", "in", "genre"]) if (here.get(name)) fields[name].value = here.get(name);
  // An address with something that isn't there leaves a list without a choice.
  for (const name of ["sort", "in", "genre"]) if (fields[name].selectedIndex < 0) fields[name].selectedIndex = 0;
  await list();
}

// ---- One manga ----

async function one(id) {
  const back = make("a", { className: "return", href: location.pathname, text: words.back });
  shelf.ariaBusy = "true";
  try {
    const found = await ask(`/series?id=${encodeURIComponent(id)}&in=${lang}`), facts = [[words.language, named(found.lang)], [words.genres, found.genres.join(", ")], [words.status, words[found.status]], [words.direction, words[found.direction]]];
    document.title = `${found.title} | Runiyomi Originals`;
    manga.replaceChildren(back, make("div", { className: "front" }, ...(found.adult ? [] : [jacket(found)]), make("div", { className: "told" },
      written("h2", found.title, { lang: found.lang }), written("p", found.pen, { className: "by" }), found.adult ? make("p", { text: words.adult }) : written("p", found.about, { className: "about", lang: found.lang }),
      make("dl", {}, ...facts.filter(([, value]) => value).flatMap(([name, value]) => [make("dt", { text: name }), make("dd", { text: value })])), ...(found.ai ? [make("p", { className: "state", text: words.ai })] : []),
      make("div", { className: "rules" }, make("strong", { text: words.read }), make("p", { text: words.read_text }), make("a", { className: "button", href: `${home}#downloads`, text: words.get })))),
    make("h3", { text: words.chapters }), make("ol", { className: "chapters" }, ...found.chapters.map((chapter) => make("li", {}, make("div", {}, make("strong", { text: say(words.chapter, { number: plain.format(chapter.number) }) }), ...(chapter.name ? [written("span", chapter.name, { lang: found.lang })] : []), ...(chapter.at ? [make("small", { text: day.format(chapter.at) })] : []))))));
    manga.hidden = false;
  } catch (error) {
    if (error.message !== "unknown") console.error(error);
    manga.replaceChildren(back);
    manga.hidden = false;
    error.message === "unknown" ? tell(null, words.gone) : tell(null, words.error, button(words.retry, () => { nothing.hidden = true; one(id); }));
  } finally { shelf.ariaBusy = "false"; }
}

here.get("manga") ? one(here.get("manga")) : overview();
