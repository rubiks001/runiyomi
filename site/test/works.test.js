import test, { describe } from "node:test";
import assert from "node:assert/strict";
import { DAY, HOUR, MINUTE, start } from "./server.js";
import { kindOf } from "../pictures.js";
import { TERMS } from "../terms.js";

const BOSS = "boss@example.com", SITE = { Origin: "https://runiyomi.rubiks.website" }, MB = 1e6;
const json = async (res) => ({ status: res.status, ...(res.status === 204 ? {} : await res.json()) });
const SERIES = { title: "The Lighthouse", about: "A keeper and the sea.", lang: "en", genres: ["drama", "mystery"], status: "ongoing", direction: "rtl", adult: false, ai: false };

/** The start of a real picture, filled up to this many bytes. */
function png(size = 200, width = 800, height = 1200, fill = 1) {
  const data = new Uint8Array(size).fill(fill), view = new DataView(data.buffer);
  data.set([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52]);
  view.setUint32(16, width);
  view.setUint32(20, height);
  return data;
}

async function admin(s, email = BOSS) {
  await s.post("/api/admin/code", { email }, { headers: SITE, ip: "9.9.9.9" });
  const res = await s.post("/api/admin/login", { email, code: s.lastCode() }, { headers: SITE, ip: "9.9.9.9" });
  const headers = { Cookie: res.headers.get("Set-Cookie").split(";")[0], ...SITE };
  const api = { get: async (path) => json(await s.call(`/api/admin/${path}`, { headers })), raw: (path) => s.call(`/api/admin/${path}`, { headers }), post: async (path, body) => json(await s.post(`/api/admin/${path}`, body, { headers })) };
  return api;
}

/** An author who has been confirmed, and what they do. */
async function author(s, email = "ada@example.com", state = "yes") {
  await s.post("/api/author/code", { email, new: true });
  const { token } = await json(await s.post("/api/author/login", { email, code: s.lastCode(), new: true }));
  s.sqlite.prepare("UPDATE authors SET state = ?, pen = ?, email = ?, decided = ? WHERE id = (SELECT MAX(id) FROM authors)").run(state, email.split("@")[0], email, Date.now());
  const { id } = s.sqlite.prepare("SELECT MAX(id) AS id FROM authors").get();
  const call = async (method, path, body) => json(await s.call(`/api/author/${path}`, { method, body, token: me.token }));
  const me = {
    id, token, call,
    /** After a while they have to sign in again. */
    async enter() {
      await s.post("/api/author/code", { email });
      me.token = (await json(await s.post("/api/author/login", { email, code: s.lastCode() }))).token;
    },
    works: () => call("GET", "works"),
    series: async (more = {}) => {
      const made = await call("POST", "series", { ...SERIES, ...more });
      if (made.id) await call("PUT", `cover?series=${made.id}`, png(300));
      return made;
    },
    start: (series, number = 1, sizes = [200, 250], name = "") => call("POST", "chapter", { series, number, name, sizes }),
    page: (chapter, n, data) => call("PUT", `page?chapter=${chapter}&n=${n}`, data),
    done: (id) => call("POST", "done", { id }),
    async chapter(series, number = 1, sizes = [200, 250]) {
      const { id } = await me.start(series, number, sizes);
      for (const [at, size] of sizes.entries()) await me.page(id, at + 1, png(size));
      return { id, ...await me.done(id) };
    },
  };
  return me;
}

const OPEN = { uploads: "true", adult: "false" };
function go({ settings = {}, ...more } = {}) {
  const s = start({ env: { ADMIN_EMAILS: BOSS }, ...more });
  for (const [name, value] of Object.entries({ ...OPEN, ...settings })) s.sqlite.prepare("INSERT INTO settings VALUES (?, ?)").run(name, value);
  return Object.assign(s, { set: (name, value) => s.sqlite.prepare("INSERT OR REPLACE INTO settings VALUES (?, ?)").run(name, value), files: s.env.PAGES.files });
}
const shelf = async (s, query = "") => (await json(await s.call(`/api/originals${query}`))).series;
const titles = async (s, query) => (await shelf(s, query)).map((one) => one.title);
/** One author with one chapter that an admin has accepted. */
async function published(more) {
  const s = go(more), ada = await author(s), boss = await admin(s), { id: series } = await ada.series(), { id: chapter } = await ada.chapter(series);
  assert.equal((await boss.post("works/decide", { chapter, state: "open" })).status, 204);
  return { s, ada, boss, series, chapter };
}

describe("which files are pictures", () => {
  const bytes = (...parts) => new Uint8Array(parts.flatMap((part) => (typeof part === "string" ? [...part].map((sign) => sign.charCodeAt(0)) : part)));
  test("PNG, JPEG and WebP with their size", () => {
    assert.deepEqual(kindOf(png(100, 640, 960)), { type: "image/png", width: 640, height: 960 });
    const jpeg = bytes([0xff, 0xd8, 0xff, 0xe0, 0, 4, 1, 1, 0xff, 0xc2, 0, 11, 8, 0x04, 0xb0, 0x03, 0x20, 3, 1, 1, 1, 1]);
    assert.deepEqual(kindOf(jpeg), { type: "image/jpeg", width: 800, height: 1200 });
    assert.deepEqual(kindOf(bytes("RIFF", [0, 0, 0, 0], "WEBPVP8 ", [0, 0, 0, 0, 0, 0, 0, 0x9d, 0x01, 0x2a, 0x20, 0x03, 0xb0, 0x04])), { type: "image/webp", width: 800, height: 1200 });
    const bits = 799 | (1199 << 14), lossless = bytes("RIFF", [0, 0, 0, 0], "WEBPVP8L", [0, 0, 0, 0, 0x2f, bits & 255, (bits >> 8) & 255, (bits >> 16) & 255, bits >>> 24], Array(8).fill(0));
    assert.deepEqual(kindOf(lossless), { type: "image/webp", width: 800, height: 1200 });
    assert.deepEqual(kindOf(bytes("RIFF", [0, 0, 0, 0], "WEBPVP8X", [10, 0, 0, 0, 0, 0, 0, 0, 0x1f, 3, 0, 0xaf, 4, 0])), { type: "image/webp", width: 800, height: 1200 });
  });
  test("nothing else, also when it's cut off or moves", () => {
    for (const data of [new Uint8Array(0), bytes("<html><script>"), bytes("GIF89a", Array(30).fill(1)), bytes([0xff, 0xd8, 0xff, 0xe0, 0xff, 0xff]), bytes([0xff, 0xd8, 0xff, 0xe0, 0, 0, 0, 0, 0, 0, 0, 0]), png(40).slice(0, 20), png(100, 0, 10),
      bytes("RIFF", [0, 0, 0, 0], "WEBPVP8X", [10, 0, 0, 0, 2, 0, 0, 0, 0x1f, 3, 0, 0xaf, 4, 0])]) assert.equal(kindOf(data), null);
  });
});

