import test from "node:test";
import assert from "node:assert/strict";
import { categories, items, matchItems, searchItems } from "../src/demo/catalog.js";

const [headphones, backpack, camera] = items;

test("catalog has twelve distinct objects and six posts of each type", () => {
  assert.equal(items.length, 12);
  assert.equal(new Set(items.map((item) => item.id)).size, 12);
  assert.equal(new Set(items.map((item) => item.art)).size, 12);
  assert.deepEqual(new Set(items.map((item) => item.category)), new Set(categories));
  for (const type of ["LOST", "FOUND"]) {
    assert.equal(searchItems(items, { type }).length, 6);
  }
});

test("category, type and terms filter together across location and description", () => {
  const filters = { type: "FOUND", category: "数码", query: " 图书馆   靠窗 " };
  assert.deepEqual(searchItems(items, filters), [headphones]);
  assert.deepEqual(searchItems(items, { ...filters, type: "LOST" }), []);
  assert.deepEqual(searchItems(items, { ...filters, category: "随身物品" }), []);
  assert.equal(searchItems(items, { query: "ｂ203" })[0].art, "glasses");
  assert.deepEqual(searchItems(items, { query: " " }), items);
});

test("opposite posts match by item synonym and shared building, independent of art", () => {
  const lost = { id: "new", type: "LOST", title: "黑色耳麦", location: "图书馆东门" };
  assert.deepEqual(matchItems(lost, items), [
    { item: headphones, reasons: ["耳机", "黑色", "图书馆"] },
  ]);
  const found = { id: "post", type: "FOUND", title: "书包", location: "教学楼" };
  assert.deepEqual(matchItems(found, items), [{ item: backpack, reasons: ["背包"] }]);
});

test("matching excludes unrelated items, same side, conflicting colors, and accessories", () => {
  const source = { ...headphones, id: "new", type: "LOST" };
  assert.deepEqual(matchItems(source, [
    { ...source, id: "same-type" },
    { ...source, type: "FOUND" },
    { ...headphones, title: "白色耳机" },
    { ...headphones, title: "耳机盒" },
    { ...headphones, title: camera.title, description: "另有耳机" },
  ]), []);
});

test("stronger matches come first and unrelated locations add no reason", () => {
  const source = { ...headphones, type: "LOST", id: "new" };
  const remote = { ...headphones, title: "耳机", location: "体育馆", id: "elsewhere" };
  assert.deepEqual(matchItems(source, [remote, headphones]), [
    { item: headphones, reasons: ["耳机", "黑色", "图书馆二楼"] },
    { item: remote, reasons: ["耳机"] },
  ]);
});
