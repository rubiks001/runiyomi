import test, { describe } from "node:test";
import assert from "node:assert/strict";
import { compare, csv, inside, parts, span, steps, top, total } from "../../website/report.js";

describe("a table for a spreadsheet", () => {
  test("keeps commas, quotes and line breaks in their cell", () => {
    assert.equal(csv([["Name", "Count"], ['A "b", c\nd', 3]]), '\ufeff"Name","Count"\r\n"A ""b"", c\nd",3\r\n');
  });
  test("what someone wrote is never run as a formula", () => {
    for (const start of ["=", "+", "-", "@", "\t", "\r"]) assert.ok(csv([[`${start}HYPERLINK("x")`]]).startsWith(`\ufeff"'${start}`), JSON.stringify(start));
    assert.equal(csv([[-3, null, undefined]]), "\ufeff-3,\"\",\"\"\r\n");
  });
});

describe("the days a report is about", () => {
  test("the last days, today included, and as many before them", () => {
    assert.deepEqual(span("7", "2027-01-10"), { from: "2027-01-04", to: "2027-01-10", before: { from: "2026-12-28", to: "2027-01-03" }, by: "day" });
  });
  test("a year goes by month", () => {
    const year = span("365", "2027-01-10");
    assert.deepEqual([year.by, year.from], ["month", "2026-02-01"]);
  });
  test("all time starts with the first day there is, and has nothing before it", () => {
    assert.deepEqual(span("all", "2027-01-10", "2026-12-30"), { from: "2026-12-30", to: "2027-01-10", before: null, by: "day" });
    assert.equal(span("all", "2027-01-10", "2026-01-30").by, "month");
    assert.equal(span("all", "2027-01-10").from, "2027-01-10");
  });
});

describe("the sums", () => {
  const rows = [{ day: "2026-12-31", version: "0.9.0", n: 2 }, { day: "2027-01-02", version: "0.10.0", n: 3 }, { day: "2027-01-02", version: "0.9.0", n: 1 }];
  test("count what is inside", () => assert.equal(total(inside(rows, { from: "2027-01-01", to: "2027-01-02" })), 4));
  test("have a step for each day, empty ones too", () => {
    assert.deepEqual(steps(rows, { from: "2026-12-31", to: "2027-01-02", by: "day" }), [{ at: "2026-12-31", n: 2 }, { at: "2027-01-01", n: 0 }, { at: "2027-01-02", n: 4 }]);
  });
  test("have a step for each month", () => {
    assert.deepEqual(steps(rows, { from: "2026-11-15", to: "2027-01-02", by: "month" }), [{ at: "2026-11", n: 0 }, { at: "2026-12", n: 2 }, { at: "2027-01", n: 4 }]);
  });
  test("put the largest part first, and the unknown one last", () => {
    assert.deepEqual(parts(rows, "version"), [["0.10.0", 3], ["0.9.0", 3]]);
    assert.deepEqual(parts([{ c: null, n: 9 }, { c: "NG", n: 1 }, { c: "DE", n: 2 }], "c"), [["DE", 2], ["NG", 1], [null, 9]]);
  });
  test("say how it compares, in words", () => {
    const s = span("7", "2027-01-10");
    assert.equal(compare(5, 3, s), "2 more than the 7 days before");
    assert.equal(compare(1, 3, s), "2 fewer than the 7 days before");
    assert.equal(compare(3, 3, s), "Same as the 7 days before");
    assert.equal(compare(3, 0, span("all", "2027-01-10")), "Since the start");
    assert.match(compare(3, 0, span("365", "2027-01-10")), /^3 more than the 12 months before$/);
  });
  test("a scale ends on a number that is easy to halve", () => assert.deepEqual([0, 3, 7, 11, 21, 90, 250].map(top), [2, 4, 8, 20, 30, 100, 300]));
});
