<script setup>
import Icon from "./Icon.vue";
import { dateLabel } from "../utils/presentation";
defineProps({
  item: { type: Object, required: true },
  interactive: { type: Boolean, default: true },
  owned: Boolean,
});
defineEmits(["select"]);
</script>
<template>
  <article
    class="item-card"
    :class="[
      { 'is-interactive': interactive },
      item.type === 'FOUND' ? 'found-card' : 'lost-card',
    ]"
  >
    <button
      v-if="interactive"
      class="card-hit-area"
      :aria-label="`查看${item.title}的详情`"
      @click="$emit('select', item)"
    ></button>
    <div class="item-body">
      <div class="row-between">
        <span class="badge" :class="item.type === 'FOUND' ? 'found' : 'lost'">{{
          item.type === "FOUND" ? "拾物招领" : "寻物启事"
        }}</span
        ><span v-if="owned" class="owned-label">我发布的</span
        ><span v-else class="item-date"
          >{{ dateLabel(item.createdAt) }}发布</span
        >
      </div>
      <h3>{{ item.title }}</h3>
      <p v-if="interactive" class="item-excerpt">{{ item.description }}</p>
      <div class="item-meta">
        <span><Icon name="pin" :size="15" />{{ item.location }}</span
        ><Icon
          v-if="interactive"
          class="card-arrow"
          name="arrow-right"
          :size="18"
        />
      </div>
    </div>
  </article>
</template>

<style scoped>
.item-card {
  position: relative;
  min-width: 0;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 11px;
  transition:
    border-color 0.16s,
    box-shadow 0.16s;
}
.item-card.is-interactive:hover {
  border-color: #b7c5e9;
  box-shadow: 0 4px 16px #2237650a;
}
.card-hit-area {
  position: absolute;
  inset: 0;
  z-index: 1;
  border: 0;
  background: transparent;
  border-radius: inherit;
}
.card-hit-area:focus-visible {
  outline-offset: -4px;
}
.item-body {
  padding: 23px;
}
.row-between {
  gap: 10px;
  min-height: 25px;
}
.badge {
  font-size: 11px;
  padding: 5px 8px;
}
.item-date,
.owned-label {
  font-size: 12px;
  color: #818b9c;
}
.owned-label {
  color: #6479b0;
}
.item-body h3 {
  font-size: 18px;
  font-weight: 600;
  line-height: 1.6;
  margin: 15px 0 9px;
  overflow-wrap: anywhere;
}
.item-excerpt {
  font-size: 14px;
  color: #717d91;
  line-height: 1.85;
  margin: 0;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-height: 52px;
  white-space: pre-line;
}
.item-meta {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  margin-top: 15px;
  padding-top: 14px;
  border-top: 1px solid #eef0f4;
  color: #75839b;
  font-size: 13px;
  line-height: 1.7;
}
.item-meta > span {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  min-width: 0;
  overflow-wrap: anywhere;
}
.item-meta > span svg {
  margin-top: 3px;
}
.card-arrow {
  color: #8496bc;
}
@media (max-width: 640px) {
  .item-body {
    padding: 20px;
  }
  .item-body h3 {
    font-size: 18px;
    margin: 13px 0 8px;
  }
  .item-excerpt {
    font-size: 14px;
    min-height: 0;
  }
  .item-meta {
    margin-top: 13px;
    padding-top: 12px;
  }
  .item-date,
  .owned-label {
    font-size: 12px;
  }
}
</style>
