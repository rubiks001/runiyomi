import test, { describe } from "node:test";
import assert from "node:assert/strict";
import { DAY, HOUR, MINUTE, sha, start } from "./server.js";

const BOSS = "boss@example.com", LIST = { ADMIN_EMAILS: "Boss@Example.com, second@example.com\nthird@example.com" };
const SITE = { Origin: "https://runiyomi.rubiks.website" };
const ask = (s, email, more) => s.post("/api/admin/code", { email }, { headers: SITE, ...more });
const enter = (s, email, code, more) => s.post("/api/admin/login", { email, code }, { headers: SITE, ...more });
const look = (s, cookie) => s.call("/api/admin", { headers: { Cookie: cookie } });
const cookieOf = (res) => res.headers.get("Set-Cookie")?.split(";")[0];
async function admin(s, email = BOSS) {
  await ask(s, email);
  return cookieOf(await enter(s, email, s.lastCode()));
}

describe("the admin sign-in", () => {
  test("an address on the list gets a code, and the code lets it in", async () => {
    const s = start({ env: LIST });
    assert.equal((await ask(s, " BOSS@example.com")).status, 204);
    assert.deepEqual(s.mails[0].to, [BOSS]);
    assert.match(s.mails[0].subject, /admin/i);
    const res = await enter(s, BOSS, s.lastCode());
    assert.equal(res.status, 204);
    for (const part of ["HttpOnly", "Secure", "SameSite=Strict", "Path=/api/admin", "Max-Age=43200"]) assert.ok(res.headers.get("Set-Cookie").includes(part), part);
    assert.equal((await look(s, cookieOf(res))).status, 200);
  });

  test("every address on the list can get in", async () => {
    const s = start({ env: LIST });
    for (const email of ["second@example.com", "third@example.com"]) assert.equal((await look(s, await admin(s, email))).status, 200, email);
  });

  test("any other address gets the same answer, but no email and no way in", async () => {
    const s = start({ env: LIST }), yes = await ask(s, BOSS), no = await ask(s, "you@example.com", { ip: "2.2.2.2" });
    assert.deepEqual([no.status, await no.text(), [...no.headers]], [yes.status, await yes.text(), [...yes.headers]]);
    assert.equal(s.mails.length, 1);
    assert.equal(s.count("codes"), 1);
    const res = await enter(s, "you@example.com", s.lastCode());
    assert.equal(res.status, 401);
    assert.equal(cookieOf(res), undefined);
  });

  test("asking again at once gives the same answer for both, too", async () => {
    const s = start({ env: LIST });
    for (const email of [BOSS, "you@example.com"]) { await ask(s, email); assert.equal((await ask(s, email)).status, 204, email); }
    assert.equal(s.mails.length, 1);
  });

  test("without a list nobody gets in", async () => {
    for (const env of [{}, { ADMIN_EMAILS: "" }, { ADMIN_EMAILS: " , \n" }]) {
      const s = start({ env });
      assert.equal((await ask(s, BOSS)).status, 204);
      assert.equal(s.mails.length, 0);
      assert.equal((await enter(s, BOSS, "123456")).status, 401);
    }
  });

  test("an address that is taken off the list loses access at once", async () => {
    const s = start({ env: LIST }), cookie = await admin(s);
    s.env.ADMIN_EMAILS = "second@example.com";
    assert.equal((await look(s, cookie)).status, 401);
  });

  test("a code doesn't work any more once its address is off the list", async () => {
    const s = start({ env: LIST });
    await ask(s, BOSS);
    s.env.ADMIN_EMAILS = "second@example.com";
    assert.equal((await enter(s, BOSS, s.lastCode())).status, 401);
  });

  test("ends after 12 hours, even when it is used", async () => {
    const s = start({ env: LIST }), cookie = await admin(s);
    s.wait(11 * HOUR);
    assert.equal((await look(s, cookie)).status, 200);
    s.wait(HOUR + MINUTE);
    assert.equal((await look(s, cookie)).status, 401);
  });

  test("a code works once, for ten minutes, and for five tries", async () => {
    const s = start({ env: LIST });
    await ask(s, BOSS);
    const first = s.lastCode();
    await enter(s, BOSS, first);
    assert.equal((await enter(s, BOSS, first)).status, 401);
    s.wait(2 * MINUTE);
    await ask(s, BOSS);
    s.wait(11 * MINUTE);
    assert.equal((await enter(s, BOSS, s.lastCode())).status, 401);
    await ask(s, BOSS);
    const code = s.lastCode(), wrong = code === "000000" ? "000001" : "000000";
    for (let i = 0; i < 5; i++) await enter(s, BOSS, wrong);
    assert.equal((await enter(s, BOSS, code)).status, 401);
  });

  test("readers and admins are apart, even with the same address", async () => {
    const s = start({ env: LIST }), token = await s.email(BOSS);
    assert.equal((await s.call("/api/admin", { token })).status, 401);
    assert.equal((await look(s, `__Secure-admin=${token}`)).status, 401);
    s.wait(2 * MINUTE);
    await ask(s, BOSS);
    assert.equal((await s.post("/api/login", { email: BOSS, code: s.lastCode() })).status, 401);
    const cookie = cookieOf(await enter(s, BOSS, s.lastCode()));
    assert.equal((await s.call("/api/account", { token: cookie.split("=")[1] })).status, 401);
    s.wait(2 * MINUTE);
    await s.post("/api/code", { email: BOSS });
    assert.equal((await enter(s, BOSS, s.lastCode())).status, 401);
  });

  test("an email tells about every admin sign-in, with the device", async () => {
    const s = start({ env: LIST });
    await ask(s, BOSS);
    await enter(s, BOSS, s.lastCode(), { cf: { city: "Lagos", country: "NG", timezone: "Africa/Lagos" }, headers: { ...SITE, "User-Agent": "Mozilla/5.0 (Macintosh; Intel Mac OS X 10.15) Firefox/140.0" } });
    assert.match(s.mails[1].subject, /admin/i);
    for (const part of ["Lagos, Nigeria", "Firefox (Mac)"]) assert.ok(s.mails[1].text.includes(part), part);
  });

  test("readers can't use up the emails that an admin needs", async () => {
    const s = start({ env: LIST });
    await s.email("me@example.com");
    s.sqlite.exec("UPDATE days SET emails = 80");
    assert.equal((await s.post("/api/code", { email: "you@example.com" }, { ip: "3.3.3.3" })).status, 429);
    await ask(s, BOSS);
    assert.deepEqual(s.mails.at(-1).to, [BOSS]);
  });

  test("one place can't ask for codes without end", async () => {
    const s = start({ env: LIST }), seen = [];
    for (let i = 0; i < 12; i++) seen.push((await ask(s, `someone${i}@example.com`)).status);
    assert.deepEqual([seen[9], seen[10], seen[11]], [204, 429, 429]);
  });

  test("another website can't do anything in an admin's name", async () => {
    const s = start({ env: LIST }), cookie = await admin(s);
    for (const headers of [{}, { Origin: "https://example.com" }]) assert.equal((await s.post("/api/admin/logout", {}, { headers: { Cookie: cookie, ...headers } })).status, 403);
    assert.equal((await look(s, cookie)).status, 200);
  });

  test("signing out ends it", async () => {
    const s = start({ env: LIST }), cookie = await admin(s);
    const res = await s.post("/api/admin/logout", {}, { headers: { Cookie: cookie, ...SITE } });
    assert.match(res.headers.get("Set-Cookie"), /Max-Age=0/);
    assert.equal((await look(s, cookie)).status, 401);
  });

  test("addresses, codes and sessions aren't readable in the database", async () => {
    const s = start({ env: LIST }), cookie = await admin(s);
    const all = ["codes", "admins", "visits", "days"].map((table) => JSON.stringify(s.sqlite.prepare(`SELECT * FROM ${table}`).all())).join();
    for (const secret of ["example.com", sha(BOSS), s.lastCode(), cookie.split("=")[1]]) assert.ok(!all.includes(secret), secret);
  });
});

