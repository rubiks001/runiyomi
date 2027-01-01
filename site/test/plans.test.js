// What admins plan: surveys, the yearly event and the settings, and what the app gets to see of it.
import test, { describe } from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import { READY } from "../../website/survey-words.js";
import { DAY, HOUR, start } from "./server.js";

const BOSS = "boss@example.com", LIST = { ADMIN_EMAILS: BOSS }, SITE = { Origin: "https://runiyomi.rubiks.website" };
const MARK = (n) => `00000000-0000-4000-8000-${String(n).padStart(12, "0")}`;
// The pretend day is 10 January 2027.
const LIKE = { kind: "choice", words: { en: { question: "How do you read?", answers: ["Left to right", "Right to left"] }, de: { question: "Wie liest du?", answers: ["Von links", "Von rechts"] } }, starts: "2027-01-10", ends: "2027-01-20" };
const CUBES = { kind: "cubes", words: { en: { question: "How do you like Runiyomi?" } }, starts: "2027-01-12", ends: "2027-01-13" };

async function open(env) {
  const s = start({ env: { ...LIST, ...env } });
  await s.post("/api/admin/code", { email: BOSS }, { headers: SITE });
  const res = await s.post("/api/admin/login", { email: BOSS, code: s.lastCode() }, { headers: SITE }), headers = { ...SITE, Cookie: res.headers.get("Set-Cookie").split(";")[0] };
  // So that a test can go on for months.
  s.sqlite.exec("UPDATE admins SET expires = 9e15");
  return {
    s, headers, send: (path, body) => s.post(`/api/admin/${path}`, body, { headers }), see: async (path) => (await s.call(`/api/admin/${path}`, { headers })).json(),
    today: async (lang = "en") => (await s.call(`/api/today?lang=${lang}`)).json(),
    say: (survey, answer, mark = 1, more = {}, ip = "9.9.9.9") => s.post("/api/answer", { survey, answer, mark: MARK(mark), lang: "en", version: "0.17.0", ...more }, { ip }),
  };
}
const reason = async (res) => [res.status, (await res.json().catch(() => ({}))).error];

