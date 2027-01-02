// The numbers for the admin page: /api/admin/analytics. Only how many, never who: no marks, no doors and no addresses leave the database.
import { LEFT } from "./leaving.js";
import { ADMIN_LIMITS, answer, ROOM } from "./accounts.js";
import { needs } from "./admin.js";
import { today } from "./counts.js";
import { best, ENOUGH, LAYOUTS, rank, sums } from "./ratings.js";

const DAY = 86400_000, ACTIVE = 30 * DAY;

async function analytics(request, env) {
  await needs(request, env, "analytics");
  const now = Date.now(), day = today(), month = `${day.slice(0, 7)}-01`, db = env.ACCOUNTS;
  const [downloads, rated, [[all], days, authors, asked, [use], spent]] = await Promise.all([
    env.COUNTS.prepare("SELECT version, file, device, via, day, country, COUNT(*) AS n FROM downloads GROUP BY version, file, device, via, day, country").all(),
    sums(env.COUNTS, true),
    db.batch([
      db.prepare("SELECT COUNT(*) AS n, COUNT(CASE WHEN seen > ?1 THEN 1 END) AS active, (SELECT COUNT(*) FROM saves) AS syncing, (SELECT COUNT(*) FROM sessions WHERE web = 0 AND expires > ?2) AS phones FROM accounts").bind(now - ACTIVE, now),
      db.prepare("SELECT date(created / 1000, 'unixepoch') AS day, COUNT(*) AS n FROM accounts GROUP BY 1 ORDER BY 1"),
      db.prepare(`SELECT state, COUNT(*) AS n FROM authors WHERE state <> 'asked' OR door NOT IN ${LEFT} GROUP BY state`),
      db.prepare("SELECT lang, COUNT(*) AS n FROM authors WHERE state <> 'new' GROUP BY lang ORDER BY n DESC"),
      db.prepare("SELECT bytes, (SELECT COALESCE(SUM(emails), 0) FROM days WHERE day >= ?) AS emailsThisMonth FROM room").bind(month),
      db.prepare("SELECT day, writes, emails FROM days ORDER BY day"),
    ]).then((parts) => parts.map(({ results }) => results)),
  ]);
  const ranked = rank(rated), at = spent.find((one) => one.day === day);
  return answer(200, {
    today: day, downloads: downloads.results,
    ratings: ranked.map(({ layout, n, average }) => ({ layout, name: LAYOUTS[layout], n, average })), best: best(ranked), enough: ENOUGH,
    accounts: { all: all.n, syncing: all.syncing, active: all.active, phones: all.phones, days },
    authors: { states: Object.fromEntries(authors.map(({ state, n }) => [state, n])), languages: asked },
    use: {
      bytes: use.bytes, room: ROOM, writesToday: at?.writes ?? 0, writesADay: ADMIN_LIMITS.writes, emailsToday: at?.emails ?? 0, emailsADay: ADMIN_LIMITS.aDay,
      emailsThisMonth: use.emailsThisMonth, emailsAMonth: ADMIN_LIMITS.aMonth, days: spent,
    },
  });
}

export const ANALYTICS_ROUTES = { "GET /api/admin/analytics": analytics };
