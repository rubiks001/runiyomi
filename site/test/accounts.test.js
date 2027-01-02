// node --test site/test/*.test.js
import test, { describe } from "node:test";
import assert from "node:assert/strict";
import { DAY, HOUR, library, MINUTE, sha, start } from "./server.js";
import { TERMS } from "../terms.js";

const saved = async (res) => ({ status: res.status, ...(await res.json()) });
const bytes = async (res) => new Uint8Array(await res.arrayBuffer());

describe("signing in by email", () => {
  test("the code from the email signs in", async () => {
    const s = start();
    const token = await s.email("me@example.com");
    assert.match(token, /^[\w-]{43}$/);
    assert.equal((await s.call("/api/account", { token })).status, 200);
  });

  test("the same address is the same account, however it is typed", async () => {
    const s = start(), first = await s.email("Me@Example.com ");
    await s.save(first, 0, library(50));
    s.wait(2 * MINUTE);
    assert.equal((await (await s.call("/api/account", { token: await s.email("me@example.com") })).json()).saved.size, 50);
    assert.equal(s.count("accounts"), 1);
  });

  test("the address itself is kept nowhere, and neither are the code and the token", async () => {
    const s = start(), token = await s.email("me@example.com");
    await s.post("/api/code", { email: "you@example.com" });
    const all = ["accounts", "sessions", "codes", "visits", "days"].map((table) => JSON.stringify(s.sqlite.prepare(`SELECT * FROM ${table}`).all())).join();
    for (const secret of ["example.com", sha("me@example.com"), s.lastCode(), token, "1.1.1.1"]) assert.ok(!all.includes(secret), secret);
  });

  test("the email is sent in the language that was asked for", async () => {
    const s = start();
    await s.post("/api/code", { email: "me@example.com", lang: "de" });
    await s.post("/api/code", { email: "you@example.com", lang: "nothing" });
    assert.match(s.mails[0].subject, /ist dein Code/);
    assert.match(s.mails[1].subject, /is your Runiyomi/);
    assert.equal(s.mails[0].key, "Bearer mail-key");
  });

  test("five wrong codes end it, even for the right one", async () => {
    const s = start();
    await s.post("/api/code", { email: "me@example.com" });
    const right = s.lastCode(), wrong = right === "111111" ? "222222" : "111111";
    for (let i = 0; i < 5; i++) assert.equal((await s.post("/api/login", { email: "me@example.com", code: wrong })).status, 401);
    assert.equal((await s.post("/api/login", { email: "me@example.com", code: right })).status, 401);
  });

  test("a code works once and for ten minutes", async () => {
    const s = start();
    await s.email("me@example.com");
    assert.equal((await s.post("/api/login", { email: "me@example.com", code: s.lastCode() })).status, 401);
    s.wait(2 * MINUTE);
    await s.post("/api/code", { email: "me@example.com" });
    s.wait(11 * MINUTE);
    assert.equal((await s.post("/api/login", { email: "me@example.com", code: s.lastCode() })).status, 401);
  });

  test("things that aren't an email address are refused", async () => {
    const s = start();
    for (const email of ["", "me", "me@here", "a b@c.de", "a@b.c\nBcc: x@y.z", `${"a".repeat(260)}@b.de`, 5, null, ["a@b.de"], "a@b.de,c@d.ef"]) {
      assert.equal((await s.post("/api/code", { email })).status, 400, String(email));
    }
    for (const body of ["", "no json", "[]", "null"]) assert.equal((await s.post("/api/code", body)).status, 400, body);
    assert.equal(s.mails.length, 0);
  });

  test("an email that can't be sent is said so", async () => {
    const s = start();
    s.mailWorks = false;
    assert.equal((await s.post("/api/code", { email: "me@example.com" })).status, 502);
  });
});