describe("a new series", () => {
  test("only a confirmed author can make one", async () => {
    const s = go();
    for (const state of ["new", "asked", "more", "no", "out"]) assert.deepEqual(await (await author(s, `${state}@example.com`, state)).series(), { status: 403, error: "author" });
    assert.equal((await s.post("/api/author/series", SERIES)).status, 401);
    assert.equal((await (await author(s)).series()).status, 200);
  });
  test("not while uploading is closed, which it is until an admin opens it", async () => {
    const s = go(), ada = await author(s);
    s.sqlite.exec("DELETE FROM settings");
    assert.deepEqual(await ada.series(), { status: 503, error: "closed" });
    assert.equal((await ada.works()).open, false);
  });
  test("with everything a reader needs to know", async () => {
    const s = go(), ada = await author(s);
    for (const [name, value] of Object.entries({ title: " ", about: "", lang: "xx", genres: ["drama", "unknown"], status: "?", direction: "up", adult: "no", ai: null })) assert.deepEqual([name, (await ada.series({ [name]: value })).status], [name, 400]);
    assert.equal((await ada.series({ title: "x".repeat(101) })).status, 400);
    assert.equal((await ada.series({ genres: [] })).status, 200);
    const [one] = (await ada.works()).series;
    assert.deepEqual([one.title, one.genres, one.state, one.chapters], ["The Lighthouse", [], "ok", []]);
  });
  test("18+ only once an admin has switched it on", async () => {
    const s = go(), ada = await author(s);
    assert.deepEqual(await ada.series({ adult: true }), { status: 403, error: "adult" });
    const { id } = await ada.series();
    assert.equal((await ada.call("PUT", "series", { ...SERIES, id, adult: true })).error, "adult");
    s.set("adult", "true");
    assert.equal((await ada.series({ adult: true })).status, 200);
  });
  test("20 at most", async () => {
    const s = go(), ada = await author(s);
    for (let n = 0; n < 20; n++) assert.equal((await ada.series()).status, 200);
    assert.deepEqual(await ada.series(), { status: 429, error: "most" });
  });
  test("can be changed by its author, and nobody else", async () => {
    const { s, ada, series } = await published(), eve = await author(s, "eve@example.com");
    assert.equal((await ada.call("PUT", "series", { ...SERIES, id: series, title: "The Tower" })).status, 204);
    assert.deepEqual(await titles(s), ["The Tower"]);
    assert.deepEqual(await titles(s, "?q=tower"), ["The Tower"]);
    for (const [method, path, body] of [["PUT", "series", { ...SERIES, id: series }], ["DELETE", `series?id=${series}`], ["PUT", `cover?series=${series}`, png()], ["GET", `cover?series=${series}`], ["POST", "chapter", { series, number: 2, name: "", sizes: [200] }]]) {
      assert.deepEqual([path, (await eve.call(method, path, body)).status], [path, 404]);
    }
  });
  test("the cover has to be a picture of at most 1 MB", async () => {
    const s = go(), ada = await author(s), { id } = await ada.call("POST", "series", SERIES);
    assert.equal((await ada.call("PUT", `cover?series=${id}`, new Uint8Array(500))).error, "picture");
    assert.equal((await ada.call("PUT", `cover?series=${id}`, png(1.1 * MB))).error, "large");
    assert.equal((await ada.call("PUT", `cover?series=${id}`, png(5000))).status, 204);
    assert.equal(s.files.size, 1);
    assert.equal((await s.call(`/api/author/cover?series=${id}`, { token: ada.token })).headers.get("Content-Type"), "image/png");
  });
});

