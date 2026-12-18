<script setup>
import { computed, ref, watch } from "vue";
import { apiMutation, apiRequest } from "../api/client.js";
import Icon from "../components/Icon.vue";
import { account, role } from "./store.js";

const tabs = [
  ["items", "物品信息"],
  ["reports", "举报处理"],
  ["users", "用户账号"],
  ["jobs", "任务状态"],
  ["audit", "操作审计"],
];
const tab = ref("items");
const rows = ref([]);
const jobs = ref({ matching: [], mail: [], vision: [] });
const loading = ref(false);
const error = ref("");
const notice = ref("");
const action = ref(null);
const reason = ref("");
const saving = ref(false);
const isAdmin = computed(() => role.value === "ADMIN");

function formatDate(value) {
  if (!value) return "—";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString("zh-CN", { hour12: false });
}
function openAction(config) {
  reason.value = "";
  action.value = config;
}
function itemAction(item) {
  openAction({
    title: item.hidden ? "恢复公开显示" : "隐藏这条信息",
    hint: item.title,
    path: `/admin/items/${item.id}/visibility`,
    payload: { hidden: !item.hidden },
    reasonField: "reason",
  });
}
function reportAction(report) {
  openAction({
    title: "完成举报处理",
    hint: `举报 #${report.id}`,
    path: `/admin/reports/${report.id}/resolve`,
    payload: {},
    reasonField: "resolution",
  });
}
function userAction(user) {
  const disabled = user.status === "ACTIVE";
  openAction({
    title: disabled ? "禁用账号" : "恢复账号",
    hint: user.username,
    path: `/admin/users/${user.id}/status`,
    payload: { disabled },
    reasonField: "reason",
  });
}
function retryAction() {
  openAction({
    title: "重试失败任务",
    hint: "失败匹配与邮件任务",
    path: "/admin/jobs/retry",
    payload: {},
    reasonField: "resolution",
  });
}
async function confirmAction() {
  if (!action.value || !reason.value.trim() || saving.value) return;
  saving.value = true;
  error.value = "";
  try {
    await apiMutation(action.value.path, {
      body: { ...action.value.payload, [action.value.reasonField]: reason.value.trim() },
    });
    notice.value = "操作已完成";
    action.value = null;
    await load();
  } catch (cause) {
    error.value = cause.message;
  } finally {
    saving.value = false;
  }
}
async function load() {
  if (!isAdmin.value) {
    rows.value = [];
    return;
  }
  loading.value = true;
  error.value = "";
  try {
    if (tab.value === "jobs") {
      jobs.value = await apiRequest("/admin/jobs");
      rows.value = [];
    } else {
      rows.value = await apiRequest(`/admin/${tab.value}`);
    }
  } catch (cause) {
    error.value = cause.message;
  } finally {
    loading.value = false;
  }
}
watch([account, role], load, { immediate: true });
watch(tab, load);
</script>

