<script setup>
import { computed, ref, watch } from "vue";
import { apiMutation, apiRequest } from "../api/client.js";
import Icon from "../components/Icon.vue";
import { account } from "./store.js";

const items = ref([]);
const loading = ref(false);
const error = ref("");
const pendingId = ref(null);
const unread = computed(() => items.value.filter((item) => !item.isRead).length);

function formatDate(value) {
  if (!value) return "";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString("zh-CN", { hour12: false });
}
function bodyText(value) {
  return String(value || "").replace(/\n信息链接：https?:\/\/\S+/g, "");
}

async function load() {
  if (!account.value) {
    items.value = [];
    return;
  }
  loading.value = true;
  error.value = "";
  try {
    items.value = await apiRequest("/notifications?size=50");
  } catch (cause) {
    error.value = cause.message;
  } finally {
    loading.value = false;
  }
}

async function markRead(item) {
  if (item.isRead || pendingId.value) return;
  pendingId.value = item.id;
  error.value = "";
  try {
    await apiMutation(`/notifications/${item.id}/read`, {});
    item.isRead = true;
  } catch (cause) {
    error.value = cause.message;
  } finally {
    pendingId.value = null;
  }
}

watch(account, load, { immediate: true });
</script>

<template>
  <section class="notifications-page" aria-labelledby="notifications-title">
    <div class="notifications-head">
      <h1 id="notifications-title">消息通知</h1>
      <span v-if="account && unread" class="unread-count">{{ unread }} 条未读</span>
      <button v-if="account" type="button" class="refresh-notices" :disabled="loading" @click="load">
        <Icon name="refresh" :size="17" :class="{ spinning: loading }"/>{{ loading ? "更新中…" : "刷新" }}
      </button>
    </div>

    <div v-if="!account" class="notifications-empty">
      <img src="/objects/mail.png" alt="">
      <h2>登录后查看消息</h2>
      <RouterLink :to="{ path: '/login', query: { redirect: '/notifications' } }" class="pill dark">登录 / 注册 <Icon name="arrow-right"/></RouterLink>
    </div>
    <div v-else-if="loading && !items.length" class="notifications-empty" role="status">
      <Icon name="refresh" :size="34" class="spinning"/>
      <h2>正在读取消息…</h2>
    </div>
    <div v-else-if="error && !items.length" class="notifications-empty" role="alert">
      <h2>消息读取失败</h2>
      <p>{{ error }}</p>
      <button type="button" class="pill dark" @click="load">重新加载</button>
    </div>
    <div v-else-if="!items.length" class="notifications-empty">
      <img src="/objects/mail.png" alt="">
      <h2>暂时没有消息</h2>
    </div>
    <div v-else class="notification-list">
      <article v-for="item in items" :key="item.id" class="notification-card" :class="{ unread: !item.isRead }">
        <span class="notice-state" aria-hidden="true"><Icon :name="item.isRead ? 'mail' : 'bell'" :size="20"/></span>
        <div class="notice-copy">
          <div class="notice-top">
            <h2>{{ item.title }}</h2>
            <span v-if="!item.isRead" class="new-dot">未读</span>
          </div>
          <p>{{ bodyText(item.body) }}</p>
          <time>{{ formatDate(item.createdAt) }}</time>
        </div>
        <div class="notice-actions">
          <button v-if="!item.isRead" type="button" :disabled="pendingId === item.id" @click="markRead(item)">
            {{ pendingId === item.id ? "处理中…" : "标为已读" }}
          </button>
          <RouterLink v-if="item.itemId" :to="'/items/' + item.itemId" class="pill light compact" @click="markRead(item)">
            查看物品 <Icon name="arrow-right" :size="15"/>
          </RouterLink>
        </div>
      </article>
      <p v-if="error" class="notice-error" role="alert">{{ error }}</p>
    </div>
  </section>
</template>

<style scoped>
.notifications-page {
  width: min(1120px, 100%);
  min-height: calc(100svh - var(--bar));
  margin: 0 auto;
  padding: clamp(28px, 4vw, 58px) var(--gutter) 80px;
}
.notifications-head {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 28px;
}
.notifications-head h1 {
  font: 1000 clamp(44px, 6vw, 86px)/.96 "Arial Black", "Segoe UI", sans-serif;
  letter-spacing: -.065em;
  margin-right: auto;
}
.unread-count {
  padding: 8px 13px;
  border-radius: 999px;
  background: #ffc5dc;
  font-size: 13px;
  font-weight: 850;
}
.refresh-notices {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 10px 15px;
  border-radius: 999px;
  background: #fffdf5a6;
  font-weight: 800;
  font-size: 13px;
}
.notifications-empty {
  min-height: 390px;
  display: grid;
  place-content: center;
  justify-items: center;
  gap: 16px;
  padding: 34px;
  text-align: center;
  border-radius: 12px 12px 46px 12px;
  background: #fffdf5eb;
  box-shadow: 8px 10px 0 #201a3010, 0 22px 44px #4628461f;
}
.notifications-empty img { width: 120px; height: 120px; object-fit: contain; }
.notifications-empty h2 { font-size: 28px; font-weight: 950; letter-spacing: -.04em; }
.notifications-empty p { color: #79445d; font-weight: 700; }
.notification-list { display: grid; gap: 16px; }
.notification-card {
  position: relative;
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  gap: 17px;
  align-items: center;
  padding: 20px 22px;
  border-radius: 8px 8px 30px 8px;
  background: #fffdf5c7;
  box-shadow: 5px 7px 0 #201a300d, 0 15px 30px #46284616;
  transition: transform .28s var(--spring), background .2s;
}
.notification-card.unread {
  background: #fffdf5;
  transform: rotate(-.35deg);
  box-shadow: 7px 9px 0 #201a3013, 0 20px 38px #46284624;
}
.notice-state {
  width: 46px;
  height: 46px;
  display: grid;
  place-items: center;
  border-radius: 45% 55% 48% 52%;
  background: #ffda63;
  color: var(--ink);
}
.notification-card:not(.unread) .notice-state { background: #e8e4dc; color: #766b78; }
.notice-top { display: flex; flex-wrap: wrap; align-items: center; gap: 9px; }
.notice-copy h2 { font-size: 20px; font-weight: 900; letter-spacing: -.03em; }
.new-dot { padding: 3px 8px; border-radius: 99px; background: #ffc5dc; color: #721544; font-size: 11px; font-weight: 850; }
.notice-copy p { margin-top: 7px; color: #564a59; font-size: 14px; line-height: 1.7; white-space: pre-line; overflow-wrap: anywhere; }
.notice-copy time { display: block; margin-top: 8px; color: #837584; font-size: 12px; }
.notice-actions { display: flex; align-items: center; gap: 9px; }
.notice-actions > button { color: #6f5d73; font-size: 13px; font-weight: 750; text-decoration: underline; text-underline-offset: 4px; padding: 9px; }
.pill.compact { min-height: 39px; padding: 0 14px; font-size: 13px; gap: 5px; }
.notice-error { color: #8b0e40; font-weight: 700; text-align: center; }
.spinning { animation: spin 1s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
@media (max-width: 760px) {
  .notifications-head { flex-wrap: wrap; }
  .notifications-head h1 { width: 100%; font-size: 50px; margin-bottom: 6px; }
  .notification-card { grid-template-columns: auto minmax(0, 1fr); align-items: start; padding: 17px 15px; }
  .notice-actions { grid-column: 1/-1; justify-content: flex-end; }
}
</style>