describe("signing in and creating an account are two things", () => {
  const mail = (s) => s.mails.at(-1);

  test("signing in makes no account where there is none, and says so only to whoever has the code", async () => {
    const s = start();
    assert.equal((await s.post("/api/code", { email: "me@example.com" })).status, 204);
    const code = s.lastCode(), wrong = code === "111111" ? "222222" : "111111";
    assert.deepEqual([await (await s.post("/api/login", { email: "me@example.com", code: wrong })).json()], [{ error: "code" }]);
    const res = await s.post("/api/login", { email: "me@example.com", code });
    assert.equal(res.status, 404);
    assert.deepEqual(await res.json(), { error: "none" });
    assert.equal(s.count("accounts") + s.count("sessions"), 0);
  });

  test("the same code then creates it, once", async () => {
    const s = start();
    await s.post("/api/code", { email: "me@example.com" });
    const code = s.lastCode();
    await s.post("/api/login", { email: "me@example.com", code });
    const res = await s.post("/api/login", { email: "me@example.com", code, new: true });
    assert.equal(res.status, 200);
    assert.equal((await res.json()).made, true);
    assert.equal((await s.post("/api/login", { email: "me@example.com", code, new: true })).status, 401);
    assert.equal(s.count("accounts"), 1);
  });

  test("creating one that is there already signs in to it", async () => {
    const s = start();
    await s.email("me@example.com");
    s.wait(2 * MINUTE);
    await s.post("/api/code", { email: "me@example.com", new: true });
    const res = await s.post("/api/login", { email: "me@example.com", code: s.lastCode(), new: true });
    assert.equal((await res.json()).made, false);
    assert.equal(s.count("accounts"), 1);
  });

  test("Google works the same way, and the ticket lasts until it was used", async () => {
    const s = start(), ticket = /runiyomi:\/\/account\/([\w-]{43})/.exec(await (await s.google("123")).text())[1];
    assert.equal((await s.post("/api/login", { ticket, secret: "my secret" })).status, 404);
    assert.equal(s.count("accounts"), 0);
    assert.equal((await s.post("/api/login", { ticket, secret: "my secret", new: true })).status, 200);
    assert.equal((await s.post("/api/login", { ticket, secret: "my secret", new: true })).status, 401);
  });

  test("the answer to asking for a code never tells whether there is an account, the email does", async () => {
    const s = start(), subjects = [];
    await s.email("has@example.com");
    s.wait(2 * MINUTE);
    for (const [email, isNew] of [["has@example.com", false], ["a@example.com", true], ["b@example.com", false]]) {
      const res = await s.post("/api/code", { email, new: isNew });
      assert.deepEqual([res.status, await res.text()], [204, ""]);
      subjects.push(mail(s).subject.replace(/\d{6}/, "#") + mail(s).text.replace(/\d{6}/g, "#"));
    }
    s.wait(2 * MINUTE);
    await s.post("/api/code", { email: "has@example.com", new: true });
    subjects.push(mail(s).subject.replace(/\d{6}/, "#") + mail(s).text.replace(/\d{6}/g, "#"));
    assert.equal(new Set(subjects).size, 4);
  });
});

