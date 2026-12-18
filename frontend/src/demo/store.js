import { reactive, ref, computed, nextTick } from "vue";
import { searchItems } from "./catalog.js";
import { usePlatform } from "../composables/usePlatform.js";
import { apiMutation, apiRequest } from "../api/client.js";
import { toBoardItem, uploadItemPhoto, latestPublished } from "./service.js";

export const labels = { ALL: "全部", LOST: "寻物", FOUND: "招领" };
export const palette = {
  headphones: "#ffda63", backpack: "#ffc5dc", camera: "#9fe2ef",
  key: "#afc3ff", glasses: "#ffb698", notebook: "#92e1ca",
  watch: "#ebc1fa", umbrella: "#a2e2ff", phone: "#ffce83",
  card: "#b2eace", cap: "#ffe083", pen: "#ffc1b5", box: "#c3ccff"
};
export const artUrl = key => "/objects/" + key + ".png";
export const picture = item => item.photo || artUrl(item.art);
export const piece = item => ({ viewTransitionName: "piece-" + item.id });
export const motionOff = () => window.matchMedia("(prefers-reduced-motion: reduce)").matches;

// Share one transition at a time between view switches and route changes.
let transition;
export function changeView(update) {
  transition?.skipTransition();
  if (!document.startViewTransition || motionOff()) return update();
  transition = document.startViewTransition(async () => {
    await update();
    await nextTick();
  });
  transition.ready.catch(() => {}); // A new navigation may interrupt this one.
}

// The UI shares the existing authenticated API client and database-backed session.
export const platform = usePlatform();
export const account = computed(() => platform.account.value?.username || "");
export const role = computed(() => platform.account.value?.role || "");
export const actor = computed(() => account.value || "访客");
export const pending = platform.pending;
export const loading = ref(false);
export const error = ref("");
export const notice = ref("");
export const records = ref([]);
export const filters = reactive({ type: "ALL", query: "" });
export const visible = computed(() => searchItems(records.value, filters));
export const latest = computed(() => latestPublished(records.value));
export const board = reactive({ id: null });
export const active = computed(() => latest.value.find(item => item.id === board.id) || latest.value[0]);
export function resetBoard(id, type = "ALL") {
  Object.assign(filters, { type, query: "" });
  board.id = id;
}
async function decorate(raw) {
  const item = toBoardItem(raw);
  try { item.photo = (await apiRequest(`/items/${item.id}/images`))[0]?.url || ""; }
  catch { /* The public text remains usable if images cannot be loaded. */ }
  return item;
}
export async function refresh() {
  loading.value = true;
  error.value = "";
  try {
    await platform.refresh();
    records.value = await Promise.all(platform.items.value.map(decorate));
  } catch (cause) { error.value = cause.message; }
  finally { loading.value = false; }
}
export async function fetchRecord(id) {
  const item = await decorate(await platform.getItem(id));
  const index = records.value.findIndex(row => row.id === item.id);
  if (index < 0) records.value.push(item);
  else records.value[index] = item;
  return item;
}
export async function fetchMatches(id) {
  const result = await apiRequest(`/items/${encodeURIComponent(id)}/matches`);
  // The backend owns compatibility rules, scoring and minimum relevance.
  return { ...result, matches: await Promise.all(result.matches.map(async row => ({ ...row, item: await decorate(row.item) }))) };
}
export async function recordEvent(type, payload = {}) {
  if (!platform.account.value) return;
  try {
    await apiMutation("/events", { body: { type, ...payload } });
  } catch {
    // Behavior tracking is an enhancement and must never block core actions.
  }
}
export async function fetchRecommendations(limit = 3) {
  if (!platform.account.value) return { strategy: "ANONYMOUS", basedOnEvents: 0, items: [] };
  try {
    const result = await apiRequest(`/recommendations?limit=${limit}`);
    return {
      ...result,
      items: await Promise.all(result.items.map(async (row) => ({
        ...row,
        item: records.value.find((item) => item.id === String(row.item.id)) || toBoardItem(row.item),
      }))),
    };
  } catch {
    return { strategy: "UNAVAILABLE", basedOnEvents: 0, items: [] };
  }
}
export async function logout() {
  try { await platform.logout(); await refresh(); }
  catch (cause) { error.value = cause.message; }
}
function blank() {
  return { title: "", location: "", time: "", description: "", photo: "", file: null };
}
export const drafts = reactive({ FOUND: blank(), LOST: blank() });
export async function publish(type) {
  const draft = drafts[type];
  const file = draft.file;
  const photo = draft.photo;
  const result = await platform.publish({
    type, title: draft.title.trim(), description: draft.description.trim(),
    category: "未分类", location: draft.location.trim(), occurredAt: draft.time || null,
  });
  // Clear only after the database confirms creation, so retries cannot create duplicates.
  Object.assign(draft, blank());
  notice.value = "";
  if (file) {
    try { await uploadItemPhoto(result.id, file); }
    catch (cause) { notice.value = "信息已保存，但照片上传失败。可在详情页重新上传照片。"; }
  }
  if (photo) URL.revokeObjectURL(photo);
  resetBoard(String(result.id), "ALL");
  await refresh();
  await recordEvent("PUBLISH", { itemId: Number(result.id) });
  return String(result.id);
}
