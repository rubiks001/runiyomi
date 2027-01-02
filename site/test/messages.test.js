// Messages from admins to everyone who uses the app.
import test, { describe } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { LOOKS, READY } from "../../website/message-words.js";
import { LANGUAGES } from "../worker.js";
import { DAY, HOUR, start } from "./server.js";

const BOSS = "boss@example.com", SITE = { Origin: "https://runiyomi.rubiks.website" };
// The pretend day is 10 January 2027.
const HELLO = { words: { en: { title: "Hello", text: "We were away for a moment.\nSorry!" }, de: { title: "Hallo", text: "Wir waren kurz weg." } }, link: "", starts: "2027-01-10", ends: "2027-01-12" };

async function open() {
  const s = start({ env: { ADMIN_EMAILS: BOSS } });
  await s.post("/api/admin/code", { email: BOSS }, { headers: SITE });
  const res = await s.post("/api/admin/login", { email: BOSS, code: s.lastCode() }, { headers: SITE }), headers = { ...SITE, Cookie: res.headers.get("Set-Cookie").split(";")[0] };
  s.sqlite.exec("UPDATE admins SET expires = 9e15");
  return {
    s, send: (path, body) => s.post(`/api/admin/${path}`, body, { headers }), see: async (path) => (await s.call(`/api/admin/${path}`, { headers })).json(),
    shown: async (lang = "en") => (await (await s.call(`/api/today?lang=${lang}`)).json()).messages,
  };
}
const reason = async (res) => [res.status, (await res.json().catch(() => ({}))).error];

describe("a message", () => {
  test("reaches the app in its language, and in English where that is missing", async () => {
    const { send, shown } = await open();
    assert.equal((await send("message", HELLO)).status, 204);
    assert.deepEqual(await shown("de"), [{ id: 1, title: "Hallo", text: "Wir waren kurz weg.", link: null }]);
    assert.deepEqual(await shown("fr"), [{ id: 1, title: "Hello", text: "We were away for a moment.\nSorry!", link: null }]);
  });

  test("is only there between its days", async () => {
    const { s, send, shown } = await open();
    await send("message", { ...HELLO, starts: "2027-01-11" });
    assert.deepEqual(await shown(), []);
    s.wait(DAY);
    assert.equal((await shown()).length, 1);
    s.wait(2 * DAY);
    assert.deepEqual(await shown(), []);
  });

  test("can be stopped, and then taken away", async () => {
    const { s, send, see, shown } = await open();
    await send("message", HELLO);
    assert.deepEqual(await reason(await send("message/remove", { id: 1 })), [409, "message-open"]);
    assert.equal((await send("message/end", { id: 1 })).status, 204);
    assert.deepEqual(await shown(), []);
    assert.equal((await see("messages")).messages[0].open, false);
    assert.deepEqual(await reason(await send("message/end", { id: 1 })), [409, "changed"]);
    assert.equal((await send("message/remove", { id: 1 })).status, 204);
    assert.equal(s.count("messages"), 0);
    assert.deepEqual((await see("log")).entries.slice(0, 3).map(({ what, about }) => [what, about]), [["message-remove", "Hello"], ["message-end", "Hello"], ["message-add", "Hello"]]);
  });

  test("can lead to a website, but only a safe one", async () => {
    const { send, shown } = await open();
    for (const link of ["http://example.com", "javascript:alert(1)", "https://me:secret@example.com", "runiyomi", 5]) assert.deepEqual(await reason(await send("message", { ...HELLO, link })), [400, "link"], String(link));
    await send("message", { ...HELLO, link: " https://runiyomi.rubiks.website/terms/ " });
    assert.equal((await shown())[0].link, "https://runiyomi.rubiks.website/terms/");
  });

  test("needs a title and a text in English, and both in every other language", async () => {
    const { s, send } = await open(), { en } = HELLO.words;
    for (const words of [undefined, null, {}, { de: en }, { en: { title: "", text: "x" } }, { en: { title: "x", text: " " } }, { en: { title: "x".repeat(81), text: "x" } }, { en: { title: "x", text: "x".repeat(1001) } }, { en, de: { title: "Hallo" } }, { en, xx: en }]) {
      assert.deepEqual(await reason(await send("message", { ...HELLO, words })), [400, "message"], JSON.stringify(words)?.slice(0, 60));
    }
    for (const [starts, ends] of [["2027-01-09", "2027-01-12"], ["2027-01-12", "2027-01-11"], ["2027-01-10", "2028-01-12"], ["soon", "2027-01-12"], [undefined, undefined]]) assert.deepEqual(await reason(await send("message", { ...HELLO, starts, ends })), [400, "dates"]);
    assert.equal(s.count("messages"), 0);
  });

  test("can have a look of its own, which older versions of the app just don't know", async () => {
    const { s, send, see, shown } = await open();
    await send("message", { ...HELLO, look: "newyear" });
    assert.deepEqual(await shown("de"), [{ id: 1, title: "Hallo", text: "Wir waren kurz weg.", link: null, look: "newyear" }]);
    const [one] = (await see("messages")).messages;
    assert.equal(one.look, "newyear");
    assert.deepEqual(one.words, HELLO.words);
    for (const look of ["nonsense", 5, null, {}]) assert.deepEqual(await reason(await send("message", { ...HELLO, look })), [400, "look"], String(look));
    assert.equal(s.count("messages"), 1);
  });

  test("is plain when nobody chose a look", async () => {
    const { send, see } = await open();
    await send("message", { ...HELLO, look: "plain" });
    assert.equal((await see("messages")).messages[0].look, "plain");
  });

  test("isn't one of many at the same time", async () => {
    const { send, shown } = await open();
    for (let i = 0; i < 5; i++) assert.equal((await send("message", HELLO)).status, 204);
    assert.deepEqual(await reason(await send("message", HELLO)), [429, "messages"]);
    assert.deepEqual((await shown()).map(({ id }) => id), [1, 2, 3, 4, 5]);
  });
});