<template>
  <section class="admin-page" aria-labelledby="admin-title">
    <div class="admin-heading">
      <div>
        <h1 id="admin-title">管理后台</h1>
        <span v-if="account" class="admin-user">{{ account }} · {{ role || "USER" }}</span>
      </div>
      <button v-if="isAdmin" type="button" class="admin-refresh" :disabled="loading" @click="load">
        <Icon name="refresh" :size="16" :class="{ spinning: loading }"/>{{ loading ? "更新中…" : "刷新" }}
      </button>
    </div>

    <div v-if="!account" class="admin-gate">
      <Icon name="shield" :size="42"/>
      <h2>请先登录管理员账号</h2>
      <RouterLink :to="{ path: '/login', query: { redirect: '/admin' } }" class="pill dark">登录 <Icon name="arrow-right"/></RouterLink>
    </div>
    <div v-else-if="!isAdmin" class="admin-gate">
      <Icon name="shield" :size="42"/>
      <h2>当前账号没有管理权限</h2>
      <RouterLink to="/" class="pill dark">返回主站</RouterLink>
    </div>
    <template v-else>
      <nav class="admin-tabs" aria-label="管理后台分类">
        <button v-for="[key, label] in tabs" :key="key" type="button" :aria-pressed="tab === key" @click="tab = key">{{ label }}</button>
      </nav>
      <div v-if="notice" class="admin-notice" role="status">{{ notice }}<button type="button" @click="notice = ''">关闭</button></div>
      <div v-if="error" class="admin-error" role="alert">{{ error }}</div>

      <div v-if="tab === 'jobs'" class="admin-jobs">
        <article>
          <h2>匹配任务</h2>
          <div v-if="!jobs.matching.length" class="admin-empty">暂无任务</div>
          <div v-for="row in jobs.matching" :key="row.state" class="job-row"><span>{{ row.state }}</span><strong>{{ row.total }}</strong></div>
        </article>
        <article>
          <h2>邮件任务</h2>
          <div v-if="!jobs.mail.length" class="admin-empty">暂无任务</div>
          <div v-for="row in jobs.mail" :key="row.mailStatus" class="job-row"><span>{{ row.mailStatus }}</span><strong>{{ row.total }}</strong></div>
        </article>
        <article>
          <h2>图片识别任务</h2>
          <div v-if="!jobs.vision?.length" class="admin-empty">暂无任务</div>
          <div v-for="row in jobs.vision || []" :key="row.state" class="job-row"><span>{{ row.state }}</span><strong>{{ row.total }}</strong></div>
        </article>
        <div class="admin-jobs-action">
          <button type="button" class="pill dark" @click="retryAction">重试失败任务 <Icon name="refresh" :size="17"/></button>
        </div>
      </div>

      <div v-else-if="loading && !rows.length" class="admin-empty">正在读取…</div>
      <div v-else-if="!rows.length" class="admin-empty">暂无记录</div>
      <div v-else class="admin-table-wrap">
        <table v-if="tab === 'items'" class="admin-table">
          <thead><tr><th>ID</th><th>物品信息</th><th>类型</th><th>状态</th><th>公开</th><th>操作</th></tr></thead>
          <tbody>
            <tr v-for="item in rows" :key="item.id">
              <td>#{{ item.id }}</td><td><strong>{{ item.title }}</strong></td><td>{{ item.type }}</td><td>{{ item.status }}</td>
              <td><span class="admin-badge" :class="{ warning: item.hidden }">{{ item.hidden ? "已隐藏" : "公开中" }}</span></td>
              <td><button type="button" class="admin-action" @click="itemAction(item)">{{ item.hidden ? "恢复" : "隐藏" }}</button></td>
            </tr>
          </tbody>
        </table>
        <table v-else-if="tab === 'reports'" class="admin-table">
          <thead><tr><th>ID</th><th>物品 ID</th><th>举报原因</th><th>状态</th><th>处理结果</th><th>操作</th></tr></thead>
          <tbody>
            <tr v-for="report in rows" :key="report.id">
              <td>#{{ report.id }}</td><td>#{{ report.itemId }}</td><td>{{ report.reason }}</td>
              <td><span class="admin-badge" :class="{ warning: report.status === 'PENDING' }">{{ report.status }}</span></td>
              <td>{{ report.resolution || "—" }}</td>
              <td><button v-if="report.status === 'PENDING'" type="button" class="admin-action" @click="reportAction(report)">处理</button></td>
            </tr>
          </tbody>
        </table>
        <table v-else-if="tab === 'users'" class="admin-table">
          <thead><tr><th>ID</th><th>用户名</th><th>显示名称</th><th>角色</th><th>状态</th><th>操作</th></tr></thead>
          <tbody>
            <tr v-for="user in rows" :key="user.id">
              <td>#{{ user.id }}</td><td><strong>{{ user.username }}</strong></td><td>{{ user.displayName }}</td><td>{{ user.role }}</td>
              <td><span class="admin-badge" :class="{ warning: user.status !== 'ACTIVE' }">{{ user.status }}</span></td>
              <td><button v-if="user.role !== 'ADMIN'" type="button" class="admin-action" @click="userAction(user)">{{ user.status === "ACTIVE" ? "禁用" : "恢复" }}</button></td>
            </tr>
          </tbody>
        </table>
        <table v-else class="admin-table">
          <thead><tr><th>ID</th><th>操作人</th><th>动作</th><th>目标</th><th>原因</th><th>时间</th></tr></thead>
          <tbody>
            <tr v-for="log in rows" :key="log.id">
              <td>#{{ log.id }}</td><td>#{{ log.actorId }}</td><td><strong>{{ log.action }}</strong></td><td>#{{ log.targetId }}</td><td>{{ log.reason }}</td><td>{{ formatDate(log.createdAt) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>

    <div v-if="action" class="admin-modal-backdrop" @click.self="action = null">
      <form class="admin-modal" role="dialog" aria-modal="true" aria-labelledby="admin-action-title" @submit.prevent="confirmAction">
        <h2 id="admin-action-title">{{ action.title }}</h2>
        <p>{{ action.hint }}</p>
        <label>操作原因或处理说明
          <textarea v-model.trim="reason" required maxlength="1000" rows="4"></textarea>
        </label>
        <div class="admin-modal-actions">
          <button type="button" class="pill light" @click="action = null">取消</button>
          <button type="submit" class="pill dark" :disabled="saving || !reason">{{ saving ? "正在处理…" : "确认执行" }}</button>
        </div>
      </form>
    </div>
  </section>
