// What users say is broken, and the page on which it is ticked off.
import test, { describe } from "node:test";
import assert from "node:assert/strict";
import { DAY, start } from "./server.js";

const BOSS = "boss@example.com", SITE = { Origin: "https://runiyomi.rubiks.website" };
const mark = (n) => `00000000-0000-4000-8000-${String(n).padStart(12, "0")}`;
const PHONE = mark(900), OTHER = mark(901);
const problem = (n, more = {}) => ({ mark: mark(n), sender: PHONE, kind: "reading", text: `The reader stays black on page ${n}.`, about: { version: "1.0.0", android: "14", phone: "Pixel 7", lang: "en", layout: "SPOTLIGHT" }, ...more });
const from = (address) => ({ headers: { "CF-Connecting-IP": address } });

async function open() {
  const s = start({ env: { ADMIN_EMAILS: BOSS } });
  await s.post("/api/admin/code", { email: BOSS }, { headers: SITE });
  const res = await s.post("/api/admin/login", { email: BOSS, code: s.lastCode() }, { headers: SITE }), headers = { ...SITE, Cookie: res.headers.get("Set-Cookie").split(";")[0] };
  s.sqlite.exec("UPDATE admins SET expires = 9e15");
  return {
    s, tell: (n, more, options) => s.post("/api/problem", problem(n, more), options), send: (path, body) => s.post(`/api/admin/${path}`, body, { headers }),
    see: async () => (await (await s.call("/api/admin/problems", { headers })).json()), headers,
    news: async (...marks) => (await (await s.post("/api/problem/news", { marks })).json()).problems,
  };
}
const reason = async (res) => [res.status, (await res.json().catch(() => ({}))).error];

describe("a problem", () => {
  test("arrives with what the phone says about itself", async () => {
    const { tell, see } = await open();
    assert.equal((await tell(1, { mail: " Ada@Example.org ", log: "java.lang.Error\n  at here" })).status, 204);
    const { problems } = await see();
    assert.deepEqual(problems.map(({ kind, text, about, mail, log, state, before }) => ({ kind, text, about, mail, log, state, before })), [{
      kind: "reading", text: "The reader stays black on page 1.", about: { version: "1.0.0", android: "14", phone: "Pixel 7", lang: "en", layout: "SPOTLIGHT" }, mail: "ada@example.org", log: "java.lang.Error\n  at here", state: "open", before: 0,
    }]);
  });

  test("needs words, a known kind and random numbers", async () => {
    const { tell, see } = await open();
    for (const more of [{ text: "" }, { text: "short" }, { text: "x".repeat(2001) }, { kind: "nonsense" }, { kind: "server" }, { kind: "crash" }, { mark: "me" }, { sender: "me" }, { mail: "nonsense" }]) assert.equal((await tell(1, more)).status, 400, JSON.stringify(more).slice(0, 60));
    assert.equal((await see()).problems.length, 0);
  });

  test("can also be an idea", async () => {
    const { tell, see } = await open();
    assert.equal((await tell(1, { kind: "idea", text: "A shelf for what I want to read next." })).status, 204);
    assert.deepEqual((await see()).problems.map(({ kind, state }) => [kind, state]), [["idea", "open"]]);
  });

  test("keeps only what it knows about a phone, and never too much", async () => {
    const { tell, see } = await open();
    await tell(1, { about: { version: "1.0.0", secret: "x", phone: "p".repeat(500), android: { a: 1 } }, log: "l".repeat(20_000) });
    const [{ about, log }] = (await see()).problems;
    assert.deepEqual(Object.keys(about), ["version", "phone"]);
    assert.equal(about.phone.length, 80);
    assert.equal(log.length, 12_000);
  });

  test("that is sent twice by mistake is there once", async () => {
    const { tell, see } = await open();
    await tell(1);
    assert.equal((await tell(1)).status, 204);
    assert.equal((await see()).problems.length, 1);
  });

  test("can be told three times a day by one phone", async () => {
    const { s, tell } = await open();
    for (const n of [1, 2, 3]) assert.equal((await tell(n)).status, 204);
    assert.deepEqual(await reason(await tell(4)), [429, "phone"]);
    s.wait(DAY);
    assert.equal((await tell(9)).status, 204);
  });

  test("can be told as often a day as the super admin says, or not at all", async () => {
    const { s, tell, send, see } = await open();
    assert.equal((await see()).aDay, 3);
    assert.equal((await send("problems/limit", { aDay: 1 })).status, 204);
    assert.equal((await see()).aDay, 1);
    assert.equal((await tell(1)).status, 204);
    assert.deepEqual(await reason(await tell(2)), [429, "phone"]);
    assert.equal((await send("problems/limit", { aDay: 0 })).status, 204);
    s.wait(DAY);
    assert.deepEqual(await reason(await tell(3)), [503, "off"]);
    for (const aDay of [-1, 4, "3", null, 1000]) assert.equal((await send("problems/limit", { aDay })).status, 400, String(aDay));
    assert.equal((await s.post("/api/admin/problems/limit", { aDay: 5 }, { headers: SITE })).status, 401);
  });

  test("can't be told endlessly from one place with ever new numbers", async () => {
    const { tell } = await open();
    for (let n = 1; n <= 10; n++) assert.equal((await tell(n, { sender: mark(500 + n) }, from("203.0.113.9"))).status, 204);
    assert.deepEqual(await reason(await tell(11, { sender: mark(511) }, from("203.0.113.9"))), [429, "place"]);
    assert.equal((await tell(12, { sender: mark(512) }, from("203.0.113.10"))).status, 204);
  });
});

