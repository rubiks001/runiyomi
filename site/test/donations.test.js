// How people can give: only the super admins choose the ways, and everyone can see them.
import test, { describe } from "node:test";
import assert from "node:assert/strict";
import { HOUR, start } from "./server.js";

const BOSS = "boss@example.com", HELPER = "helper@example.com", LIST = { ADMIN_EMAILS: BOSS }, SITE = { Origin: "https://runiyomi.rubiks.website" };
const RIGHTS = ["authors", "analytics", "surveys", "messages", "schedule", "settings", "activity", "works"];
const COFFEE = { brand: "buymeacoffee", link: "https://buymeacoffee.com/rubiks", words: "coffee", on: true };

async function enter(s, email, ip) {
  await s.post("/api/admin/code", { email }, { headers: SITE, ip });
  const res = await s.post("/api/admin/login", { email, code: s.lastCode() }, { headers: SITE, ip }), headers = { ...SITE, Cookie: res.headers.get("Set-Cookie").split(";")[0] };
  return { send: (path, body) => s.post(`/api/admin/${path}`, body, { headers }), get: (path) => s.call(`/api/admin/${path}`, { headers }), see: async (path) => (await s.call(`/api/admin/${path}`, { headers })).json() };
}
async function open() {
  const s = start({ env: LIST }), boss = await enter(s, BOSS);
  const give = async (lang = "en") => (await s.call(`/api/donations?lang=${lang}`)).json();
  /** Saves on top of what is there now. */
  const save = async (ways, note = "") => boss.send("donations", { ways, note, seen: (await boss.see("donations")).seen });
  return { s, boss, give, save };
}
const reason = async (res) => [res.status, (await res.json().catch(() => ({}))).error];

