import { accounts, clean } from "./accounts.js";
import { addon, addonKey } from "./addon.js";
import { count, counts, download } from "./counts.js";
import { google } from "./google.js";
import { ratings } from "./ratings.js";

// Sends a visit to these pages to the visitor's language. Every other address is served as it is.
const PAGES = ["/", "/privacy/", "/terms/", "/donate/", "/report/", "/account/", "/authors/", "/originals/", "/faq/"];
// The choice made in the language menu counts first, then the country, then the browser's languages, then English.
export const PLACES = {
  es: "ES MX AR CO CL PE VE EC GT CU BO DO HN PY SV NI CR PA UY PR GQ",
  pt: "BR PT AO MZ CV GW ST TL",
  fr: "FR MC SN CI ML BF NE TG BJ GN GA CG CD MG HT TD CF DJ KM",
  de: "DE AT LI",
  id: "ID",
  ru: "RU BY KZ KG",
  ar: "SA AE EG IQ JO KW LB LY MA DZ TN OM QA BH SY YE SD PS MR",
  ja: "JP",
  ko: "KR",
  zh: "CN TW HK MO",
  en: "US GB IE AU NZ CA NG GH KE UG TZ ZA ZM ZW IN PK BD LK PH SG JM TT",
};
export const LANGUAGES = Object.keys(PLACES);
const byCountry = Object.fromEntries(LANGUAGES.flatMap((lang) => PLACES[lang].split(" ").map((country) => [country, lang])));
// Search engines and link previews get the address they asked for.
export const ROBOT = /bot|crawl|spider|slurp|preview|facebookexternalhit|whatsapp|telegram|embedly|lighthouse|headless/i;

const inLanguage = (lang, page) => (lang === "en" ? page : `/${lang}${page}`);

function fromBrowser(header) {
  const wanted = (header ?? "").split(",").map((item) => {
    const [name, ...rest] = item.trim().toLowerCase().split(";");
    return { lang: name.split("-")[0], weight: Number(rest.find((part) => part.trim().startsWith("q="))?.trim().slice(2) ?? 1) };
  });
  return wanted.sort((a, b) => b.weight - a.weight).find(({ lang, weight }) => weight > 0 && LANGUAGES.includes(lang))?.lang;
}

export function pick({ cookie, agent, country, languages }) {
  const chosen = /(?:^|;\s*)lang=([a-z]{2})(?:;|$)/.exec(cookie ?? "")?.[1];
  if (LANGUAGES.includes(chosen)) return chosen;
  if (!agent || ROBOT.test(agent)) return "en";
  const wanted = fromBrowser(languages);
  // English is a second language in many of these countries, so there the browser may still ask for another one.
  if (byCountry[country] === "en") return wanted ?? "en";
  return byCountry[country] ?? wanted ?? "en";
}

/** Only the newest version is kept, so a link to an older one goes there: shared links, and pages or apps that were open when it came out. */
async function newest(url, env) {
  const arch = /^\/downloads\/runiyomi-[\d.]+-(arm64|arm32)\.apk$/.exec(url.pathname)?.[1];
  if (!arch) return null;
  const list = await env.ASSETS.fetch(new URL("/releases.json", url));
  if (!list.ok) return null;
  const file = (await list.json()).platforms.find(({ id }) => id === "android")?.files.find((one) => one.arch === arch)?.url;
  if (!file || file === url.pathname) return null;
  return new Response(null, { status: 302, headers: { Location: file + url.search, "Cache-Control": "no-store" } });
}

export default {
  async fetch(request, env, context) {
    const url = new URL(request.url);
    if (url.pathname === "/counts") return counts(request, env);
    if (url.pathname === "/ratings") return ratings(request, env);
    if (url.pathname.startsWith("/api/")) return accounts(request, env, context);
    if (url.pathname.startsWith("/auth/")) return google(request, env);
    if (url.pathname.startsWith("/downloads/")) {
      const file = await env.ASSETS.fetch(request), found = file.ok && download(request);
      if (found) context.waitUntil(count(request, env, found));
      return file.status === 404 ? await newest(url, env) ?? file : file;
    }
    const key = addonKey(url.pathname);
    if (key) return addon(request, env, key);
    if (!PAGES.includes(url.pathname)) return env.ASSETS.fetch(request);

    const go = (lang, headers) => new Response(null, { status: 302, headers: { Location: inLanguage(lang, url.pathname) + url.search, "Cache-Control": "no-store", ...headers } });
    const asked = url.searchParams.get("lang");
    if (asked !== null) {
      url.searchParams.delete("lang");
      const known = LANGUAGES.includes(asked);
      return go(known ? asked : "en", known ? { "Set-Cookie": `lang=${asked}; Path=/; Max-Age=31536000; SameSite=Lax; Secure` } : {});
    }
    const { headers } = request;
    const lang = pick({ cookie: headers.get("Cookie"), agent: headers.get("User-Agent"), country: request.cf?.country, languages: headers.get("Accept-Language") });
    if (lang !== "en") return go(lang);
    return env.ASSETS.fetch(request);
  },
  /** Every day, see "triggers" in wrangler.jsonc. */
  async scheduled(event, env) {
    await clean(env);
  },
};
