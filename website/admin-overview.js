// The first thing an admin sees: what waits for them, and two numbers. Everything else is one step away in the menu.
import { tile } from "./admin-charts.js";
import { call, make, number } from "./admin-kit.js";
import { compare, inside, span, total } from "./report.js";

export async function overview({ me, badge }) {
  const can = (right) => me.rights.includes(right);
  const [asked, seen, manga, told, fell] = await Promise.all([can("authors") && call("GET", "/api/admin/authors"), can("analytics") && call("GET", "/api/admin/analytics"), can("works") && call("GET", "/api/admin/works"), me.super && call("GET", "/api/admin/problems"), me.super && call("GET", "/api/admin/crashes")]);
  const waits = [], tiles = [], wait = (n, one, many, where) => { if (n) waits.push(make("a", { className: "wait", href: `#${where}` }, make("b", { text: number(n) }), make("span", { text: n === 1 ? one : many }))); };
  if (asked) {
    const n = asked.authors.filter(({ state }) => state === "asked").length;
    badge("authors", n);
    wait(n, "author wants to publish", "authors want to publish", "authors");
  }
  if (manga) {
    badge("works", manga.waiting.length + manga.reports.length);
    wait(manga.waiting.length, "chapter to look at", "chapters to look at", "works");
    wait(manga.reports.length, "reported manga", "reported manga", "works");
  }
  if (told) {
    const n = told.problems.filter(({ state }) => state === "open").length;
    badge("problems", n);
    wait(n, "problem to look at", "problems to look at", "problems");
  }
  if (fell) {
    const n = fell.crashes.filter(({ state }) => state === "open").length;
    badge("crashes", n);
    wait(n, "crash to look at", "crashes to look at", "crashes");
  }
  if (seen) {
    const week = span("7", seen.today), now = total(inside(seen.downloads, week)), full = Math.ceil(Math.max(seen.use.bytes / seen.use.room, seen.use.emailsThisMonth / seen.use.emailsAMonth) * 100);
    if (full > 80) waits.push(make("a", { className: "wait", href: "#analytics" }, make("b", { text: `${full}%` }), make("span", { text: "of the free plan is used" })));
    tiles.push(tile(now, "Downloads in 7 days", compare(now, total(inside(seen.downloads, week.before)), week), "#analytics"), tile(seen.accounts.all, "Accounts", `${number(seen.accounts.active)} active in 30 days`, "#analytics"));
  }
  const calm = make("p", { className: "calm", text: asked || manga || told ? "All done. Nothing is waiting for you." : me.rights.length ? "Choose a section." : "There is nothing for you here yet." });
  return [waits.length ? make("div", { className: "waits" }, ...waits) : calm, ...(tiles.length ? [make("div", { className: "tiles" }, ...tiles)] : [])];
}
