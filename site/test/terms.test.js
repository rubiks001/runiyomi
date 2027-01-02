// Accepting the terms: readers and admins after signing in, authors when they ask to publish.
import test, { describe } from "node:test";
import assert from "node:assert/strict";
import { DAY, start } from "./server.js";
import { TERMS } from "../terms.js";

const BOSS = "boss@example.com", SITE = { Origin: "https://runiyomi.rubiks.website" }, ME = "me@example.com";
const json = async (res) => ({ status: res.status, ...(res.status === 204 ? {} : await res.json()) });
const mine = async (s, token) => json(await s.call("/api/account", { token }));

test("every page and app can ask which terms count now", async () => {
  assert.match(TERMS, /^\d{4}-\d{2}-\d{2}$/);
  assert.equal((await json(await start().call("/api/options"))).terms, TERMS);
});

describe("a reader", () => {
  test("accepts them once, and it is kept with the day", async () => {
    const s = start(), token = await s.email(ME);
    assert.equal((await mine(s, token)).agreed, false);
    assert.equal((await s.post("/api/agree", { terms: TERMS }, { token })).status, 204);
    assert.equal((await mine(s, token)).agreed, true);
    const kept = s.sqlite.prepare("SELECT terms, at FROM agreed").all().map((one) => ({ ...one }));
    assert.deepEqual(kept, [{ terms: TERMS, at: Date.now() }]);
    assert.equal((await mine(s, await s.email(ME, { ip: "2.2.2.2" }).catch(async () => { s.wait(DAY); return s.email(ME, { ip: "2.2.2.2" }); }))).agreed, true, "on another phone too");
  });
  test("can only accept those that count now", async () => {
    const s = start(), token = await s.email(ME);
    for (const terms of ["2020-01-01", true, null]) assert.deepEqual(await json(await s.post("/api/agree", { terms }, { token })), { status: 409, error: "terms" });
    assert.equal((await s.post("/api/agree", { terms: TERMS })).status, 401);
    assert.equal(s.count("agreed"), 0);
  });
  test("is asked again when they have changed", async () => {
    const s = start(), token = await s.email(ME);
    await s.post("/api/agree", { terms: TERMS }, { token });
    s.sqlite.exec("UPDATE agreed SET terms = '2020-01-01'");
    assert.equal((await mine(s, token)).agreed, false);
    await s.post("/api/agree", { terms: TERMS }, { token });
    assert.deepEqual([(await mine(s, token)).agreed, s.count("agreed")], [true, 1]);
  });
  test("leaves nothing behind when the account goes", async () => {
    const s = start(), token = await s.email(ME);
    await s.post("/api/agree", { terms: TERMS }, { token });
    await s.call("/api/account", { method: "DELETE", token });
    s.wait(31 * DAY);
    await s.clean();
    assert.equal(s.count("agreed"), 0);
    await s.post("/api/agree", { terms: TERMS }, { token: await s.email("two@example.com", { ip: "2.2.2.2" }) });
    s.wait(3 * 365 * DAY);
    await s.clean();
    assert.deepEqual([s.count("accounts"), s.count("agreed")], [0, 0]);
  });
  test("learns when signing in whether they still have to, before anything is saved", async () => {
    const s = start(), sign = async (ip) => { await s.post("/api/code", { email: ME, lang: "en", new: true }, { ip }); return json(await s.post("/api/login", { email: ME, code: s.lastCode(), new: true }, { ip })); };
    const first = await sign("1.1.1.1");
    assert.equal(first.agreed, false);
    await s.post("/api/agree", { terms: TERMS }, { token: first.token });
    s.wait(DAY);
    assert.equal((await sign("2.2.2.2")).agreed, true);
  });
  test("with an older app can still sync without", async () => {
    const s = start(), token = await s.email(ME);
    assert.ok((await s.save(token, 0)).ok);
  });
});

