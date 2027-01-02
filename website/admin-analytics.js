// Every number there is, for a period, and as a report to keep.
import { bars, columns, counts, tile } from "./admin-charts.js";
import { button, call, choice, date, make, number, paper, print, save } from "./admin-kit.js";
import { compare, csv, inside, parts, span, steps, total } from "./report.js";

const NAMES = { arm64: "64-bit (newer phones)", arm32: "32-bit (older phones)", phone: "Phone", tablet: "Tablet", computer: "Computer", website: "Website", app: "Update in the app", link: "Direct link" };
const STATES = [["new", "Signed in, not asked yet"], ["asked", "Waiting for you"], ["more", "Waiting for an answer"], ["yes", "Accepted"], ["no", "Declined"], ["out", "Shut out"]];
const PERIODS = [["7", "Last 7 days"], ["30", "Last 30 days"], ["90", "Last 90 days"], ["365", "Last 12 months"], ["all", "All time"]];
const places = new Intl.DisplayNames("en", { type: "region" }), languages = new Intl.DisplayNames("en", { type: "language" });
const named = (one) => NAMES[one] ?? one, country = (code) => (code ? places.of(code) : "Not known");
const size = (bytes) => (bytes < 1e6 ? `${number(Math.round(bytes / 1e3))} KB` : `${number(Math.round(bytes / 1e5) / 10)} MB`);

/** One thing at a time on the screen. A report has all of them. */
const VIEWS = [["downloads", "Downloads"], ["accounts", "People"], ["ratings", "Layouts"], ["use", "Space"]];