describe("a survey", () => {
  test("reaches the app in its language, and in English where that is missing", async () => {
    const { send, today } = await open();
    assert.equal((await send("survey", LIKE)).status, 204);
    const [survey] = (await today("de")).surveys;
    assert.deepEqual(survey, { id: 1, kind: "choice", question: "Wie liest du?", answers: ["Von links", "Von rechts"], ends: "2027-01-20" });
    for (const lang of ["fr", "xx", ""]) assert.equal((await today(lang)).surveys[0].question, "How do you read?");
  });

  test("is only there between its days", async () => {
    const { s, send, today } = await open();
    await send("survey", CUBES);
    assert.deepEqual((await today()).surveys, []);
    s.wait(2 * DAY);
    assert.deepEqual((await today()).surveys, [{ id: 1, kind: "cubes", question: "How do you like Runiyomi?", answers: [], ends: "2027-01-13" }]);
    s.wait(DAY + 15 * HOUR);
    assert.equal((await today()).surveys.length, 1);
    s.wait(HOUR);
    assert.deepEqual((await today()).surveys, []);
  });

  test("counts each phone once", async () => {
    const { s, send, say, see } = await open();
    await send("survey", LIKE);
    for (const [answer, mark] of [[1, 1], [2, 2], [2, 3], [1, 3]]) assert.equal((await say(1, answer, mark, { lang: mark === 2 ? "de" : "en" })).status, 204);
    assert.equal(s.count("answers"), 3);
    const [{ results }] = (await see("surveys")).surveys;
    assert.deepEqual(results, { n: 3, answers: [1, 2], average: null, days: [{ day: "2027-01-10", n: 3 }], languages: [{ lang: "en", n: 2 }, { lang: "de", n: 1 }] });
  });

  test("has an average for cubes", async () => {
    const { send, say, see } = await open();
    await send("survey", { ...CUBES, starts: "2027-01-10" });
    for (const [mark, cubes] of [5, 4, 4].entries()) await say(1, cubes, mark);
    const [{ results }] = (await see("surveys")).surveys;
    assert.deepEqual([results.n, results.answers, results.average], [3, [0, 0, 0, 2, 1], 13 / 3]);
  });

  test("takes nothing that isn't an answer to it", async () => {
    const { s, send, say } = await open();
    await send("survey", LIKE);
    await send("survey", CUBES);
    for (const answer of [0, 3, 1.5, "1", null]) assert.equal((await say(1, answer)).status, 400, String(answer));
    assert.equal((await say(1, 1, 1, { mark: "me@example.com" })).status, 400);
    assert.equal((await say(1, 1, 1, { version: "<b>" })).status, 400);
    for (const survey of [2, 99]) assert.deepEqual(await reason(await say(survey, 1)), [409, "over"], "not open");
    assert.equal((await say("1", 1)).status, 400);
    assert.equal((await s.post("/api/answer", { survey: 1, answer: 1, mark: MARK(1), lang: "en", version: "0.17.0" }, { headers: { Origin: "https://evil.example" } })).status, 403);
    assert.equal((await say(1, 1, 1, { test: true })).status, 204);
    assert.equal(s.count("answers"), 0);
    assert.equal((await say(1, 1, 1, { lang: "xx" })).status, 204);
    assert.equal(s.sqlite.prepare("SELECT lang FROM answers").get().lang, null);
  });

  test("can't be decided by one place, and nothing says who answered", async () => {
    const { s, send, say } = await open();
    await send("survey", LIKE);
    const done = [];
    for (let i = 0; i < 25; i++) done.push((await say(1, 1, i)).status);
    assert.deepEqual([done.filter((one) => one === 204).length, done.at(-1)], [20, 429]);
    assert.equal((await say(1, 1, 99, {}, "8.8.8.8")).status, 204);
    assert.ok(!JSON.stringify(s.sqlite.prepare("SELECT * FROM answers").all()).includes("9.9.9.9"));
  });

  test("everyone together can only send so many a day", async () => {
    const { s, send, say } = await open();
    await send("survey", LIKE);
    s.sqlite.exec("INSERT INTO raters VALUES ('answers of everyone', '2027-01-10', 10000)");
    assert.deepEqual(await reason(await say(1, 1)), [429, "everyone"]);
  });

  test("needs words and days that make sense", async () => {
    const { s, send } = await open(), en = LIKE.words.en, words = (more) => ({ ...LIKE, words: more });
    for (const [name, wrong] of Object.entries({
      kind: { ...LIKE, kind: "text" }, none: { ...LIKE, words: null }, english: words({ de: LIKE.words.de }), language: words({ en, xx: en }), empty: words({ en: { question: " ", answers: en.answers } }),
      one: words({ en: { ...en, answers: ["Yes"] } }), seven: words({ en: { ...en, answers: Array(7).fill("Yes") } }), uneven: words({ en, de: { question: "Wie?", answers: ["Eins"] } }),
      blank: words({ en: { ...en, answers: ["Yes", ""] } }), long: words({ en: { ...en, question: "a".repeat(201) } }),
    })) assert.deepEqual(await reason(await send("survey", wrong)), [400, "survey"], name);
    for (const [name, wrong] of Object.entries({
      past: { starts: "2027-01-09" }, backwards: { ends: "2027-01-09" }, none: { ends: null }, unreal: { ends: "2027-02-30" }, forever: { ends: "2028-06-01" },
    })) assert.deepEqual(await reason(await send("survey", { ...LIKE, ...wrong })), [400, "dates"], name);
    assert.equal(s.count("surveys"), 0);
  });

  test("can be changed until it starts, and then only made longer or shorter", async () => {
    const { s, send, see, today } = await open();
    await send("survey", CUBES);
    assert.equal((await send("survey", { ...CUBES, id: 1, words: { en: { question: "Do you like it?" } } })).status, 204);
    assert.equal((await see("surveys")).surveys[0].words.en.question, "Do you like it?");
    s.wait(2 * DAY);
    assert.deepEqual(await reason(await send("survey", { ...CUBES, id: 1 })), [409, "begun"]);
    const same = { ...CUBES, id: 1, words: { en: { question: "Do you like it?" } } };
    assert.equal((await send("survey", { ...same, ends: "2027-01-30" })).status, 204);
    assert.equal((await today()).surveys[0].ends, "2027-01-30");
    assert.deepEqual(await reason(await send("survey", { ...same, ends: "2027-01-11" })), [400, "dates"]);
    assert.deepEqual(await reason(await send("survey", { ...same, id: 9 })), [409, "changed"]);
  });

  test("can be ended at once, and removed with its answers once it's over", async () => {
    const { s, send, say, today } = await open();
    await send("survey", LIKE);
    await say(1, 1);
    assert.deepEqual(await reason(await send("survey/remove", { id: 1 })), [409, "open"]);
    assert.equal((await send("survey/end", { id: 1 })).status, 204);
    assert.deepEqual((await today()).surveys, []);
    assert.deepEqual(await reason(await say(1, 1, 2)), [409, "over"]);
    assert.deepEqual(await reason(await send("survey/end", { id: 1 })), [409, "changed"]);
    assert.deepEqual(await reason(await send("survey", { ...LIKE, id: 1 })), [409, "begun"]);
    assert.equal((await send("survey/remove", { id: 1 })).status, 204);
    assert.deepEqual([s.count("surveys"), s.count("answers")], [0, 0]);
  });

  test("everything about it is in the activity", async () => {
    const { send, see } = await open();
    await send("survey", LIKE);
    await send("survey", { ...LIKE, id: 1, ends: "2027-01-15" });
    await send("survey/end", { id: 1 });
    await send("survey/remove", { id: 1 });
    const { entries } = await see("log");
    assert.deepEqual(entries.slice(0, 4).map(({ what, about, was, note }) => [what, about, was, note]), [
      ["survey-remove", "How do you read?", null, "0 answers"], ["survey-end", "How do you read?", "2027-01-10 to 2027-01-15", null],
      ["survey-change", "How do you read?", "2027-01-10 to 2027-01-20", "2027-01-10 to 2027-01-15"], ["survey-add", "How do you read?", null, "2027-01-10 to 2027-01-20"],
    ]);
  });
});