describe("sending a chapter", () => {
  test("has to be complete, and every page as large as it was said to be", async () => {
    const s = go(), ada = await author(s), { id: series } = await ada.series(), { id } = await ada.start(series);
    assert.equal((await ada.page(id, 1, png(200))).status, 204);
    assert.deepEqual(await ada.done(id), { status: 409, error: "missing" });
    assert.equal((await ada.page(id, 2, png(251))).error, "wrong");
    assert.equal((await ada.page(id, 3, png(250))).error, "wrong");
    assert.equal((await ada.page(id, 2, new Uint8Array(250))).error, "picture");
    assert.equal((await ada.page(id, 2, png(250, 20000, 20000))).error, "picture");
    assert.equal((await ada.page(id, 2, png(250))).status, 204);
    assert.deepEqual(await ada.done(id), { status: 200, state: "waiting" });
  });
  test("needs a cover first", async () => {
    const s = go(), ada = await author(s), { id: series } = await ada.call("POST", "series", SERIES);
    assert.deepEqual(await ada.chapter(series).then(({ status, error }) => [status, error]), [409, "cover"]);
  });
  test("30 MB at most, 200 pages, 5 MB a page", async () => {
    const s = go(), ada = await author(s), { id } = await ada.series();
    assert.equal((await ada.start(id, 1, Array(7).fill(5 * MB))).error, "large");
    assert.equal((await ada.start(id, 1, [5.1 * MB])).error, "large");
    assert.equal((await ada.start(id, 1, Array(201).fill(200))).error, "pages");
    for (const sizes of [[], [0], [-5], [1.5], ["200"], null]) assert.equal((await ada.start(id, 1, sizes)).status, 400);
    assert.equal((await ada.start(id, 1, Array(6).fill(5 * MB))).status, 200);
  });
  test("500 MB for an author, which is taken before anything is sent", async () => {
    const s = go(), ada = await author(s), { id } = await ada.series();
    for (let n = 1; n <= 16; n++) assert.equal((await ada.start(id, n, Array(6).fill(5 * MB))).status, 200);
    assert.deepEqual(await ada.start(id, 17, Array(6).fill(5 * MB)), { status: 507, error: "room" });
    assert.equal((await ada.works()).used, 481 * MB);
    assert.equal((await ada.start(id, 17, [5 * MB])).status, 200);
  });
  test("stops for everyone before the free 10 GB are used up", async () => {
    const s = go(), ada = await author(s), eve = await author(s, "eve@example.com"), { id } = await ada.series(), { id: other } = await eve.series();
    await ada.start(id, 1, [5 * MB]);
    s.sqlite.exec("UPDATE chapters SET size = 8995000000");
    assert.deepEqual(await eve.start(other, 1, [5 * MB]), { status: 507, error: "full" });
    assert.equal((await eve.start(other, 1, [2 * MB])).status, 200);
  });
  test("what couldn't be deleted is tried again the day after", async (t) => {
    t.mock.method(console, "error", () => {});
    const s = go(), ada = await author(s), { id: series } = await ada.series(), { id } = await ada.chapter(series, 1, [200]);
    const { delete: works } = s.env.PAGES;
    s.env.PAGES.delete = async () => { throw new Error("no"); };
    await ada.call("DELETE", `chapter?id=${id}`);
    s.wait(30 * DAY);
    await s.clean();
    const again = await admin(s);
    assert.equal((await again.get("works")).used, MB + 200);
    s.env.PAGES.delete = works;
    await s.clean();
    assert.equal((await again.get("works")).used, MB);
    assert.deepEqual([...s.files.keys()], [`cover/${series}`]);
  });
  test("30 chapters a day", async () => {
    const s = go(), ada = await author(s), { id } = await ada.series();
    for (let n = 1; n <= 30; n++) assert.equal((await ada.start(id, n, [200])).status, 200);
    assert.deepEqual(await ada.start(id, 31, [200]), { status: 429, error: "chapters" });
    s.wait(DAY);
    await s.post("/api/author/code", { email: "ada@example.com" });
    ada.token = (await json(await s.post("/api/author/login", { email: "ada@example.com", code: s.lastCode() }))).token;
    const next = await s.post("/api/author/chapter", { series: id, number: 31, name: "", sizes: [200] }, { token: ada.token });
    assert.equal(next.status, 200);
  });
  test("stops when too much was written today, and leaves the rest for signing in", async () => {
    const s = go(), ada = await author(s), { id } = await ada.series(), { id: chapter } = await ada.start(id);
    s.sqlite.exec("UPDATE days SET writes = 35000");
    for (const res of [await ada.page(chapter, 1, png(200)), await ada.start(id, 2), await ada.done(chapter), await ada.call("PUT", `cover?series=${id}`, png())]) assert.deepEqual(res, { status: 429, error: "everyone" });
    assert.equal((await s.post("/api/code", { email: "reader@example.com", new: true })).status, 204);
  });
  test("each number once in a series", async () => {
    const s = go(), ada = await author(s), { id } = await ada.series();
    assert.equal((await ada.chapter(id, 1.5)).state, "waiting");
    assert.deepEqual(await ada.start(id, 1.5), { status: 409, error: "there" });
    for (const number of [-1, "1", null, 100000, 1.123]) assert.equal((await ada.start(id, number)).status, 400);
  });
  test("starting a chapter again replaces the one that was cut off, and nothing else", async () => {
    const s = go(), ada = await author(s), { id: series } = await ada.series(), { id: old } = await ada.start(series, 2);
    await ada.page(old, 1, png(200));
    const again = await ada.chapter(series, 2, [300]);
    assert.equal(again.state, "waiting");
    assert.deepEqual((await ada.works()).series[0].chapters.map(({ id, state }) => [id, state]), [[again.id, "waiting"]]);
    assert.equal((await ada.page(old, 2, png(250))).status, 404);
    assert.deepEqual(await ada.start(series, 2), { status: 409, error: "there" });
    // One that there's no room for leaves the old one alone
    const { id: kept } = await ada.start(series, 3);
    s.sqlite.prepare("UPDATE chapters SET size = 499999000 WHERE id = ?").run(again.id);
    assert.equal((await ada.start(series, 3, [5000])).status, 507);
    assert.equal(s.sqlite.prepare("SELECT state FROM chapters WHERE id = ?").get(kept).state, "up");
  });
  test("one that was never finished is gone after a day", async () => {
    const s = go(), ada = await author(s), { id: series } = await ada.series(), { id } = await ada.start(series);
    await ada.page(id, 1, png(200));
    s.wait(23 * HOUR);
    await s.clean();
    assert.equal(s.count("chapters"), 1);
    s.wait(2 * HOUR);
    await s.clean();
    assert.deepEqual([s.count("chapters"), s.files.size], [0, 1]);
  });
  test("its pages can't be exchanged once it's finished", async () => {
    const { ada, chapter } = await published();
    assert.deepEqual(await ada.page(chapter, 1, png(200, 800, 1200, 9)), { status: 409, error: "changed" });
  });
  test("a page that arrives after the chapter was deleted doesn't stay", async () => {
    const s = go(), ada = await author(s), { id: series } = await ada.series(), { id } = await ada.start(series), { put } = s.env.PAGES;
    s.env.PAGES.put = async (...all) => { s.sqlite.exec("DELETE FROM chapters"); await put(...all); };
    assert.equal((await ada.page(id, 1, png(200))).status, 409);
    assert.deepEqual([...s.files.keys()], [`cover/${series}`]);
  });
});