const BOSS2 = "second@example.com", HELPER = "helper@example.com";
const as = (s, cookie) => ({
  add: (email) => s.post("/api/admin/add", { email }, { headers: { Cookie: cookie, ...SITE } }),
  remove: (id) => s.post("/api/admin/remove", { id }, { headers: { Cookie: cookie, ...SITE } }),
  /** Everything the page would show this admin. */
  see: async () => {
    const all = await (await look(s, cookie)).json();
    for (const part of ["authors", "team"]) {
      const res = await s.call(`/api/admin/${part}`, { headers: { Cookie: cookie } });
      if (res.status === 200) Object.assign(all, await res.json());
    }
    return all;
  },
});

describe("super admins and admins", () => {
  test("a super admin adds someone by email, who gets an email and can sign in", async () => {
    const s = start({ env: LIST }), boss = as(s, await admin(s)), before = s.mails.length;
    assert.equal((await boss.add(" Helper@example.com")).status, 200);
    const mail = s.mails.at(-1);
    assert.equal(s.mails.length, before + 1);
    assert.deepEqual(mail.to, [HELPER]);
    assert.match(mail.subject, /admin/i);
    for (const part of [BOSS, "https://runiyomi.rubiks.website/admin/"]) assert.ok(mail.text.includes(part), part);
    const helper = as(s, await admin(s, HELPER));
    assert.deepEqual([(await helper.see()).email, (await helper.see()).super], [HELPER, false]);
    assert.equal((await boss.see()).super, true);
  });

  test("only super admins can add and remove, and see who the others are", async () => {
    const s = start({ env: LIST }), boss = as(s, await admin(s));
    await boss.add(HELPER);
    const helper = as(s, await admin(s, HELPER)), { admins } = await boss.see();
    assert.deepEqual([(await helper.add("friend@example.com")).status, (await helper.remove(admins[0].id)).status], [403, 403]);
    assert.equal((await helper.see()).admins, undefined);
    assert.equal(s.count("helpers"), 1);
    for (const path of ["add", "remove"]) assert.equal((await s.post(`/api/admin/${path}`, { email: "x@example.com", id: 1 }, { headers: SITE })).status, 401);
  });

  test("every super admin sees the same list, with who added whom", async () => {
    const s = start({ env: LIST });
    await as(s, await admin(s)).add(HELPER);
    const { admins, supers } = await as(s, await admin(s, BOSS2)).see();
    assert.deepEqual(admins.map(({ email, by }) => [email, by]), [[HELPER, BOSS]]);
    assert.deepEqual(supers, [BOSS, BOSS2, "third@example.com"]);
  });

  test("an admin who is removed is out at once, also with a code that was just sent", async () => {
    const s = start({ env: LIST }), boss = as(s, await admin(s));
    await boss.add(HELPER);
    const cookie = await admin(s, HELPER);
    s.wait(2 * MINUTE);
    await ask(s, HELPER);
    const code = s.lastCode();
    assert.equal((await boss.remove((await boss.see()).admins[0].id)).status, 204);
    assert.equal((await look(s, cookie)).status, 401);
    assert.equal((await enter(s, HELPER, code)).status, 401);
    const sent = s.mails.length;
    s.wait(2 * MINUTE);
    await ask(s, HELPER);
    assert.equal(s.mails.length, sent);
    assert.ok(!JSON.stringify(s.sqlite.prepare("SELECT * FROM helpers").all()).includes("example.com"));
  });

  test("nobody is added twice, and a super admin can't be added or removed here", async () => {
    const s = start({ env: LIST }), boss = as(s, await admin(s));
    await boss.add(HELPER);
    const sent = s.mails.length;
    for (const email of [HELPER, "HELPER@example.com", BOSS2]) assert.deepEqual([(await boss.add(email)).status, s.mails.length], [409, sent], email);
    assert.equal((await boss.add("not an address")).status, 400);
    for (const id of [99, "1", null]) assert.ok([400, 409].includes((await boss.remove(id)).status));
    assert.equal(s.count("helpers"), 1);
  });

  test("there is room for twenty admins", async () => {
    const s = start({ env: LIST }), boss = as(s, await admin(s));
    for (let i = 0; i < 20; i++) assert.equal((await boss.add(`helper${i}@example.com`)).status, 200);
    assert.equal((await boss.add(HELPER)).status, 429);
  });

  test("someone is added even when the email can't be sent, and the page can say so", async () => {
    const s = start({ env: LIST }), boss = as(s, await admin(s));
    s.mailWorks = false;
    assert.deepEqual(await (await boss.add(HELPER)).json(), { mailed: false });
    assert.equal(s.count("helpers"), 1);
  });

  test("an admin can decide about authors, and super admins see who did", async () => {
    const s = start({ env: LIST }), boss = as(s, await admin(s));
    await boss.add(HELPER);
    const cookie = await admin(s, HELPER);
    s.sqlite.exec("INSERT INTO authors (door, created, seen, state, asked, lang, pen, email, link, about) VALUES ('d', 0, 0, 'asked', 0, 'en', 'Ada', 'ada@example.com', 'https://example.com/', 'x')");
    assert.equal((await s.post("/api/admin/decide", { id: 1, state: "yes" }, { headers: { Cookie: cookie, ...SITE } })).status, 204);
    const [author] = (await boss.see()).authors;
    assert.deepEqual([author.state, author.by], ["yes", HELPER]);
    assert.ok(!s.mails.at(-1).text.includes(HELPER));
  });
});