describe("spam", () => {
  const states = async (see) => Object.fromEntries((await see()).problems.map(({ text, state, why }) => [text, [state, why]]));

  test("is put aside by itself: links, nonsense and the same words again", async () => {
    const { tell, see } = await open();
    const words = { links: "Buy this https://a.example and that https://b.example", noise: "aaaaaaaaaaaaaaaaaaaaaaaa", fine: "See https://example.org/picture, the cover is cut off there." };
    await tell(1, { text: words.links, sender: mark(701) });
    await tell(2, { text: words.noise, sender: mark(702) });
    await tell(3, { text: words.fine, sender: mark(703) });
    await tell(4, { text: "Downloads stop at half." });
    await tell(5, { text: "downloads  STOP at half!" });
    assert.deepEqual(await states(see), { [words.links]: ["spam", "links"], [words.noise]: ["spam", "noise"], [words.fine]: ["open", null], "Downloads stop at half.": ["open", null], "downloads STOP at half!": ["spam", "again"] });
  });

  test("the same words from someone else are a second report, not spam", async () => {
    const { tell, see } = await open();
    await tell(1, { text: "Downloads stop at half." });
    await tell(2, { text: "Downloads stop at half.", sender: OTHER });
    assert.deepEqual((await see()).problems.map(({ state }) => state), ["open", "open"]);
  });

  test("words in any script count as words", async () => {
    const { tell, see } = await open();
    await tell(1, { text: "ページが真っ黒になります", sender: mark(701) });
    await tell(2, { text: "لا تظهر الصفحات بعد التحديث", sender: mark(702) });
    assert.deepEqual((await see()).problems.map(({ state }) => state), ["open", "open"]);
  });

  test("whoever sent spam before goes there until something of theirs is moved back", async () => {
    const { tell, see, send } = await open();
    await tell(1);
    await send("problem", { id: 1, state: "spam" });
    await tell(2);
    assert.deepEqual((await see()).problems.map(({ state, why }) => [state, why]), [["spam", "sender"], ["spam", "you"]]);
    await send("problem", { id: 1, state: "open" });
    await send("problem", { id: 2, state: "open" });
    await tell(3);
    assert.equal((await see()).problems[0].state, "open");
  });

  test("a blocked phone gets the same answer, but nothing arrives", async () => {
    const { s, tell, see, send } = await open();
    await tell(1);
    assert.equal((await send("problem/block", { id: 1, block: true })).status, 204);
    assert.equal((await tell(2)).status, 204);
    let seen = await see();
    assert.deepEqual(seen.problems.map(({ state, blocked }) => [state, blocked]), [["spam", true]]);
    await send("problem/block", { id: 1, block: false });
    s.wait(DAY);
    await send("problem", { id: 1, state: "open" });
    await tell(3);
    seen = await see();
    assert.deepEqual(seen.problems.map(({ state, blocked, before }) => [state, blocked, before]), [["open", false, 1], ["open", false, 0]]);
  });

  test("is gone after thirty days, and all at once when asked", async () => {
    const { s, tell, see, send } = await open();
    await tell(1, { text: "aaaaaaaaaaaaaaaaaaaaaa" });
    s.wait(31 * DAY);
    await s.clean();
    assert.equal((await see()).problems.length, 0);
    await tell(2, { text: "aaaaaaaaaaaaaaaaaaaaaa" });
    await tell(3, { sender: OTHER });
    assert.equal((await send("problems/empty", {})).status, 204);
    assert.deepEqual((await see()).problems.map(({ state }) => state), ["open"]);
  });
});

