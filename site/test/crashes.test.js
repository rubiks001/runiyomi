// What the app writes down when it crashes or stops answering, and the page on which the same ones are one entry.
import test, { describe } from "node:test";
import assert from "node:assert/strict";
import { place } from "../crashes.js";
import { DAY, start } from "./server.js";

const BOSS = "boss@example.com", SITE = { Origin: "https://runiyomi.rubiks.website" };
const mark = (n) => `00000000-0000-4000-8000-${String(n).padStart(12, "0")}`, phone = (n) => mark(900 + n);
const ABOUT = { version: "1.0.0", code: "61", android: "14 (34)", phone: "Pixel 7", lang: "en", layout: "SPOTLIGHT", memory: "120 of 256 MB", ram: "0.9 of 5.6 GB", space: "3.1 GB free", screen: "ReaderActivity", up: "12 min", reading: "page 5 of 24" };
const LOG = (line = 120, said = "x") => `java.lang.IllegalStateException: ${said}
	at androidx.compose.ui.Node.layout(Node.kt:55)
	at eu.kanade.tachiyomi.ui.reader.ReaderViewModel.loadChapter(ReaderViewModel.kt:${line})
	at eu.kanade.tachiyomi.ui.reader.ReaderViewModel$loadChapter$1.invokeSuspend(Unknown Source:14)
	at android.os.Looper.loop(Looper.java:288)`;
const FREEZE = `main, TIMED_WAITING
	at java.lang.Object.wait(Native Method)
	at runiyomi.pages.PageOrders.get(PageOrders.kt:30)
	at eu.kanade.tachiyomi.ui.reader.ReaderActivity.onResume(ReaderActivity.kt:400)`;

async function open() {
  const s = start({ env: { ADMIN_EMAILS: BOSS, ASSETS: { fetch: async () => Response.json({ version: "0.19.0" }) } } });
  await s.post("/api/admin/code", { email: BOSS }, { headers: SITE });
  const res = await s.post("/api/admin/login", { email: BOSS, code: s.lastCode() }, { headers: SITE }), headers = { ...SITE, Cookie: res.headers.get("Set-Cookie").split(";")[0] };
  s.sqlite.exec("UPDATE admins SET expires = 9e15");
  const get = async (path) => (await s.call(path, { headers })).json();
  return {
    s, headers, send: (path, body) => s.post(`/api/admin/${path}`, body, { headers }),
    tell: (n, { about, ...more } = {}, options) => s.post("/api/crash", { mark: mark(n), sender: phone(1), what: "crash", text: "", about: { ...ABOUT, ...about }, steps: "3 s: ReaderActivity", log: LOG(), ...more }, options),
    see: async () => (await get("/api/admin/crashes")).crashes, one: async (id) => (await get(`/api/admin/crash?id=${id}`)).reports,
  };
}
const reason = async (res) => [res.status, (await res.json().catch(() => ({}))).error];