describe("the activity of admins", () => {
  const addAuthor = (s, pen) => s.sqlite.prepare("INSERT INTO authors (door, created, seen, state, asked, lang, pen, email, link, about) VALUES (?, 0, 0, 'asked', 0, 'en', ?, 'ada@example.com', 'https://example.com/', 'x')").run(pen, pen);
  const decide = (s, cookie, id, state, note) => s.post("/api/admin/decide", { id, state, note }, { headers: { Cookie: cookie, ...SITE } });
  const log = async (s, cookie, query = "") => (await s.call(`/api/admin/log${query}`, { headers: { Cookie: cookie } })).json();
  const short = ({ entries }) => entries.map(({ who, what, about }) => [who, what, about]);
  async function team() {
    const s = start({ env: LIST }), boss = await admin(s);
    await as(s, boss).add(HELPER);
    return { s, boss, helper: await admin(s, HELPER) };
  }

  test("super admins see who did what, newest first, their own things too", async () => {
    const { s, boss, helper } = await team();
    addAuthor(s, "Ada"); addAuthor(s, "Ben");
    await decide(s, helper, 1, "yes");
    await decide(s, boss, 2, "no", "Copied.");
    await as(s, boss).remove(1);
    const seen = await log(s, await admin(s, BOSS2));
    assert.deepEqual(short(seen), [
      [BOSS2, "in", null], [BOSS, "remove", HELPER], [BOSS, "no", "Ben"], [HELPER, "yes", "Ada"], [HELPER, "in", null], [BOSS, "add", HELPER], [BOSS, "in", null],
    ]);
    assert.deepEqual([seen.entries[2].note, seen.entries[2].was, seen.entries[3].was], ["Copied.", "asked", "asked"]);
    assert.deepEqual(seen.people, [BOSS, HELPER, BOSS2].sort());
  });

  test("admins can't see it, and not who decided something either", async () => {
    const { s, boss, helper } = await team();
    addAuthor(s, "Ada");
    await decide(s, boss, 1, "yes");
    assert.equal((await s.call("/api/admin/log", { headers: { Cookie: helper } })).status, 403);
    assert.equal((await s.call("/api/admin/log")).status, 401);
    assert.equal((await as(s, helper).see()).authors[0].by, undefined);
    assert.equal((await as(s, boss).see()).authors[0].by, BOSS);
  });

  test("what didn't happen isn't in it", async () => {
    const { s, boss, helper } = await team(), before = s.count("activity");
    addAuthor(s, "Ada");
    await decide(s, helper, 1, "no", "");
    await decide(s, helper, 7, "yes");
    await decide(s, helper, 1, "out", "x");
    await as(s, boss).add(HELPER);
    await as(s, boss).remove(99);
    assert.equal(s.count("activity"), before);
  });

  test("can be asked for one person, and comes in pages", async () => {
    const { s, boss, helper } = await team();
    for (let i = 0; i < 60; i++) addAuthor(s, `Author ${i}`);
    for (let i = 1; i <= 60; i++) await decide(s, helper, i, "yes");
    const first = await log(s, boss, `?who=${HELPER}`), second = await log(s, boss, `?who=${HELPER}&before=${first.entries.at(-1).id}`);
    assert.deepEqual([first.entries.length, first.more, second.entries.length, second.more], [50, true, 11, false]);
    assert.ok([...first.entries, ...second.entries].every(({ who }) => who === HELPER));
  });

  test("an author who deletes the account leaves the name there, but not the address", async () => {
    const { s, boss } = await team();
    addAuthor(s, "Ada");
    await decide(s, boss, 1, "yes");
    s.sqlite.exec("DELETE FROM authors");
    const seen = await log(s, boss);
    assert.equal(seen.entries[0].about, "Ada");
    assert.ok(!JSON.stringify(seen).includes("ada@example.com"));
  });

  test("is kept for a year", async () => {
    const { s, boss } = await team();
    await s.clean();
    assert.ok((await log(s, boss)).entries.length);
    s.wait(366 * DAY);
    await s.clean();
    assert.equal(s.count("activity"), 0);
  });
});