describe("what an admin has to accept", () => {
  test("the first chapter of a new author waits, later ones don't", async () => {
    const s = go(), ada = await author(s), boss = await admin(s), { id: series } = await ada.series(), first = await ada.chapter(series, 1);
    assert.equal(first.state, "waiting");
    assert.deepEqual(await shelf(s), []);
    assert.equal((await ada.chapter(series, 2)).state, "waiting");
    const { waiting } = await boss.get("works");
    assert.deepEqual(waiting.map(({ number, title, pen, pages, first: isFirst }) => [number, title, pen, pages, isFirst]), [[1, "The Lighthouse", "ada", 2, true], [2, "The Lighthouse", "ada", 2, true]]);
    await boss.post("works/decide", { chapter: first.id, state: "open" });
    assert.deepEqual(await titles(s), ["The Lighthouse"]);
    assert.equal((await ada.chapter(series, 3)).state, "open");
    assert.equal((await ada.chapter((await ada.series({ title: "Another" })).id, 1)).state, "open");
    assert.deepEqual(await titles(s), ["Another", "The Lighthouse"]);
  });
  test("so does every 18+ series", async () => {
    const { s, ada, boss } = await published({ settings: { adult: "true" } }), { id: series } = await ada.series({ title: "Night", adult: true });
    const { id: chapter, state } = await ada.chapter(series);
    assert.equal(state, "waiting");
    await boss.post("works/decide", { chapter, state: "open" });
    assert.equal((await ada.chapter(series, 2)).state, "open");
    assert.deepEqual(await titles(s), ["The Lighthouse"]);
    assert.deepEqual(await titles(s, "?adult=1"), ["Night", "The Lighthouse"]);
    s.set("adult", "false");
    assert.deepEqual(await titles(s, "?adult=1"), ["The Lighthouse"]);
    assert.equal((await s.call(`/api/originals/pages?chapter=${chapter}`)).status, 404);
    assert.equal((await s.call(`/api/originals/page?chapter=${chapter}&n=1`)).status, 404);
  });
  test("a series that becomes 18+ waits again, and its author can't take the label off", async () => {
    const { s, ada, boss, series, chapter } = await published({ settings: { adult: "true" } });
    assert.equal((await ada.call("PUT", "series", { ...SERIES, id: series, adult: true })).status, 204);
    assert.deepEqual(await titles(s, "?adult=1"), []);
    assert.equal((await boss.get("works")).waiting[0].id, chapter);
    assert.deepEqual(await ada.call("PUT", "series", { ...SERIES, id: series, adult: false }), { status: 403, error: "label" });
  });
  test("the admin sees the pages, and nobody else does", async () => {
    const s = go(), ada = await author(s), eve = await author(s, "eve@example.com"), boss = await admin(s), { id: series } = await ada.series(), { id } = await ada.chapter(series);
    const page = await boss.raw(`page?chapter=${id}&n=2`);
    assert.deepEqual([page.status, page.headers.get("Content-Type"), (await page.arrayBuffer()).byteLength], [200, "image/png", 250]);
    assert.equal((await boss.raw(`cover?series=${series}`)).status, 200);
    assert.equal((await boss.raw(`page?chapter=${id}&n=3`)).status, 404);
    for (const path of [`/api/originals/page?chapter=${id}&n=1`, `/api/originals/cover?series=${series}`, `/api/originals/series?id=${series}`, `/api/originals/pages?chapter=${id}`]) assert.deepEqual([path, (await s.call(path)).status], [path, 404]);
    assert.equal((await s.call(`/api/author/page?chapter=${id}&n=1`, { token: eve.token })).status, 404);
    assert.equal((await s.call(`/api/author/page?chapter=${id}&n=1`, { token: ada.token })).status, 200);
    assert.equal((await s.call(`/api/admin/page?chapter=${id}&n=1`)).status, 401);
  });
  test("saying no needs a reason, which the author reads and gets by email", async () => {
    const s = go(), ada = await author(s), boss = await admin(s), { id: series } = await ada.series(), { id: chapter } = await ada.chapter(series);
    assert.equal((await boss.post("works/decide", { chapter, state: "no" })).status, 400);
    assert.equal((await boss.post("works/decide", { chapter, state: "no", note: "Page 2 <b>is</b> copied." })).status, 204);
    const [one] = (await ada.works()).series[0].chapters;
    assert.deepEqual([one.state, one.note], ["no", "Page 2 <b>is</b> copied."]);
    const mail = s.mails.at(-1);
    assert.deepEqual(mail.to, ["ada@example.com"]);
    assert.match(mail.html, /Page 2 &#60;b&#62;is/);
    assert.equal((await ada.start(series, 1)).status, 200);
    s.wait(31 * DAY);
    await s.clean();
    assert.equal(s.count("chapters"), 0);
  });
  test("two admins can't decide the same one twice", async () => {
    const { boss, chapter } = await published();
    assert.deepEqual(await boss.post("works/decide", { chapter, state: "open" }), { status: 409, error: "changed" });
  });
  test("an admin needs the right for it, which new admins don't have", async () => {
    const s = go(), boss = await admin(s);
    await boss.post("add", { email: "helper@example.com" });
    const helper = await admin(s, "helper@example.com");
    for (const path of ["works", "page?chapter=1&n=1", "cover?series=1", "work?series=1"]) assert.deepEqual([path, (await helper.get(path)).status], [path, 403]);
    for (const path of ["works/decide", "works/series", "works/adult", "works/reports"]) assert.deepEqual([path, (await helper.post(path, {})).status], [path, 403]);
    await boss.post("rights", { id: 1, rights: ["works"] });
    assert.equal((await helper.get("works")).status, 200);
  });
  test("everything an admin does is written down", async () => {
    const { s, boss, series, chapter } = await published({ settings: { adult: "true" } });
    await boss.post("works/decide", { chapter, state: "no", note: "Copied" });
    await boss.post("works/decide", { chapter, state: "open" });
    await boss.post("works/series", { series, state: "out", note: "Stolen" });
    await boss.post("works/series", { series, state: "ok" });
    await boss.post("works/adult", { series, adult: true });
    const log = s.sqlite.prepare("SELECT what, about, was, note FROM activity WHERE what LIKE 'work-%' ORDER BY id").all().map((one) => Object.values(one));
    const name = "The Lighthouse, chapter 1";
    assert.deepEqual(log, [["work-yes", name, "waiting", null], ["work-no", name, "open", "Copied"], ["work-yes", name, "no", null], ["work-out", "The Lighthouse", "ok", "Stolen"], ["work-back", "The Lighthouse", "out", null], ["work-adult", "The Lighthouse", "no", "yes"]]);
  });
  test("the first admin on the list hears of a chapter that waits", async () => {
    const s = go(), ada = await author(s), { id } = await ada.series();
    await ada.chapter(id);
    const mail = s.mails.at(-1);
    assert.deepEqual([mail.to, /The Lighthouse/.test(mail.subject)], [[BOSS], true]);
    await ada.chapter(id, 2);
    assert.equal(s.mails.at(-1), mail);
  });
});

describe("taking something away", () => {
  test("a whole series with one tap, and back again", async () => {
    const { s, ada, boss, series, chapter } = await published();
    assert.equal((await boss.post("works/series", { series, state: "out" })).status, 400);
    assert.equal((await boss.post("works/series", { series, state: "out", note: "Stolen" })).status, 204);
    assert.deepEqual(await shelf(s), []);
    for (const path of [`page?chapter=${chapter}&n=1`, `cover?series=${series}`, `series?id=${series}`, `pages?chapter=${chapter}`]) assert.equal((await s.call(`/api/originals/${path}`)).status, 404);
    assert.equal((await ada.works()).series[0].note, "Stolen");
    assert.deepEqual(await ada.start(series, 2), { status: 403, error: "out" });
    assert.equal((await ada.call("PUT", "series", { ...SERIES, id: series })).error, "out");
    await boss.post("works/series", { series, state: "ok" });
    assert.deepEqual(await titles(s), ["The Lighthouse"]);
    await boss.post("works/series", { series, state: "out", note: "Stolen" });
    s.wait(31 * DAY);
    await s.clean();
    assert.deepEqual([s.count("series"), s.count("chapters"), s.files.size], [0, 0, 0]);
  });
  test("a chapter that goes out without an admin has the date of that moment", async () => {
    const { s, ada, series } = await published(), before = Date.now() - 60000;
    assert.equal((await ada.chapter(series, 2)).state, "open");
    const { chapters } = await json(await s.call(`/api/originals/series?id=${series}`));
    assert.deepEqual(chapters.map(({ number }) => number), [2, 1]);
    for (const { at } of chapters) assert.ok(at >= before && at <= Date.now(), `at is ${at}`);
    assert.ok((await ada.works()).series[0].chapters.every(({ opened }) => opened >= before));
  });
  test("everything of an author who is shut out disappears at once", async () => {
    const { s, ada, boss } = await published();
    await boss.post("decide", { id: ada.id, state: "out", note: "Copied everything" });
    assert.deepEqual(await shelf(s), []);
    s.wait(31 * DAY);
    await s.clean();
    assert.deepEqual([s.count("series"), s.files.size], [0, 0]);
  });
});

describe("what an author deletes", () => {
  const gone = async (ada) => (await ada.works()).gone;
  const drop = (ada, kind, id) => ada.call("DELETE", `${kind}?id=${id}`), back = (ada, kind, id) => ada.call("POST", "back", { kind, id });

  test("a chapter stays for 30 days, without readers seeing it, and comes back as it was", async () => {
    const { s, ada, series, chapter } = await published(), now = Date.now(), { length } = [...s.files.keys()];
    await ada.chapter(series, 2);
    assert.deepEqual(await drop(ada, "chapter", chapter), { status: 200, until: now + 30 * DAY });
    assert.equal(s.files.size, length + 2);
    assert.deepEqual((await json(await s.call(`/api/originals/series?id=${series}`))).chapters.map(({ number }) => number), [2]);
    assert.equal((await s.call(`/api/originals/page?chapter=${chapter}&n=1`)).status, 404);
    assert.deepEqual(await gone(ada), [{ kind: "chapter", id: chapter, title: "The Lighthouse", number: 1, name: "", until: now + 30 * DAY }]);
    s.wait(29 * DAY);
    await s.clean();
    await ada.enter();
    assert.equal((await back(ada, "chapter", chapter)).status, 204);
    assert.deepEqual((await json(await s.call(`/api/originals/series?id=${series}`))).chapters.map(({ number }) => number), [2, 1]);
    assert.deepEqual([await gone(ada), (await back(ada, "chapter", chapter)).status, s.count("bin")], [[], 404, 0]);
  });
  test("a series comes back with its chapters, but not with one that was deleted before", async () => {
    const { s, ada, series, chapter } = await published(), { id: second } = await ada.chapter(series, 2);
    await drop(ada, "chapter", second);
    assert.equal((await drop(ada, "series", series)).status, 200);
    assert.deepEqual([await shelf(s), (await ada.works()).series], [[], []]);
    // The chapter can only come back into something, so it isn't offered by itself.
    assert.deepEqual((await gone(ada)).map(({ kind, id, title }) => [kind, id, title]), [["series", series, "The Lighthouse"]]);
    assert.equal((await back(ada, "chapter", second)).status, 404);
    assert.equal((await back(ada, "series", series)).status, 204);
    assert.deepEqual([await titles(s), (await ada.works()).series[0].chapters.map(({ id }) => id), (await gone(ada)).map(({ id }) => id)], [["The Lighthouse"], [chapter], [second]]);
  });
  test("is gone for good after 30 days, with its pages", async () => {
    const { s, ada, series, chapter } = await published();
    await ada.chapter(series, 2);
    await drop(ada, "chapter", chapter);
    s.wait(30 * DAY);
    await s.clean();
    assert.deepEqual([s.count("chapters"), s.count("bin"), s.files.size], [1, 0, 3]);
    await ada.enter();
    await drop(ada, "series", series);
    s.wait(30 * DAY);
    await s.clean();
    assert.deepEqual([...["series", "chapters", "bin"].map(s.count), s.files.size], [0, 0, 0, 0]);
  });
  test("goes with the account", async () => {
    const { s, ada, series, chapter } = await published();
    await ada.chapter(series, 2);
    await s.call("/api/author", { method: "DELETE", token: ada.token });
    s.sqlite.prepare("INSERT INTO bin SELECT 'chapter', id, state, ? FROM chapters WHERE id = ?").run(Date.now() + 20 * DAY, chapter);
    s.sqlite.prepare("INSERT INTO bin SELECT 'series', id, state, ? FROM series").run(Date.now() + 20 * DAY);
    s.sqlite.exec("UPDATE series SET state = 'gone'");
    s.wait(31 * DAY);
    await s.clean();
    assert.deepEqual([...["authors", "series", "chapters", "bin"].map(s.count), s.files.size], [0, 0, 0, 0, 0]);
  });
  test("a chapter that was never finished isn't worth keeping", async () => {
    const { s, ada, series } = await published(), { id } = await ada.start(series, 2), { size } = s.files;
    await ada.page(id, 1, png(200));
    assert.equal((await drop(ada, "chapter", id)).status, 204);
    assert.deepEqual([await gone(ada), s.count("chapters"), s.files.size], [[], 1, size]);
  });
  test("its number can be used again, and then it can't come back", async () => {
    const { ada, series, chapter } = await published();
    await drop(ada, "chapter", chapter);
    const { id } = await ada.chapter(series, 1);
    assert.deepEqual(await back(ada, "chapter", chapter), { status: 409, error: "there" });
    await ada.call("PUT", "chapter", { id, number: 1.5, name: "" });
    assert.equal((await back(ada, "chapter", chapter)).status, 204);
  });
  test("makes room for something else at once, and needs that room to come back", async () => {
    const s = go(), ada = await author(s), { id } = await ada.series(), full = Array(6).fill(5 * MB);
    for (let n = 1; n <= 16; n++) await ada.start(id, n, full);
    s.sqlite.exec("UPDATE chapters SET state = 'waiting'");
    await drop(ada, "chapter", 1);
    assert.equal((await ada.works()).used, 451 * MB);
    assert.equal((await ada.start(id, 17, full)).status, 200);
    assert.deepEqual(await back(ada, "chapter", 1), { status: 507, error: "room" });
    await drop(ada, "chapter", 2);
    assert.equal((await back(ada, "chapter", 1)).status, 204);
  });
  test("but not without end: twice the room of an author at most, with what was deleted", async () => {
    const s = go(), ada = await author(s), { id } = await ada.series();
    await ada.start(id, 1, [5 * MB]);
    s.sqlite.exec("UPDATE chapters SET state = 'waiting', size = 995000000");
    await drop(ada, "chapter", 1);
    assert.deepEqual(await ada.start(id, 2, [5 * MB]), { status: 507, error: "full" });
    assert.equal((await ada.start(id, 2, [3 * MB])).status, 200);
  });
  test("a deleted series takes none of the 20 places, and needs one to come back", async () => {
    const s = go(), ada = await author(s);
    for (let n = 0; n < 20; n++) await ada.series();
    await drop(ada, "series", 1);
    assert.equal((await ada.series()).status, 200);
    assert.deepEqual(await back(ada, "series", 1), { status: 429, error: "most" });
  });
  test("nobody else can bring it back, or see that it was there", async () => {
    const { s, ada, series } = await published(), eve = await author(s, "eve@example.com");
    await drop(ada, "series", series);
    assert.deepEqual([(await back(eve, "series", series)).status, await gone(eve), (await back(ada, "door", series)).status], [404, [], 400]);
  });
  test("no way around the admins: what waited still waits, and 18+ is looked at again", async () => {
    const { s, ada, boss, series, chapter } = await published({ settings: { adult: "true" } });
    await ada.chapter(series, 2);
    await drop(ada, "chapter", chapter);
    await ada.call("PUT", "series", { ...SERIES, id: series, adult: true });
    await back(ada, "chapter", chapter);
    assert.deepEqual((await boss.get("works")).waiting.map(({ number }) => number), [1, 2]);
    await boss.post("works/series", { series, state: "out", note: "Stolen" });
    s.wait(10 * DAY);
    await ada.enter();
    await drop(ada, "series", series);
    await back(ada, "series", series);
    assert.equal((await ada.works()).series[0].state, "out");
    // It was removed ten days ago, so it doesn't get another thirty.
    await drop(ada, "series", series);
    s.wait(20 * DAY);
    await s.clean();
    assert.equal(s.count("series"), 0);
  });
  test("an admin doesn't see what waits or was reported in it meanwhile", async () => {
    const { s, ada, boss, series } = await published({ settings: { adult: "true" } });
    await s.post("/api/originals/report", { series, reason: "copied" });
    await drop(ada, "series", series);
    const during = await boss.get("works");
    await back(ada, "series", series);
    const after = await boss.get("works");
    assert.deepEqual([during.reports.length, during.series.length, after.reports.length, after.series.length], [0, 0, 1, 1]);
  });
  test("an author hears of a deleted series by email, as someone else may have done it", async () => {
    const { s, ada, series } = await published();
    await drop(ada, "series", series);
    const mail = s.mails.at(-1);
    assert.deepEqual([mail.to, /The Lighthouse/.test(mail.subject), /\d{4}/.test(mail.subject)], [["ada@example.com"], true, true]);
    assert.ok(!/[{}]/.test(mail.subject + mail.text), mail.text);
  });
});

describe("deleting for good", () => {
  const files = (s) => s.files.size;
  test("a super admin sees what authors deleted, and can take it away at once", async () => {
    const { s, ada, boss, series, chapter } = await published(), now = Date.now();
    await ada.chapter(series, 2);
    await ada.call("DELETE", `chapter?id=${chapter}`);
    assert.deepEqual((await boss.get("works")).gone, [{ kind: "chapter", id: chapter, title: "The Lighthouse", pen: "ada", number: 1, name: "", pages: 2, size: 450, until: now + 30 * DAY }]);
    assert.equal((await boss.post("works/destroy", { kind: "chapter", id: chapter })).status, 204);
    assert.deepEqual([s.count("chapters"), s.count("bin"), files(s), (await ada.works()).gone], [1, 0, 3, []]);
    await ada.call("DELETE", `series?id=${series}`);
    assert.deepEqual((await boss.get("works")).gone.map(({ kind, size, pages }) => [kind, size, pages]), [["series", 450, 2]]);
    assert.equal((await boss.post("works/destroy", { kind: "series", id: series })).status, 204);
    assert.deepEqual([...["series", "chapters", "bin"].map(s.count), files(s)], [0, 0, 0, 0]);
    assert.deepEqual(s.sqlite.prepare("SELECT about, was FROM activity WHERE what = 'work-destroy' ORDER BY id").all().map(Object.values), [["The Lighthouse, chapter 1", "gone"], ["The Lighthouse", "gone"]]);
  });
  test("also a manga that an admin removed, but nothing that readers can see", async () => {
    const { s, boss, series, chapter } = await published();
    for (const body of [{ kind: "series", id: series }, { kind: "chapter", id: chapter }]) assert.equal((await boss.post("works/destroy", body)).status, 409);
    assert.equal((await boss.post("works/destroy", { kind: "settings", id: 1 })).status, 400);
    await boss.post("works/series", { series, state: "out", note: "Stolen" });
    assert.equal((await boss.post("works/destroy", { kind: "series", id: series })).status, 204);
    assert.deepEqual([...["series", "chapters"].map(s.count), files(s)], [0, 0, 0]);
  });
  test("other admins can't, and aren't told about it", async () => {
    const { s, ada, boss, series } = await published();
    await boss.post("add", { email: "helper@example.com" });
    await boss.post("rights", { id: 1, rights: ["works", "authors"] });
    await ada.call("DELETE", `series?id=${series}`);
    const helper = await admin(s, "helper@example.com");
    assert.equal("gone" in await helper.get("works"), false);
    assert.equal((await helper.post("works/destroy", { kind: "series", id: series })).status, 403);
    assert.equal((await helper.post("author/destroy", { id: ada.id })).status, 403);
    assert.equal(s.count("series"), 1);
  });
  test("an author's deleted account with everything in it, and only a deleted one", async () => {
    const { s, ada, boss } = await published(), eve = await author(s, "eve@example.com");
    await eve.chapter((await eve.series()).id);
    assert.equal((await boss.post("author/destroy", { id: ada.id })).status, 409);
    await s.call("/api/author", { method: "DELETE", token: ada.token });
    await s.call("/api/author", { method: "DELETE", token: eve.token });
    assert.equal((await boss.post("author/destroy", { id: ada.id })).status, 204);
    assert.deepEqual([...["authors", "series", "chapters", "leaving"].map(s.count), files(s)], [1, 1, 1, 1, 3]);
    assert.deepEqual(s.sqlite.prepare("SELECT about FROM activity WHERE what = 'destroy'").all().map(Object.values), [["ada"]]);
    assert.equal((await boss.post("author/destroy", { id: ada.id })).status, 409);
  });
  test("nothing of an author who comes back at that very moment", async () => {
    const { s, ada, boss, series } = await published();
    await ada.call("DELETE", `series?id=${series}`);
    await s.call("/api/author", { method: "DELETE", token: ada.token });
    s.before(() => s.sqlite.exec("DELETE FROM leaving"));
    assert.equal((await boss.post("author/destroy", { id: ada.id })).status, 409);
    assert.deepEqual(["authors", "series", "bin"].map(s.count), [1, 1, 1]);
    assert.equal(s.sqlite.prepare("SELECT COUNT(*) AS n FROM activity WHERE what = 'destroy'").get().n, 0);
  });
});

describe("reading", () => {
  test("the list, the series and its pages", async () => {
    const { s, ada, series, chapter } = await published();
    await ada.chapter(series, 2, [300]);
    const [one] = await shelf(s);
    assert.deepEqual([one.id, one.title, one.pen, one.lang, one.adult], [series, "The Lighthouse", "ada", "en", false]);
    const all = await json(await s.call(`/api/originals/series?id=${series}&in=de`));
    assert.deepEqual(all.genres, ["Drama", "Mystery"]);
    assert.deepEqual(all.chapters.map(({ number, pages }) => [number, pages]), [[2, 1], [1, 2]]);
    assert.ok(!JSON.stringify(all).includes("example.com"));
    assert.deepEqual(await json(await s.call(`/api/originals/pages?chapter=${chapter}`)), { status: 200, pages: 2 });
    const page = await s.call(`/api/originals/page?chapter=${chapter}&n=1`);
    assert.deepEqual([page.status, page.headers.get("X-Content-Type-Options"), page.headers.get("Content-Security-Policy")], [200, "nosniff", "default-src 'none'"]);
    assert.equal((await s.call(`/api/originals/cover?series=${series}`)).status, 200);
  });
  test("searching, filters, order and the next page", async () => {
    const { s, ada } = await published();
    // More than one author can have.
    for (let n = 1; n <= 34; n++) {
      s.sqlite.prepare("INSERT INTO series (author, title, about, lang, genres, status, direction, adult, ai, find, cover, since, made, updated) VALUES (?, ?, 'x', ?, ?, 'ongoing', 'rtl', 0, 0, ?, 1, 1, 1, ?)").run(ada.id, `Story ${n}`, n % 2 ? "fr" : "yo", n === 3 ? ",horror,drama," : ",drama,", `story ${n}`, n);
      s.sqlite.prepare("INSERT INTO chapters (series, number, name, sizes, size, state, made, since, opened, reads) VALUES ((SELECT MAX(id) FROM series), 1, '', '[200]', 200, 'open', 1, 1, 1, ?)").run(n === 9 ? 50 : 0);
    }
    const first = await json(await s.call("/api/originals")), second = await json(await s.call("/api/originals?page=2"));
    assert.deepEqual([first.series.length, first.more, second.series.length, second.more], [30, true, 5, false]);
    assert.deepEqual([first.series[0].title, first.series[1].title, second.series.at(-1).title], ["The Lighthouse", "Story 34", "Story 1"]);
    assert.deepEqual(await titles(s, "?genre=horror"), ["Story 3"]);
    assert.deepEqual(await titles(s, "?genre=horror&genre=mystery"), []);
    assert.deepEqual(await titles(s, "?q=STORY%207"), ["Story 7"]);
    assert.equal((await titles(s, "?q=ada")).length, 30);
    assert.deepEqual(await titles(s, "?q=%25"), []);
    assert.equal((await shelf(s, "?lang=fr")).filter((one) => one.lang === "fr").length, 17);
    assert.equal((await titles(s, "?sort=title"))[0], "Story 1");
    assert.equal((await titles(s, "?sort=read"))[0], "Story 9");
    assert.equal((await titles(s, "?sort=new"))[0], "Story 34");
    assert.deepEqual(await shelf(s, "?page=9"), []);
  });
  test("counts people and not how often they open it, without knowing who", async () => {
    const { s, ada, chapter } = await published(), open = (ip) => s.call(`/api/originals/pages?chapter=${chapter}`, { ip });
    for (const ip of ["2.2.2.2", "2.2.2.2", "3.3.3.3"]) await open(ip);
    assert.equal((await ada.works()).series[0].chapters[0].reads, 2);
    assert.ok(!JSON.stringify(s.sqlite.prepare("SELECT * FROM visits").all()).includes("2.2.2.2"));
  });
  test("stops for today before the free plan is used up, so that signing in and updates still work", async () => {
    const { s, chapter } = await published();
    await s.call(`/api/originals/pages?chapter=${chapter}`);
    s.sqlite.exec("UPDATE visits SET n = 60000 WHERE what = 'pages'");
    assert.deepEqual(await json(await s.call(`/api/originals/pages?chapter=${chapter}`)), { status: 429, error: "everyone" });
    s.wait(DAY);
    assert.equal((await s.call(`/api/originals/pages?chapter=${chapter}`)).status, 200);
  });
  test("the filters are in the reader's language", async () => {
    const { s } = await published(), { genres, adult } = await json(await s.call("/api/originals/about?in=fr"));
    assert.equal(adult, false);
    assert.equal(genres.find((one) => one.id === "comedy").name, "Comédie");
  });
  test("only languages that something is in can be chosen", async () => {
    assert.deepEqual((await json(await start().call("/api/originals/about"))).languages, []);
    const { s } = await published(), { languages } = await json(await s.call("/api/originals/about"));
    assert.deepEqual(languages, [(await json(await s.call("/api/originals"))).series[0].lang]);
  });
});

describe("reporting", () => {
  const report = async (s, body, ip) => json(await s.post("/api/originals/report", body, { ip }));
  test("reaches the admins, who can close it or remove the series", async () => {
    const { s, boss, series, chapter } = await published();
    assert.equal((await report(s, { series, chapter, reason: "copied", note: "It's mine." })).status, 204);
    assert.match(s.mails.at(-1).subject, /The Lighthouse/);
    const sent = s.mails.length;
    assert.equal((await report(s, { series, reason: "other" }, "4.4.4.4")).status, 204);
    assert.equal(s.mails.length, sent);
    const { reports } = await boss.get("works");
    assert.deepEqual(reports.map(({ series: id, title, all }) => [id, title, all.map((one) => [one.reason, one.note, one.number])]), [[series, "The Lighthouse", [["copied", "It's mine.", 1], ["other", "", null]]]]);
    assert.equal((await boss.post("works/reports", { series })).status, 204);
    assert.deepEqual((await boss.get("works")).reports, []);
    await report(s, { series, reason: "minors" }, "5.5.5.5");
    await boss.post("works/series", { series, state: "out", note: "Never" });
    assert.deepEqual((await boss.get("works")).reports, []);
  });
  test("once a day for a series from one place, ten in all, and only about what there is", async () => {
    const { s, series } = await published();
    await report(s, { series, reason: "copied" });
    await report(s, { series, reason: "copied" });
    assert.equal(s.count("reports"), 1);
    assert.equal((await report(s, { series: 99, reason: "copied" })).status, 404);
    assert.equal((await report(s, { series, reason: "boring" })).status, 400);
    assert.equal((await report(s, { series, reason: "copied", note: "x".repeat(501) })).status, 400);
    for (let n = 0; n < 12; n++) await report(s, { series, reason: "copied" });
    assert.equal((await report(s, { series, reason: "copied" })).status, 429);
  });
});

test("the two switches are among the settings of admins, both off at first", async () => {
  const s = start({ env: { ADMIN_EMAILS: BOSS } }), boss = await admin(s);
  let now = await boss.get("settings");
  assert.deepEqual([now.uploads, now.adult], [false, false]);
  for (const name of ["uploads", "adult"]) assert.equal((await boss.post("setting", { name, value: true })).status, 204);
  now = await boss.get("settings");
  assert.deepEqual([now.uploads, now.adult], [true, true]);
});