let period = "30", version = "", view = "downloads";
export async function analytics() {
  const seen = await call("GET", "/api/admin/analytics"), { accounts, authors, ratings, use } = seen, body = make("div");
  const versions = parts(seen.downloads, "version").map(([one]) => one).sort((a, b) => b.localeCompare(a, "en", { numeric: true }));
  if (!versions.includes(version)) version = "";

  const part = (id, ...inner) => { const one = make("div", { className: "view" }, ...inner); one.dataset.view = id; one.classList.toggle("on", id === view); return one; };
  const tabs = make("div", { className: "tabs", role: "group", ariaLabel: "What to show" }, ...VIEWS.map(([id, text]) => make("button", { type: "button", text, ariaPressed: String(id === view), onclick: ({ target }) => {
    view = id;
    for (const one of tabs.children) one.ariaPressed = String(one === target);
    for (const one of body.querySelectorAll(".view")) one.classList.toggle("on", one.dataset.view === id);
  } })));
  const fill = () => {
    const downloads = seen.downloads.filter((one) => !version || one.version === version);
    const first = [...downloads, ...accounts.days].reduce((least, { day }) => (day < least ? day : least), seen.today), days = span(period, seen.today, first);
    const now = inside(downloads, days), joined = inside(accounts.days, days), before = (rows) => (days.before ? total(inside(rows, days.before)) : 0);
    const title = PERIODS.find(([id]) => id === period)[1], range = `${date(days.from)} to ${date(days.to)}`, updates = now.filter((one) => one.via === "app");
    const rated = ratings.filter(({ n }) => n), [ahead] = ratings, leader = ratings.find(({ layout }) => layout === seen.best);
    const verdict = leader ? `${leader.name} is clearly ahead: a good time to make it the one new users start with.` : !rated.length ? "No ratings yet."
      : ahead.n < seen.enough ? `Not enough to decide yet: ${ahead.name} is first, and needs ${number(seen.enough - ahead.n)} more. A layout with only a few ratings comes later in the list.` : "Too close to decide.";
    const split = [["App version", "version", named], ["Country", "country", country], ["Device", "device", named], ["Downloaded from", "via", named], ["File", "file", named]];
    const fullness = [["Room for libraries", use.bytes, use.room, size], ["Written today", use.writesToday, use.writesADay, number], ["Emails today", use.emailsToday, use.emailsADay, number], ["Emails this month", use.emailsThisMonth, use.emailsAMonth, number]];
    const states = STATES.map(([state, label]) => [label, authors.states[state] ?? 0]).filter(([, n]) => n);

    const file = `runiyomi-analytics-${days.from}-to-${days.to}`;
    const everything = () => csv([
      ["Report", "What", "Number"], ["Period", range, ""], ["Downloads of", version || "Every version", ""],
      ["Downloads", "Total", total(now)], ["Downloads", "Updates in the app", total(updates)], ...split.flatMap(([label, key, say]) => parts(now, key).map(([one, n]) => [`Downloads: ${label}`, say(one), n])),
      ...steps(downloads, days).map(({ at, n }) => [`Downloads: ${days.by}`, at, n]),
      ["Accounts", "All", accounts.all], ["Accounts", "Active in the last 30 days", accounts.active], ["Accounts", "With a saved library", accounts.syncing], ["Accounts", "Phones signed in", accounts.phones], ["Accounts", "New in this period", total(joined)],
      ...steps(accounts.days, days).map(({ at, n }) => [`New accounts: ${days.by}`, at, n]),
      ...states.map(([label, n]) => ["Authors", label, n]), ...authors.languages.map(({ lang, n }) => ["Authors: language", languages.of(lang), n]),
      ...rated.flatMap(({ name, n, average }) => [["Layout ratings: average", name, Math.round(average * 100) / 100], ["Layout ratings: how many", name, n]]),
      ...fullness.flatMap(([label, n, most]) => [[`${label}: used`, "", n], [`${label}: most`, "", most]]),
    ]);
    const rows = () => csv([["Day", "Version", "File", "Device", "From", "Country", "Downloads"], ...now.toSorted((a, b) => a.day.localeCompare(b.day)).map((one) => [one.day, one.version, one.file, one.device, one.via, country(one.country), one.n])]);

    body.replaceChildren(
      paper("Analytics", `${title}, ${range}${version ? ` · downloads of ${version}` : ""}`),
      part("downloads", make("div", { className: "tiles" }, tile(total(now), "Downloads", compare(total(now), before(downloads), days)), tile(total(updates), "Updates in the app", "Counted in the downloads")),
        columns("Downloads", steps(downloads, days), "downloads"), make("div", { className: "split" }, ...split.map(([label, key, say]) => counts(label, parts(now, key), say))),
        make("p", { className: "hint", text: "Counted once for each device, version and file. “Direct link” is one without a mark, like a copied link." })),
      part("accounts", make("div", { className: "tiles" }, tile(total(joined), "New accounts", compare(total(joined), before(accounts.days), days)), tile(accounts.active, "Active accounts", `In the last 30 days, of ${number(accounts.all)}`)),
        columns("New accounts", steps(accounts.days, days), "accounts"), make("div", { className: "split" }, counts("Accounts now", [["All", accounts.all], ["With a saved library", accounts.syncing], ["Phones signed in", accounts.phones]]),
        counts("Authors now", states), ...(authors.languages.length ? [counts("Languages of authors", authors.languages.map(({ lang, n }) => [lang, n]), (lang) => languages.of(lang))] : []))),
      part("ratings", bars("Layout ratings, last 12 months", rated.map(({ name, n, average }) => [name, average / 5, `${average.toFixed(1)} of 5 (${number(n)})`]), verdict)),
      part("use", bars("How full it is", fullness.map(([label, n, most, say]) => [label, n / most, `${say(n)} of ${say(most)}${n / most > 0.8 ? ", nearly full" : ""}`, n / most > 0.8 ? "full" : "bar"]), "Everything stops by itself before it costs money.")),
      make("details", { className: "keep" }, make("summary", { text: "Save these numbers" }), make("div", { className: "exports" }, button("Everything as PDF", () => print(file)), button("Everything as table (CSV)", () => save(`${file}.csv`, everything())), button("Downloads as table (CSV)", () => save(`runiyomi-downloads-${days.from}-to-${days.to}.csv`, rows())))));
  };
  fill();
  return [tabs, make("div", { className: "filters" }, choice("Period", PERIODS, period, (value) => { period = value; fill(); }), choice("Downloads of", [["", "Every version"], ...versions.map((one) => [one, one])], version, (value) => { version = value; fill(); })), body];
}
