<script setup>
import { computed, onMounted, onBeforeUnmount, ref, watch } from "vue";
import { RouterLink, useRoute, useRouter } from "vue-router";
import Icon from "../components/Icon.vue";
import ItemCard from "../components/ItemCard.vue";
import { usePlatform } from "../composables/usePlatform";
const emit = defineEmits(["detail"]);
const { items, loading, initializing, error, mineIds, refresh } = usePlatform();
const route = useRoute(),
  router = useRouter();
const query = ref(String(route.query.q || "")),
  type = ref(
    ["LOST", "FOUND"].includes(route.query.type) ? route.query.type : "",
  ),
  sort = ref("newest"),
  view = ref("grid"),
  searchInput = ref(null);
const filtered = computed(() => {
  const q = query.value.trim().toLocaleLowerCase();
  return items.value
    .filter(
      (item) =>
        (!type.value || item.type === type.value) &&
        (!q ||
          [item.title, item.description, item.location]
            .join(" ")
            .toLocaleLowerCase()
            .includes(q)),
    )
    .slice()
    .sort(
      (a, b) =>
        (sort.value === "newest" ? -1 : 1) *
        (new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime()),
    );
});
const hasFilters = computed(
  () => !!(query.value || type.value),
);
function reset() {
  query.value = "";
  type.value = "";
}
async function reload() {
  try {
    await refresh();
  } catch {}
}
function shortcut(event) {
  if (
    event.key === "/" &&
    !["INPUT", "TEXTAREA", "SELECT"].includes(event.target.tagName) &&
    !document.querySelector("dialog[open]")
  ) {
    event.preventDefault();
    searchInput.value?.focus();
  }
}
watch([query, type], () => {
  const next = { ...route.query };
  delete next.category;
  for (const [key, value] of Object.entries({
    q: query.value,
    type: type.value,
  })) {
    if (value) next[key] = value;
    else delete next[key];
  }
  router.replace({ query: next });
});
watch(
  () => route.query,
  (value) => {
    query.value = String(value.q || "");
    type.value = ["LOST", "FOUND"].includes(value.type) ? value.type : "";
  },
);
onMounted(() => window.addEventListener("keydown", shortcut));
onBeforeUnmount(() => window.removeEventListener("keydown", shortcut));
</script>
<template>
  <section class="browse-page" aria-labelledby="browse-title">
    <header class="browse-heading">
      <div>
        <h1 id="browse-title">校园失物招领</h1>
        <p>查找丢失的物品，或发布你捡到的东西。</p>
      </div>
      <div class="browse-actions">
        <RouterLink class="btn secondary" to="/publish?type=LOST"
          ><Icon name="search" :size="17" />发布寻物</RouterLink
        >
        <RouterLink class="btn primary" to="/publish?type=FOUND"
          ><Icon name="plus" :size="18" />发布招领</RouterLink
        >
      </div>
    </header>
    <div class="browse-controls">
      <div class="search-field">
        <Icon name="search" :size="21" />
        <input
          ref="searchInput"
          v-model="query"
          type="search"
          aria-label="搜索物品、地点或关键词"
          placeholder="搜索物品名称、地点或特征"
        />
        <button
          v-if="query"
          class="icon-button"
          aria-label="清除搜索"
          @click="query = ''"
        >
          <Icon name="close" :size="17" />
        </button>
        <kbd v-else aria-hidden="true">/</kbd>
      </div>
      <div class="filter-toolbar">
        <div class="filter-tabs" aria-label="信息类型筛选">
          <button
            :class="{ active: !type }"
            :aria-pressed="!type"
            @click="type = ''"
          >
            全部信息
          </button>
          <button
            :class="{ active: type === 'FOUND' }"
            :aria-pressed="type === 'FOUND'"
            @click="type = 'FOUND'"
          >
            拾物招领
          </button>
          <button
            :class="{ active: type === 'LOST' }"
            :aria-pressed="type === 'LOST'"
            @click="type = 'LOST'"
          >
            寻物启事
          </button>
        </div>

      </div>
    </div>
    <div class="feed-meta">
      <span aria-live="polite"
        >{{
          loading || initializing
            ? "正在加载…"
            : "共 " + filtered.length + " 条信息"
        }}<span v-if="hasFilters" class="filtered-label">
          · 筛选结果</span
        ></span
      >
      <div class="inline-actions">
        <button
          class="text-button refresh-button"
          :disabled="loading"
          @click="reload"
        >
          <Icon
            name="refresh"
            :size="15"
            :class="{ spinning: loading }"
          />刷新列表
        </button>
        <label class="sort-select"
          ><span class="sr-only">排列顺序</span
          ><select v-model="sort">
            <option value="newest">最新发布</option>
            <option value="oldest">最早发布</option>
          </select></label
        >
        <div class="view-controls">
          <button
            class="icon-button"
            :class="{ active: view === 'grid' }"
            aria-label="卡片视图"
            :aria-pressed="view === 'grid'"
            @click="view = 'grid'"
          >
            <Icon name="grid" :size="16" /></button
          ><button
            class="icon-button"
            :class="{ active: view === 'list' }"
            aria-label="列表视图"
            :aria-pressed="view === 'list'"
            @click="view = 'list'"
          >
            <Icon name="list" :size="18" />
          </button>
        </div>
      </div>
    </div>
    <div
      v-if="loading || initializing"
      class="item-grid"
      aria-busy="true"
      aria-label="正在加载物品信息"
    >
      <div v-for="n in 6" :key="n" class="skeleton-card">
        <div class="skeleton short"></div>
        <div class="skeleton"></div>
        <div class="skeleton"></div>
      </div>
    </div>
    <div
      v-else-if="error && !items.length"
      class="empty-state feed-empty"
      role="status"
    >
      <Icon name="refresh" :size="30" />
      <h2>加载失败</h2>
      <p>无法获取物品信息，请重试。</p>
      <button class="btn secondary" @click="reload">重新加载</button>
    </div>
    <div v-else-if="!filtered.length" class="empty-state feed-empty">
      <Icon :name="hasFilters ? 'search' : 'box'" :size="32" />
      <h2>
        {{ hasFilters ? "没有找到符合条件的物品" : "暂无失物或招领信息" }}
      </h2>
      <p>
        {{
          hasFilters
            ? "请修改关键词或清除筛选条件。"
            : "丢了东西可以发布寻物启事，捡到东西可以发布招领信息。"
        }}
      </p>
      <button v-if="hasFilters" class="btn secondary" @click="reset">
        清除筛选
      </button>
      <div v-else class="inline-actions">
        <RouterLink class="btn secondary" to="/publish?type=LOST"
          >发布寻物</RouterLink
        ><RouterLink class="btn primary" to="/publish?type=FOUND"
          >发布招领</RouterLink
        >
      </div>
    </div>
    <div v-else class="item-grid" :class="{ 'list-view': view === 'list' }">
      <ItemCard
        v-for="item in filtered"
        :key="item.id"
        :item="item"
        :owned="mineIds.has(item.id)"
        @select="emit('detail', $event)"
      />
    </div>
    <div class="browse-notes">
      <p>搜索范围为当前已加载的公开信息。</p>
      <p>
        <Icon
          name="shield"
          :size="15"
        />交接时请核对物品特征，选择公共场所，不要提前转账。
      </p>
    </div>
  </section>
