// Charts without a library. One colour, as each of them shows one thing.
import { date, draw, make, number } from "./admin-kit.js";
import { top } from "./report.js";

const month = (at) => new Intl.DateTimeFormat("en-GB", { month: "short", year: "numeric", timeZone: "UTC" }).format(Date.parse(`${at}-01`));
const name = (at) => (at.length === 7 ? month(at) : date(at)), short = (at) => (at.length === 7 ? month(at) : new Intl.DateTimeFormat("en-GB", { day: "numeric", month: "short", timeZone: "UTC" }).format(Date.parse(at)));
const table = (head, rows) => make("details", {}, make("summary", { text: "Show as a table" }), make("div", { className: "scroll" }, make("table", {}, make("thead", {}, make("tr", {}, ...head.map((text) => make("th", { text })))),
  make("tbody", {}, ...rows.map((row) => make("tr", {}, ...row.map((cell) => make("td", { text: typeof cell === "number" ? number(cell) : cell }))))))));

/** One column for each day or month. Pointing at one, or the arrow keys, say how many it was. */
export function columns(title, steps, what) {
  const box = make("div", { className: "plot" }), high = top(Math.max(...steps.map(({ n }) => n))), H = 170, T = 26, L = 44;
  let at = -1, width = 0;
  const paint = () => {
    const W = width, each = (W - L) / steps.length, y = (n) => T + H * (1 - n / high), x = (i) => L + i * each, wide = Math.min(24, each - Math.min(6, Math.max(1, each / 4)));
    const svg = draw("svg", { viewBox: `0 0 ${W} ${T + H + 28}`, role: "img", tabindex: 0, "aria-label": `${title}: ${number(steps.reduce((sum, { n }) => sum + n, 0))} ${what}, ${name(steps[0].at)} to ${name(steps.at(-1).at)}` });
    for (const n of [0, high / 2, high]) svg.append(draw("path", { class: "axis", d: `M${L} ${y(n)}H${W}` }), draw("text", { x: L - 8, y: y(n) + 4, "text-anchor": "end" }, number(n)));
    steps.forEach(({ n }, i) => {
      const h = y(0) - y(n), r = Math.min(4, h, wide / 2), left = x(i) + (each - wide) / 2;
      if (i === at) svg.append(draw("rect", { class: "aim", x: x(i), y: T, width: each, height: H }));
      if (n) svg.append(draw("path", { class: "bar", d: `M${left} ${y(0)}v${r - h}q0 ${-r} ${r} ${-r}h${wide - 2 * r}q${r} 0 ${r} ${r}v${h - r}z` }));
    });
    // As many names as fit beside each other.
    const every = Math.max(1, Math.ceil((steps[0].at.length === 7 ? 74 : 56) / each));
    steps.forEach((step, i) => { const middle = x(i) + each / 2; if (i % every === 0 && middle < W - 24) svg.append(draw("text", { x: Math.max(middle, L + 20), y: T + H + 20, "text-anchor": "middle" }, short(step.at))); });
    if (at >= 0) svg.append(draw("text", { class: "now", x: Math.min(Math.max(x(at) + each / 2, L + 62), W - 62), y: 14, "text-anchor": "middle" }, `${name(steps[at].at)}: ${number(steps[at].n)}`));
    const old = box.firstChild, focused = old && old === document.activeElement;
    svg.addEventListener("keydown", (event) => { const by = { ArrowLeft: -1, ArrowRight: 1 }[event.key]; if (by) { event.preventDefault(); aim(Math.min(steps.length - 1, Math.max(0, at < 0 ? steps.length - 1 : at + by))); said.textContent = `${name(steps[at].at)}: ${number(steps[at].n)}`; } });
    box.replaceChildren(svg);
    if (focused) svg.focus();
  };
  const said = make("span", { className: "unseen", role: "status" });
  const aim = (next) => { const to = next >= 0 && next < steps.length ? next : -1; if (to !== at) { at = to; paint(); } };
  // On the box, as the picture in it is drawn anew each time.
  box.addEventListener("pointermove", ({ clientX }) => aim(Math.floor((clientX - box.getBoundingClientRect().left - L) / ((width - L) / steps.length))));
  box.addEventListener("pointerleave", () => aim(-1));
  new ResizeObserver(([{ contentRect }]) => { if (contentRect.width && Math.round(contentRect.width) !== width) { width = Math.round(contentRect.width); paint(); } }).observe(box);
  return make("section", { className: "chart" }, make("h3", { text: title }), box, said, table([steps[0].at.length === 7 ? "Month" : "Day", what[0].toUpperCase() + what.slice(1)], steps.map(({ at: one, n }) => [name(one), n])));
}

const bar = (share, kind = "bar") => draw("svg", { "aria-hidden": "true" }, draw("rect", { class: "track", width: "100%", height: 14, rx: 4 }), draw("rect", { class: kind, width: `${Math.max(0, Math.min(1, share)) * 100}%`, height: 14, rx: 4 }));

/** @param rows a name, how long its bar is from 0 to 1, and what is written behind it. */
export function bars(title, rows, note) {
  return make("section", { className: "chart" }, make("h3", { text: title }),
    ...(rows.length ? [make("dl", {}, ...rows.map(([label, share, text, kind]) => make("div", {}, make("dt", { text: label }), make("dd", {}, bar(share, kind)), make("dd", { text }))))] : []), ...(note ? [make("p", { className: "hint", text: note })] : []));
}
/** How many of each, compared with the largest. */
export const counts = (title, rows, label = (one) => one, note) => bars(title, rows.map(([key, n]) => [label(key), n / Math.max(1, ...rows.map(([, one]) => one)), number(n)]), rows.length ? note : "Nothing yet.");

export const tile = (n, label, more, href) => make(href ? "a" : "div", { className: "tile", ...(href && { href }) }, make("span", { text: label }), make("b", { text: typeof n === "number" ? number(n) : n }), ...(more ? [make("small", { text: more })] : []));
