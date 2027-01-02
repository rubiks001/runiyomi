import test, { describe } from "node:test";
import assert from "node:assert/strict";
import { DAY, HOUR, library, MINUTE, sha, start } from "./server.js";
import { TERMS } from "../terms.js";

const BOSS = "boss@example.com", SITE = { Origin: "https://runiyomi.rubiks.website" }, ME = "me@example.com";
const WORK = { pen: "Ada Ink", link: "https://example.com/ada", about: "A story about a lighthouse keeper and the sea.", mine: true, terms: TERMS };
const go = (env = {}) => start({ env: { ADMIN_EMAILS: BOSS, ...env } });
const json = async (res) => ({ status: res.status, ...(res.status === 204 ? {} : await res.json()) });

async function author(s, email = ME, more = {}) {
  await s.post("/api/author/code", { email, new: true, lang: more.lang }, more);
  return (await json(await s.post("/api/author/login", { email, code: s.lastCode(), new: true, lang: more.lang }, more))).token;
}
async function googleAuthor(s, id) {
  const out = await s.call(`/auth/google?challenge=${sha("my secret")}&to=author-en`), state = new URL(out.headers.get("Location")).searchParams.get("state");
  const back = await s.call(`/auth/callback?state=${state}&code=${id}`, { headers: { Cookie: out.headers.get("Set-Cookie").split(";")[0] } });
  const [, page, ticket] = /^(.*)#google=(.*)$/.exec(back.headers.get("Location"));
  return { page, ticket };
}
async function admin(s) {
  await s.post("/api/admin/code", { email: BOSS }, { headers: SITE, ip: "9.9.9.9" });
  const res = await s.post("/api/admin/login", { email: BOSS, code: s.lastCode() }, { headers: SITE, ip: "9.9.9.9" });
  const headers = { Cookie: res.headers.get("Set-Cookie").split(";")[0], ...SITE };
  return { list: async () => (await (await s.call("/api/admin/authors", { headers })).json()).authors, decide: async (id, state, note) => json(await s.post("/api/admin/decide", { id, state, note }, { headers })) };
}
const ask = async (s, token, more = {}) => json(await s.call("/api/author/request", { method: "PUT", token, body: { ...WORK, email: ME, ...more } }));
const mine = async (s, token) => json(await s.call("/api/author", { token }));
const mailsTo = (s, email) => s.mails.filter((mail) => mail.to.includes(email));

describe("signing in as an author", () => {
  test("by email, once an account was asked for", async () => {
    const s = go();
    await s.post("/api/author/code", { email: ME });
    assert.deepEqual(await json(await s.post("/api/author/login", { email: ME, code: s.lastCode() })), { status: 404, error: "none" });
    const { status, token, made } = await json(await s.post("/api/author/login", { email: ME, code: s.lastCode(), new: true }));
    assert.deepEqual([status, made], [200, true]);
    assert.equal((await mine(s, token)).state, "new");
  });

  test("with Google, which leads back to the author page", async () => {
    const s = go(), { page, ticket } = await googleAuthor(s, "77");
    assert.equal(page, "/authors/");
    const { token } = await json(await s.post("/api/author/login", { ticket, secret: "my secret", new: true }));
    assert.equal((await mine(s, token)).state, "new");
  });

  test("has nothing to do with a reader's account, even with the same address", async () => {
    const s = go(), reader = await s.email(ME);
    await s.save(reader, 0, library(50));
    s.wait(2 * MINUTE);
    const token = await author(s);
    assert.equal((await s.call("/api/account", { token })).status, 401);
    assert.equal((await s.call("/api/author", { token: reader })).status, 401);
    assert.equal((await s.call("/api/author", { method: "DELETE", token })).status, 204);
    assert.equal((await json(await s.call("/api/account", { token: reader }))).saved.size, 50);
  });

  test("a reader's code and ticket don't open the author page", async () => {
    const s = go();
    await s.post("/api/code", { email: ME, new: true });
    assert.equal((await s.post("/api/author/login", { email: ME, code: s.lastCode(), new: true })).status, 401);
    const ticket = /[\w-]{43}/.exec(await (await s.google("77")).text())[0];
    assert.equal((await s.post("/api/author/login", { ticket, secret: "my secret", new: true })).status, 401);
    assert.equal((await s.post("/api/login", { ticket: (await googleAuthor(s, "77")).ticket, secret: "my secret", new: true })).status, 401);
  });

  test("ends after twelve hours, or by signing out", async () => {
    const s = go(), first = await author(s);
    s.wait(12 * HOUR + MINUTE);
    assert.equal((await mine(s, first)).status, 401);
    const second = await author(s);
    assert.equal((await s.post("/api/author/logout", {}, { token: second })).status, 204);
    assert.equal((await mine(s, second)).status, 401);
  });

  test("the emails say that it's about the author account", async () => {
    const s = go();
    await author(s, ME, { lang: "de" });
    assert.ok(mailsTo(s, ME).every((mail) => /Autor/.test(mail.html)));
    assert.equal(mailsTo(s, ME).length, 2);
  });
});