describe("the yearly event", () => {
  const EVENT = { on: true, name: "", from: "12-01", to: "12-31" };
  test("is in December, and the app hears nothing of it before", async () => {
    const { s, see, today } = await open();
    assert.deepEqual((await see("schedule")).event, { ...EVENT, open: false, starts: "2027-12-01", ends: "2027-12-31" });
    assert.equal((await today()).event, null);
    assert.ok(!(await (await s.call("/api/today")).text()).includes("12-"));
    s.wait(325 * DAY);
    assert.deepEqual((await today()).event, { name: "", starts: "2027-12-01", ends: "2027-12-31" });
    s.wait(31 * DAY);
    assert.equal((await today()).event, null);
  });

  test("can have a name and other days, also over New Year", async () => {
    const { s, send, see, today } = await open();
    assert.equal((await send("event", { on: true, name: " Your  year ", from: "12-20", to: "01-15" })).status, 204);
    assert.deepEqual((await today()).event, { name: "Your year", starts: "2026-12-20", ends: "2027-01-15" });
    s.wait(6 * DAY);
    assert.deepEqual((await see("schedule")).event, { on: true, name: "Your year", from: "12-20", to: "01-15", open: false, starts: "2027-12-20", ends: "2028-01-15" });
  });

  test("can be turned off", async () => {
    const { send, today } = await open();
    await send("event", { ...EVENT, from: "01-01", to: "01-31" });
    assert.ok((await today()).event);
    await send("event", { ...EVENT, from: "01-01", to: "01-31", on: false });
    assert.equal((await today()).event, null);
  });

  test("needs real days and a short name", async () => {
    const { send } = await open();
    for (const wrong of [{ from: "13-01" }, { from: "02-30" }, { to: "02-29" }, { to: null }, { on: "yes" }]) assert.deepEqual(await reason(await send("event", { ...EVENT, ...wrong })), [400, "dates"], JSON.stringify(wrong));
    assert.deepEqual(await reason(await send("event", { ...EVENT, name: "a".repeat(41) })), [400, "name"]);
  });

  test("a change is in the activity, and no change isn't", async () => {
    const { send, see } = await open();
    await send("event", EVENT);
    await send("event", { ...EVENT, name: "Your year", to: "12-30" });
    const { entries } = await see("log");
    assert.deepEqual([entries[0].what, entries[0].was, entries[0].note, entries[1].what], ["event", "1 December to 31 December, no name, on", "1 December to 30 December, Your year, on", "in"]);
  });

  test("the schedule has the surveys that are open or coming", async () => {
    const { s, send, see } = await open();
    await send("survey", LIKE);
    await send("survey", CUBES);
    s.wait(5 * DAY);
    assert.deepEqual((await see("schedule")).surveys, [{ id: 1, question: "How do you read?", starts: "2027-01-10", ends: "2027-01-20" }]);
  });
});

