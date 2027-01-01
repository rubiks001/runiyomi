// Counts the downloads of the app: once for each device, version, file and device type, with the country. No names and no addresses are kept.
import { best, ENOUGH, LAYOUTS, rank, sums } from "./ratings.js";
import { ROBOT } from "./worker.js";

const FILE = /^\/downloads\/runiyomi-(\d+(?:\.\d+)*)-(arm64|arm32)\.apk$/;
export const MARK = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/;
export const today = () => new Date().toISOString().slice(0, 10);
export const bytes = (text) => new TextEncoder().encode(text);
export const hex = (buffer) => [...new Uint8Array(buffer)].map((byte) => byte.toString(16).padStart(2, "0")).join("");

export function device(agent) {
  if (/iPad|Tablet|Android(?!.*Mobile)/i.test(agent)) return "tablet";
  return /Mobi|Android|iPhone|iPod/i.test(agent) ? "phone" : "computer";
}

/** What a request for a file counts as, or null when it isn't someone downloading the app. */
export function download(request) {
  const url = new URL(request.url), file = FILE.exec(url.pathname), agent = request.headers.get("User-Agent") ?? "";
  if (request.method !== "GET" || !file || !agent || ROBOT.test(agent) || /^(curl|wget|python|go-http|node)/i.test(agent)) return null;
  // Browsers that fetch ahead, and downloads that go on where they stopped.
  if (/prefetch|prerender/i.test(request.headers.get("Sec-Purpose") ?? "") || !/^(bytes=0-.*)?$/.test(request.headers.get("Range") ?? "")) return null;
  const { via, on, mark } = Object.fromEntries(url.searchParams), marked = MARK.test(mark);
  if (via === "test") return null;
  return {
    version: file[1], file: file[2], mark: marked ? mark : null,
    via: marked && ["app", "website"].includes(via) ? via : "link",
    device: ["phone", "tablet", "computer"].includes(on) ? on : device(agent),
  };
}

/** Two letters, as Cloudflare works it out from the address. Nothing more exact is kept. XX is unknown, and T1 is Tor. */
function country(request) {
  const found = request.cf?.country;
  return /^[A-Z]{2}$/.test(found ?? "") && found !== "XX" ? found : null;
}

/** Who is asking, without a mark: the same device is the same all day. The number it's mixed with is gone the day after, so it can't be traced back. */
export async function dayMark(request, db, day) {
  const [, , { results }] = await db.batch([
    db.prepare("DELETE FROM salts WHERE day < ?").bind(day),
    db.prepare("INSERT OR IGNORE INTO salts VALUES (?, ?)").bind(day, crypto.randomUUID()),
    db.prepare("SELECT salt FROM salts WHERE day = ?").bind(day),
  ]);
  const who = `${results[0].salt} ${request.headers.get("CF-Connecting-IP")} ${request.headers.get("User-Agent")}`;
  return `day-${hex(await crypto.subtle.digest("SHA-256", bytes(who)))}`;
}

/** Never keeps anyone from the file: whatever goes wrong here only costs a count. */
export async function count(request, env, found) {
  try {
    // Only used at that moment, to keep one address from adding thousands.
    const { success } = await env.LIMIT.limit({ key: `file ${request.headers.get("CF-Connecting-IP")}` });
    if (!success) return;
    const day = today(), mark = found.mark ?? await dayMark(request, env.COUNTS, day);
    await env.COUNTS.prepare("INSERT OR IGNORE INTO downloads (mark, version, file, device, via, day, country) VALUES (?, ?, ?, ?, ?, ?, ?)")
      .bind(mark, found.version, found.file, found.device, found.via, day, country(request)).run();
  } catch (error) {
    console.error("not counted", error);
  }
}

// ---- The page with the numbers, for whoever has the password ----

const NAMES = {
  arm64: "64-bit", arm32: "32-bit", phone: "Phone", tablet: "Tablet", computer: "Computer",
  website: "Website", app: "App update", link: "Direct link",
};
const DAYS = 30, STAY = 30 * 86400;
const number = (value) => value.toLocaleString("en");
const places = new Intl.DisplayNames("en", { type: "region" });
const newest = (a, b) => b.localeCompare(a, "en", { numeric: true });