describe("an admin with Google", () => {
  const GMAIL = { ADMIN_EMAILS: "the.boss@gmail.com, second@example.com" };
  async function google(s, person) {
    s.people["88"] = { email_verified: true, ...person };
    const out = await s.call(`/auth/google?challenge=${sha("my secret")}&to=admin`), to = new URL(out.headers.get("Location"));
    const back = await s.call(`/auth/callback?state=${to.searchParams.get("state")}&code=88`, { headers: { Cookie: out.headers.get("Set-Cookie").split(";")[0] } });
    const [, page, result] = /^(.*)#google=(.*)$/.exec(back.headers.get("Location"));
    return { page, result, scope: to.searchParams.get("scope") };
  }
  const open = (s, ticket, secret = "my secret") => s.post("/api/admin/login", { ticket, secret }, { headers: SITE });

  test("gets in when the address of the Google account is on the list", async () => {
    const s = start({ env: GMAIL }), { page, result, scope } = await google(s, { email: "the.boss@gmail.com" });
    assert.deepEqual([page, scope], ["/admin/", "openid email"]);
    const res = await open(s, result), seen = await as(s, cookieOf(res)).see();
    assert.deepEqual([res.status, seen.email, seen.super], [204, "the.boss@gmail.com", true]);
    assert.match(s.mails.at(-1).subject, /New admin sign-in/);
    const { entries: [last] } = await (await s.call("/api/admin/log", { headers: { Cookie: cookieOf(res) } })).json();
    assert.deepEqual([last.who, last.what, last.was], ["the.boss@gmail.com", "in", "google"]);
  });

  test("anyone else doesn't", async () => {
    const s = start({ env: GMAIL });
    for (const person of [{ email: "you@gmail.com" }, { email: "the.boss@gmail.com", email_verified: false }, {}, { email: 7 }]) {
      assert.equal((await google(s, person)).result, "none", JSON.stringify(person));
    }
    assert.equal(s.count("tickets"), 0);
  });

  test("an address that Google doesn't run itself only counts when its company uses Google", async () => {
    const s = start({ env: GMAIL });
    assert.equal((await google(s, { email: "second@example.com" })).result, "none");
    assert.equal((await open(s, (await google(s, { email: "second@example.com", hd: "example.com" })).result)).status, 204);
    assert.equal((await google(s, { email: "second@example.com", hd: "other.com" })).result, "none");
  });

  test("an admin who was added gets in as an admin, and not any more once removed", async () => {
    const s = start({ env: GMAIL }), boss = as(s, cookieOf(await open(s, (await google(s, { email: "the.boss@gmail.com" })).result)));
    await boss.add("helper@gmail.com");
    const ticket = (await google(s, { email: "helper@gmail.com" })).result, res = await open(s, ticket);
    assert.equal((await as(s, cookieOf(res)).see()).super, false);
    const second = (await google(s, { email: "helper@gmail.com" })).result;
    await boss.remove(1);
    assert.equal((await look(s, cookieOf(res))).status, 401);
    assert.equal((await open(s, second)).status, 401);
  });

  test("Gmail ignores dots, so they don't matter here either", async () => {
    const s = start({ env: GMAIL });
    assert.equal((await as(s, cookieOf(await open(s, (await google(s, { email: "theboss@gmail.com" })).result))).see()).email, "the.boss@gmail.com");
    await ask(s, "theboss@gmail.com");
    assert.deepEqual(s.mails.at(-1).to, ["the.boss@gmail.com"]);
    assert.equal((await enter(s, "TheBoss@gmail.com", s.lastCode())).status, 204);
    const boss = as(s, await (async () => { s.wait(2 * MINUTE); return admin(s, "the.boss@gmail.com"); })());
    assert.equal((await boss.add("t.heboss@gmail.com")).status, 409);
    assert.equal((await boss.add("sec.ond@example.com")).status, 200);
  });

  test("a ticket works once, with its own secret, and only for admins", async () => {
    const s = start({ env: GMAIL }), me = { email: "the.boss@gmail.com" };
    assert.equal((await open(s, (await google(s, me)).result, "another secret")).status, 401);
    const { result } = await google(s, me);
    for (const path of ["/api/login", "/api/author/login"]) assert.equal((await s.post(path, { ticket: (await google(s, me)).result, secret: "my secret", new: true })).status, 401);
    assert.equal((await open(s, result)).status, 204);
    assert.equal((await open(s, result)).status, 401);
    const reader = /[\w-]{43}/.exec(await (await s.google("88")).text())[0];
    assert.equal((await open(s, reader)).status, 401);
  });

  test("Google isn't asked for the address of readers and authors", async () => {
    const s = start({ env: GMAIL });
    for (const to of ["app", "web-en", "author-en"]) assert.equal(new URL((await s.call(`/auth/google?challenge=${sha("x")}&to=${to}`)).headers.get("Location")).searchParams.get("scope"), "openid");
  });
});