test("an admin needs the right for it, which a new one doesn't have", async () => {
  const { s, send } = await open(), mail = "helper@example.com";
  await send("add", { email: mail });
  s.wait(HOUR);
  await s.post("/api/admin/code", { email: mail }, { headers: SITE, ip: "3.3.3.3" });
  const res = await s.post("/api/admin/login", { email: mail, code: s.lastCode() }, { headers: SITE, ip: "3.3.3.3" }), headers = { ...SITE, Cookie: res.headers.get("Set-Cookie").split(";")[0] };
  const all = [["GET", "messages"], ["POST", "message", HELLO], ["POST", "message/end", { id: 1 }], ["POST", "message/remove", { id: 1 }]], go = ([method, path, body]) => s.call(`/api/admin/${path}`, { method, body, headers });
  for (const one of all) assert.equal((await go(one)).status, 403, one[1]);
  await send("rights", { id: 1, rights: ["messages"] });
  for (const one of all) assert.ok((await go(one)).status < 300, one[1]);
});

test("the app is told when to ask again, so that the website is never asked too often", async () => {
  const { s } = await open(), { again } = await (await s.call("/api/today")).json();
  assert.ok(again >= 600 && again <= 3600);
});

describe("the ready messages", () => {
  test("can all be sent as they are, in every language", async () => {
    const { s, send } = await open();
    for (const { name, look, words } of READY) {
      assert.deepEqual(Object.keys(words).sort(), [...LANGUAGES].sort(), name);
      assert.ok(LOOKS.some(([id]) => id === look), name);
      assert.equal((await send("message", { ...HELLO, words, look })).status, 204, name);
    }
    assert.equal(s.count("messages"), READY.length);
  });

  test("are the same in the app", () => {
    const app = JSON.parse(readFileSync(new URL("../../android/app/src/main/assets/desk/messages.json", import.meta.url), "utf8"));
    assert.deepEqual(app, { looks: LOOKS.map(([id, name]) => ({ id, name })), ready: READY });
  });
});
