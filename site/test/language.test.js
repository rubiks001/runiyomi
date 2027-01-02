import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { start } from "./server.js";
import worker from "../worker.js";

const SITE = "https://runiyomi.rubiks.website", BROWSER = "Mozilla/5.0 (Linux; Android 15) Mobile Safari";
const visit = (env, path, headers = {}) => worker.fetch(new Request(SITE + path, { headers: { "User-Agent": BROWSER, ...headers } }), env, {});

describe("the language of a page", () => {
  for (const page of ["/", "/privacy/", "/terms/", "/donate/", "/report/", "/account/", "/authors/", "/originals/", "/faq/"]) {
    it(`${page} goes to the visitor's language`, async () => {
      const { env } = start(), res = await visit(env, page, { "Accept-Language": "de-AT,en;q=0.5" });
      assert.equal(res.status, 302);
      assert.equal(res.headers.get("Location"), `/de${page}`);
    });
    it(`${page} stays English for who reads English, and for search engines`, async () => {
      const { env } = start();
      assert.equal((await visit(env, page, { "Accept-Language": "en" })).status, 200);
      assert.equal((await visit(env, page, { "Accept-Language": "de", "User-Agent": "Googlebot" })).status, 200);
    });
    it(`${page} remembers the language chosen in the menu`, async () => {
      const { env } = start(), res = await visit(env, `${page}?lang=ja&x=1`);
      assert.equal(res.headers.get("Location"), `/ja${page}?x=1`);
      assert.match(res.headers.get("Set-Cookie"), /^lang=ja;/);
      assert.equal((await visit(env, page, { Cookie: "lang=ja", "Accept-Language": "de" })).headers.get("Location"), `/ja${page}`);
      const english = await visit(env, `${page}?lang=en`);
      assert.equal(english.headers.get("Location"), page);
    });
  }
  it("a page that names its language is served as it is", async () => {
    const { env } = start();
    assert.equal((await visit(env, "/fr/privacy/", { "Accept-Language": "de" })).status, 200);
  });
});