describe("ticking off", () => {
  test("a fixed problem moves over, and the phone that sent it hears it with an answer", async () => {
    const { tell, see, send, news } = await open();
    await tell(1);
    assert.deepEqual(await news(mark(1), mark(2)), [{ mark: mark(1), state: "open", answer: "" }]);
    assert.equal((await send("problem", { id: 1, state: "fixed", answer: "Fixed in 1.0.1.\nThank you!", note: "was the cache" })).status, 204);
    assert.deepEqual(await news(mark(1)), [{ mark: mark(1), state: "fixed", answer: "Fixed in 1.0.1.\nThank you!" }]);
    const [one] = (await see()).problems;
    assert.deepEqual([one.state, one.note, one.answer], ["fixed", "was the cache", "Fixed in 1.0.1.\nThank you!"]);
    await send("problem", { id: 1, state: "open" });
    assert.deepEqual(await news(mark(1)), [{ mark: mark(1), state: "open", answer: "Fixed in 1.0.1.\nThank you!" }]);
  });

  test("nobody hears that theirs was put with the spam", async () => {
    const { tell, send, news } = await open();
    await tell(1);
    await send("problem", { id: 1, state: "spam" });
    assert.deepEqual(await news(mark(1)), [{ mark: mark(1), state: "open", answer: "" }]);
  });

  test("is only for super admins", async () => {
    const { s, send, headers } = await open();
    await send("add", { email: "helper@example.com" });
    await s.post("/api/admin/code", { email: "helper@example.com" }, { headers: SITE });
    const res = await s.post("/api/admin/login", { email: "helper@example.com", code: s.lastCode() }, { headers: SITE }), theirs = { ...SITE, Cookie: res.headers.get("Set-Cookie").split(";")[0] };
    const { terms } = await (await s.call("/api/admin", { headers })).json();
    await s.post("/api/admin/agree", { terms }, { headers: theirs });
    assert.equal((await s.call("/api/admin/problems", { headers: theirs })).status, 403);
    for (const path of ["problem", "problem/block", "problems/empty"]) assert.equal((await s.post(`/api/admin/${path}`, { id: 1 }, { headers: theirs })).status, 403);
    assert.equal((await s.call("/api/admin/problems")).status, 401);
  });

  test("says no to what isn't there", async () => {
    const { send } = await open();
    assert.deepEqual(await reason(await send("problem", { id: 5, state: "fixed" })), [409, "changed"]);
    assert.equal((await send("problem", { id: "x", state: "gone" })).status, 400);
  });

  test("fixed ones are gone after half a year, open ones stay", async () => {
    const { s, tell, see, send } = await open();
    await tell(1);
    await tell(2, { text: "Something else doesn't work.", sender: OTHER });
    await send("problem", { id: 1, state: "fixed" });
    s.wait(181 * DAY);
    await s.clean();
    assert.deepEqual((await see()).problems.map(({ id }) => id), [2]);
  });
});

describe("very many", () => {
  const fill = (s, state) => { for (let n = 0; n < 1000; n++) s.sqlite.exec(`INSERT INTO problems (mark, sender, kind, text, about, log, mail, state, made, since) VALUES ('m${n}', 's${n}', 'other', 'text', '{}', '', '', '${state}', 1, ${Date.now()})`); };

  test("a pile of spam keeps nobody from telling about a real problem", async () => {
    const { s, tell, see } = await open();
    fill(s, "spam");
    assert.equal((await tell(1)).status, 204);
    assert.equal((await see()).problems.filter(({ state }) => state === "open").length, 1);
    // More spam has no room, and whoever sends it isn't told so.
    assert.equal((await tell(2, { text: "aaaaaaaaaaaaaaaaaaaaaaaa", sender: OTHER })).status, 204);
    assert.equal(s.count("problems"), 1001);
  });
  test("there is an end to the open ones too", async () => {
    const { s, tell } = await open();
    fill(s, "open");
    assert.deepEqual(await reason(await tell(1)), [429, "everyone"]);
  });
});

describe("the website's own mistakes", () => {
  test("write themselves down, once for each kind, without anything about who was there", async () => {
    const { s, see } = await open();
    const quiet = console.error;
    console.error = () => {};
    s.sqlite.exec("DROP TABLE series");
    for (let n = 0; n < 3; n++) assert.equal((await s.call("/api/originals")).status, 503);
    console.error = quiet;
    const mine = (await see()).problems;
    assert.equal(mine.length, 1);
    assert.equal(mine[0].kind, "server");
    assert.equal(mine[0].n, 3);
    assert.match(mine[0].text, /GET \/api\/originals/);
    assert.match(mine[0].text, /series/);
  });
});
