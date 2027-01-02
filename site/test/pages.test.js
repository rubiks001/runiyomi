// What the author page does with files before they're sent, see website/zip.js and website/shrink.js.
import test, { describe } from "node:test";
import assert from "node:assert/strict";
import { pieces } from "../../website/shrink.js";
import { inOrder, isPicture, unzip } from "../../website/zip.js";

// Made with Python's zipfile, which has nothing to do with this code.
const COMIC = "UEsDBBQAAAAIAAOyIV4UbhaPCQAAAFAAAAANAAAAY2gvcGFnZTEwLmpwZytJzVMooSIGAFBLAwQUAAAACAADsiFe0PjhsQkAAABQAAAADAAAAGNoL3BhZ2UyLlBORyspz1cooSIGAFBLAwQUAAAACAADsiFeAAAAAAIAAAAAAAAAAwAAAGNoLwMAUEsDBBQAAAAIAAOyIV4rhCYSBgAAAAQAAAAQAAAAY2gvQ29taWNJbmZvLnhtbLOp0LcDAFBLAwQUAAAACAADsiFeHyiqZwQAAAACAAAAFwAAAF9fTUFDT1NYL2NoLy5fcGFnZTIucG5ny8sHAFBLAwQUAAAACAADsiFeHyiqZwQAAAACAAAADgAAAGNoLy5oaWRkZW4ucG5ny8sHAFBLAwQUAAAICAADsiFe9djFRgcAAAAFAAAAEQAAAGNoL1DDoWdpbmEgMy53ZWJwK8koSk0FAFBLAQIUAxQAAAAIAAOyIV4UbhaPCQAAAFAAAAANAAAAAAAAAAAAAACAAQAAAABjaC9wYWdlMTAuanBnUEsBAhQDFAAAAAgAA7IhXtD44bEJAAAAUAAAAAwAAAAAAAAAAAAAAIABNAAAAGNoL3BhZ2UyLlBOR1BLAQIUAxQAAAAIAAOyIV4AAAAAAgAAAAAAAAADAAAAAAAAAAAAEAD9QWcAAABjaC9QSwECFAMUAAAACAADsiFeK4QmEgYAAAAEAAAAEAAAAAAAAAAAAAAAgAGKAAAAY2gvQ29taWNJbmZvLnhtbFBLAQIUAxQAAAAIAAOyIV4fKKpnBAAAAAIAAAAXAAAAAAAAAAAAAACAAb4AAABfX01BQ09TWC9jaC8uX3BhZ2UyLnBuZ1BLAQIUAxQAAAAIAAOyIV4fKKpnBAAAAAIAAAAOAAAAAAAAAAAAAACAAfcAAABjaC8uaGlkZGVuLnBuZ1BLAQIUAxQAAAgIAAOyIV712MVGBwAAAAUAAAARAAAAAAAAAAAAAACAAScBAABjaC9Qw6FnaW5hIDMud2VicFBLBQYAAAAABwAHAKQBAABdAQAACQBhIGNvbW1lbnQ=", STORED = "UEsDBBQAAAAAAAOyIV4L+UNWBgAAAAYAAAAFAAAAYS5wbmdzdG9yZWRQSwECFAMUAAAAAAADsiFeC/lDVgYAAAAGAAAABQAAAAAAAAAAAAAAgAEAAAAAYS5wbmdQSwUGAAAAAAEAAQAzAAAAKQAAAAkAYSBjb21tZW50";
const file = (text) => new Blob([Buffer.from(text, "base64")]);
const read = async (all) => Promise.all(all.map(async ({ name, open }) => [name, await (await open()).text()]));

describe("opening a CBZ or ZIP", () => {
  test("gives its pictures in the order people number them", async () => {
    assert.deepEqual(await read(await unzip(file(COMIC))), [["page2.PNG", "two ".repeat(20)], ["page10.jpg", "ten ".repeat(20)], ["Página 3.webp", "three"]]);
    assert.deepEqual(await read(await unzip(file(STORED))), [["a.png", "stored"]]);
  });
  test("refuses what isn't one, is cut off or has nothing in it", async () => {
    const whole = Buffer.from(COMIC, "base64");
    for (const data of [Buffer.from("hello"), Buffer.alloc(0), whole.subarray(0, 200), whole.subarray(100), Buffer.from("PK\x05\x06" + "\0".repeat(18), "latin1")]) await assert.rejects(unzip(new Blob([data])), /zip/);
  });
  test("refuses a file that says it's small and isn't", async () => {
    const data = Buffer.from(COMIC, "base64"), at = data.indexOf(Buffer.from("PK\x01\x02", "latin1"));
    data.writeUInt32LE(5, at + 24);
    const all = await unzip(new Blob([data]));
    await assert.rejects(all.find((one) => one.name === "page10.jpg").open(), /zip/);
  });
});

test("names with numbers are sorted like people do it", () => {
  assert.deepEqual(["10.jpg", "9.jpg", "b.jpg", "1.jpg", "a2.jpg", "a10.jpg"].sort(inOrder), ["1.jpg", "9.jpg", "10.jpg", "a2.jpg", "a10.jpg", "b.jpg"]);
  assert.deepEqual(["a.JPG", "a.webp", "a.txt", "a", ".a.png", "a.avif"].map(isPicture), [true, true, false, false, false, true]);
});

describe("making a page smaller", () => {
  test("keeps small ones as they are and never makes one larger", () => {
    assert.deepEqual(pieces(800, 1200, 1440), [{ from: 0, take: 1200, width: 800, height: 1200 }]);
    assert.deepEqual(pieces(2880, 4000, 1440), [{ from: 0, take: 4000, width: 1440, height: 2000 }]);
  });
  test("cuts a long strip into parts without losing or repeating a line", () => {
    for (const [width, height] of [[800, 20000], [1600, 31007], [720, 9001], [1440, 4001]]) {
      const all = pieces(width, height, 1440);
      assert.ok(all.every((one) => one.height <= 4000 && one.height > 300), JSON.stringify(all));
      assert.equal(all[0].from, 0);
      all.forEach((one, at) => assert.equal(one.from + one.take, all[at + 1]?.from ?? height));
      const total = all.reduce((sum, one) => sum + one.height, 0);
      assert.ok(Math.abs(total - height * Math.min(1, 1440 / width)) <= all.length);
    }
  });
});
