// Signing in with Google: /auth. The app keeps a secret and sends only what it hashes to (the challenge). Google sends people
// back with a ticket, which only works together with that secret, so a stolen or planted link signs nobody in.
import { newTicket, random, Refusal } from "./accounts.js";
import { adminTicket } from "./admin.js";
import { bytes, page } from "./counts.js";
import { BACK, languageOf } from "./mail.js";
import { PLACES } from "./worker.js";

const MINUTES = 10;
/** Where people can come from, and go back to. */
const APPS = { app: "runiyomi", dev: "runiyomi-dev" }, isAdmin = (to) => /^admin$|^(app|dev)-admin$/.test(to), isAuthor = (to) => /^(author-..|(app|dev)-author)$/.test(to);
const place = (to) => {
  if (to === "admin") return "/admin/#google=";
  const [, app, screen = "account"] = /^(app|dev)(?:-(admin|author))?$/.exec(to) ?? [];
  if (app) return `${APPS[app]}://${screen}/`;
  const [, who, lang] = /^(web|author)-([a-z]{2})$/.exec(to) ?? [];
  return lang && Object.hasOwn(PLACES, lang) ? `${lang === "en" ? "" : `/${lang}`}/${who === "web" ? "account" : "authors"}/#google=` : null;
};
const cookie = (value, age) => `google=${value}; Path=/auth; Max-Age=${age}; HttpOnly; Secure; SameSite=Lax`;
const back = (url) => `${url.origin}/auth/callback`;

export const googleOn = (env) => Boolean(env.ACCOUNTS_KEY && env.GOOGLE_ID && env.GOOGLE_SECRET);

async function start(url, env) {
  const challenge = url.searchParams.get("challenge") ?? "", to = url.searchParams.get("to") ?? "";
  if (!googleOn(env)) throw new Refusal(503, "off");
  if (!/^[0-9a-f]{64}$/.test(challenge) || !place(to)) throw new Refusal(400, "wrong");
  const state = random(), verifier = random(), hash = new Uint8Array(await crypto.subtle.digest("SHA-256", bytes(verifier)));
  const google = new URL("https://accounts.google.com/o/oauth2/v2/auth");
  google.search = new URLSearchParams({
    client_id: env.GOOGLE_ID, redirect_uri: back(url), response_type: "code", scope: isAdmin(to) ? "openid email" : "openid", prompt: "select_account", state,
    code_challenge_method: "S256", code_challenge: btoa(String.fromCharCode(...hash)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=/g, ""),
  });
  return new Response(null, { status: 302, headers: { Location: google.href, "Set-Cookie": cookie([state, verifier, challenge, to].join("."), MINUTES * 60), "Cache-Control": "no-store" } });
}

/** @return what Google says about the person, or null. Their number is sub. The address is only there for admins. */
async function person(code, verifier, url, env) {
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    body: new URLSearchParams({ code, code_verifier: verifier, client_id: env.GOOGLE_ID, client_secret: env.GOOGLE_SECRET, redirect_uri: back(url), grant_type: "authorization_code" }),
  });
  if (!res.ok) { console.error("Google said no:", res.status); return null; }
  // Straight from Google over https, so its signature needs no second look.
  const claims = JSON.parse(atob((await res.json()).id_token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/")));
  const good = ["https://accounts.google.com", "accounts.google.com"].includes(claims.iss) && claims.aud === env.GOOGLE_ID && claims.exp * 1000 > Date.now();
  return good && claims.sub ? claims : null;
}

async function callback(request, url, env) {
  const [state, verifier, challenge, to] = (/(?:^|;\s*)google=([^;]+)/.exec(request.headers.get("Cookie") ?? "")?.[1] ?? "").split(".");
  const code = url.searchParams.get("code"), target = place(to ?? "") ?? "/account/#google=";
  let result = "failed";
  if (state && state === url.searchParams.get("state")) {
    if (url.searchParams.get("error") === "access_denied") result = "cancelled";
    else if (code) {
      try {
        const who = await person(code, verifier, url, env);
        if (who) result = isAdmin(to) ? await adminTicket(env, who, challenge) ?? "none" : await newTicket(env, String(who.sub), challenge, isAuthor(to) ? "author" : "");
      } catch (error) {
        if (error instanceof Refusal) result = "later"; else console.error("google", error);
      }
    }
  }
  const headers = { "Set-Cookie": cookie("", 0), "Cache-Control": "no-store", "Referrer-Policy": "no-referrer" };
  if (target.startsWith("/")) return new Response(null, { status: 302, headers: { Location: target + result, ...headers } });
  // Some browsers only open an app when someone taps, so there is a button as well.
  const lang = languageOf(request), link = target + result;
  return page("Runiyomi", `<meta http-equiv="refresh" content="0;url=${link}"><main class="enter" dir="auto"><header><img src="/icon.svg" alt=""><h1>Runiyomi</h1></header>
<p class="open"><a class="button" href="${link}">${BACK[lang]}</a></p></main>`, 200, headers, lang);
}

export async function google(request, env) {
  const url = new URL(request.url);
  try {
    if (request.method === "GET" && url.pathname === "/auth/google") return await start(url, env);
    if (request.method === "GET" && url.pathname === "/auth/callback") return await callback(request, url, env);
    throw new Refusal(404, "unknown");
  } catch (error) {
    if (!(error instanceof Refusal)) console.error("google", error);
    return Response.json({ error: error.reason ?? "broken" }, { status: error.status ?? 503, headers: { "Cache-Control": "no-store" } });
  }
}
