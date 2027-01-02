// How people can give, on the donation page of the website and in the app. Only super admins choose the ways. Paying happens on the
// website of the service, so nothing here ever sees money or a card.
import { answer, read, Refusal, sha } from "./accounts.js";
import { superAdmin } from "./admin.js";
import { BUTTONS } from "./donation-words.js";
import { store, stored } from "./plans.js";
import { line } from "./surveys.js";
import { LANGUAGES } from "./worker.js";

/** hosts: where a link of that service leads. starts: what comes after that, where not every page is for giving. */
const BRANDS = {
  paystack: { name: "Paystack", hosts: ["paystack.com", "paystack.shop"], example: "https://paystack.com/pay/runiyomi" },
  flutterwave: { name: "Flutterwave", hosts: ["flutterwave.com"], example: "https://flutterwave.com/donate/runiyomi" },
  selar: { name: "Selar", hosts: ["selar.com", "selar.co"], example: "https://selar.com/runiyomi" },
  paypal: { name: "PayPal", hosts: ["paypal.com", "paypal.me"], example: "https://paypal.me/runiyomi" },
  stripe: { name: "Stripe", hosts: ["stripe.com"], example: "https://donate.stripe.com/runiyomi" },
  patreon: { name: "Patreon", hosts: ["patreon.com"], example: "https://www.patreon.com/runiyomi" },
  kofi: { name: "Ko-fi", hosts: ["ko-fi.com"], example: "https://ko-fi.com/runiyomi" },
  buymeacoffee: { name: "Buy Me a Coffee", hosts: ["buymeacoffee.com", "coff.ee"], example: "https://buymeacoffee.com/runiyomi" },
  github: { name: "GitHub Sponsors", hosts: ["github.com"], starts: "/sponsors/", example: "https://github.com/sponsors/runiyomi" },
  opencollective: { name: "Open Collective", hosts: ["opencollective.com"], example: "https://opencollective.com/runiyomi" },
  liberapay: { name: "Liberapay", hosts: ["liberapay.com"], example: "https://liberapay.com/runiyomi" },
  other: { name: "Another website", example: "https://example.com/donate" },
};
/** In bytes, for all of them together. The longest links and words of twelve ways fit in. */
const LARGEST = 20_000;
const MOST = 12, EMPTY = { note: "", ways: [] };

function link(brand, text) {
  const typed = typeof text === "string" ? text.trim() : "", full = /^[^/:]+\.[^/:]+(\/|$)/.test(typed) ? `https://${typed}` : typed;
  const url = full.length <= 300 && URL.canParse(full) && new URL(full), { hosts, starts = "/" } = BRANDS[brand];
  const fits = url && url.protocol === "https:" && !url.username && !url.password && !url.port && url.hostname.includes(".")
    && (!hosts || (hosts.some((host) => url.hostname === host || url.hostname.endsWith(`.${host}`)) && url.pathname.startsWith(starts) && url.pathname.length > starts.length));
  if (!fits) throw new Refusal(400, "way-link");
  return url.href;
}

function way(sent) {
  const { brand, words, on } = sent ?? {}, own = words === "own" && line(sent.own, 40), name = brand === "other" && line(sent.name, 40);
  if (!Object.hasOwn(BRANDS, String(brand)) || (words !== "own" && !Object.hasOwn(BUTTONS, String(words))) || typeof on !== "boolean") throw new Refusal(400, "wrong");
  if (own === "") throw new Refusal(400, "way-words");
  if (name === "") throw new Refusal(400, "way-name");
  return { brand, ...(name && { name }), link: link(brand, sent.link), words, ...(own && { own }), on };
}

const named = ({ brand, name }) => name ?? BRANDS[brand].name;
const now = (env) => stored(env, "donations", EMPTY);
const mark = (value) => sha(JSON.stringify(value));
/** What the activity says about it. With the links, so that it shows who led donations elsewhere. */
const said = ({ note, ways }) => (ways.map((one) => `${named(one)} ${one.link}${one.on ? "" : " (off)"}`).join(", ") || "Empty") + (note ? ", with a message" : "");

/** The ways with everything there is to choose from, so that the app doesn't have to know it. */
async function list(request, env) {
  await superAdmin(request, env);
  const value = await now(env);
  return answer(200, { ...value, seen: await mark(value), most: MOST, brands: Object.entries(BRANDS).map(([id, { name, example }]) => ({ id, name, example })), buttons: Object.entries(BUTTONS).map(([id, { en }]) => ({ id, text: en })) });
}

/** All of them at once. seen is what the list was before, so that nobody writes over what someone else has just changed. */
async function save(request, env) {
  const me = await superAdmin(request, env), { ways, note, seen } = await read(request, LARGEST), old = await now(env), clean = line(note, 300);
  if (!Array.isArray(ways) || ways.length > MOST) throw new Refusal(400, "wrong");
  if (!clean && note !== "") throw new Refusal(400, "donation-note");
  const value = { note: clean, ways: ways.map(way) };
  if (seen !== await mark(old)) throw new Refusal(409, "changed");
  return store(env, me, { name: "donations", value, old, what: "setting", about: "Donation page", say: said });
}

/** What everyone sees. */
async function show(request, env) {
  const lang = new URL(request.url).searchParams.get("lang"), { note, ways } = await now(env);
  const text = ({ words, own }) => own ?? BUTTONS[words][LANGUAGES.includes(lang) ? lang : "en"];
  return answer(200, { note, ways: ways.filter(({ on }) => on).map((one) => ({ brand: one.brand, name: named(one), link: one.link, text: text(one) })) });
}

export const DONATION_ROUTES = { "GET /api/donations": show, "GET /api/admin/donations": list, "POST /api/admin/donations": save };
