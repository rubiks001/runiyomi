import test, { describe } from "node:test";
import assert from "node:assert/strict";
import { start } from "./server.js";

const PHONE = "Mozilla/5.0 (Linux; Android 15; Pixel) Mobile";
const get = (s, country, { ip = "1.1.1.1", version = "0.16.0" } = {}) =>
  s.call(`/downloads/runiyomi-${version}-arm64.apk`, { ip, headers: { "User-Agent": PHONE }, cf: country === undefined ? undefined : { country, city: "Lagos", region: "Lagos" } });
const rows = (s) => s.sqlite.prepare("SELECT * FROM downloads").all();

async function numbers(s) {
  const origin = "https://runiyomi.rubiks.website";
  const enter = await s.call("/counts", { method: "POST", body: "password=letmein", headers: { Origin: origin, "Content-Type": "application/x-www-form-urlencoded" } });
  const res = await s.call("/counts", { headers: { Cookie: enter.headers.get("Set-Cookie").split(";")[0] } });
  return (await res.text()).replace(/<style>[^]*?<\/style>|<svg[^]*?<\/svg>/g, "").replace(/<[^>]+>/g, " ").replace(/\s+/g, " ");
}

describe("the country of a download", () => {
  test("is kept, and nothing more exact than that", async () => {
    const s = start();
    assert.equal(await (await get(s, "NG")).text(), "a file");
    assert.equal(rows(s).length, 1);
    assert.equal(rows(s)[0].country, "NG");
    for (const secret of ["Lagos", "1.1.1.1"]) assert.ok(!JSON.stringify(rows(s)).includes(secret), secret);
  });

  test("stays empty when it isn't known or hidden, and the download still counts", async () => {
    const s = start();
    for (const [i, country] of [undefined, null, "XX", "T1", "<b>"].entries()) await get(s, country, { ip: `1.1.1.${i}` });
    assert.deepEqual(rows(s).map((row) => row.country), [null, null, null, null, null]);
  });

  test("doesn't make the same device count twice", async () => {
    const s = start();
    await get(s, "NG");
    await get(s, "GH");
    assert.deepEqual(rows(s).map((row) => row.country), ["NG"]);
  });

  test("is on the page with the numbers by name, most downloads first", async () => {
    const s = start({ env: { COUNTS_PASSWORD: "letmein" } });
    await get(s, "JP", { ip: "1.1.1.1" });
    await get(s, "NG", { ip: "1.1.1.2" });
    await get(s, "NG", { ip: "1.1.1.3" });
    await get(s, undefined, { ip: "1.1.1.4" });
    assert.match(await numbers(s), /Countries Nigeria 2 Japan 1 Not known 1 /);
  });

  test("downloads from before it was kept are still counted on the page", async () => {
    const s = start({ env: { COUNTS_PASSWORD: "letmein" } });
    s.sqlite.exec("INSERT INTO downloads (mark, version, file, device, via, day) VALUES ('a', '0.14.0', 'arm64', 'phone', 'app', '2027-01-01')");
    assert.match(await numbers(s), /1 Total .*Countries Not known 1 /);
  });
});

describe("a link to an older version", () => {
  // As on the website: only the files of the newest version are there.
  const files = { "/releases.json": { platforms: [{ id: "android", files: [{ arch: "arm64", url: "/downloads/runiyomi-1.0.0-arm64.apk" }, { arch: "arm32", url: "/downloads/runiyomi-1.0.0-arm32.apk" }] }, { id: "ios", files: [] }] } };
  const site = (only = files) => ({ fetch: async (asked) => {
    const { pathname } = new URL(asked.url ?? asked);
    if (only[pathname]) return Response.json(only[pathname]);
    return pathname.startsWith("/downloads/runiyomi-1.0.0-") && only === files ? new Response("the newest") : new Response("no such page", { status: 404 });
  } });
  const ask = (s, path) => s.call(path, { headers: { "User-Agent": PHONE } });

  test("goes to the newest one for the same phone, and keeps what it's counted by", async () => {
    const s = start({ env: { ASSETS: site() } });
    for (const arch of ["arm64", "arm32"]) {
      const res = await ask(s, `/downloads/runiyomi-0.19.0-${arch}.apk?via=app&on=phone`);
      assert.equal(res.status, 302);
      assert.equal(new URL(res.headers.get("Location"), "https://runiyomi.rubiks.website").href, `https://runiyomi.rubiks.website/downloads/runiyomi-1.0.0-${arch}.apk?via=app&on=phone`);
    }
    assert.equal(rows(s).length, 0);
    assert.equal(await (await ask(s, "/downloads/runiyomi-1.0.0-arm64.apk")).text(), "the newest");
    assert.deepEqual(rows(s).map((row) => row.version), ["1.0.0"]);
  });

  test("isn't made up, and never goes in circles", async () => {
    const s = start({ env: { ASSETS: site() } });
    for (const path of ["/downloads/", "/downloads/other.apk", "/downloads/runiyomi-0.19.0-x86.apk", "/downloads/runiyomi-0.19.0-arm64.apk.exe"]) assert.equal((await ask(s, path)).status, 404, path);
    const broken = start({ env: { ASSETS: site({ "/releases.json": files["/releases.json"] }) } });
    assert.equal((await ask(broken, "/downloads/runiyomi-1.0.0-arm64.apk")).status, 404);
    const empty = start({ env: { ASSETS: site({}) } });
    assert.equal((await ask(empty, "/downloads/runiyomi-0.19.0-arm64.apk")).status, 404);
  });
});