describe("a crash", () => {
  test("arrives with everything that helps, and the words of whoever sent it", async () => {
    const { tell, see, one } = await open();
    assert.equal((await tell(1, { text: " I turned the page. " })).status, 204);
    const [crash] = await see();
    assert.deepEqual([crash.what, crash.title, crash.state, crash.n, crash.phones, crash.versions, crash.texts], ["crash", "IllegalStateException in ReaderViewModel.loadChapter", "open", 1, 1, ["1.0.0"], ["I turned the page."]]);
    const [report] = await one(crash.id);
    assert.deepEqual(report.about, ABOUT);
    assert.deepEqual([report.text, report.log, report.steps], ["I turned the page.", LOG(), "3 s: ReaderActivity"]);
  });

  test("from many phones is one entry with a count, also when the lines moved or the words differ", async () => {
    const { tell, see } = await open();
    await tell(1);
    await tell(2, { log: LOG(131, "chapter 7"), about: { version: "1.0.1" } });
    await tell(3, { sender: phone(2) });
    const all = await see();
    assert.equal(all.length, 1);
    assert.deepEqual([all[0].n, all[0].phones, all[0].versions], [3, 2, ["1.0.1", "1.0.0"]]);
  });

  test("somewhere else is another entry, and so is a freeze at the same place", async () => {
    const { tell, see } = await open();
    await tell(1);
    await tell(2, { log: LOG().replaceAll("loadChapter", "saveProgress") });
    await tell(3, { what: "freeze" });
    assert.equal((await see()).length, 3);
  });

  test("that is sent twice by mistake counts once", async () => {
    const { tell, see } = await open();
    await tell(1);
    assert.equal((await tell(1)).status, 204);
    assert.equal((await see())[0].n, 1);
  });

  test("needs a known kind, random numbers and something in the log", async () => {
    const { tell, see } = await open();
    for (const more of [{ what: "nonsense" }, { mark: "me" }, { sender: "me" }, { log: "" }, { log: 5 }]) assert.equal((await tell(1, more)).status, 400, JSON.stringify(more));
    assert.equal((await see()).length, 0);
  });

  test("keeps only what it knows about a phone, and never too much", async () => {
    const { tell, see, one } = await open();
    await tell(1, { about: { secret: "x", phone: "p".repeat(500), android: { a: 1 } }, log: `${LOG()}\n${"l".repeat(40_000)}END`, steps: "s".repeat(9000), text: "t".repeat(5000) });
    const [report] = await one((await see())[0].id);
    assert.ok(!("secret" in report.about) && !("android" in report.about));
    assert.equal(report.about.phone.length, 120);
    // What happened is at the start, and why often at the end
    assert.ok(report.log.length <= 16_000 && report.log.startsWith("java.lang.Ill") && report.log.endsWith("END"), String(report.log.length));
    assert.ok(report.steps.length <= 4000 && report.text.length <= 1000);
  });

  test("keeps the newest reports, and counts them all", async () => {
    const { s, tell, see, one } = await open();
    for (let n = 1; n <= 15; n++) { await tell(n, { sender: phone(n), text: `Number ${n}` }); s.wait(60_000); }
    const [crash] = await see();
    assert.deepEqual([crash.n, crash.phones], [15, 15]);
    const reports = await one(crash.id);
    assert.equal(reports.length, 12);
    assert.equal(reports[0].text, "Number 15");
  });
});

describe("where it happened", () => {
  test("is the cause, and the first line of our own", () => {
    const log = `java.lang.RuntimeException: Unable to resume\n\tat android.app.ActivityThread.a(ActivityThread.java:1)\nCaused by: java.io.IOException: gone\n\tat okio.Buffer.read(Buffer.kt:3)\n\tat runiyomi.trash.Trash.restore(Trash.kt:5)\n\t... 9 more`;
    assert.equal(place("crash", log, {}).title, "IOException in Trash.restore");
  });
  test("without a line of our own is the first line there is", () => assert.equal(place("crash", "java.lang.Error\n\tat okio.Buffer.read(Buffer.kt:3)", {}).title, "Error in Buffer.read"));
  test("for a freeze says what it hung on", () => assert.equal(place("freeze", FREEZE, {}).title, "Stuck in PageOrders.get"));
  test("looks at the screen's thread only", () => assert.equal(place("freeze", `main, RUNNABLE\n\tat android.view.View.draw(View.java:1)\n\nworker, BLOCKED\n\tat runiyomi.trash.Trash.restore(Trash.kt:5)`, {}).title, "Stuck in View.draw"));
  test("for lambdas and coroutines is the function they are in", () => assert.equal(place("crash", "java.lang.Error\n\tat runiyomi.today.Today$refresh$2$1.invokeSuspend(Today.kt:3)", {}).title, "Error in Today.refresh"));
  test("for a full memory and for native code is what Android says", () => {
    assert.equal(place("memory", "Closed by Android", { screen: "ReaderActivity" }).title, "Memory full in ReaderActivity");
    assert.equal(place("native", "Native crash\nsignal 11 in libmpv.so", {}).title, "Native crash in libmpv.so");
  });
  test("is nothing that can break it", () => { for (const log of ["?", "at at at", "\n\n", "x(", "at .(:)"]) assert.ok(place("crash", log, {}).title); });
});