</template>

<style scoped>
.browse-page {
  padding: 38px 0 36px;
}
.browse-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 24px;
  margin-bottom: 26px;
}
.browse-heading h1 {
  font-size: 30px;
  line-height: 1.4;
  letter-spacing: -1px;
  font-weight: 650;
  margin: 0 0 9px;
}
.browse-heading p {
  font-size: 14px;
  line-height: 1.8;
  color: #6e778b;
  margin: 0;
}
.browse-actions {
  display: flex;
  gap: 10px;
  flex-shrink: 0;
}
.browse-actions .btn {
  white-space: nowrap;
}
.browse-controls {
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 12px;
  padding: 20px 22px 0;
}
.search-field {
  height: 52px;
  box-shadow: none;
  background: #fbfcfe;
  border-color: #dce1eb;
  border-radius: 8px;
}
.search-field input {
  font-size: 15px;
}
.filter-toolbar {
  margin-top: 8px;
  border-bottom: 0;
  gap: 16px;
}
.filter-tabs {
  gap: 30px;
}
.filter-tabs > button {
  font-size: 14px;
  padding: 19px 0 17px;
}
.filter-tabs > button.active:after {
  height: 2px;
  bottom: 0;
}
.category-filter {
  display: flex;
  gap: 6px;
}
.category-filter > svg {
  display: block;
}
.category-filter select {
  font-size: 13px;
  max-width: 180px;
  padding: 10px 3px;
}
.feed-meta {
  font-size: 13px;
  min-height: 70px;
  padding: 13px 0;
  gap: 14px;
}
.feed-meta .inline-actions {
  gap: 17px;
  flex-wrap: nowrap;
}
.refresh-button {
  font-size: 12px;
  white-space: nowrap;
  min-height: 36px;
}
.sort-select select {
  font-size: 12px;
}
.view-controls {
  padding-left: 12px;
}
.view-controls .icon-button {
  width: 32px;
  height: 32px;
}
.item-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 18px;
}
.item-grid.list-view {
  grid-template-columns: 1fr;
  gap: 12px;
}
.feed-empty {
  min-height: 280px;
  padding: 36px 24px;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 12px;
  color: #8995ae;
}
.feed-empty h2 {
  font-size: 18px;
  font-weight: 600;
  margin: 18px 0 9px;
  color: var(--ink);
  line-height: 1.6;
}
.feed-empty p {
  font-size: 14px;
  color: #7d8799;
  max-width: 480px;
  margin: 0 0 22px;
}
.feed-empty .btn {
  font-size: 13px;
  min-height: 40px;
  padding: 11px 17px;
}
.browse-notes {
  margin-top: 20px;
  display: flex;
  justify-content: space-between;
  gap: 10px 24px;
  flex-wrap: wrap;
}
.browse-notes p {
  font-size: 12px;
  color: #7d879a;
  margin: 0;
  line-height: 1.9;
}
.browse-notes p:last-child {
  display: flex;
  gap: 6px;
  align-items: flex-start;
}
.browse-notes svg {
  margin-top: 4px;
}
.skeleton-card {
  min-height: 225px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 12px;
  padding: 24px;
}
@media (max-width: 1000px) {
  .item-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .browse-heading h1 {
    font-size: 28px;
  }
  .browse-heading p {
    font-size: 13px;
  }
  .browse-actions .btn {
    padding: 11px 14px;
    font-size: 13px;
  }
}
@media (max-width: 640px) {
  .browse-page {
    padding-top: 26px;
  }
  .browse-heading {
    align-items: flex-start;
    flex-direction: column;
    gap: 19px;
    margin-bottom: 22px;
  }
  .browse-heading h1 {
    font-size: 26px;
    margin-bottom: 7px;
  }
  .browse-heading p {
    font-size: 14px;
  }
  .browse-actions {
    width: 100%;
  }
  .browse-actions .btn {
    flex: 1;
    min-height: 43px;
    font-size: 14px;
  }
  .browse-controls {
    padding: 14px 14px 0;
    border-radius: 10px;
  }
  .search-field {
    padding: 5px 10px;
    gap: 8px;
    height: 48px;
  }
  .search-field input {
    font-size: 16px;
  }
  .search-field > svg {
    width: 18px;
  }
  .search-field kbd {
    display: none;
  }
  .filter-toolbar {
    gap: 8px;
    margin-top: 4px;
  }
  .filter-tabs {
    gap: 17px;
  }
  .filter-tabs > button {
    font-size: 12px;
    padding: 17px 0;
  }
  .category-filter {
    gap: 1px;
  }
  .category-filter > svg {
    display: none;
  }
  .category-filter select {
    font-size: 12px;
    max-width: 83px;
  }
  .feed-meta {
    font-size: 12px;
    min-height: 64px;
    gap: 10px;
    flex-wrap: wrap;
  }
  .feed-meta .inline-actions {
    gap: 10px;
    margin-left: auto;
  }
  .feed-meta .filtered-label {
    display: none;
  }
  .refresh-button {
    font-size: 11px;
    gap: 5px;
  }
  .sort-select select {
    font-size: 11px;
    max-width: 86px;
    padding-left: 0;
    padding-right: 0;
  }
  .view-controls {
    padding-left: 8px;
    gap: 0;
  }
  .view-controls .icon-button {
    width: 28px;
    height: 28px;
    min-width: 28px;
    min-height: 28px;
  }
  .item-grid {
    grid-template-columns: 1fr;
    gap: 12px;
  }
  .feed-empty {
    min-height: 260px;
    padding: 30px 16px;
  }
  .feed-empty h2 {
    font-size: 17px;
  }
  .feed-empty p {
    font-size: 13px;
  }
  .browse-notes {
    margin-top: 19px;
    gap: 8px;
  }
  .browse-notes p {
    font-size: 11px;
  }
}
@media (max-width: 360px) {
  .filter-tabs {
    gap: 12px;
  }
  .filter-tabs > button {
    font-size: 11px;
  }
  .category-filter select {
    max-width: 73px;
    font-size: 11px;
  }
  .feed-meta .inline-actions {
    gap: 7px;
  }
  .feed-meta {
    font-size: 11px;
  }
  .view-controls {
    padding-left: 5px;
  }
  .refresh-button {
    font-size: 10px;
  }
  .sort-select select {
    font-size: 10px;
    max-width: 78px;
  }
}
</style>