const STYLE = `
@font-face { font-family: Archivo; src: url(/fonts/archivo.woff2) format("woff2"); font-weight: 400 800; font-display: swap; }
:root { color-scheme: light dark; --page: light-dark(#fff, #1b1523); --raised: light-dark(#f1edfb, #2a2236); --text: light-dark(#111, #fff);
  --quiet: light-dark(#57505f, #b9b0c8); --line: light-dark(#ddd3f2, #3b3346); --mark: light-dark(#7c3aed, #a47bff); --link: light-dark(#7c3aed, #a47bff); }
* { box-sizing: border-box; }
body { margin: 0; background: var(--page); color: var(--text); font: 500 1rem/1.5 Archivo, system-ui, sans-serif; }
main { width: min(100% - 2.5rem, 64rem); margin: 0 auto; padding: 2rem 0 4rem; }
header { display: flex; flex-wrap: wrap; align-items: center; gap: .75rem 1rem; }
header img { width: 2.5rem; height: 2.5rem; } header form { margin-inline-start: auto; }
h1 { font-size: 1.75rem; line-height: 1.2; letter-spacing: -.03em; margin: 0; } h2 { font-size: 1.1rem; margin: 0 0 .75rem; }
p { margin: 0; } .quiet, small { color: var(--quiet); } section { margin-top: 2.5rem; }
nav { display: flex; flex-wrap: wrap; gap: .5rem; margin-top: 1.5rem; }
nav a { padding: .4rem .9rem; border: 2px solid var(--line); border-radius: 99px; color: var(--text); text-decoration: none; }
nav a[aria-current] { border-color: var(--mark); background: var(--raised); font-weight: 700; }
.totals { display: grid; grid-template-columns: repeat(auto-fit, minmax(9rem, 1fr)); gap: 1rem; margin-top: 1.5rem; }
.totals div { background: var(--raised); border-radius: 12px; padding: 1rem 1.25rem; }
.totals b { display: block; font-size: 2.25rem; line-height: 1.15; letter-spacing: -.03em; }
.days { display: block; width: 100%; height: auto; overflow: visible; font-size: 11px; }
@media (width < 40rem) { .days.wide { display: none; } table { font-size: .9rem; } } @media (width >= 40rem) { .days.narrow { display: none; } }
.days text { fill: var(--quiet); } .days .now text { fill: var(--text); font-weight: 700; }
.days .bar { fill: var(--mark); } .days .axis { stroke: var(--line); } .days .hit { fill: transparent; }
.days g text { visibility: hidden; } .days g:is(:hover, :focus) text { visibility: visible; } .days g { outline: none; }
.days g:is(:hover, :focus) .hit { fill: var(--raised); }
.split { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 24rem), 1fr)); gap: 0 3rem; }
.split section { min-width: 0; }
dl { display: grid; grid-template-columns: max-content 1fr max-content; gap: .5rem .9rem; align-items: center; margin: 0; }
dl div { display: contents; } dl dd:last-child { text-align: end; } dd { margin: 0; font-variant-numeric: tabular-nums; } dl svg { display: block; width: 100%; height: 14px; }
dl rect { fill: var(--mark); }
.scroll { overflow-x: auto; } table { width: 100%; white-space: nowrap; border-collapse: collapse; } th, td { text-align: start; padding: .5rem .75rem .5rem 0; border-bottom: 1px solid var(--line); }
th { color: var(--quiet); font-weight: 500; } :is(th, td):last-child { text-align: end; padding-inline-end: 0; font-variant-numeric: tabular-nums; }
button, input { font: inherit; color: inherit; } .open { margin-top: 1.5rem; } .button { display: inline-block; text-decoration: none; } button, .button { cursor: pointer; border: 0; border-radius: 12px; padding: .7rem 1.4rem; background: #7c3aed; color: #fff; font-weight: 700; }
button.plain { background: none; color: var(--link); padding: .4rem 0; }
.enter { max-width: 22rem; padding-top: 18vh; } .enter form { display: grid; gap: .75rem; margin-top: 1.5rem; }
input { padding: .7rem 1rem; border: 2px solid var(--line); border-radius: 12px; background: var(--page); width: 100%; }
:focus-visible { outline: 3px solid var(--link); outline-offset: 3px; border-radius: 6px; }
`;

export async function page(title, body, status = 200, headers = {}, lang = "en") {
  const style = btoa(String.fromCharCode(...new Uint8Array(await crypto.subtle.digest("SHA-256", bytes(STYLE)))));
  return new Response(`<!DOCTYPE html>
<html lang="${lang}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>${title}</title>
<link rel="icon" href="/icon.svg" type="image/svg+xml"><style>${STYLE}</style></head><body>${body}</body></html>`, {
    status, headers: {
      "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store", "X-Robots-Tag": "noindex", "X-Content-Type-Options": "nosniff", "Referrer-Policy": "same-origin",
      "Content-Security-Policy": `default-src 'none'; img-src 'self'; font-src 'self'; style-src 'sha256-${style}'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'`, ...headers,
    },
  });
}

const enter = (note, status) => page("Runiyomi downloads", `<main class="enter"><header><img src="/icon.svg" alt=""><h1>Downloads</h1></header>
<form method="post"><label for="password">Password</label><input id="password" name="password" type="password" autocomplete="current-password" required autofocus>
<button>Open</button><p role="alert">${note}</p></form></main>`, status);