describe("the email after signing in", () => {
  const cf = { city: "Lagos", country: "NG", timezone: "Africa/Lagos" };
  const firefox = { "User-Agent": "Mozilla/5.0 (Macintosh; Intel Mac OS X 10.15; rv:150.0) Gecko/20100101 Firefox/150.0" };
  const signIn = async (s, { body, ...more }, email = "me@example.com") => {
    s.wait(2 * MINUTE);
    await s.post("/api/code", { email });
    return s.post("/api/login", { email, code: s.lastCode(), lang: "en", ...body }, more);
  };

  test("the first one welcomes, the next ones say when, where and on what", async () => {
    const s = start();
    await s.email("me@example.com");
    assert.match(s.mails.at(-1).subject, /welcome/i);
    await signIn(s, { cf, headers: firefox });
    const { subject, text, html, to } = s.mails.at(-1);
    assert.match(subject, /new sign-in/i);
    assert.deepEqual(to, ["me@example.com"]);
    for (const part of [text, html]) for (const said of ["Lagos, Nigeria", "Firefox (Mac)", "10 January 2027", "09:02"]) assert.ok(part.includes(said), said);
  });

  test("the app says which phone it is, and can't put anything else in the email", async () => {
    const s = start();
    await s.email("me@example.com");
    await signIn(s, { body: { device: "Runiyomi (Pixel 8, Android 16)" } });
    assert.ok(s.mails.at(-1).text.includes("Runiyomi (Pixel 8, Android 16)"));
    await signIn(s, { body: { device: `<a href="https://x.y">\r\nhi</a>${"z".repeat(500)}` }, cf: { city: "<b>x</b>", country: "??", timezone: "No/Where" } });
    assert.ok(!/<a href="https:\/\/x|<b>x|z{100}/.test(s.mails.at(-1).html));
  });

  test("no place, time zone or device is no problem", async () => {
    const s = start();
    await s.email("me@example.com");
    assert.equal((await signIn(s, {})).status, 200);
    assert.match(s.mails.at(-1).subject, /new sign-in/i);
  });

  test("where and on what is kept nowhere", async () => {
    const s = start();
    await s.email("me@example.com");
    await signIn(s, { cf, headers: firefox });
    const all = ["accounts", "sessions", "codes", "visits", "days"].map((table) => JSON.stringify(s.sqlite.prepare(`SELECT * FROM ${table}`).all())).join();
    for (const secret of ["Lagos", "Firefox", "example.com"]) assert.ok(!all.includes(secret), secret);
  });

  test("it is counted, and leaves the last emails of a day for codes", async () => {
    const s = start();
    await s.email("me@example.com");
    assert.equal(s.day().emails, 2);
    s.sqlite.exec("UPDATE days SET emails = 70");
    const before = s.mails.length;
    assert.equal((await signIn(s, {})).status, 200);
    assert.equal(s.mails.length, before + 1);
    assert.equal(s.day().emails, 71);
  });

  test("signing in works when it can't be sent, and Google gets none as its address isn't known", async () => {
    const s = start();
    await s.email("me@example.com");
    s.wait(2 * MINUTE);
    await s.post("/api/code", { email: "me@example.com" });
    s.mailWorks = false;
    assert.equal((await s.post("/api/login", { email: "me@example.com", code: s.lastCode() })).status, 200);
    s.mailWorks = true;
    const before = s.mails.length;
    await s.person("123");
    assert.equal(s.mails.length, before);
  });

  test("every language has every email, with a working link to copy the code", async () => {
    for (const lang of ["en", "es", "pt", "fr", "de", "id", "ru", "ar", "ja", "ko", "zh"]) {
      const s = start();
      await s.post("/api/code", { email: "me@example.com", lang, new: true });
      const { html, text } = s.mails[0], code = s.lastCode();
      assert.ok(html.includes(`https://runiyomi.rubiks.website${lang === "en" ? "" : `/${lang}`}/code/#${code}`), lang);
      assert.ok(text.includes(code));
      await s.post("/api/login", { email: "me@example.com", code, new: true, lang }, { cf });
      await signIn(s, { cf, body: { lang } });
      assert.equal(s.mails.length, 4);
      for (const mail of s.mails) assert.ok(!/undefined|\{\w+\}|null/.test(mail.subject + mail.text + mail.html), lang);
    }
  });
});

test("signing out everywhere ends every phone of this account only", async () => {
  const s = start(), one = await s.email("me@example.com"), other = await s.email("you@example.com");
  s.wait(2 * MINUTE);
  const two = await s.email("me@example.com");
  assert.equal((await s.call("/api/logout?all", { method: "POST", token: one })).status, 204);
  for (const token of [one, two]) assert.equal((await s.call("/api/account", { token })).status, 401);
  assert.equal((await s.call("/api/account", { token: other })).status, 200);
});

describe("signing in with Google", () => {
  test("the ticket and the phone's secret sign in, and only once", async () => {
    const s = start(), page = await (await s.google("123")).text(), ticket = /runiyomi:\/\/account\/([\w-]{43})/.exec(page)[1];
    assert.equal((await s.post("/api/login", { ticket, secret: "my secret", new: true })).status, 200);
    assert.equal((await s.post("/api/login", { ticket, secret: "my secret", new: true })).status, 401);
  });

  test("a stolen ticket is no use without the secret", async () => {
    const s = start(), ticket = /[\w-]{43}/.exec(await (await s.google("123")).text())[0];
    assert.equal((await s.post("/api/login", { ticket, secret: "a guess" })).status, 401);
    assert.equal(s.count("sessions"), 0);
  });

  test("a ticket lasts ten minutes", async () => {
    const s = start(), ticket = /[\w-]{43}/.exec(await (await s.google("123")).text())[0];
    s.wait(11 * MINUTE);
    assert.equal((await s.post("/api/login", { ticket, secret: "my secret", new: true })).status, 401);
  });

  test("an answer that Google gave to someone else's site is refused", async () => {
    const s = start();
    assert.match(await (await s.google("other")).text(), /runiyomi:\/\/account\/failed/);
  });

  test("an answer without the cookie it started with is refused", async () => {
    const s = start(), res = await s.call("/auth/callback?state=x&code=123");
    assert.ok(!/[\w-]{43}/.test(res.headers.get("Location") ?? ""));
    assert.equal(s.count("tickets"), 0);
  });

  test("leads back to where it started: the app, its test version or the page in someone's language", async () => {
    const s = start();
    assert.match(await (await s.google("1", { where: "dev" })).text(), /runiyomi-dev:\/\/account\/[\w-]{43}/);
    assert.match((await s.google("1", { where: "web-de" })).headers.get("Location"), /^\/de\/account\/#google=[\w-]{43}$/);
    assert.match((await s.google("1", { where: "web-en" })).headers.get("Location"), /^\/account\/#google=[\w-]{43}$/);
    for (const where of ["https://evil.example", "web-xx", ""]) assert.equal((await s.call(`/auth/google?challenge=${sha("x")}&to=${where}`)).status, 400, where);
  });

  test("Google's number is not kept", async () => {
    const s = start();
    await s.person("112233445566");
    assert.ok(!JSON.stringify(s.sqlite.prepare("SELECT * FROM accounts").all()).includes("112233445566"));
  });
});

describe("staying signed in", () => {
  test("lasts as long as it is used, and ends after half a year without", async () => {
    const s = start(), token = await s.person("1");
    for (let i = 0; i < 4; i++) { s.wait(100 * DAY); assert.equal((await s.call("/api/account", { token })).status, 200); }
    s.wait(181 * DAY);
    assert.equal((await s.call("/api/account", { token })).status, 401);
  });

  test("on the website it ends after an hour", async () => {
    const s = start(), ticket = /[\w-]{43}/.exec((await s.google("1", { where: "web-en" })).headers.get("Location"))[0];
    const { token } = await (await s.post("/api/login", { ticket, secret: "my secret", web: true, new: true })).json();
    assert.equal((await s.call("/api/account", { token })).status, 200);
    s.wait(61 * MINUTE);
    assert.equal((await s.call("/api/account", { token })).status, 401);
  });

  test("signing out ends this phone only", async () => {
    const s = start(), one = await s.person("1"), two = await s.person("1");
    assert.equal((await s.post("/api/logout", undefined, { token: one })).status, 204);
    assert.equal((await s.call("/api/account", { token: one })).status, 401);
    assert.equal((await s.call("/api/account", { token: two })).status, 200);
  });

  test("ten phones at most, the one unused the longest goes", async () => {
    const s = start(), first = await s.person("1");
    for (let i = 0; i < 10; i++) { s.wait(MINUTE); await s.person("1"); }
    assert.equal(s.count("sessions"), 10);
    assert.equal((await s.call("/api/account", { token: first })).status, 401);
  });

  test("the phone learns which account it is, without anything that says who", async () => {
    const s = start(), one = await s.person("1");
    const which = async (token) => (await s.call("/api/library", { token })).headers.get("X-Account");
    assert.match(await which(one), /^[0-9a-f]{16}$/);
    const before = await which(one);
    await s.save(one, 0);
    assert.equal(await which(one), before);
    assert.equal((await s.call("/api/library?have=1", { token: one })).headers.get("X-Account"), before);
    assert.equal(await which(await s.person("1")), await which(one));
    assert.notEqual(await which(await s.person("2")), await which(one));
    // One that comes back is still the same, so the phone goes on where it was. One made later is another, as its library starts empty.
    const leave = async () => s.call("/api/account", { token: await s.person("1"), method: "DELETE" });
    await leave();
    assert.equal(await which(await s.person("1")), before);
    await leave();
    s.wait(31 * DAY);
    await s.clean();
    assert.notEqual(await which(await s.person("1")), before);
  });

  test("nothing works without a token, or with a wrong one", async () => {
    const s = start();
    for (const token of [undefined, "x", "a".repeat(43), "a".repeat(5000)]) {
      for (const [path, method] of [["/api/account", "GET"], ["/api/account", "DELETE"], ["/api/library", "GET"], ["/api/library?on=0", "PUT"]]) {
        assert.equal((await s.call(path, { token, method, body: method === "PUT" ? library(50) : undefined })).status, 401, `${method} ${path}`);
      }
    }
  });
});

describe("saving and loading", () => {
  test("what was saved comes back the same", async () => {
    const s = start(), token = await s.person("1"), data = library(5000, 200);
    assert.equal((await s.call("/api/library", { token })).status, 204);
    const res = await saved(await s.save(token, 0, data));
    assert.deepEqual([res.status, res.version], [200, 1]);
    const back = await s.call("/api/library", { token });
    assert.equal(back.headers.get("X-Version"), "1");
    assert.deepEqual(await bytes(back), data);
  });

  test("nothing is sent again to a phone that has it already", async () => {
    const s = start(), token = await s.person("1");
    await s.save(token, 0);
    assert.equal((await s.call("/api/library?have=1", { token })).status, 304);
    assert.equal((await s.call("/api/library?have=0", { token })).status, 200);
  });

  test("a phone that missed something has to look first", async () => {
    const s = start(), one = await s.person("1"), two = await s.person("1");
    await s.save(one, 0, library(100, 1));
    s.wait(2 * HOUR);
    assert.equal((await s.save(two, 0, library(100, 2))).status, 409);
    assert.equal((await s.save(two, 5, library(100, 2))).status, 409);
    assert.deepEqual(await bytes(await s.call("/api/library", { token: two })), library(100, 1));
    assert.equal((await s.save(two, 1, library(100, 2))).status, 200);
  });

  test("of two phones that save at the same moment one has to look again", async () => {
    const s = start(), token = await s.person("1");
    const codes = (await Promise.all([1, 2, 3].map((n) => s.save(token, 0, library(100, n))))).map((res) => res.status).sort();
    assert.deepEqual(codes, [200, 409, 409]);
  });

  test("people never see each other's library", async () => {
    const s = start(), one = await s.person("1"), two = await s.person("2");
    await s.save(one, 0, library(100, 1));
    assert.equal((await s.call("/api/library", { token: two })).status, 204);
    await s.save(two, 0, library(100, 2));
    assert.deepEqual(await bytes(await s.call("/api/library", { token: one })), library(100, 1));
  });

  test("the older copy is at least a save old and stays a week", async () => {
    const s = start(), token = await s.person("1");
    const older = async () => { const res = await s.call("/api/library?older", { token }); return res.status === 200 ? (await bytes(res))[5] : null; };
    await s.save(token, 0, library(100, 1));
    assert.equal(await older(), null);
    for (let n = 2; n <= 5; n++) { s.wait(DAY); await s.save(token, n - 1, library(100, n)); assert.equal(await older(), 1); }
    s.wait(8 * DAY);
    await s.save(token, 5, library(100, 6));
    assert.equal(await older(), 5);
  });

  test("deleting the account signs out at once and removes everything of it after thirty days, and nothing of others", async () => {
    const s = start(), one = await s.email("me@example.com"), two = await s.person("2");
    await s.save(one, 0); await s.save(two, 0);
    assert.equal((await s.call("/api/account", { token: one, method: "DELETE" })).status, 200);
    assert.equal((await s.call("/api/library", { token: one })).status, 401);
    assert.equal(s.count("saves"), 2);
    s.wait(31 * DAY);
    await s.clean();
    for (const table of ["accounts", "sessions", "saves"]) assert.equal(s.count(table), 1, table);
    assert.equal(s.count("codes"), 0);
    assert.equal(s.sqlite.prepare("SELECT bytes FROM room").get().bytes, 100);
    assert.equal((await s.call("/api/library", { token: two })).status, 200);
  });
});

describe("trying to overload it", () => {
  test("a save over 256 KB never reaches the database", async () => {
    const s = start(), token = await s.person("1");
    assert.equal((await s.save(token, 0, library(256 * 1024 + 1))).status, 413);
    // One that lies about its size, and one that doesn't give any.
    assert.equal((await s.save(token, 0, library(300_000), { headers: { "Content-Length": "100" } })).status, 413);
    assert.equal((await s.save(token, 0, library(100), { headers: { "Content-Length": "" } })).status, 411);
    assert.equal(s.count("saves"), 0);
    assert.equal((await s.save(token, 0, library(256 * 1024))).status, 200);
  });

  test("the database refuses a large save by itself as well", () => {
    const s = start();
    s.sqlite.exec("INSERT INTO accounts VALUES (1, 'x', 0, 0)");
    const insert = s.sqlite.prepare("INSERT INTO saves (account, version, data, saved) VALUES (1, 1, ?, 0)");
    assert.throws(() => insert.run(library(256 * 1024 + 1)), /CHECK/);
  });

  test("only libraries can be saved", async () => {
    const s = start(), token = await s.person("1");
    assert.equal((await s.save(token, 0, new Uint8Array(100))).status, 400);
    assert.equal((await s.save(token, 0, new Uint8Array(0))).status, 400);
    for (const on of ["x", "-1", "1.5", "1e3", "", "99999999999999999999"]) assert.equal((await s.save(token, on)).status, 400, on);
  });

  test("one save an hour, and a thousand tries change nothing", async () => {
    const s = start(), token = await s.person("1");
    await s.save(token, 0, library(100, 1));
    const before = s.day().writes, tries = await Promise.all(Array.from({ length: 1000 }, () => s.save(token, 1, library(100, 2))));
    assert.ok(tries.every((res) => res.status === 429));
    const wait = Number(tries[0].headers.get("Retry-After"));
    assert.ok(wait > 50 * 60 && wait <= 3600, String(wait));
    assert.equal(s.day().writes, before);
    s.wait(wait * 1000);
    assert.equal((await s.save(token, 1, library(100, 2))).status, 200);
  });

  test("deleting and signing in again is no way around the hour", async () => {
    const s = start();
    let made = 0;
    for (let i = 0; i < 60; i++) {
      const token = await s.person("1").catch(() => null);
      if (!token) break;
      if ((await s.save(token, 0)).status === 200) made++;
      await s.call("/api/account", { token, method: "DELETE" });
    }
    assert.ok(made <= 20, String(made));
  });

  test("everyone together stops at half of what the free plan allows a day", async () => {
    const s = start(), one = await s.person("1"), two = await s.person("2");
    await s.save(one, 0);
    s.wait(2 * HOUR);
    s.sqlite.exec("UPDATE days SET writes = 50000");
    for (const [token, on] of [[one, 1], [two, 0]]) {
      const res = await s.save(token, on);
      assert.equal(res.status, 429);
      assert.ok(Number(res.headers.get("Retry-After")) <= 14 * 3600);
    }
    assert.equal((await s.post("/api/code", { email: "me@example.com" })).status, 429);
    // Loading still works, and so does saving the next day.
    assert.equal((await s.call("/api/library", { token: one })).status, 200);
    s.wait(DAY);
    assert.equal((await s.save(one, 1)).status, 200);
  });

  test("the count of a day's writes is not lower than what was written", async () => {
    const s = start(), changed = () => s.sqlite.prepare("SELECT total_changes() AS n").get().n, before = changed();
    for (let i = 0; i < 15; i++) { await s.save(await s.person(`p${i}`), 0); }
    const token = await s.email("me@example.com");
    for (let i = 0; i < 10; i++) { await s.save(token, i); s.wait(90 * MINUTE); }
    await s.call("/api/account", { token, method: "DELETE" });
    const counted = s.sqlite.prepare("SELECT SUM(writes) AS n FROM days").get().n;
    assert.ok(counted >= changed() - before, `${counted} counted, ${changed() - before} written`);
  });

  test("when it is nearly full new people wait, and everyone else goes on", async () => {
    const s = start(), one = await s.person("1"), two = await s.person("2");
    await s.save(one, 0);
    s.wait(2 * HOUR);
    s.sqlite.exec("UPDATE room SET bytes = 400000000");
    assert.equal((await s.save(two, 0)).status, 507);
    assert.equal((await s.save(one, 1)).status, 200);
    s.wait(2 * HOUR);
    s.sqlite.exec("UPDATE room SET bytes = 450000000");
    assert.equal((await s.save(one, 2, library(5000))).status, 507);
    assert.equal((await s.save(one, 2, library(50))).status, 200, "one that gets smaller");
  });

  test("the room in use is always exactly what is saved", async () => {
    const s = start(), real = () => s.sqlite.prepare("SELECT COALESCE(SUM(length(data) + COALESCE(length(older), 0)), 0) AS n FROM saves").get().n;
    const tokens = [await s.person("1"), await s.person("2"), await s.person("3")];
    for (let i = 0; i < 12; i++) {
      for (const [n, token] of tokens.entries()) await s.save(token, i, library(100 + 37 * i * (n + 1)));
      assert.equal(s.sqlite.prepare("SELECT bytes FROM room").get().bytes, real());
      s.wait(3 * DAY);
    }
    await s.call("/api/account", { token: tokens[1], method: "DELETE" });
    assert.equal(s.sqlite.prepare("SELECT bytes FROM room").get().bytes, real());
  });

  test("one address gets a code a minute and five a day", async () => {
    const s = start(), ask = (ip) => s.post("/api/code", { email: "me@example.com" }, { ip });
    assert.equal((await ask("1.1.1.1")).status, 204);
    const soon = await ask("2.2.2.2");
    assert.equal(soon.status, 429);
    assert.ok(Number(soon.headers.get("Retry-After")) <= 60);
    for (let i = 0; i < 4; i++) { s.wait(2 * MINUTE); assert.equal((await ask(`3.3.3.${i}`)).status, 204); }
    s.wait(2 * MINUTE);
    assert.equal((await ask("4.4.4.4")).status, 429);
    assert.equal(s.mails.length, 5);
    s.wait(DAY);
    assert.equal((await ask("4.4.4.4")).status, 204);
  });

  test("one place can't use up everyone's emails", async () => {
    const s = start(), codes = [];
    for (let i = 0; i < 40; i++) codes.push((await s.post("/api/code", { email: `a${i}@example.com` }, { ip: "9.9.9.9" })).status);
    assert.equal(codes.filter((code) => code === 204).length, 10);
    // The same home has many addresses of the new kind.
    for (let i = 0; i < 40; i++) await s.post("/api/code", { email: `b${i}@example.com` }, { ip: `2001:db8:1:2::${i}` });
    assert.equal(s.mails.length, 20);
  });

  test("80 emails a day and 2,700 a month for everyone", async () => {
    const s = start({ time: Date.UTC(2027, 0, 1, 8) });
    const flood = async (day) => { for (let i = 0; i < 100; i++) await s.post("/api/code", { email: `${day}-${i}@example.com` }, { ip: `10.${day}.${i}.1` }); };
    await flood(0);
    assert.equal(s.mails.length, 80);
    for (let day = 1; day < 31; day++) { s.wait(DAY); if (day < 30) s.sqlite.exec(`INSERT INTO days (day, emails) VALUES ('${new Date().toISOString().slice(0, 10)}', 90)`); }
    await flood(31);
    // 80 on the first day and 90 on each of the next 29 leave ten.
    assert.equal(s.mails.length, 80 + 10);
  });

  test("one place can make twenty accounts a day", async () => {
    const s = start(), made = [];
    for (let i = 0; i < 30; i++) made.push(await s.person(`p${i}`, { ip: "9.9.9.9" }).catch(() => undefined));
    assert.equal(made.filter(Boolean).length, 20);
    assert.ok(await s.person("p3", { ip: "9.9.9.9" }), "someone who has an account already still gets in");
    assert.ok(await s.person("p99", { ip: "8.8.8.8" }));
  });

  test("too many requests from one place are turned away before the database", async () => {
    const s = start();
    s.limit = 10;
    const codes = [];
    for (let i = 0; i < 30; i++) codes.push((await s.post("/api/login", { email: "me@example.com", code: "123456" })).status);
    assert.equal(codes.filter((code) => code === 429).length, 20);
  });

  test("large requests to sign in aren't read", async () => {
    const s = start();
    assert.equal((await s.post("/api/code", { email: "me@example.com", more: "x".repeat(5000) })).status, 413);
    assert.equal((await s.post("/api/login", "x".repeat(5000))).status, 413);
  });

  test("other websites can't ask for codes in someone's name", async () => {
    const s = start();
    assert.equal((await s.post("/api/code", { email: "me@example.com" }, { headers: { Origin: "https://evil.example" } })).status, 403);
    assert.equal((await s.post("/api/code", { email: "me@example.com" }, { headers: { Origin: "https://runiyomi.rubiks.website" } })).status, 204);
  });

  test("text that tries to be a database command is only text", async () => {
    const s = start(), token = await s.person("1"), nasty = "'; DROP TABLE accounts; --";
    await s.post("/api/login", { email: `${nasty}@x.de`, code: nasty });
    await s.post("/api/login", { ticket: nasty, secret: nasty });
    await s.call("/api/account", { token: nasty });
    assert.equal((await s.call("/api/account", { token })).status, 200);
  });
});

describe("cleaning up every day", () => {
  test("accounts that weren't used for two years go, with what they saved", async () => {
    const s = start(), gone = await s.person("1"), stays = await s.person("2");
    await s.save(gone, 0); await s.save(stays, 0);
    for (let i = 0; i < 8; i++) { s.wait(92 * DAY); await s.call("/api/account", { token: stays }); await s.clean(); }
    assert.equal(s.count("accounts"), 1);
    assert.equal(s.count("saves"), 1);
    assert.equal(s.sqlite.prepare("SELECT bytes FROM room").get().bytes, 100);
  });

  test("old codes, tickets, sessions and places go", async () => {
    const s = start();
    await s.email("me@example.com"); await s.google("5");
    s.wait(200 * DAY);
    await s.clean();
    for (const table of ["codes", "tickets", "sessions", "visits"]) assert.equal(s.count(table), 0, table);
  });
});

describe("what is switched on", () => {
  test("Google and email only show once their keys are there", async () => {
    assert.deepEqual(await (await start().call("/api/options")).json(), { google: true, email: true, terms: TERMS });
    assert.deepEqual(await (await start({ env: { MAIL_KEY: undefined } }).call("/api/options")).json(), { google: true, email: false, terms: TERMS });
    const off = start({ env: { MAIL_KEY: undefined, GOOGLE_SECRET: undefined } });
    assert.equal((await off.post("/api/code", { email: "me@example.com" })).status, 503);
    assert.equal((await off.call(`/auth/google?challenge=${sha("x")}&to=app`)).status, 503);
  });

  test("without the key that scrambles addresses nothing is on", async () => {
    const s = start({ env: { ACCOUNTS_KEY: undefined } });
    assert.deepEqual(await (await s.call("/api/options")).json(), { google: false, email: false, terms: TERMS });
    assert.equal((await s.post("/api/code", { email: "me@example.com" })).status, 503);
  });

  test("unknown addresses are not found, and a broken database says so without details", async () => {
    const s = start(), token = await s.person("1");
    assert.equal((await s.call("/api/nothing", { token })).status, 404);
    s.env.ACCOUNTS = { prepare() { throw new Error("secret details"); } };
    const error = console.error; console.error = () => {};
    const res = await s.call("/api/account", { token });
    console.error = error;
    assert.equal(res.status, 503);
    assert.ok(!(await res.text()).includes("secret"));
  });
});