describe("an author", () => {
  const WORK = { pen: "Ada Ink", link: "https://example.com/ada", about: "A story about a lighthouse keeper.", mine: true, email: ME };
  const author = async (s) => { await s.post("/api/author/code", { email: ME, new: true }); return (await json(await s.post("/api/author/login", { email: ME, code: s.lastCode(), new: true }))).token; };
  const ask = async (s, token, more) => json(await s.call("/api/author/request", { method: "PUT", token, body: { ...WORK, ...more } }));
  test("can't ask to publish without accepting them", async () => {
    const s = start({ env: { ADMIN_EMAILS: BOSS } }), token = await author(s);
    for (const terms of [undefined, "2020-01-01"]) assert.deepEqual(await ask(s, token, { terms }), { status: 409, error: "terms" });
    assert.equal(s.count("agreed"), 0);
    assert.equal((await ask(s, token, { terms: TERMS })).status, 204);
    assert.equal(s.sqlite.prepare("SELECT terms FROM agreed").get().terms, TERMS);
  });
  test("leaves nothing behind when the account goes, by themselves or after a while", async () => {
    for (const go of [async (s, token) => { await s.call("/api/author", { method: "DELETE", token }); s.wait(31 * DAY); await s.clean(); }, async (s) => { s.sqlite.exec("UPDATE authors SET state = 'no', decided = 1"); s.wait(100 * DAY); await s.clean(); }]) {
      const s = start({ env: { ADMIN_EMAILS: BOSS } }), token = await author(s);
      await ask(s, token, { terms: TERMS });
      await go(s, token);
      assert.deepEqual([s.count("authors"), s.count("agreed")], [0, 0]);
    }
  });
  test("has accounts for reading and publishing that don't accept for each other", async () => {
    const s = start({ env: { ADMIN_EMAILS: BOSS } });
    await ask(s, await author(s), { terms: TERMS });
    s.wait(DAY);
    assert.equal((await mine(s, await s.email(ME))).agreed, false);
  });
});

describe("an admin", () => {
  async function admin(s) {
    await s.post("/api/admin/code", { email: BOSS }, { headers: SITE });
    const res = await s.post("/api/admin/login", { email: BOSS, code: s.lastCode() }, { headers: SITE });
    return { ...SITE, Cookie: res.headers.get("Set-Cookie").split(";")[0] };
  }
  test("sees nothing before accepting them", async () => {
    const s = start({ env: { ADMIN_EMAILS: BOSS }, agreed: false }), headers = await admin(s), get = (path) => s.call(`/api/admin${path}`, { headers });
    assert.equal((await json(await get(""))).agreed, false);
    for (const path of ["/authors", "/analytics", "/log", "/team", "/surveys", "/schedule", "/settings"]) assert.deepEqual(await json(await get(path)), { status: 403, error: "terms" }, path);
    assert.deepEqual(await json(await s.post("/api/admin/add", { email: "a@example.com" }, { headers })), { status: 403, error: "terms" });
    assert.equal((await s.post("/api/admin/agree", { terms: "2020-01-01" }, { headers })).status, 409);
    assert.equal((await s.post("/api/admin/agree", { terms: TERMS }, { headers })).status, 204);
    assert.equal((await json(await get(""))).agreed, true);
    const log = await json(await get("/log"));
    assert.deepEqual(log.entries.map(({ who, what, note }) => [who, what, note]), [[BOSS, "terms", TERMS], [BOSS, "in", null]]);
  });
  test("can still sign out without accepting", async () => {
    const s = start({ env: { ADMIN_EMAILS: BOSS }, agreed: false }), headers = await admin(s);
    assert.equal((await s.post("/api/admin/logout", {}, { headers })).status, 204);
  });
  test("who is taken off and added again is asked again", async () => {
    const s = start({ env: { ADMIN_EMAILS: BOSS }, agreed: false }), headers = await admin(s);
    await s.post("/api/admin/agree", { terms: TERMS }, { headers });
    await s.post("/api/admin/add", { email: "a@example.com" }, { headers });
    s.sqlite.exec(`INSERT INTO agreed SELECT door, '${TERMS}', 1 FROM helpers`);
    await s.post("/api/admin/remove", { id: 1 }, { headers });
    assert.equal(s.count("agreed"), 1);
  });
});
