import test, { describe } from "node:test";
import assert from "node:assert/strict";
import { DAY, library, MINUTE, start } from "./server.js";
import { TERMS } from "../terms.js";

const BOSS = "boss@example.com", SITE = { Origin: "https://runiyomi.rubiks.website" }, ME = "me@example.com";
const json = async (res) => ({ status: res.status, ...(res.status === 204 ? {} : await res.json()) });
const go = () => start({ env: { ADMIN_EMAILS: BOSS } });
const mailsTo = (s, email) => s.mails.filter((mail) => mail.to.includes(email) && !/\d{6}/.test(mail.subject));

/** Signing in with a fresh code, from a place that hasn't used up its tries. */
let places = 0;
async function enter(s, more = {}, api = "/api", email = ME) {
  s.wait(2 * MINUTE);
  const ip = `10.0.${places >> 8}.${places++ & 255}`;
  assert.equal((await s.post(`${api}/code`, { email, new: more.new }, { ip })).status, 204);
  const code = s.lastCode(), login = (body) => s.post(`${api}/login`, { email, code, ...more, ...body }, { ip });
  return { login, res: await login() };
}

describe("a reader who deletes their account", () => {
  const ready = async () => {
    const s = go(), token = await s.email(ME), other = await s.email(ME, { ip: "2.2.2.2" }).catch(() => null);
    await s.post("/api/agree", { terms: TERMS }, { token });
    await s.save(token, 0, library(100, 5));
    return { s, token, other, leave: (body, more) => s.call("/api/account", { token, method: "DELETE", body, ...more }) };
  };

  test("is signed out everywhere, and everything stays for thirty days", async () => {
    const { s, token, leave } = await ready(), second = (await (await enter(s)).res.json()).token, now = Date.now();
    assert.deepEqual(await json(await leave()), { status: 200, until: now + 30 * DAY });
    for (const one of [token, second]) assert.equal((await s.call("/api/library", { token: one })).status, 401);
    s.wait(29 * DAY);
    await s.clean();
    assert.deepEqual(["accounts", "saves", "agreed", "leaving"].map(s.count), [1, 1, 1, 1]);
  });

  test("but not if someone signs in at that very moment, as they would lose everything later", async () => {
    for (const api of ["/api", "/api/author"]) {
      const s = go(), { token } = await (await enter(s, { new: true }, api)).res.json();
      if (api === "/api") await s.post("/api/agree", { terms: TERMS }, { token }); else s.sqlite.exec("UPDATE authors SET state = 'yes'");
      s.wait(2 * MINUTE);
      await s.post(`${api}/code`, { email: ME }, { ip: "3.3.3.3" });
      s.before(() => s.call(api === "/api" ? "/api/account" : api, { method: "DELETE", token }));
      const now = (await (await s.post(`${api}/login`, { email: ME, code: s.lastCode(), back: false }, { ip: "3.3.3.3" })).json()).token;
      assert.equal((await s.call(api === "/api" ? "/api/account" : api, { token: now })).status, 200, api);
      assert.equal(s.count("leaving"), 0, api);
    }
  });

  test("is asked before it comes back, with the same code, and then has everything again", async () => {
    const { s, leave } = await ready();
    await leave();
    s.wait(10 * DAY);
    const { res, login } = await enter(s, { back: false });
    assert.equal(res.status, 410);
    assert.ok(Math.abs(Number(res.headers.get("Retry-After")) - 20 * 86400) < 300);
    assert.equal((await json(res)).error, "leaving");
    assert.equal(s.count("leaving"), 1, "nothing happens before they said yes");
    const back = await json(await login({ back: true }));
    assert.deepEqual([back.status, back.back, back.made, back.agreed], [200, true, false, true]);
    assert.equal(new Uint8Array(await (await s.call("/api/library", { token: back.token })).arrayBuffer())[5], 5);
    s.wait(60 * DAY);
    await s.clean();
    assert.deepEqual(["accounts", "saves", "leaving"].map(s.count), [1, 1, 0]);
  });

  test("is asked the same when creating an account with that address, and with Google", async () => {
    const { s, leave } = await ready();
    await leave();
    assert.equal((await enter(s, { new: true, back: false })).res.status, 410);
    const token = await s.person("7", { ip: "7.7.7.7" });
    await s.save(token, 0, library(50));
    await s.call("/api/account", { token, method: "DELETE" });
    const ticket = /[\w-]{43}/.exec(await (await s.google("7", { ip: "7.7.7.8" })).text())[0], sign = (back) => s.post("/api/login", { ticket, secret: "my secret", back }, { ip: "7.7.7.8" });
    assert.equal((await sign(false)).status, 410);
    assert.equal((await sign(true)).status, 200);
  });

  test("gets it back just by signing in with an app that can't ask", async () => {
    const { s, leave } = await ready();
    await leave();
    const back = await json((await enter(s)).res);
    assert.equal(back.status, 200);
    assert.equal(s.count("leaving"), 0);
    assert.equal((await s.call("/api/library", { token: back.token })).status, 200);
  });

  test("has nothing left after thirty days, and can start again", async () => {
    const { s, leave } = await ready(), other = await s.person("2", { ip: "3.3.3.3" });
    await s.save(other, 0);
    await leave();
    s.wait(30 * DAY + MINUTE);
    await s.clean();
    for (const table of ["accounts", "saves", "sessions"]) assert.equal(s.count(table), 1, table);
    assert.deepEqual([s.count("leaving"), s.count("agreed")], [0, 0]);
    assert.equal(s.sqlite.prepare("SELECT bytes FROM room").get().bytes, 100);
    assert.equal((await enter(s, { back: false })).res.status, 404);
  });

  test("gets an email, so that someone else can't do it in secret", async () => {
    const { s, leave } = await ready();
    await leave({ email: " Me@Example.com", lang: "de", device: "Runiyomi (Pixel 7, Android 14)" }, { cf: { city: "Lagos", country: "NG", timezone: "Africa/Lagos" } });
    const [mail] = mailsTo(s, ME).slice(-1), until = new Date(Date.now() + 30 * DAY);
    assert.ok(mail.subject.includes(new Intl.DateTimeFormat("de", { dateStyle: "long" }).format(until)), mail.subject);
    for (const part of ["Pixel 7", "Lagos", "https://runiyomi.rubiks.website/de/account/"]) assert.ok(mail.html.includes(part) && mail.text.includes(part), part);
  });

  test("can't have an email sent to someone else, and a wrong address keeps nobody from deleting", async () => {
    for (const email of ["you@example.com", "no address", 7, null]) {
      const { s, leave } = await ready(), before = s.mails.length;
      assert.equal((await leave({ email })).status, 200);
      assert.equal(s.mails.length, before);
      assert.equal(s.count("leaving"), 1);
    }
  });

  test("who has nothing in it yet is gone at once", async () => {
    const s = go(), token = await s.email(ME);
    assert.equal((await s.call("/api/account", { token, method: "DELETE" })).status, 204);
    assert.deepEqual(["accounts", "sessions", "codes", "leaving"].map(s.count), [0, 0, 0, 0]);
  });
});