describe("what an admin may do", () => {
  const rights = (s, cookie, id, list) => s.post("/api/admin/rights", { id, rights: list }, { headers: { Cookie: cookie, ...SITE } });
  const open = async (s, cookie, part) => (await s.call(`/api/admin/${part}`, { headers: { Cookie: cookie } })).status;
  async function team() {
    const s = start({ env: LIST }), boss = await admin(s);
    await as(s, boss).add(HELPER);
    return { s, boss, helper: await admin(s, HELPER) };
  }

  test("a new admin can only decide about authors", async () => {
    const { s, helper } = await team();
    assert.deepEqual((await as(s, helper).see()).rights, ["authors"]);
    assert.deepEqual([await open(s, helper, "authors"), await open(s, helper, "analytics"), await open(s, helper, "log"), await open(s, helper, "team")], [200, 403, 403, 403]);
  });

  test("a super admin can do everything", async () => {
    const { s, boss } = await team();
    for (const part of ["authors", "analytics", "log", "team"]) assert.equal(await open(s, boss, part), 200, part);
    assert.ok((await as(s, boss).see()).rights.includes("analytics"));
  });

  test("a super admin gives an admin more, and takes it back, at once", async () => {
    const { s, boss, helper } = await team();
    assert.equal((await rights(s, boss, 1, ["authors", "analytics"])).status, 204);
    assert.deepEqual([await open(s, helper, "analytics"), await open(s, helper, "log")], [200, 403]);
    assert.equal((await rights(s, boss, 1, ["activity"])).status, 204);
    assert.deepEqual([await open(s, helper, "authors"), await open(s, helper, "analytics"), await open(s, helper, "log")], [403, 403, 200]);
    assert.equal((await s.post("/api/admin/decide", { id: 1, state: "yes" }, { headers: { Cookie: helper, ...SITE } })).status, 403);
  });

  test("nobody can be given the right to add admins, and admins can't change rights", async () => {
    const { s, boss, helper } = await team();
    for (const wrong of [["admins"], ["team"], ["super"], "authors", null, [1], ["authors", "nonsense"]]) assert.equal((await rights(s, boss, 1, wrong)).status, 400, JSON.stringify(wrong));
    await rights(s, boss, 1, ["authors", "analytics", "surveys", "schedule", "settings", "activity"]);
    assert.equal((await rights(s, helper, 1, ["authors"])).status, 403);
    assert.equal((await as(s, helper).add("friend@example.com")).status, 403);
    assert.equal(await open(s, helper, "team"), 403);
    assert.equal((await rights(s, boss, 99, ["authors"])).status, 409);
  });

  test("nothing is written down when nothing changes", async () => {
    const { s, boss } = await team(), before = s.count("activity");
    assert.equal((await rights(s, boss, 1, ["authors"])).status, 204);
    assert.equal(s.count("activity"), before);
  });

  test("the change is in the activity", async () => {
    const { s, boss } = await team();
    await rights(s, boss, 1, ["analytics", "authors"]);
    const { entries: [last] } = await (await s.call("/api/admin/log", { headers: { Cookie: boss } })).json();
    assert.deepEqual([last.who, last.what, last.about, last.was, last.note], [BOSS, "rights", HELPER, "authors", "authors, analytics"]);
  });
});