describe("the settings", () => {
  const set = (send, name, value) => send("setting", { name, value });
  test("start with what the app does by itself", async () => {
    const { see, today } = await open(), { layout, paused, layouts, best } = await see("settings");
    assert.deepEqual([layout, paused, best], ["", false, null]);
    assert.ok(layouts.some(({ id, name }) => id === "DECK" && name === "Deck"));
    assert.equal((await today()).layout, null);
  });

  test("the layout for new users can be one of them, or the highest rated", async () => {
    const { s, send, today } = await open();
    assert.equal((await set(send, "layout", "SHELF")).status, 204);
    assert.equal((await today()).layout, "SHELF");
    await set(send, "layout", "BEST");
    assert.equal((await today()).layout, null);
    const add = s.sqlite.prepare("INSERT INTO ratings VALUES (?, ?, ?, '0.16.0', '2026-12-09')");
    for (let i = 0; i < 90; i++) add.run(`m${i}`, i < 60 ? "DECK" : "SHELF", i < 60 ? 5 : 3);
    assert.equal((await today()).layout, "DECK");
    await set(send, "layout", "");
    assert.equal((await today()).layout, null);
  });

  test("nothing else can be set", async () => {
    const { s, send } = await open();
    for (const [name, value] of [["layout", "NONE"], ["layout", 1], ["paused", "yes"], ["event", "{}"], ["constructor", true], [null, null]]) assert.deepEqual(await reason(await set(send, name, value)), [400, "wrong"], String(name));
    assert.equal(s.count("settings"), 0);
  });

  test("changes are in the activity, and no change isn't", async () => {
    const { send, see } = await open();
    await set(send, "layout", "SHELF");
    await set(send, "layout", "SHELF");
    await set(send, "paused", true);
    const { entries } = await see("log");
    assert.deepEqual(entries.slice(0, 3).map(({ what, about, was, note }) => [what, about, was, note]), [["setting", "Requests of authors", "Open", "Paused"], ["setting", "Layout for new users", "As in the app", "Shelf"], ["in", null, null, null]]);
  });
});

test("the app can ask every day without signing in, and other places can keep the answer for a while", async () => {
  const { s } = await open(), res = await s.call("/api/today");
  assert.match(res.headers.get("Cache-Control"), /^public, max-age=\d+$/);
  assert.deepEqual(await res.json(), { layout: null, event: null, surveys: [], messages: [], again: 900 });
});

test("an admin needs the right for each of them", async () => {
  const { s, send } = await open(), mail = "helper@example.com";
  await send("add", { email: mail });
  s.wait(HOUR);
  await s.post("/api/admin/code", { email: mail }, { headers: SITE, ip: "3.3.3.3" });
  const res = await s.post("/api/admin/login", { email: mail, code: s.lastCode() }, { headers: SITE, ip: "3.3.3.3" }), headers = { ...SITE, Cookie: res.headers.get("Set-Cookie").split(";")[0] };
  const tries = { surveys: [["GET", "surveys"], ["POST", "survey", LIKE], ["POST", "survey/end", { id: 9 }], ["POST", "survey/remove", { id: 9 }]], schedule: [["GET", "schedule"], ["POST", "event", { on: true, name: "", from: "12-01", to: "12-30" }]], settings: [["GET", "settings"], ["POST", "setting", { name: "paused", value: true }]] };
  const go = ([method, path, body]) => s.call(`/api/admin/${path}`, { method, body, headers });
  for (const [right, all] of Object.entries(tries)) {
    await send("rights", { id: 1, rights: Object.keys(tries).filter((one) => one !== right) });
    for (const one of all) assert.equal((await go(one)).status, 403, `${one[1]} without`);
    await send("rights", { id: 1, rights: [right] });
    for (const one of all) assert.notEqual((await go(one)).status, 403, `${one[1]} with`);
  }
});

test("the app has the same ready-made questions as the website", () => {
  assert.deepEqual(JSON.parse(fs.readFileSync(new URL("../../android/app/src/main/assets/desk/surveys.json", import.meta.url), "utf8")), READY);
});
