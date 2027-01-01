// The sums behind the reports on the admin page. Nothing here touches the page, so that it can be tested, see site/test/report.test.js.
const DAY = 86400_000;
const iso = (time) => new Date(time).toISOString().slice(0, 10);
const move = (day, days) => iso(Date.parse(day) + days * DAY);

/** A table for a spreadsheet. Cells that start like a formula get an apostrophe, as authors write some of them. */
export function csv(rows) {
  const cell = (value) => (typeof value === "number" ? value : `"${String(value ?? "").replace(/^(?=[=+\-@\t\r])/, "'").replaceAll('"', '""')}"`);
  return `\ufeff${rows.map((row) => `${row.map(cell).join()}\r\n`).join("")}`;
}

/** The days of a period, both ends included, and the same number of days before it. Days are in UTC, like the numbers. */
export function span(period, today, first = today) {
  if (period === "all") return { from: first, to: today, before: null, by: Date.parse(today) - Date.parse(first) > 92 * DAY ? "month" : "day" };
  if (period === "365") {
    const [year, month] = today.split("-").map(Number), start = (back) => iso(Date.UTC(year, month - 1 - back, 1));
    return { from: start(11), to: today, before: { from: start(23), to: move(start(11), -1) }, by: "month" };
  }
  const days = Number(period), from = move(today, 1 - days);
  return { from, to: today, before: { from: move(from, -days), to: move(from, -1) }, by: "day" };
}

export const total = (rows) => rows.reduce((sum, row) => sum + row.n, 0);
export const inside = (rows, { from, to }) => rows.filter(({ day }) => day >= from && day <= to);

/** How many there were on each day or in each month, also when there were none. */
export function steps(rows, { from, to, by }) {
  const long = by === "month" ? 7 : 10, sums = new Map();
  for (let day = from; day <= to; day = move(day, 1)) sums.set(day.slice(0, long), 0);
  for (const { day, n } of inside(rows, { from, to })) sums.set(day.slice(0, long), sums.get(day.slice(0, long)) + n);
  return [...sums].map(([at, n]) => ({ at, n }));
}

/** What the rows are made of, the largest first. What isn't known comes last. */
export function parts(rows, key) {
  const sums = new Map();
  for (const row of rows) sums.set(row[key], (sums.get(row[key]) ?? 0) + row.n);
  return [...sums].sort(([a, n], [b, m]) => (a === null) - (b === null) || m - n || b.localeCompare(a, "en", { numeric: true }));
}

export function compare(now, before, { before: days, by }) {
  if (!days) return "Since the start";
  const long = by === "month" ? "12 months" : `${(Date.parse(days.to) - Date.parse(days.from)) / DAY + 1} days`, more = now - before;
  return more ? `${Math.abs(more).toLocaleString("en")} ${more > 0 ? "more" : "fewer"} than the ${long} before` : `Same as the ${long} before`;
}

/** The most a scale has to show, rounded up to a number that is easy to halve. */
export function top(most) {
  const step = 10 ** Math.floor(Math.log10(Math.max(most, 1)));
  return Math.max(2, [1, 2, 3, 4, 6, 8, 10].map((times) => times * step).find((value) => value >= most && value % 2 === 0));
}