describe("finding something in the activity", () => {
  test("by action and by day", async () => {
    const s = start({ env: LIST }), boss = await admin(s);
    await as(s, boss).add(HELPER);
    s.wait(2 * DAY);
    const later = await admin(s), find = async (query) => (await (await s.call(`/api/admin/log?${query}`, { headers: { Cookie: later } })).json()).entries.map(({ what }) => what);
    assert.deepEqual(await find("what=add"), ["add"]);
    assert.deepEqual(await find("what=add,in"), ["in", "add", "in"]);
    assert.deepEqual(await find("from=2027-01-12"), ["in"]);
    assert.deepEqual(await find("to=2027-01-10"), ["add", "in"]);
    assert.deepEqual(await find("from=2027-01-11&to=2027-01-11"), []);
    assert.deepEqual(await find(`what=in&who=${BOSS}`), ["in", "in"]);
    assert.deepEqual(await find("from=yesterday"), ["in", "add", "in"]);
  });
});

describe("the analytics", () => {
  const see = async (s, cookie) => (await s.call("/api/admin/analytics", { headers: { Cookie: cookie } })).json();

  test("have the downloads, the ratings, the accounts and how full everything is", async () => {
    const s = start({ env: LIST }), boss = await admin(s);
    s.sqlite.exec("INSERT INTO downloads VALUES ('a', '0.16.0', 'arm64', 'phone', 'app', '2027-01-09', 'NG'), ('b', '0.16.0', 'arm64', 'phone', 'app', '2027-01-09', 'NG'), ('c', '0.15.0', 'arm32', 'tablet', 'website', '2027-01-01', NULL)");
    s.sqlite.exec("INSERT INTO ratings VALUES ('a', 'DECK', 5, '0.16.0', '2027-01-09'), ('b', 'DECK', 4, '0.16.0', '2027-01-09')");
    await s.save(await s.email("me@example.com"), 0);
    const seen = await see(s, boss);
    assert.deepEqual(seen.downloads.map(({ version, country, day, n }) => [version, country, day, n]).sort(), [["0.15.0", null, "2027-01-01", 1], ["0.16.0", "NG", "2027-01-09", 2]]);
    assert.deepEqual(seen.ratings.find(({ layout }) => layout === "DECK"), { layout: "DECK", name: "Deck", n: 2, average: 4.5 });
    assert.deepEqual([seen.accounts.all, seen.accounts.syncing, seen.accounts.active], [1, 1, 1]);
    assert.deepEqual(seen.accounts.days, [{ day: "2027-01-10", n: 1 }]);
    assert.equal(seen.use.bytes, 100);
    assert.equal(seen.use.emailsToday, s.mails.length);
    assert.ok(seen.use.room > 0 && seen.use.emailsADay > 0);
  });

  test("count the authors by where they are, and work with nothing in them", async () => {
    const s = start({ env: LIST }), boss = await admin(s), empty = await see(s, boss);
    assert.deepEqual([empty.downloads, empty.accounts.all, empty.accounts.days, empty.authors, empty.best], [[], 0, [], { states: {}, languages: [] }, null]);
    s.sqlite.exec("INSERT INTO authors (door, created, seen, lang, state) VALUES ('a', 1, 1, 'en', 'new'), ('b', 1, 1, 'ja', 'yes'), ('c', 1, 1, 'ja', 'asked')");
    assert.deepEqual((await see(s, boss)).authors, { states: { new: 1, yes: 1, asked: 1 }, languages: [{ lang: "ja", n: 2 }] });
  });

  test("say nothing about a single person", async () => {
    const s = start({ env: LIST }), boss = await admin(s);
    await s.email("me@example.com");
    const text = JSON.stringify(await see(s, boss));
    for (const secret of ["example.com", "door", "mark", "1.1.1.1"]) assert.ok(!text.includes(secret), secret);
  });
});