describe("asking to publish", () => {
  test("waits for an admin, who gets an email", async () => {
    const s = go(), token = await author(s);
    assert.equal((await ask(s, token)).status, 204);
    const now = await mine(s, token);
    assert.deepEqual([now.state, now.pen, now.link, now.about], ["asked", WORK.pen, WORK.link, WORK.about]);
    assert.ok(Math.abs(now.asked - Date.now()) < 60_000, "says when it was");
    assert.equal(mailsTo(s, BOSS).length, 1);
    assert.ok(mailsTo(s, BOSS)[0].text.includes("Ada Ink"));
    const [one] = await (await admin(s)).list();
    assert.deepEqual([one.pen, one.link, one.about, one.state, one.email], [WORK.pen, WORK.link, WORK.about, "asked", ME]);
  });

  test("needs a name, a link, a few words and the promise that it's their own work", async () => {
    const s = go(), token = await author(s);
    for (const wrong of [{ pen: " " }, { pen: "x".repeat(41) }, { link: "javascript:alert(1)" }, { link: "http://example.com" }, { link: "no" }, { about: "short" }, { about: "x".repeat(1201) }, { mine: false }, { pen: 5 }]) {
      assert.equal((await ask(s, token, wrong)).status, 400, JSON.stringify(wrong));
    }
    assert.equal((await mine(s, token)).state, "new");
  });

  test("works with names and texts that aren't Latin", async () => {
    const s = go(), token = await author(s);
    assert.equal((await ask(s, token, { pen: "墨田ルイ", about: "灯台守と海の物語です。".repeat(109) })).status, 204);
  });

  test("somebody from Google confirms an email address first", async () => {
    const s = go(), { ticket } = await googleAuthor(s, "77"), { token } = await json(await s.post("/api/author/login", { ticket, secret: "my secret", new: true }));
    assert.deepEqual(await ask(s, token, { email: undefined }), { status: 400, error: "email" });
    assert.deepEqual(await ask(s, token), { status: 401, error: "code" });
    assert.equal((await json(await s.post("/api/author/confirm", { email: ME }, { token }))).status, 204);
    assert.deepEqual(await ask(s, token, { email: ME, code: s.lastCode() === "000000" ? "000001" : "000000" }), { status: 401, error: "code" });
    assert.deepEqual(await ask(s, token, { email: "other@example.com", code: s.lastCode() }), { status: 401, error: "code" });
    assert.equal((await ask(s, token, { email: ME, code: s.lastCode() })).status, 204);
    assert.equal((await mine(s, token)).email, ME);
  });

  test("the code counts at once, and not only together with the request", async () => {
    const s = go(), { ticket } = await googleAuthor(s, "78"), { token } = await json(await s.post("/api/author/login", { ticket, secret: "my secret", new: true }));
    const enter = async (sent) => { const { status, error } = await json(await s.call("/api/author/confirm", { method: "PUT", token, body: sent })); return error ? { status, error } : { status }; };
    await s.post("/api/author/confirm", { email: ME }, { token });
    const code = s.lastCode();
    assert.deepEqual(await enter({ email: ME, code: code === "000000" ? "000001" : "000000" }), { status: 401, error: "code" });
    assert.deepEqual(await enter({ email: "other@example.com", code }), { status: 401, error: "code" });
    assert.equal((await mine(s, token)).email, null);
    assert.deepEqual(await enter({ email: ME, code }), { status: 204 });
    assert.equal((await mine(s, token)).email, ME);
    assert.equal((await mine(s, token)).state, "new");
    // Only once, and from then on the request needs no code
    assert.deepEqual(await enter({ email: ME, code }), { status: 401, error: "code" });
    assert.equal((await ask(s, token, { email: ME })).status, 204);
  });

  test("only who is signed in can confirm an address", async () => {
    assert.equal((await go().call("/api/author/confirm", { method: "PUT", body: { email: ME, code: "123456" } })).status, 401);
  });

  test("a link without https:// gets it", async () => {
    const s = go(), token = await author(s);
    assert.equal((await ask(s, token, { link: "example.com/me" })).status, 204);
    assert.equal((await mine(s, token)).link, "https://example.com/me");
  });

  test("once is enough while it waits, and when it was accepted", async () => {
    const s = go(), token = await author(s), boss = await admin(s);
    await ask(s, token);
    assert.deepEqual(await ask(s, token), { status: 409, error: "changed" });
    await boss.decide(1, "yes");
    assert.equal((await ask(s, token)).status, 409);
    assert.equal((await mine(s, token)).state, "yes");
  });

  test("stops when fifty are waiting", async () => {
    const s = go(), token = await author(s);
    const add = s.sqlite.prepare("INSERT INTO authors (door, created, seen, state, asked, lang) VALUES (?, 0, 0, 'asked', 0, 'en')");
    for (let i = 0; i < 50; i++) add.run(`door ${i}`);
    assert.deepEqual(await ask(s, token), { status: 429, error: "waiting" });
  });

  test("still works when the email to the admin can't be sent", async () => {
    const s = go(), token = await author(s);
    s.mailWorks = false;
    assert.equal((await ask(s, token)).status, 204);
    assert.equal((await mine(s, token)).state, "asked");
  });
});