describe("an author who deletes their account", () => {
  const png = () => {
    const data = new Uint8Array(200).fill(1), view = new DataView(data.buffer);
    data.set([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52]);
    view.setUint32(16, 800); view.setUint32(20, 1200);
    return data;
  };
  async function ready(state = "yes") {
    const s = go(), { token } = await (await enter(s, { new: true }, "/api/author")).res.json();
    s.sqlite.exec("INSERT INTO settings VALUES ('uploads', 'true')");
    s.sqlite.prepare("UPDATE authors SET state = 'yes', pen = 'Ada', link = 'https://example.com', about = 'A story', email = ?, asked = 1, decided = ?").run(ME, Date.now());
    const call = async (method, path, body) => json(await s.call(`/api/author${path}`, { method, body, token }));
    const { id: series } = await call("POST", "/series", { title: "The Lighthouse", about: "A keeper, a storm and a light.", lang: "en", genres: ["drama"], status: "ongoing", direction: "rtl", adult: false, ai: false });
    await call("PUT", `/cover?series=${series}`, png());
    for (const number of [1, 2]) {
      const { id } = await call("POST", "/chapter", { series, number, name: "", sizes: [200] });
      await call("PUT", `/page?chapter=${id}&n=1`, png());
      await call("POST", "/done", { id });
    }
    s.sqlite.exec("UPDATE chapters SET state = 'open', opened = 1 WHERE number = 1");
    s.sqlite.prepare("UPDATE authors SET state = ?").run(state);
    s.sqlite.prepare("INSERT INTO agreed SELECT door, ?, 1 FROM authors").run(TERMS);
    // An admin is only signed in for twelve hours.
    const boss = async (path) => {
      s.wait(2 * MINUTE);
      await s.post("/api/admin/code", { email: BOSS }, { headers: SITE, ip: "9.9.9.9" });
      const res = await s.post("/api/admin/login", { email: BOSS, code: s.lastCode() }, { headers: SITE, ip: "9.9.9.9" });
      return json(await s.call(`/api/admin/${path}`, { headers: { Cookie: res.headers.get("Set-Cookie").split(";")[0], ...SITE } }));
    };
    return { s, token, leave: (body) => s.call("/api/author", { method: "DELETE", token, body }), shelf: async () => (await json(await s.call("/api/originals"))).series, boss };
  }

  test("takes their manga from readers at once, but nothing is lost", async () => {
    const { s, leave, shelf, boss } = await ready(), files = s.env.PAGES.files.size;
    assert.deepEqual([(await shelf()).length, (await boss("works")).waiting.length, files], [1, 1, 3]);
    const now = Date.now();
    assert.deepEqual(await json(await leave()), { status: 200, until: now + 30 * DAY });
    assert.deepEqual(await shelf(), []);
    assert.equal((await s.call("/api/originals/series?id=1")).status, 404);
    assert.equal((await s.call("/api/originals/page?chapter=1&n=1")).status, 404);
    const works = await boss("works");
    assert.deepEqual([works.waiting.length, works.series[0].author], [0, "leaving"]);
    assert.equal((await boss("authors")).authors[0].leaving, now + 30 * DAY);
    s.wait(25 * DAY);
    await s.clean();
    assert.equal(s.env.PAGES.files.size, files);

    const { res, login } = await enter(s, { back: false }, "/api/author");
    assert.equal(res.status, 410);
    const { token, back } = await json(await login({ back: true }));
    assert.equal(back, true);
    assert.equal((await shelf()).length, 1);
    assert.deepEqual([(await json(await s.call("/api/author", { token }))).state, (await boss("works")).waiting.length, (await boss("authors")).authors[0].leaving], ["yes", 1, null]);
  });

  test("has nothing left after thirty days, not even the pages", async () => {
    const { s, leave } = await ready();
    await leave();
    s.wait(30 * DAY + MINUTE);
    await s.clean();
    assert.deepEqual([...["authors", "series", "chapters", "leaving"].map(s.count), s.env.PAGES.files.size], [0, 0, 0, 0, 0]);
    assert.equal(s.count("agreed"), 0);
  });

  test("who was shut out is still recognised after that, without anything about them", async () => {
    const { s, leave } = await ready("out");
    await leave();
    assert.equal((await enter(s, { back: false }, "/api/author")).res.status, 410);
    s.wait(31 * DAY);
    await s.clean();
    assert.ok(!JSON.stringify(s.sqlite.prepare("SELECT * FROM authors").all()).includes("example.com"));
    const { token } = await json((await enter(s, { back: false }, "/api/author")).res);
    assert.equal((await json(await s.call("/api/author", { token }))).state, "out");
  });

  test("gets an email without having to say where to", async () => {
    const { s, leave } = await ready();
    await leave();
    const mail = mailsTo(s, ME).at(-1);
    assert.ok(mail.html.includes("/authors/") && /deleted on/.test(mail.subject), mail.subject);
  });

  test("doesn't wait for an admin meanwhile, and takes nobody's place", async () => {
    const { s, leave, boss } = await ready("asked");
    await leave();
    assert.deepEqual((await boss("authors")).authors, []);
  });

  test("who never asked to publish is gone at once", async () => {
    const s = go(), { token } = await (await enter(s, { new: true }, "/api/author")).res.json();
    assert.equal((await s.call("/api/author", { method: "DELETE", token })).status, 204);
    assert.deepEqual(["authors", "author_sessions", "leaving"].map(s.count), [0, 0, 0]);
  });
});