</template>

<style scoped>
.admin-page { width: min(1320px,100%); margin: 0 auto; padding: clamp(24px,4vw,52px) var(--gutter) 80px; }
.admin-heading { display: flex; justify-content: space-between; align-items: center; gap: 20px; margin-bottom: 28px; }
.admin-heading h1 { font: 1000 clamp(44px,6vw,86px)/.94 "Arial Black","Segoe UI",sans-serif; letter-spacing: -.065em; }
.admin-user { display: block; margin-top: 12px; color: #53455a; font-weight: 750; }
.admin-refresh { display: inline-flex; align-items: center; gap: 7px; padding: 11px 16px; border-radius: 999px; background: #fffdf5a6; font-weight: 800; }
.admin-gate { min-height: 390px; display: grid; place-content: center; justify-items: center; gap: 16px; text-align: center; border-radius: 14px 14px 52px 14px; background: #fffdf5e8; box-shadow: 8px 10px 0 #201a3010,0 22px 45px #46284622; }
.admin-gate h2 { font-size: 28px; font-weight: 950; letter-spacing: -.04em; }
.admin-tabs { display: flex; flex-wrap: wrap; gap: 7px; padding: 6px; width: fit-content; max-width: 100%; border-radius: 24px; background: #fffdf579; margin-bottom: 22px; }
.admin-tabs button { padding: 10px 17px; border-radius: 99px; font-weight: 800; font-size: 14px; }
.admin-tabs button[aria-pressed="true"] { background: var(--ink); color: white; }
.admin-notice,.admin-error { display:flex; justify-content:space-between; gap:16px; padding:13px 17px; border-radius:16px; margin-bottom:16px; background:#fffdf5; font-weight:750; }
.admin-error { color:#8b0e40; }
.admin-table-wrap { overflow:auto; border-radius: 12px 12px 34px 12px; background:#fffdf5eb; box-shadow: 7px 9px 0 #201a3010,0 20px 40px #4628461e; }
.admin-table { width:100%; border-collapse:collapse; min-width:760px; }
.admin-table th { text-align:left; padding:15px 16px; font-size:12px; letter-spacing:.06em; color:#77687b; border-bottom:1px solid #dcd4d4; white-space:nowrap; }
.admin-table td { padding:15px 16px; font-size:13px; vertical-align:top; overflow-wrap:anywhere; border-bottom:1px solid #eee8df; }
.admin-table tr:last-child td { border-bottom:0; }
.admin-table strong { font-weight:850; }
.admin-badge { display:inline-block; padding:4px 9px; border-radius:99px; background:#c9f3e6; color:#07584d; font-size:11px; font-weight:850; }
.admin-badge.warning { background:#ffe3ea; color:#8b0e40; }
.admin-action { font-weight:800; color:#7c1d4e; text-decoration:underline; text-underline-offset:4px; }
.admin-jobs { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:20px; }
.admin-jobs article { padding:24px; border-radius:10px 10px 34px 10px; background:#fffdf5eb; box-shadow:6px 8px 0 #201a3010,0 18px 34px #4628461c; }
.admin-jobs h2 { font-size:23px; font-weight:900; margin-bottom:15px; }
.job-row { display:flex; justify-content:space-between; padding:11px 0; border-top:1px dashed #34233c55; }
.admin-jobs-action { grid-column:1/-1; }
.admin-empty { padding:46px 20px; text-align:center; color:#6d5d70; font-weight:700; }
.admin-modal-backdrop { position:fixed; z-index:1000; inset:0; display:grid; place-items:center; padding:18px; background:#201a3090; backdrop-filter:blur(8px); }
.admin-modal { width:min(560px,100%); padding:30px; border-radius:12px 12px 42px 12px; background:var(--milk); box-shadow:12px 15px 0 #201a3024,0 35px 80px #17102266; }
.admin-modal h2 { font-size:32px; font-weight:950; letter-spacing:-.045em; }
.admin-modal p { margin:8px 0 20px; color:#65566a; }
.admin-modal label { font-size:14px; font-weight:800; }
.admin-modal textarea { display:block; width:100%; margin-top:8px; padding:13px; border-radius:16px; background:#f1eee6; resize:vertical; }
.admin-modal-actions { display:flex; justify-content:flex-end; gap:10px; margin-top:20px; }
.spinning { animation:spin 1s linear infinite; }
@keyframes spin { to { transform:rotate(360deg); } }
@media(max-width:760px){ .admin-heading{align-items:flex-start;flex-direction:column} .admin-jobs{grid-template-columns:1fr} .admin-heading h1{font-size:50px} }
</style>
