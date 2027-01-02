// The first thing an admin sees: what waits for them, and how it's going.
import { line, read } from "./admin-activity.js";
import { tile } from "./admin-charts.js";
import { call, make, number } from "./admin-kit.js";
import { compare, inside, span, total } from "./report.js";

export async function overview({ me, badge }) {
  const can = (right) => me.rights.includes(right);
  const [asked, seen, log, questions, manga] = await Promise.all([can("authors") && call("GET", "/api/admin/authors"), can("analytics") && call("GET", "/api/admin/analytics"), can("activity") && read({}), can("surveys") && call("GET", "/api/admin/surveys"), can("works") && call("GET", "/api/admin/works")]);
  const tiles = [], parts = [];
  if (asked) {
    const n = asked.authors.filter(({ state }) => state === "asked").length, all = asked.authors.filter(({ state }) => state === "yes").length;
    badge("authors", n);
    tiles.push(tile(n, "Authors waiting", n ? "Open the requests" : "Nobody is waiting", "#authors"), tile(all, "Authors", "Accepted", "#authors"));
  }
  if (manga) {
    const n = manga.waiting.length, told = manga.reports.length;
    badge("works", n + told);
    tiles.push(tile(n, n === 1 ? "Chapter to look at" : "Chapters to look at", n ? "Open the chapters" : "Nothing waits", "#works"), tile(told, "Reported manga", told ? "Please look soon" : "Nothing reported", "#works"));
  }
  if (seen) {
    const week = span("7", seen.today), now = total(inside(seen.downloads, week)), full = Math.max(seen.use.bytes / seen.use.room, seen.use.emailsThisMonth / seen.use.emailsAMonth);
    tiles.push(tile(now, "Downloads in 7 days", compare(now, total(inside(seen.downloads, week.before)), week), "#analytics"), tile(total(seen.downloads), "Downloads", "Since the start", "#analytics"),
      tile(seen.accounts.all, "Accounts", `${number(seen.accounts.active)} active in the last 30 days`, "#analytics"), tile(`${Math.ceil(full * 100)}%`, "Of the free plan used", full > 0.8 ? "Nearly full" : "Plenty left", "#analytics"));
  }
  if (questions) {
    const open = questions.surveys.filter((one) => one.open), n = open.reduce((sum, { results }) => sum + results.n, 0);
    tiles.push(tile(open.length, open.length === 1 ? "Open survey" : "Open surveys", open.length ? `${number(n)} ${n === 1 ? "answer" : "answers"} so far` : "Ask the readers something", "#surveys"));
  }
  if (log) parts.push(make("h3", { text: "Last activity" }), make("ol", { className: "entries" }, ...log.entries.slice(0, 6).map(line)), make("p", {}, make("a", { href: "#activity", text: "See all activity" })));
  if (!tiles.length && !parts.length) parts.push(make("p", { className: "hint", text: "There is nothing for you here yet." }));
  return [make("div", { className: "tiles" }, ...tiles), ...parts];
}
