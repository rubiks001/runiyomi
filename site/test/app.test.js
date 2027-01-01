// Admins and authors who sign in inside the app: it has no cookies, so it gets a token, and Google leads back to the right screen.
import test, { describe } from "node:test";
import assert from "node:assert/strict";
import { DAY, sha, start } from "./server.js";

const BOSS = "the.boss@gmail.com", LIST = { ADMIN_EMAILS: BOSS }, PHONE = { app: true, device: "Runiyomi (Pixel 9, Android 16)" };
const json = async (res) => ({ status: res.status, ...(res.status === 204 ? {} : await res.json()) });
const code = (s, more) => s.post("/api/admin/code", { email: BOSS, app: true }, more);
const enter = (s, sent, more) => s.post("/api/admin/login", { email: BOSS, code: s.lastCode(), ...PHONE, ...sent }, more);
const sign = async (s) => { await code(s); return (await json(await enter(s))).token; };
async function google(s, to, person = { email: BOSS }) {
  s.people.one = { sub: "1", email_verified: true, ...person };
  const out = await s.call(`/auth/google?challenge=${sha("my secret")}&to=${to}`), asked = new URL(out.headers.get("Location")).searchParams;
  const back = await s.call(`/auth/callback?state=${asked.get("state")}&code=one`, { headers: { Cookie: out.headers.get("Set-Cookie").split(";")[0] } });
  const [, page, result] = /(runiyomi(?:-dev)?:\/\/\w+\/)([\w-]+)/.exec(await back.text());
  return { page, result, scope: asked.get("scope") };
}

describe("an admin in the app", () => {
  test("gets a token instead of a cookie, and can do everything with it", async () => {
    const s = start({ env: LIST });
    assert.equal((await code(s)).status, 204);
    const res = await enter(s), { token } = await res.clone().json();
    assert.match(token, /^[\w-]{43}$/);
    assert.equal(res.headers.get("Set-Cookie"), null);
    const me = await json(await s.call("/api/admin", { token }));
    assert.deepEqual([me.status, me.email, me.super], [200, BOSS, true]);
    assert.equal((await s.post("/api/admin/add", { email: "helper@example.com" }, { token })).status, 200);
    assert.match(s.mails.find((mail) => /Pixel 9/.test(mail.text)).text, /Pixel 9/, "the email names the phone");
  });
  test("stays signed in for 30 days, and a browser for 12 hours as before", async () => {
    const s = start({ env: LIST }), token = await sign(s);
    s.wait(29 * DAY);
    assert.equal((await s.call("/api/admin", { token })).status, 200);
    s.wait(2 * DAY);
    assert.equal((await s.call("/api/admin", { token })).status, 401);
  });
  test("signs out, and the token is worth nothing any more", async () => {
    const s = start({ env: LIST }), token = await sign(s);
    assert.equal((await s.post("/api/admin/logout", undefined, { token })).status, 204);
    assert.equal((await s.call("/api/admin", { token })).status, 401);
  });
  test("isn't someone who only knows an address", async () => {
    const s = start({ env: LIST });
    await code(s);
    assert.equal((await enter(s, { code: "000000" === s.lastCode() ? "111111" : "000000" })).status, 401);
    for (const token of ["x".repeat(43), "short"]) assert.equal((await s.call("/api/admin", { token })).status, 401);
  });
  test("a page of another website can't pretend to be the app", async () => {
    const s = start({ env: LIST }), evil = { headers: { Origin: "https://evil.example" } };
    assert.equal((await code(s, evil)).status, 403);
    await code(s);
    assert.equal((await enter(s, {}, evil)).status, 403);
    assert.equal((await enter(s, {}, { headers: { Origin: "https://runiyomi.rubiks.website" } })).status, 403, "nor can this website's own page");
  });
  test("a cookie still needs to come from the website's own page, also next to a token", async () => {
    const s = start({ env: LIST }), SITE = { Origin: "https://runiyomi.rubiks.website" };
    await s.post("/api/admin/code", { email: BOSS }, { headers: SITE });
    const Cookie = (await s.post("/api/admin/login", { email: BOSS, code: s.lastCode() }, { headers: SITE })).headers.get("Set-Cookie").split(";")[0];
    assert.equal((await s.post("/api/admin/logout", undefined, { headers: { Cookie } })).status, 403);
    assert.equal((await s.post("/api/admin/logout", undefined, { headers: { Cookie, Authorization: "Bearer wrong" } })).status, 401);
    assert.equal((await s.call("/api/admin", { headers: { Cookie } })).status, 200);
  });
});

describe("Google leads back to the screen in the app", () => {
  test("of the admin, and only for an admin", async () => {
    const s = start({ env: LIST }), { page, result, scope } = await google(s, "app-admin");
    assert.deepEqual([page, scope], ["runiyomi://admin/", "openid email"]);
    const { token } = await json(await s.post("/api/admin/login", { ticket: result, secret: "my secret", ...PHONE }));
    assert.equal((await s.call("/api/admin", { token })).status, 200);
    assert.equal((await google(s, "app-admin", { email: "someone@gmail.com" })).result, "none");
  });
  test("of the author, without asking for the address", async () => {
    const s = start({ env: LIST }), { page, result, scope } = await google(s, "dev-author");
    assert.deepEqual([page, scope], ["runiyomi-dev://author/", "openid"]);
    assert.equal((await s.post("/api/login", { ticket: (await google(s, "dev-author")).result, secret: "my secret", new: true })).status, 401, "not as a reader");
    assert.match((await json(await s.post("/api/author/login", { ticket: result, secret: "my secret", new: true }))).token, /^[\w-]{43}$/);
  });
  test("and nowhere else", async () => {
    for (const to of ["app-boss", "web-admin", "evil-admin", "app-"]) assert.equal((await start().call(`/auth/google?challenge=${sha("x")}&to=${to}`)).status, 400, to);
  });
});

describe("an author in the app", () => {
  test("stays signed in for 30 days, and in a browser for 12 hours as before", async () => {
    const s = start(), ME = "me@example.com", sign = async (more) => { await s.post("/api/author/code", { email: ME, new: true }); return (await json(await s.post("/api/author/login", { email: ME, code: s.lastCode(), new: true, ...more }))).token; };
    const phone = await sign({ app: true });
    s.wait(DAY);
    const tab = await sign({});
    s.wait(DAY);
    assert.deepEqual([(await s.call("/api/author", { token: phone })).status, (await s.call("/api/author", { token: tab })).status], [200, 401]);
    s.wait(29 * DAY);
    assert.equal((await s.call("/api/author", { token: phone })).status, 401);
  });
});
