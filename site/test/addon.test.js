import assert from "node:assert/strict";
import { beforeEach, describe, it } from "node:test";
import { start } from "./server.js";

const FILE = "/addon/transight-1.0.0-arm64-v8a.apk";
let server;
const bytes = async (res) => [...new Uint8Array(await res.arrayBuffer())];

describe("the translation add-on, which the app gets from here", () => {
  beforeEach(async () => {
    server = start();
    await server.env.PAGES.put("addon/transight-1.0.0-arm64-v8a.apk", new Uint8Array([1, 2, 3, 4, 5, 6]));
    await server.env.PAGES.put("chapter/secret/1.apk", new Uint8Array([9]));
  });
  it("is sent as an Android app, with its size", async () => {
    const res = await server.call(FILE);
    assert.equal(res.status, 200);
    assert.equal(res.headers.get("Content-Type"), "application/vnd.android.package-archive");
    assert.equal(res.headers.get("Content-Length"), "6");
    assert.equal(res.headers.get("Accept-Ranges"), "bytes");
    assert.ok(res.headers.get("ETag"));
    assert.deepEqual(await bytes(res), [1, 2, 3, 4, 5, 6]);
  });
  it("goes on where a broken download stopped", async () => {
    const res = await server.call(FILE, { headers: { Range: "bytes=4-" } });
    assert.equal(res.status, 206);
    assert.equal(res.headers.get("Content-Range"), "bytes 4-5/6");
    assert.equal(res.headers.get("Content-Length"), "2");
    assert.deepEqual(await bytes(res), [5, 6]);
  });
  it("answers a part that isn't there", async () => {
    const res = await server.call(FILE, { headers: { Range: "bytes=6-" } });
    assert.equal(res.status, 416);
    assert.equal(res.headers.get("Content-Range"), "bytes */6");
  });
  it("tells its size without being sent", async () => {
    const res = await server.call(FILE, { method: "HEAD" });
    assert.equal(res.status, 200);
    assert.equal(res.headers.get("Content-Length"), "6");
    assert.deepEqual(await bytes(res), []);
  });
  it("is the only thing that can be read this way", async () => {
    for (const path of ["/addon/other.apk", "/addon/../chapter/secret/1.apk", "/addon/%2e%2e/chapter/secret/1.apk", "/addon/..%2fchapter%2fsecret%2f1.apk"]) {
      assert.notDeepEqual(await bytes(await server.call(path)), [9], path);
    }
    assert.equal((await server.call("/addon/other.apk")).status, 404);
  });
  it("can't be changed from outside", async () => {
    assert.equal((await server.call(FILE, { method: "PUT", body: "x" })).status, 405);
    assert.equal((await server.call(FILE, { method: "DELETE" })).status, 405);
  });
  it("leaves the list of versions to the website's files", async () => {
    assert.equal(await (await server.call("/addon/transight.json")).text(), "a file");
  });
});