describe("donations", () => {
  test("start empty, and the page still gets an answer", async () => {
    const { s, give } = await open();
    assert.deepEqual(await give(), { note: "", ways: [] });
    // A super admin looks at it right after changing something.
    assert.equal((await s.call("/api/donations")).headers.get("Cache-Control"), "no-store");
  });

  test("a way has a button in the language of whoever looks, and English where that is missing", async () => {
    const { give, save } = await open();
    assert.equal((await save([COFFEE], "Thank you!")).status, 204);
    assert.deepEqual(await give(), { note: "Thank you!", ways: [{ brand: "buymeacoffee", name: "Buy Me a Coffee", link: "https://buymeacoffee.com/rubiks", text: "Buy me a coffee" }] });
    assert.equal((await give("de")).ways[0].text, "Spendier mir einen Kaffee");
    for (const lang of ["xx", "", "constructor"]) assert.equal((await give(lang)).ways[0].text, "Buy me a coffee", lang);
  });

  test("they stay in their order, and one that is switched off is only there for the super admin", async () => {
    const { boss, give, save } = await open(), ways = [{ ...COFFEE, on: false }, { brand: "paypal", link: "https://paypal.me/rubiks", words: "ramen", on: true }, { brand: "paystack", link: "https://paystack.com/pay/runiyomi", words: "volume", on: true }];
    await save(ways);
    assert.deepEqual((await give()).ways.map(({ brand }) => brand), ["paypal", "paystack"]);
    assert.deepEqual((await boss.see("donations")).ways.map(({ brand, on }) => [brand, on]), [["buymeacoffee", false], ["paypal", true], ["paystack", true]]);
    await save([ways[2], ways[1]]);
    assert.deepEqual((await give()).ways.map(({ brand }) => brand), ["paystack", "paypal"]);
  });

  test("the words can be one’s own, and another website has a name of its own", async () => {
    const { give, save } = await open();
    await save([{ ...COFFEE, words: "own", own: "  Feed my   cat " }, { brand: "other", name: "My bank", link: "https://example.com/give?to=1", words: "server", on: true }]);
    const { ways } = await give("fr");
    assert.equal(ways[0].text, "Feed my cat");
    assert.deepEqual([ways[1].name, ways[1].link], ["My bank", "https://example.com/give?to=1"]);
  });

  test("a link has to belong to the service, and can be typed without https://", async () => {
    const { s, save, give } = await open(), to = async (brand, link) => reason(await save([{ brand, name: "Mine", link, words: "coffee", on: true }]));
    for (const [brand, link] of [["paypal", "https://paypal.me.example.com/a"], ["paypal", "https://notpaypal.com/a"], ["paypal", "http://paypal.me/a"], ["patreon", "https://ko-fi.com/a"], ["paypal", "https://me:pw@paypal.me/a"], ["other", "javascript:alert(1)"], ["other", "nothing"], ["other", ""], ["other", `https://example.com/${"a".repeat(300)}`], ["paypal", null]]) {
      assert.deepEqual(await to(brand, link), [400, "way-link"], `${brand} ${link}`);
    }
    // The front page of a service isn't anyone's own.
    for (const [brand, link] of [["patreon", "https://www.patreon.com/"], ["github", "https://github.com/rubiks001"]]) assert.deepEqual(await to(brand, link), [400, "way-link"], link);
    assert.equal(s.count("settings"), 0);
    for (const [brand, link, now] of [["paypal", "paypal.me/rubiks", "https://paypal.me/rubiks"], ["stripe", "https://buy.stripe.com/abc", "https://buy.stripe.com/abc"], ["github", "github.com/sponsors/rubiks001", "https://github.com/sponsors/rubiks001"], ["paystack", "https://paystack.shop/pay/x", "https://paystack.shop/pay/x"]]) {
      assert.deepEqual(await to(brand, link), [204, undefined], link);
      assert.equal((await give()).ways[0].link, now);
    }
  });

  test("nothing half filled in is saved", async () => {
    const { s, save } = await open();
    for (const [way, why] of [[{ ...COFFEE, brand: "constructor" }, "wrong"], [{ ...COFFEE, words: "constructor" }, "wrong"], [{ ...COFFEE, on: "yes" }, "wrong"], [null, "wrong"], [{ ...COFFEE, words: "own", own: " " }, "way-words"], [{ ...COFFEE, words: "own", own: "a".repeat(41) }, "way-words"], [{ ...COFFEE, brand: "other", link: "https://example.com/a" }, "way-name"]]) {
      assert.deepEqual(await reason(await save([way])), [400, why], JSON.stringify(way));
    }
    for (const all of [Array(13).fill(COFFEE), "x", null]) assert.deepEqual(await reason(await save(all)), [400, "wrong"]);
    assert.deepEqual(await reason(await save([], "a".repeat(301))), [400, "donation-note"]);
    assert.deepEqual(await reason(await save([], 1)), [400, "donation-note"]);
    assert.equal(s.count("settings"), 0);
  });

  test("whoever saves on top of something newer gets to see that first", async () => {
    const { boss, save, give } = await open(), { seen } = await boss.see("donations");
    await save([COFFEE]);
    assert.deepEqual(await reason(await boss.send("donations", { ways: [], note: "", seen })), [409, "changed"]);
    assert.equal((await give()).ways.length, 1);
  });

  test("only super admins see and change them, whatever rights someone has", async () => {
    const { s, boss } = await open();
    await boss.send("add", { email: HELPER });
    await boss.send("rights", { id: 1, rights: RIGHTS });
    s.wait(HOUR);
    const helper = await enter(s, HELPER, "3.3.3.3");
    assert.equal((await helper.get("settings")).status, 200);
    assert.equal((await helper.get("donations")).status, 403);
    assert.equal((await helper.send("donations", { ways: [], note: "", seen: "" })).status, 403);
    assert.equal((await helper.send("setting", { name: "donations", value: { ways: [], note: "" } })).status, 400);
    assert.doesNotMatch(JSON.stringify(await helper.see("settings")), /donation/i);
    assert.equal((await s.call("/api/admin/donations")).status, 401);
  });

  test("changes are in the activity, and no change isn't", async () => {
    const { boss, save } = await open();
    await save([COFFEE]);
    await save([COFFEE]);
    await save([{ ...COFFEE, on: false }], "Hi");
    const { entries } = await boss.see("log");
    assert.deepEqual(entries.slice(0, 3).map(({ what, about, was, note }) => [what, about, was, note]), [
      ["setting", "Donation page", "Buy Me a Coffee https://buymeacoffee.com/rubiks", "Buy Me a Coffee https://buymeacoffee.com/rubiks (off), with a message"], ["setting", "Donation page", "Empty", "Buy Me a Coffee https://buymeacoffee.com/rubiks"], ["in", null, null, null]]);
  });

  test("every service and every button is there to choose from, in all languages", async () => {
    const { boss, save, give } = await open(), { brands, buttons } = await boss.see("donations");
    for (const id of ["paystack", "flutterwave", "selar", "paypal", "stripe", "patreon", "kofi", "buymeacoffee", "github", "opencollective", "liberapay", "other"]) assert.ok(brands.some((one) => one.id === id && one.name && one.example), id);
    assert.ok(buttons.length >= 8);
    for (const { id, text } of buttons) {
      assert.equal((await save([{ ...COFFEE, words: id }])).status, 204, id);
      const said = await Promise.all(["en", "ar", "de", "es", "fr", "id", "ja", "ko", "pt", "ru", "zh"].map(async (lang) => (await give(lang)).ways[0].text));
      assert.equal(said[0], text);
      assert.equal(new Set(said).size, 11, `${id}: ${said}`);
      assert.ok(said.every((one) => one.length <= 40), `${id}: ${said}`);
    }
  });

  test("there is room for as many ways as the page offers, with the longest words and links", async () => {
    const { give, save } = await open(), link = `https://paystack.com/pay/${"a".repeat(270)}`;
    const ways = Array.from({ length: 12 }, () => ({ brand: "other", name: "\u0645".repeat(40), link, words: "own", own: "\u0634".repeat(40), on: true }));
    assert.equal((await save(ways, "\u0634".repeat(300))).status, 204);
    assert.equal((await give()).ways.length, 12);
  });

  test("the example of a service is a link that fits it", async () => {
    const { boss, save } = await open();
    for (const { id, example } of (await boss.see("donations")).brands) assert.equal((await save([{ brand: id, name: "Mine", link: example, words: "coffee", on: true }])).status, 204, id);
  });
});