/** The most a scale has to show, rounded up to a number that is easy to halve. */
export function top(most) {
  const step = 10 ** Math.floor(Math.log10(Math.max(most, 1)));
  return Math.max(2, [1, 2, 4, 6, 8, 10].map((times) => times * step).find((value) => value >= most));
}

function daily(rows, now, size, W) {
  const each = Array.from({ length: DAYS }, (_, i) => new Date(Date.parse(now) - (DAYS - 1 - i) * 86400000).toISOString().slice(0, 10));
  const sums = each.map((day) => sum(rows.filter((row) => row.day === day))), high = top(Math.max(...sums));
  const H = 190, L = 40, step = (W - L) / DAYS, y = (value) => 20 + H * (1 - value / high);
  const name = (day) => new Date(day).toLocaleDateString("en", { day: "numeric", month: "short", timeZone: "UTC" });
  const lines = [0, high / 2, high].map((value) => `<path class="axis" d="M${L} ${y(value)}H${W}"/><text x="${L - 8}" y="${y(value) + 4}" text-anchor="end">${number(value)}</text>`).join("");
  const bars = each.map((day, i) => {
    const x = L + i * step, gap = Math.min(6, step / 4), w = step - gap, h = y(0) - y(sums[i]), r = Math.min(4, h, w / 2), at = Math.min(Math.max(x + step / 2, L + 40), W - 40);
    const bar = h && `<path class="bar" d="M${x + gap / 2} ${y(0)}v${-(h - r)}q0 ${-r} ${r} ${-r}h${w - 2 * r}q${r} 0 ${r} ${r}v${h - r}z"/>`;
    return `<g tabindex="0" role="img" aria-label="${name(day)}: ${sums[i]}"><rect class="hit" x="${x}" y="20" width="${step}" height="${H}"/>${bar || ""}<g class="now"><text x="${at}" y="12" text-anchor="middle">${name(day)}: ${number(sums[i])}</text></g></g>`;
  }).join("");
  const marks = each.map((day, i) => (i % 7 === 1 ? `<text x="${L + (i + .5) * step}" y="${H + 38}" text-anchor="${i > DAYS - 3 ? "end" : "middle"}">${name(day)}</text>` : "")).join("");
  return `<svg class="days ${size}" viewBox="0 0 ${W} ${H + 44}" role="group" aria-label="Downloads for each of the last ${DAYS} days">${lines}${bars}${marks}</svg>`;
}

const sum = (rows) => rows.reduce((all, row) => all + row.n, 0);

function parts(title, rows, key, names, order, label = (name) => NAMES[name] ?? name) {
  const sums = names.map((name) => [name, sum(rows.filter((row) => row[key] === name))]), most = Math.max(1, ...sums.map(([, n]) => n));
  if (order) sums.sort((a, b) => b[1] - a[1]);
  return `<section><h2>${title}</h2><dl>${sums.map(([name, n]) => `<div><dt>${label(name)}</dt><dd><svg aria-hidden="true"><rect width="${100 * n / most}%" height="14" rx="4"/></svg></dd><dd>${number(n)}</dd></div>`).join("")}</dl></section>`;
}

/** Most downloads first, and the ones without a country at the end. */
function countries(rows) {
  const n = (code) => sum(rows.filter((row) => row.country === code));
  const codes = [...new Set(rows.map((row) => row.country))].sort((a, b) => !a - !b || n(b) - n(a));
  return codes.length ? parts("Countries", rows, "country", codes, false, (code) => (code ? places.of(code) : "Not known")) : "";
}

function layouts(rows) {
  const ranked = rank(rows), first = best(ranked), fewest = Math.max(0, ENOUGH - ranked[0].n);
  const note = first ? `${LAYOUTS[first]} is clearly ahead: a good time to make it the one new users start with.`
    : !ranked[0].n ? "No ratings yet." : fewest ? `Not enough to decide yet: ${LAYOUTS[ranked[0].layout]} is first, and needs ${number(fewest)} more ratings.` : "Too close to decide.";
  return `<section><h2>Layout ratings, last 12 months</h2><dl>${ranked.filter(({ n }) => n).map(({ layout, n, average }) =>
    `<div><dt>${LAYOUTS[layout]}</dt><dd><svg aria-hidden="true"><rect width="${20 * average}%" height="14" rx="4"/></svg></dd><dd>${average.toFixed(1)} of 5 <small>(${number(n)})</small></dd></div>`).join("")}</dl><p class="quiet">${note}</p></section>`;
}