describe("not too many", () => {
  test("from one phone, and a blocked one gets the same answer", async () => {
    const { s, tell, see } = await open();
    for (let n = 1; n <= 10; n++) assert.equal((await tell(n)).status, 204);
    assert.deepEqual(await reason(await tell(11)), [429, "phone"]);
    s.wait(DAY);
    s.sqlite.exec(`INSERT INTO blocked VALUES ('${phone(1)}', 1)`);
    assert.equal((await tell(12)).status, 204);
    assert.equal((await see())[0].n, 10);
  });
  test("from one place with ever new numbers", async () => {
    const { tell } = await open(), from = { headers: { "CF-Connecting-IP": "203.0.113.9" } };
    for (let n = 1; n <= 20; n++) assert.equal((await tell(n, { sender: phone(n) }, from)).status, 204);
    assert.deepEqual(await reason(await tell(21, { sender: phone(21) }, from)), [429, "place"]);
  });
  test("also when reports are off: nobody writes these", async () => {
    const { tell, send } = await open();
    await send("problems/limit", { aDay: 0 });
    assert.equal((await tell(1)).status, 204);
  });
});

describe("ticking off", () => {
  test("a fixed one stays fixed while old versions still crash, and is open again when a newer one does", async () => {
    const { tell, see, send } = await open();
    await tell(1);
    const [{ id }] = await see();
    assert.equal((await send("crash", { id, state: "fixed", note: "the cache" })).status, 204);
    let [crash] = await see();
    assert.deepEqual([crash.state, crash.note], ["fixed", "the cache"]);
    await tell(2);
    [crash] = await see();
    assert.deepEqual([crash.state, crash.n], ["fixed", 2]);
    await tell(3, { about: { version: "1.0.10" } });
    [crash] = await see();
    assert.deepEqual([crash.state, crash.came], ["open", true]);
  });

  test("the version that everyone has now counts as an old one", async () => {
    const { tell, see, send } = await open();
    // The site offers 0.19.0 or newer
    await tell(1, { about: { version: "0.1.0" } });
    await send("crash", { id: (await see())[0].id, state: "fixed" });
    await tell(2, { about: { version: "0.2.0" } });
    assert.equal((await see())[0].state, "fixed");
  });

  test("can be removed with all its reports", async () => {
    const { s, tell, see, send } = await open();
    await tell(1);
    assert.equal((await send("crash/remove", { id: (await see())[0].id })).status, 204);
    assert.equal((await see()).length, 0);
    assert.equal(s.sqlite.prepare("SELECT COUNT(*) AS n FROM crash_reports").get().n, 0);
    assert.deepEqual(await reason(await send("crash/remove", { id: 99 })), [409, "changed"]);
    assert.deepEqual(await reason(await send("crash", { id: 99, state: "fixed" })), [409, "changed"]);
    assert.equal((await send("crash", { id: 1, state: "gone" })).status, 400);
  });

  test("reports are gone after half a year, and the entry with the last of them", async () => {
    const { s, tell, see } = await open();
    await tell(1);
    s.wait(100 * DAY);
    await tell(2);
    s.wait(100 * DAY);
    await s.clean();
    assert.equal((await see()).length, 1);
    assert.equal(s.sqlite.prepare("SELECT COUNT(*) AS n FROM crash_reports").get().n, 1);
    s.wait(100 * DAY);
    await s.clean();
    assert.equal((await see()).length, 0);
  });

  test("is only for super admins", async () => {
    const { s, send, headers } = await open();
    await send("add", { email: "helper@example.com" });
    await s.post("/api/admin/code", { email: "helper@example.com" }, { headers: SITE });
    const res = await s.post("/api/admin/login", { email: "helper@example.com", code: s.lastCode() }, { headers: SITE }), theirs = { ...SITE, Cookie: res.headers.get("Set-Cookie").split(";")[0] };
    const { terms } = await (await s.call("/api/admin", { headers })).json();
    await s.post("/api/admin/agree", { terms }, { headers: theirs });
    for (const path of ["crashes", "crash?id=1"]) { assert.equal((await s.call(`/api/admin/${path}`, { headers: theirs })).status, 403); assert.equal((await s.call(`/api/admin/${path}`)).status, 401); }
    for (const path of ["crash", "crash/remove"]) assert.equal((await s.post(`/api/admin/${path}`, { id: 1 }, { headers: theirs })).status, 403);
  });
});