describe("the admin's decision", () => {
  const ready = async (lang) => {
    const s = go(), token = await author(s, ME, { lang });
    await ask(s, token);
    return { s, token, boss: await admin(s) };
  };

  test("only an admin can make it", async () => {
    const { s, token } = await ready();
    for (const more of [{}, { token }, { headers: SITE }, { token, headers: SITE }]) assert.ok([401, 403].includes((await s.post("/api/admin/decide", { id: 1, state: "yes" }, more)).status));
    assert.equal((await mine(s, token)).state, "asked");
  });

  for (const [state, note] of [["yes", ""], ["more", "Which pages are yours?"], ["no", "This is someone else’s work."]]) {
    test(`${state}: the author sees it, and gets an email in their language`, async () => {
      const { s, token, boss } = await ready("fr");
      assert.equal((await boss.decide(1, state, note)).status, 204);
      const now = await mine(s, token), mail = mailsTo(s, ME).at(-1);
      assert.deepEqual([now.state, now.note ?? ""], [state, note]);
      assert.match(mail.html, /lang="fr"/);
      if (note) assert.ok(mail.text.includes(note));
    });
  }

  test("a question or a no needs a reason, and nothing else is a decision", async () => {
    const { boss } = await ready();
    for (const [state, note] of [["more", ""], ["no", " "], ["out", ""], ["asked", "x"], ["new", "x"], ["__proto__", "x"], [undefined, "x"], ["no", "x".repeat(1001)]]) assert.equal((await boss.decide(1, state, note)).status, 400, state);
    assert.equal((await boss.decide(2, "yes")).status, 409);
  });

  test("a note can't put its own code in the email", async () => {
    const { s, boss } = await ready();
    await boss.decide(1, "no", "<img src=x> & \"more\"");
    assert.ok(!mailsTo(s, ME).at(-1).html.includes("<img src=x>"));
  });

  test("after a question the author answers, and it waits again", async () => {
    const { s, token, boss } = await ready();
    await boss.decide(1, "more", "Which pages are yours?");
    assert.equal((await ask(s, token, { about: "All of the pages are mine, I drew them in 2026." })).status, 204);
    assert.equal((await boss.list())[0].state, "asked");
  });

  test("after a no they can ask again in thirty days", async () => {
    const { s, token, boss } = await ready();
    await boss.decide(1, "no", "Not your work.");
    assert.deepEqual(await ask(s, token), { status: 429, error: "later" });
    s.wait(31 * DAY);
    assert.equal((await ask(s, await author(s))).status, 204);
  });

  test("an accepted author can be shut out, for good, also after deleting the account", async () => {
    const { s, token, boss } = await ready();
    await boss.decide(1, "yes");
    assert.equal((await boss.decide(1, "out", "Copied pages.")).status, 204);
    assert.equal((await ask(s, token)).status, 409);
    assert.equal((await s.call("/api/author", { method: "DELETE", token })).status, 200);
    s.wait(31 * DAY);
    await s.clean();
    const again = await author(s);
    assert.equal((await mine(s, again)).state, "out");
    assert.equal((await ask(s, again)).status, 409);
  });
});

describe("what is kept of an author", () => {
  test("everything is gone thirty days after deleting, and a reader never gets to see an address", async () => {
    const s = go(), token = await author(s);
    await ask(s, token);
    assert.equal((await s.call("/api/author", { method: "DELETE", token })).status, 200);
    s.wait(31 * DAY);
    await s.clean();
    for (const table of ["authors", "author_sessions", "codes"]) assert.ok(!JSON.stringify(s.sqlite.prepare(`SELECT * FROM ${table}`).all()).includes("example.com"), table);
    assert.equal(s.count("authors"), 0);
    assert.equal(s.count("author_sessions"), 0);
  });

  test("an address isn't kept before they ask to publish", async () => {
    const s = go();
    await author(s);
    assert.ok(!JSON.stringify(s.sqlite.prepare("SELECT * FROM authors").all()).includes("example.com"));
  });
});

describe("while requests are paused", () => {
  const pause = (s, value) => s.sqlite.exec(`INSERT INTO settings VALUES ('paused', '${value}') ON CONFLICT DO UPDATE SET value = excluded.value`);
  test("nobody new can ask, and the page knows it beforehand", async () => {
    const s = go(), me = await author(s);
    assert.equal((await mine(s, me)).paused, false);
    pause(s, "true");
    assert.equal((await mine(s, me)).paused, true);
    assert.deepEqual(await ask(s, me), { status: 503, error: "paused" });
    pause(s, "false");
    assert.equal((await ask(s, me)).status, 204);
  });
  test("an author who was asked something can still answer, and everyone can sign in", async () => {
    const s = go(), me = await author(s), boss = await admin(s);
    await ask(s, me);
    await boss.decide(1, "more", "Which pages are yours?");
    pause(s, "true");
    assert.equal((await mine(s, me)).paused, false);
    assert.equal((await ask(s, me)).status, 204);
    assert.ok(await author(s, "other@example.com", { ip: "4.4.4.4" }));
  });
});