export function show(all, asked, now, rated = []) {
  const versions = [...new Set(all.map((row) => row.version))].sort(newest), version = versions.includes(asked) ? asked : null;
  const rows = version ? all.filter((row) => row.version === version) : all;
  const since = (days) => new Date(Date.parse(now) - (days - 1) * 86400000).toISOString().slice(0, 10);
  const totals = [["Total", rows], ["Today", rows.filter((row) => row.day === now)], ["Last 7 days", rows.filter((row) => row.day >= since(7))], ["App updates", rows.filter((row) => row.via === "app")]];
  const groups = new Map();
  for (const row of rows) {
    const key = [row.version, row.file, row.device, row.via].join(" ");
    groups.set(key, (groups.get(key) ?? 0) + row.n);
  }
  const table = [...groups].map(([key, n]) => [...key.split(" "), n]).sort((a, b) => newest(a[0], b[0]) || b[4] - a[4]);
  const link = (name, label) => `<a href="/counts${name ? `?version=${name}` : ""}"${name === version ? ' aria-current="page"' : ""}>${label}</a>`;
  return `<main><header><img src="/icon.svg" alt=""><div><h1>Runiyomi downloads</h1><p class="quiet">One for each device, version, file and device type. Days are in UTC.</p></div>
<form method="post"><button class="plain" name="leave" value="1">Sign out</button></form></header>
<nav aria-label="Version">${link(null, "All versions")}${versions.map((name) => link(name, name)).join("")}</nav>
<div class="totals">${totals.map(([name, part]) => `<div><b>${number(sum(part))}</b>${name}</div>`).join("")}</div>
<section><h2>Last ${DAYS} days</h2>${daily(rows, now, "wide", 900)}${daily(rows, now, "narrow", 360)}</section>
<div class="split">${version ? "" : parts("Version", rows, "version", versions)}${parts("File", rows, "file", ["arm64", "arm32"])}${parts("Device", rows, "device", ["phone", "tablet", "computer"], true)}${parts("From", rows, "via", ["website", "app", "link"], true)}${countries(rows)}</div>
<section><h2>All numbers</h2>${table.length ? `<div class="scroll"><table><thead><tr><th>Version</th><th>File</th><th>Device</th><th>From</th><th>Count</th></tr></thead>
<tbody>${table.map(([name, file, on, via, n]) => `<tr><td>${name}</td><td>${NAMES[file]}</td><td>${NAMES[on]}</td><td>${NAMES[via]}</td><td>${number(n)}</td></tr>`).join("")}</tbody></table></div>` : `<p class="quiet">No downloads yet.</p>`}</section>
${version ? "" : layouts(rated)}
<section class="quiet"><p>“Direct link” is a download without a mark: a copied link, a browser without scripts, or an update from version 0.12.0 or older. Those count once a day for each device.</p><p>The country is kept since 1 January 2027. Before that it’s “Not known”.</p></section></main>`;
}

const key = (password) => crypto.subtle.importKey("raw", bytes(password), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
const sign = async (password, text) => hex(await crypto.subtle.sign("HMAC", await key(password), bytes(text)));

/** Compares what both sign, so that the time it takes says nothing about the password. */
async function same(password, a, b) {
  const [one, two] = await Promise.all([sign(password, a), sign(password, b)]);
  return one === two;
}

const cookie = (value, age) => `counts=${value}; Path=/counts; Max-Age=${age}; HttpOnly; Secure; SameSite=Strict`;
const back = (value, age) => new Response(null, { status: 303, headers: { Location: "/counts", "Cache-Control": "no-store", "Set-Cookie": cookie(value, age) } });

export async function counts(request, env) {
  const password = env.COUNTS_PASSWORD, url = new URL(request.url);
  if (!password) return enter("No password has been set yet.", 503);
  if (request.method === "POST") {
    if (request.headers.get("Origin") !== url.origin) return enter("Please try again.", 403);
    const form = await request.formData().catch(() => new FormData());
    if (form.get("leave")) return back("", 0);
    const { success } = await env.LIMIT.limit({ key: `password ${request.headers.get("CF-Connecting-IP")}` });
    if (!success) return enter("Too many tries. Wait a minute.", 429);
    if (!await same(password, String(form.get("password")), password)) return enter("That’s not the password.", 401);
    const until = Math.floor(Date.now() / 1000) + STAY;
    return back(`${until}.${await sign(password, `until ${until}`)}`, STAY);
  }
  const [, until, signed] = /(?:^|;\s*)counts=(\d+)\.([0-9a-f]{64})(?:;|$)/.exec(request.headers.get("Cookie") ?? "") ?? [];
  if (!until || until * 1000 < Date.now() || !await same(password, signed, await sign(password, `until ${until}`))) return enter("", 200);
  const rated = await sums(env.COUNTS, true);
  const { results } = await env.COUNTS.prepare("SELECT version, file, device, via, day, country, COUNT(*) AS n FROM downloads GROUP BY version, file, device, via, day, country").all();
  return page("Runiyomi downloads", show(results, url.searchParams.get("version"), today(), rated));
}
