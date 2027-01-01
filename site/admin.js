// Signing in as an admin: /api/admin. Only with a code by email, and only for the addresses in the secret ADMIN_EMAILS.
// Whoever asks gets the same answer, at the same speed, so nobody can find out which addresses are on the list.
import { address, ADMIN_LIMITS, answer, byCode, countEmail, doorOf, emailOn, newCode, once, quick, random, read, Refusal, sha, TOKEN } from "./accounts.js";
import { requests } from "./authors.js";
import { codeMail, signedInMail } from "./mail.js";

const STAY = 12 * 3600;
const cookie = (value, age) => `__Secure-admin=${value}; Path=/api/admin; Max-Age=${age}; HttpOnly; Secure; SameSite=Strict`;
const door = (env, email) => doorOf(env, "admin", email);

export function adminList(env) {
  return (env.ADMIN_EMAILS ?? "").split(/[\s,;]+/).filter(Boolean).flatMap((one) => { try { return address(one); } catch { return []; } });
}

/** Browsers always say where a POST comes from. */
export function here(request) {
  if (request.headers.get("Origin") !== new URL(request.url).origin) throw new Refusal(403, "origin");
}

async function sendCode(request, env, context) {
  here(request);
  if (!emailOn(env)) throw new Refusal(503, "off");
  await quick(request, env);
  const email = address((await read(request)).email);
  await once(request, env, "admin");
  // After the answer, so that how long it takes says nothing either.
  context.waitUntil((async () => {
    if (!adminList(env).includes(email)) return;
    try {
      await codeMail(env, email, await newCode(env, await door(env, email), ADMIN_LIMITS), "en", "in", "admin");
    } catch (error) { console.error("The admin's code:", error instanceof Refusal ? error.reason : error); }
  })());
  return answer(204);
}

async function login(request, env, context) {
  here(request);
  await quick(request, env);
  if (!env.ACCOUNTS_KEY) throw new Refusal(503, "off");
  const sent = await read(request), email = address(sent.email), at = await door(env, email);
  const proof = /^\d{6}$/.test(sent.code) ? await byCode(env, at, sent) : null;
  if (!proof || !adminList(env).includes(email) || !await proof.use()) throw new Refusal(401, "code");
  const token = random();
  await env.ACCOUNTS.prepare("INSERT INTO admins VALUES (?, ?, ?)").bind(await sha(token), at, Date.now() + STAY * 1000).run();
  context.waitUntil((async () => {
    try {
      if (await countEmail(env, ADMIN_LIMITS.aDay, ADMIN_LIMITS.aMonth)) await signedInMail(env, email, "en", { request, who: "admin" });
    } catch (error) { console.error("The email after an admin signed in:", error); }
  })());
  return answer(204, undefined, { "Set-Cookie": cookie(token, STAY) });
}

/** Who is asking. The list is asked every time, so taking an address off it works at once. */
export async function admin(request, env) {
  if (request.method !== "GET") here(request);
  const token = /(?:^|;\s*)__Secure-admin=([^;]+)/.exec(request.headers.get("Cookie") ?? "")?.[1];
  if (!TOKEN.test(token)) throw new Refusal(401, "signed-out");
  const hash = await sha(token), found = await env.ACCOUNTS.prepare("SELECT door FROM admins WHERE token = ? AND expires > ?").bind(hash, Date.now()).first();
  if (found) for (const email of adminList(env)) if (await door(env, email) === found.door) return { email, hash };
  throw new Refusal(401, "signed-out");
}

async function logout(request, env) {
  const { hash } = await admin(request, env);
  await env.ACCOUNTS.prepare("DELETE FROM admins WHERE token = ?").bind(hash).run();
  return answer(204, undefined, { "Set-Cookie": cookie("", 0) });
}

const overview = async (request, env) => answer(200, { email: (await admin(request, env)).email, authors: await requests(env) });

export const ADMIN_ROUTES = { "POST /api/admin/code": sendCode, "POST /api/admin/login": login, "POST /api/admin/logout": logout, "GET /api/admin": overview };
