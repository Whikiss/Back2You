import test from "node:test";
import assert from "node:assert/strict";
import { latestPublished, toBoardItem, uploadItemPhoto } from "../src/demo/service.js";

test("database records preserve local time and stable string identifiers", () => {
  const item = toBoardItem({ id: 9, title: "黑色耳机", occurredAt: "2026-12-17T12:00:00", createdAt: "2026-12-18T21:00:00" });
  assert.equal(item.id, "9");
  assert.equal(item.time, "12-17 12:00");
  assert.equal(item.art, "headphones");
  assert.equal(toBoardItem({ id: 10, title: "保温杯", createdAt: "2026-12-18T21:00:00" }).art, "box");
});

test("latestPublished keeps only the six newest records in descending publish order", () => {
  const records = Array.from({ length: 9 }, (_, index) => ({
    id: String(index + 1),
    createdAt: `2026-12-${String(index + 1).padStart(2, "0")}T12:00:00`,
  }));
  const result = latestPublished(records);
  assert.equal(result.length, 6);
  assert.deepEqual(result.map((item) => item.id), ["9", "8", "7", "6", "5", "4"]);
  assert.equal(records[0].id, "1", "sorting must not mutate the store order");
});

test("photo uploads obtain CSRF and send multipart content with session cookies", async t => {
  const calls = [];
  t.mock.method(globalThis, "fetch", async (url, options) => {
    calls.push({ url, options });
    return new Response(JSON.stringify(url.endsWith("csrf") ? { headerName: "X-CSRF", token: "token" } : { id: 5, url: "/api/v1/items/9/images/5" }));
  });
  const result = await uploadItemPhoto("9", new File(["png"], "test.png", { type: "image/png" }));
  assert.equal(result.id, 5);
  assert.equal(calls[0].url, "/api/v1/auth/csrf");
  assert.equal(calls[1].options.credentials, "same-origin");
  assert.equal(calls[1].options.headers["X-CSRF"], "token");
  assert.equal(calls[1].options.body.get("file").name, "test.png");
});

test("failed photo uploads reject clearly instead of reporting success", async t => {
  t.mock.method(globalThis, "fetch", async url => new Response(JSON.stringify(url.endsWith("csrf") ? { headerName: "X-CSRF", token: "token" } : {}), { status: url.endsWith("csrf") ? 200 : 413 }));
  await assert.rejects(uploadItemPhoto("9", new File(["x"], "test.png")), { status: 413 });
});
