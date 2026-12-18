<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import Icon from "../components/Icon.vue";
import { fetchRecommendations, loading as archiveLoading, palette, picture, platform, records, refresh } from "./store.js";
import { toBoardItem } from "./service.js";

const route = useRoute();
const router = useRouter();
const {
  account, myItems, myClaims, pending, reviewClaims, reviewLoading, selectedReviewItem,
} = platform;

const tab = ref(route.query.tab === "claims" ? "claims" : "items");
const localBusy = ref(false);
const actionError = ref("");
const closeTarget = ref(null);
const handoverTarget = ref(null);
const selectedItem = ref(null);
const claimedItems = ref({});
const recommendations = ref({ strategy: "", items: [] });
const recommendationsLoading = ref(false);

const busy = computed(() => Boolean(pending.value || localBusy.value));
const showLoading = computed(() => archiveLoading.value && !account.value && !myItems.value.length);
const openCount = computed(() => myItems.value.filter((item) => item.status === "OPEN").length);
const handoverCount = computed(
  () =>
    myItems.value.filter((item) => item.status === "IN_PROGRESS").length +
    myClaims.value.filter((claim) => claim.status === "APPROVED").length,
);
const returnedCount = computed(() => myItems.value.filter((item) => item.status === "RETURNED").length);

const itemMap = computed(() => {
  const map = new Map();
  for (const raw of [...platform.items.value, ...myItems.value]) {
    const id = String(raw.id);
    map.set(id, records.value.find((item) => item.id === id) || toBoardItem(raw));
  }
  for (const [id, item] of Object.entries(claimedItems.value)) map.set(id, item);
  return map;
});

const itemStatuses = {
  OPEN: "公开展示中",
  IN_PROGRESS: "等待交接",
  RETURNED: "已归还",
  CLOSED: "已关闭",
};
const claimStatuses = {
  PENDING: "等待审核",
  APPROVED: "等待交接",
  REJECTED: "未通过审核",
  COMPLETED: "交接完成",
};

function displayItem(raw) {
  return itemMap.value.get(String(raw.id)) || toBoardItem(raw);
}
function itemColor(item) {
  return palette[item?.art] || palette.box;
}
function formatDate(value) {
  if (!value) return "时间未记录";
  const date = new Date(value);
  return Number.isNaN(date.getTime())
    ? "时间未记录"
    : date.toLocaleDateString("zh-CN", { year: "numeric", month: "2-digit", day: "2-digit" });
}
function statusClass(status) {
  return {
    OPEN: "active",
    IN_PROGRESS: "waiting",
    RETURNED: "complete",
    CLOSED: "closed",
    PENDING: "waiting",
    APPROVED: "active",
    REJECTED: "closed",
    COMPLETED: "complete",
  }[status] || "closed";
}
function claimItem(claim) {
  return itemMap.value.get(String(claim.itemId));
}
function claimTitle(claim) {
  return claimItem(claim)?.title || `物品信息 #${claim.itemId}`;
}
async function hydrateClaimItems() {
  const missing = [...new Set(myClaims.value.map((claim) => String(claim.itemId)))]
    .filter((id) => !itemMap.value.has(id));
  if (!missing.length) return;
  const loaded = await Promise.all(missing.map(async (id) => {
    try {
      const raw = await platform.getItem(id);
      return [id, records.value.find((item) => item.id === id) || toBoardItem(raw)];
    } catch {
      return null;
    }
  }));
  for (const entry of loaded) {
    if (entry) claimedItems.value = { ...claimedItems.value, [entry[0]]: entry[1] };
  }
}
function confirmedCount(claim) {
  return Number(Boolean(claim.ownerConfirmed)) + Number(Boolean(claim.claimantConfirmed));
}
function selectTab(value) {
  tab.value = value;
  router.replace({
    query: { ...route.query, tab: value === "claims" ? "claims" : undefined },
  });
}
function handleTabKey(event) {
  if (!["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) return;
  event.preventDefault();
  const value = event.key === "Home" ? "items" : event.key === "End" ? "claims" : tab.value === "items" ? "claims" : "items";
  selectTab(value);
  event.currentTarget.parentElement.querySelector(`[data-tab="${value}"]`)?.focus();
}
async function runAction(task) {
  if (busy.value) return;
  localBusy.value = true;
  actionError.value = "";
  try {
    await task();
    await refresh();
    await loadRecommendations();
  } catch (cause) {
    actionError.value = cause?.message || "操作失败，请稍后重试";
  } finally {
    localBusy.value = false;
  }
}
function closeItem(item) {
  return runAction(async () => {
    await platform.close(item);
    closeTarget.value = null;
  });
}
function confirmReceived(claim) {
  return runAction(async () => {
    await platform.confirm(claim);
    handoverTarget.value = null;
  });
}
async function openReview(item) {
  actionError.value = "";
  selectedItem.value = item;
  try {
    await platform.review(item);
  } catch (cause) {
    actionError.value = cause?.message || "暂时无法读取认领申请";
  }
}
function closeReview() {
  selectedItem.value = null;
  selectedReviewItem.value = null;
  actionError.value = "";
}
function decide(claim, approve) {
  return runAction(() => platform.decide(claim, selectedItem.value, approve));
}
function confirmHandoverOwner(claim) {
  return runAction(() => platform.confirm(claim, selectedItem.value));
}
async function reload() {
  if (busy.value) return;
  localBusy.value = true;
  actionError.value = "";
  try {
    await refresh();
    await loadRecommendations();
  } catch (cause) {
    actionError.value = cause?.message || "刷新失败，请稍后重试";
  } finally {
    localBusy.value = false;
  }
}
function goLogin() {
  router.push({ path: "/login", query: { redirect: "/workspace" } });
}
async function loadRecommendations() {
  if (!account.value) {
    recommendations.value = { strategy: "", items: [] };
    return;
  }
  recommendationsLoading.value = true;
  try {
    recommendations.value = await fetchRecommendations(3);
  } finally {
    recommendationsLoading.value = false;
  }
}
function escape(event) {
  if (event.key === "Escape" && selectedItem.value) closeReview();
}

watch(() => route.query.tab, (value) => {
  tab.value = value === "claims" ? "claims" : "items";
});
watch(tab, () => {
  closeTarget.value = null;
  handoverTarget.value = null;
});
watch(account, () => {
  closeTarget.value = null;
  handoverTarget.value = null;
  if (!account.value) closeReview();
  else {
    hydrateClaimItems();
    loadRecommendations();
  }
});
watch(() => myClaims.value.map((claim) => claim.itemId).join(","), () => {
  if (account.value) hydrateClaimItems();
});
onMounted(() => {
  window.addEventListener("keydown", escape);
  if (account.value) {
    hydrateClaimItems();
    loadRecommendations();
  }
});
onUnmounted(() => window.removeEventListener("keydown", escape));
</script>

<template>
  <section class="workspace-studio" aria-labelledby="workspace-title">
    <div class="workspace-hero">
      <div class="hero-sticker" aria-hidden="true"><Icon name="sparkle" :size="34"/></div>
      <div class="hero-copy">
        <h1 id="workspace-title">{{ account ? `你好，${account.username}` : "个人中心" }}</h1>
      </div>
    </div>

    <div v-if="showLoading" class="workspace-empty big" role="status">
      <Icon name="refresh" :size="34" class="spinning"/>
      <h2>正在整理你的物品角…</h2>
    </div>

    <section v-else-if="!account" class="guest-wrap">
      <div class="guest-poster">
        <span class="guest-tape" aria-hidden="true"></span>
        <div class="guest-art"><img src="/objects/key.png" alt=""></div>
        <div class="guest-copy">
          <h2>登录后，把发布和认领都收在这里</h2>
          <p>查看自己发布的寻物、招领，处理认领申请，并确认每一次交接。</p>
          <div class="guest-actions">
            <button type="button" class="pill dark" @click="goLogin">登录 / 注册 <Icon name="arrow-right"/></button>
            <RouterLink to="/" class="pill light">先逛逛物品大厅</RouterLink>
          </div>
        </div>
      </div>
    </section>

    <template v-else>
      <section class="studio-stats" aria-label="发布与认领概览">
        <article class="stat-card pink">
          <span class="stat-label">公开展示中</span>
          <strong>{{ openCount }}<small>条信息</small></strong>
          <span class="stat-number" aria-hidden="true">01</span>
        </article>
        <article class="stat-card mint">
          <span class="stat-label">我的待交接</span>
          <strong>{{ handoverCount }}<small>件物品</small></strong>
          <span class="stat-number" aria-hidden="true">02</span>
        </article>
        <article class="stat-card yellow">
          <span class="stat-label">已归还</span>
          <strong>{{ returnedCount }}<small>件物品</small></strong>
          <span class="stat-number" aria-hidden="true">03</span>
        </article>
      </section>

      <section v-if="recommendations.items.length" class="recommendation-panel" aria-labelledby="recommendation-title">
        <div class="recommendation-head">
          <h2 id="recommendation-title">为你推荐</h2>
          <span v-if="recommendationsLoading">更新中…</span>
        </div>
        <div class="recommendation-grid">
          <RouterLink v-for="row in recommendations.items" :key="row.item.id" class="recommendation-card"
            :style="{ '--accent': itemColor(row.item) }" :to="'/items/' + row.item.id">
            <div class="recommendation-art">
              <img :src="picture(row.item)" :alt="row.item.title" :class="{ photo: row.item.photo }">
            </div>
            <div class="recommendation-copy">
              <span class="tag" :class="row.item.type">{{ row.item.type === "LOST" ? "寻物" : "招领" }}</span>
              <h3>{{ row.item.title }}</h3>
              <p><Icon name="pin" :size="13"/>{{ row.item.location }}</p>
              <div class="recommendation-reasons">
                <span v-for="reason in row.reasons" :key="reason">{{ reason }}</span>
              </div>
            </div>
          </RouterLink>
        </div>
      </section>

      <div class="studio-toolbar">
        <div class="studio-tabs" role="tablist" aria-label="个人中心记录" :style="{ '--tab': tab === 'items' ? 0 : 1 }">
          <button id="my-items-tab" data-tab="items" type="button" role="tab"
            :tabindex="tab === 'items' ? 0 : -1" :aria-selected="tab === 'items'"
            aria-controls="my-items-panel" @click="selectTab('items')" @keydown="handleTabKey">
            我的发布 <span>{{ myItems.length }}</span>
          </button>
          <button id="my-claims-tab" data-tab="claims" type="button" role="tab"
            :tabindex="tab === 'claims' ? 0 : -1" :aria-selected="tab === 'claims'"
            aria-controls="my-claims-panel" @click="selectTab('claims')" @keydown="handleTabKey">
            我的认领 <span>{{ myClaims.length }}</span>
          </button>
        </div>
        <button type="button" class="studio-refresh" :disabled="busy" @click="reload">
          <Icon name="refresh" :size="16" :class="{ spinning: busy }"/>{{ busy ? "更新中…" : "刷新记录" }}
        </button>
      </div>

      <div v-if="actionError && !selectedItem" class="action-alert" role="alert">
        <span>{{ actionError }}</span><button type="button" @click="actionError = ''">关闭</button>
      </div>

      <section v-if="tab === 'items'" id="my-items-panel" role="tabpanel" aria-labelledby="my-items-tab" class="studio-list">
        <div v-if="!myItems.length" class="workspace-empty">
          <img src="/objects/box.png" alt="">
          <h2>还没有发布记录</h2>
          <div class="empty-actions">
            <RouterLink to="/lost" class="pill lost">发布寻物</RouterLink>
            <RouterLink to="/found" class="pill found">发布招领</RouterLink>
          </div>
        </div>
        <div v-else class="item-grid-studio">
          <article v-for="(item, index) in myItems" :key="item.id" class="studio-item"
            :style="{ '--accent': itemColor(displayItem(item)) }">
            <div class="item-art">
              <span class="item-index">#{{ String(index + 1).padStart(2, "0") }}</span>
              <img :src="picture(displayItem(item))" :alt="item.title" :class="{ photo: displayItem(item).photo }">
            </div>
            <div class="item-content">
              <div class="row-badges">
                <span class="tag" :class="item.type">{{ item.type === "LOST" ? "寻物" : "招领" }}</span>
                <span class="status-chip" :class="statusClass(item.status)"><i></i>{{ itemStatuses[item.status] || "状态待更新" }}</span>
              </div>
              <h2>{{ item.title }}</h2>
              <p v-if="item.description" class="item-desc">{{ item.description }}</p>
              <div class="item-meta">
                <span><Icon name="pin" :size="15"/>{{ item.location }}</span>
                <span><Icon name="clock" :size="15"/>{{ formatDate(item.createdAt) }} 发布</span>
              </div>
              <div class="item-actions">
                <button v-if="item.type === 'FOUND' && ['OPEN', 'IN_PROGRESS'].includes(item.status)"
                  type="button" class="pill dark compact" :disabled="busy" @click="openReview(item)">
                  {{ item.status === "IN_PROGRESS" ? "跟进交接" : "查看认领申请" }}<Icon name="arrow-right" :size="16"/>
                </button>
                <RouterLink :to="'/items/' + item.id" class="pill light compact">查看详情</RouterLink>
                <button v-if="item.status === 'OPEN' && closeTarget !== item.id" type="button"
                  class="quiet-action" :disabled="busy" @click="closeTarget = item.id">关闭信息</button>
              </div>
              <div v-if="closeTarget === item.id" class="inline-confirm" role="group" :aria-label="`确认关闭${item.title}`">
                <div>
                  <strong>确认关闭这条信息？</strong>
                  <p>关闭后不再公开展示，也无法接收新的认领申请。</p>
                </div>
                <div class="confirm-actions">
                  <button type="button" class="quiet-action" :disabled="busy" @click="closeTarget = null">暂不关闭</button>
                  <button type="button" class="pill dark compact" :disabled="busy" @click="closeItem(item)">{{ busy ? "正在处理…" : "确认关闭" }}</button>
                </div>
              </div>
            </div>
          </article>
        </div>
      </section>

      <section v-else id="my-claims-panel" role="tabpanel" aria-labelledby="my-claims-tab" class="studio-list claim-list">
        <div v-if="!myClaims.length" class="workspace-empty">
          <img src="/objects/empty.png" alt="">
          <h2>暂无认领申请</h2>
          <RouterLink to="/" class="pill dark">浏览失物招领 <Icon name="arrow-right"/></RouterLink>
        </div>
        <article v-for="claim in myClaims" :key="claim.id" class="claim-card">
          <div class="claim-head">
            <div>
              <span class="claim-no">认领申请 #{{ claim.id }}</span>
              <h2>{{ claimTitle(claim) }}</h2>
              <p>{{ formatDate(claim.createdAt) }} 提交申请</p>
            </div>
            <div class="claim-right">
              <span class="status-chip" :class="statusClass(claim.status)"><i></i>{{ claimStatuses[claim.status] || "状态待更新" }}</span>
              <span class="claim-symbol"><Icon :name="claim.status === 'COMPLETED' ? 'check' : 'shield'" :size="25"/></span>
            </div>
          </div>

          <div class="claim-proof">
            <span><Icon name="shield" :size="15"/>我提交的核验说明 <small>仅你与发布者可见</small></span>
            <p>{{ claim.proofText }}</p>
          </div>

          <p v-if="claim.status === 'PENDING'" class="claim-guidance"><Icon name="clock" :size="16"/>申请已提交，等待发布者审核。</p>
          <p v-else-if="claim.status === 'REJECTED'" class="claim-guidance">认领申请未通过审核，可以继续浏览其他招领信息。</p>

          <div v-if="['APPROVED', 'COMPLETED'].includes(claim.status)" class="handover-panel">
            <div class="handover-top">
              <strong>{{ claim.status === "COMPLETED" ? "物品已完成交接" : "核验已通过，等待双方确认交接" }}</strong>
              <span>{{ confirmedCount(claim) }}/2 已确认</span>
            </div>
            <div class="handover-steps">
              <div :class="{ confirmed: claim.ownerConfirmed }">
                <span class="step-mark"><Icon :name="claim.ownerConfirmed ? 'check' : 'clock'" :size="15"/></span>
                <span><strong>发布者</strong><small>{{ claim.ownerConfirmed ? "已确认交接" : "等待确认" }}</small></span>
              </div>
              <span class="handover-line" :class="{ complete: claim.status === 'COMPLETED' }"></span>
              <div :class="{ confirmed: claim.claimantConfirmed }">
                <span class="step-mark"><Icon :name="claim.claimantConfirmed ? 'check' : 'clock'" :size="15"/></span>
                <span><strong>我</strong><small>{{ claim.claimantConfirmed ? "已确认交接" : "等待确认" }}</small></span>
              </div>
            </div>
            <div v-if="claim.status === 'APPROVED' && !claim.claimantConfirmed && handoverTarget !== claim.id" class="handover-action">
              <span>请在实际收到物品后确认。</span>
              <button type="button" class="pill dark compact" :disabled="busy" @click="handoverTarget = claim.id">我已收到物品 <Icon name="check" :size="16"/></button>
            </div>
            <div v-if="handoverTarget === claim.id && claim.status === 'APPROVED' && !claim.claimantConfirmed"
              class="inline-confirm" role="group" aria-label="确认已收到物品">
              <div>
                <strong>已经当面核对并收到物品了吗？</strong>
                <p>双方确认后，这次交接将标记为完成。</p>
              </div>
              <div class="confirm-actions">
                <button type="button" class="quiet-action" :disabled="busy" @click="handoverTarget = null">还没有</button>
                <button type="button" class="pill dark compact" :disabled="busy" @click="confirmReceived(claim)">{{ busy ? "正在确认…" : "确认已收到" }}</button>
              </div>
            </div>
          </div>

          <RouterLink v-if="claimItem(claim)" :to="'/items/' + claim.itemId" class="claim-link">查看物品详情 <Icon name="arrow-right" :size="17"/></RouterLink>
        </article>
      </section>

      <aside class="workspace-tip">
        <span><Icon name="shield" :size="20"/></span>
        <p>请在校园公共场所核验并交接物品，实际交接后双方分别确认。认领核验说明不会公开展示。</p>
      </aside>
    </template>

    <div v-if="selectedItem" class="review-backdrop" @click.self="closeReview">
      <section class="review-dialog" role="dialog" aria-modal="true" aria-labelledby="review-title" tabindex="-1">
        <div class="review-head">
          <div>
            <span class="review-kicker">认领审核 · CLAIM REVIEW</span>
            <h2 id="review-title">{{ selectedItem.title }}</h2>
            <p>{{ selectedItem.location }} · {{ formatDate(selectedItem.createdAt) }} 发布</p>
          </div>
          <button type="button" class="modal-close" aria-label="关闭认领申请" @click="closeReview"><Icon name="close" :size="22"/></button>
        </div>
        <p class="review-intro">核对认领人提交的私密说明后决定是否同意。审核通过后，仅认领双方可以查看联系方式。</p>
        <div v-if="reviewLoading" class="review-loading" role="status">正在读取申请…</div>
        <div v-else-if="!reviewClaims.length" class="review-empty">
          <Icon name="shield" :size="38"/>
          <h3>还没有认领申请</h3>
          <p>收到申请后，认领人填写的核验说明会显示在这里。</p>
        </div>
        <div v-else class="review-stack">
          <article v-for="claim in reviewClaims" :key="claim.id" class="review-card">
            <div class="review-card-head">
              <strong>申请 #{{ claim.id }}</strong>
              <span class="status-chip" :class="statusClass(claim.status)"><i></i>{{ claimStatuses[claim.status] || "状态待更新" }}</span>
            </div>
            <div class="review-proof">
              <span>认领人提交的核验说明</span>
              <p>{{ claim.proofText }}</p>
            </div>
            <div v-if="claim.status === 'PENDING'" class="review-actions">
              <button type="button" class="pill dark compact" :disabled="busy" @click="decide(claim, true)">同意认领 <Icon name="check" :size="16"/></button>
              <button type="button" class="pill light compact" :disabled="busy" @click="decide(claim, false)">拒绝申请</button>
            </div>
            <div v-else-if="claim.status === 'APPROVED'" class="review-handover">
              <p>发布者 {{ claim.ownerConfirmed ? "已确认" : "待确认" }} · 认领人 {{ claim.claimantConfirmed ? "已确认" : "待确认" }}</p>
              <button v-if="!claim.ownerConfirmed" type="button" class="pill dark compact" :disabled="busy" @click="confirmHandoverOwner(claim)">确认已交接 <Icon name="check" :size="16"/></button>
              <p v-else class="waiting">你已确认交接，等待对方确认。</p>
            </div>
            <p v-else-if="claim.status === 'COMPLETED'" class="review-result complete">这次交接已完成。</p>
            <p v-else class="review-result">已拒绝这条认领申请。</p>
          </article>
        </div>
        <p v-if="actionError" class="review-error" role="alert">{{ actionError }}</p>
      </section>
    </div>
  </section>
</template>

<style scoped>
.workspace-studio {
  width: min(1320px, 100%);
  margin: 0 auto;
  padding: 12px var(--gutter) 80px;
}
.workspace-hero {
  position: relative;
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 30px;
  padding: clamp(26px, 3.6vw, 52px) 0 clamp(34px, 4.5vw, 64px);
}
.review-kicker {
  display: block;
  font: 900 12px/1.2 "Segoe UI", sans-serif;
  letter-spacing: .15em;
  color: #7c1d4e;
  margin-bottom: 10px;
}
.hero-copy { max-width: 820px; position: relative; z-index: 2; }
.hero-copy h1 {
  font: 1000 clamp(48px, 6.6vw, 102px)/.95 "Arial Black", "Segoe UI", sans-serif;
  letter-spacing: -.07em;
  margin: 0;
  transform: rotate(-1.2deg);
  transform-origin: left bottom;
  overflow-wrap: anywhere;
}
.hero-sticker {
  position: absolute;
  right: 6%;
  top: 14px;
  width: 96px;
  height: 96px;
  display: grid;
  place-items: center;
  border-radius: 45% 55% 48% 52% / 52% 44% 56% 48%;
  background: var(--milk);
  color: #b20a56;
  box-shadow: 8px 10px 0 #201a3014, 0 18px 30px #442b4724;
  transform: rotate(12deg);
  animation: wobble 5s ease-in-out infinite;
}
.workspace-empty {
  display: grid;
  justify-items: center;
  gap: 15px;
  padding: clamp(38px, 5vw, 68px) 28px;
  text-align: center;
  border-radius: 36px;
  background: #fffdf5e8;
  box-shadow: 8px 10px 0 #201a3010, 0 24px 50px #46284620;
}
.workspace-empty.big { min-height: 360px; align-content: center; }
.workspace-empty img { width: 106px; height: 106px; object-fit: contain; }
.workspace-empty h2 { font-size: clamp(25px, 3vw, 38px); letter-spacing: -.05em; font-weight: 950; }
.empty-actions { display: flex; flex-wrap: wrap; justify-content: center; gap: 12px; margin-top: 6px; }
.spinning { animation: spin 1s linear infinite; }

.guest-wrap { display: grid; place-items: center; padding-bottom: 30px; }
.guest-poster {
  position: relative;
  width: min(940px, 100%);
  display: grid;
  grid-template-columns: minmax(220px, .82fr) minmax(0, 1.18fr);
  gap: clamp(28px, 4vw, 56px);
  align-items: center;
  padding: clamp(24px, 3.5vw, 44px);
  border-radius: 10px 10px 48px 10px;
  background: var(--milk);
  box-shadow: 12px 14px 0 #201a3011, 0 30px 60px #46284626;
  transform: rotate(-.6deg);
}
.guest-tape {
  position: absolute;
  top: -14px;
  left: 50%;
  width: 132px;
  height: 34px;
  transform: translateX(-50%) rotate(2deg);
  background: #96e6d1d9;
  clip-path: polygon(3% 8%, 98% 0, 100% 88%, 1% 100%);
}
.guest-art {
  display: grid;
  place-items: center;
  min-height: 290px;
  border-radius: 34px 34px 70px 34px;
  background: #ffda63;
  overflow: hidden;
}
.guest-art img { width: 78%; height: 230px; object-fit: contain; transform: rotate(-10deg); filter: drop-shadow(0 18px 12px #30203d30); }
.guest-copy h2 { font-size: clamp(32px, 4vw, 54px); line-height: 1.13; letter-spacing: -.055em; font-weight: 950; }
.guest-copy p { margin-top: 18px; color: #5b4d5d; font-size: 16px; line-height: 1.75; max-width: 480px; }
.guest-actions { display: flex; flex-wrap: wrap; gap: 12px; margin-top: 26px; }
.guest-actions .pill.light { background: white; box-shadow: 0 0 0 1px #201a301f; }

.studio-stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: clamp(16px, 2.2vw, 30px);
  margin-bottom: clamp(32px, 4vw, 54px);
}
.stat-card {
  position: relative;
  min-height: 154px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  padding: clamp(22px, 2.4vw, 32px);
  border-radius: 32px 32px 60px 32px;
  overflow: hidden;
  box-shadow: 8px 10px 0 #201a3014, 0 20px 38px #46284618;
  transform: rotate(-.8deg);
  transition: transform .32s var(--spring), box-shadow .32s;
}
.stat-card:nth-child(2) { transform: rotate(.7deg); border-radius: 32px 56px 32px 32px; }
.stat-card:nth-child(3) { transform: rotate(-.35deg); border-radius: 50px 32px 32px 32px; }
.stat-card:hover { transform: rotate(0) translateY(-5px); box-shadow: 9px 14px 0 #201a3017, 0 26px 44px #46284624; }
.stat-card.pink { background: #ffc5dc; }
.stat-card.mint { background: #99e7d1; }
.stat-card.yellow { background: #ffe082; }
.stat-label { font-size: 15px; font-weight: 850; position: relative; z-index: 2; }
.stat-card strong {
  margin-top: 10px;
  display: flex;
  align-items: baseline;
  gap: 8px;
  font: 1000 clamp(46px, 5vw, 72px)/1 "Arial Black", "Segoe UI", sans-serif;
  letter-spacing: -.06em;
  position: relative;
  z-index: 2;
}
.stat-card strong small { font: 700 14px/1 "PingFang SC", "Microsoft YaHei", sans-serif; letter-spacing: 0; }
.stat-number {
  position: absolute;
  right: -2px;
  bottom: -20px;
  font: 1000 112px/1 "Arial Black", "Segoe UI", sans-serif;
  letter-spacing: -.09em;
  color: #fffdf53d;
  transform: rotate(-8deg);
}

.recommendation-panel { margin: 0 0 clamp(30px, 4vw, 50px); }
.recommendation-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}
.recommendation-head h2 {
  font-size: clamp(24px, 2.6vw, 36px);
  font-weight: 950;
  letter-spacing: -.05em;
}
.recommendation-head span { color: #5f5466; font-size: 13px; font-weight: 700; }
.recommendation-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: clamp(14px, 1.8vw, 24px);
}
.recommendation-card {
  min-width: 0;
  display: grid;
  grid-template-columns: 92px minmax(0, 1fr);
  gap: 15px;
  align-items: center;
  padding: 12px;
  border-radius: 8px 8px 28px 8px;
  background: var(--milk);
  box-shadow: 6px 8px 0 #201a3010, 0 16px 30px #4628461c;
  transform: rotate(-.45deg);
  transition: transform .3s var(--spring), box-shadow .3s var(--ease);
}
.recommendation-card:nth-child(2) { transform: rotate(.45deg); }
.recommendation-card:nth-child(3) { transform: rotate(-.25deg); }
.recommendation-card:hover,
.recommendation-card:focus-visible {
  transform: rotate(0) translateY(-5px);
  box-shadow: 8px 11px 0 #201a3014, 0 22px 36px #46284628;
}
.recommendation-art {
  width: 92px;
  height: 92px;
  display: grid;
  place-items: center;
  overflow: hidden;
  border-radius: 22px 22px 34px 22px;
  background: var(--accent);
}
.recommendation-art img { width: 82%; height: 82%; object-fit: contain; transform: rotate(-6deg); }
.recommendation-art img.photo { width: 90%; height: 90%; object-fit: cover; border-radius: 17px; transform: none; }
.recommendation-copy { min-width: 0; }
.recommendation-copy h3 {
  margin: 8px 0 6px;
  font-size: 19px;
  line-height: 1.25;
  font-weight: 900;
  letter-spacing: -.035em;
  overflow-wrap: anywhere;
}
.recommendation-copy p {
  display: flex;
  align-items: center;
  gap: 5px;
  color: #625567;
  font-size: 12px;
  margin: 0;
}
.recommendation-reasons {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 9px;
}
.recommendation-reasons span {
  padding: 3px 7px;
  border-radius: 99px;
  background: #f1ece3;
  color: #65566a;
  font-size: 10px;
  font-weight: 700;
}

.studio-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  margin-bottom: 24px;
}
.studio-tabs {
  display: flex;
  position: relative;
  isolation: isolate;
  padding: 5px;
  border-radius: 999px;
  background: #fffdf580;
  box-shadow: 0 12px 28px #46284613;
}
.studio-tabs::before {
  content: "";
  position: absolute;
  z-index: -1;
  inset: 5px auto 5px 5px;
  width: calc((100% - 10px) / 2);
  border-radius: inherit;
  background: var(--ink);
  transform: translateX(calc(var(--tab) * 100%));
  transition: transform .36s var(--spring);
}
.studio-tabs button {
  min-width: clamp(132px, 15vw, 190px);
  height: 45px;
  padding-inline: 19px;
  border-radius: 999px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 9px;
  font-weight: 850;
  color: #4f4355;
  transition: color .2s;
}
.studio-tabs button[aria-selected="true"] { color: white; }
.studio-tabs button span {
  display: grid;
  place-items: center;
  min-width: 24px;
  height: 24px;
  padding-inline: 6px;
  border-radius: 99px;
  background: #201a3017;
  font-size: 12px;
}
.studio-tabs button[aria-selected="true"] span { background: #ffffff2b; }
.studio-refresh {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 44px;
  padding: 0 17px;
  border-radius: 999px;
  background: #fffdf591;
  font-weight: 800;
  font-size: 14px;
  box-shadow: 0 8px 20px #46284610;
  transition: translate .22s var(--ease), background .2s;
}
.studio-refresh:hover:not(:disabled) { translate: 0 -2px; background: #fffdf5; }
.action-alert {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
  padding: 14px 18px;
  border-radius: 18px;
  background: #fffdf5;
  color: #8b0e40;
  font-size: 14px;
  font-weight: 700;
  box-shadow: 0 12px 24px #46284612;
}
.action-alert button { text-decoration: underline; text-underline-offset: 3px; }

.item-grid-studio {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: clamp(20px, 2.4vw, 32px);
}
.studio-item {
  position: relative;
  display: grid;
  grid-template-columns: minmax(150px, .43fr) minmax(0, 1fr);
  min-width: 0;
  background: var(--milk);
  border-radius: 8px 8px 42px 8px;
  padding: 14px;
  box-shadow: 7px 9px 0 #201a3010, 0 22px 42px #46284620;
  transform: rotate(-.45deg);
  transition: transform .32s var(--spring), box-shadow .32s;
}
.studio-item:nth-child(even) { transform: rotate(.5deg); border-radius: 8px 42px 8px 8px; }
.studio-item:hover { transform: rotate(0) translateY(-5px); box-shadow: 9px 13px 0 #201a3014, 0 28px 48px #4628462b; }
.item-art {
  position: relative;
  min-height: 250px;
  display: grid;
  place-items: center;
  overflow: hidden;
  border-radius: 24px 24px 42px 24px;
  background: var(--accent);
  isolation: isolate;
}
.item-art::before {
  content: "";
  position: absolute;
  width: 76%;
  aspect-ratio: 1;
  border-radius: 48% 52% 58% 42%;
  background: #fffdf56b;
  transform: rotate(-12deg);
  z-index: -1;
}
.item-art img {
  width: 78%;
  height: 78%;
  object-fit: contain;
  filter: drop-shadow(0 17px 12px #30203d30);
  transform: rotate(-8deg);
}
.item-art img.photo { width: 90%; height: 90%; object-fit: cover; border-radius: 20px; }
.item-index {
  position: absolute;
  top: 13px;
  left: 13px;
  padding: 5px 9px;
  border-radius: 99px;
  background: #fffdf5d9;
  font: 900 11px/1 "Arial Black", "Segoe UI", sans-serif;
  letter-spacing: .06em;
}
.item-content {
  display: flex;
  flex-direction: column;
  min-width: 0;
  padding: 9px 8px 7px 20px;
}
.row-badges { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.status-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 10px;
  border-radius: 99px;
  background: #ebe6de;
  color: #5e5561;
  font-size: 12px;
  font-weight: 800;
  white-space: nowrap;
}
.status-chip i { width: 6px; height: 6px; border-radius: 50%; background: currentColor; }
.status-chip.active { color: #0b5b50; background: #c9f3e6; }
.status-chip.waiting { color: #704c00; background: #ffe9a9; }
.status-chip.complete { color: #6a1640; background: #ffd0e2; }
.item-content h2 {
  margin-top: 14px;
  font-size: clamp(25px, 2.45vw, 36px);
  line-height: 1.14;
  letter-spacing: -.055em;
  font-weight: 950;
  overflow-wrap: anywhere;
}
.item-desc {
  margin-top: 11px;
  color: #594d5c;
  font-size: 14px;
  line-height: 1.72;
  font-weight: 500;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.item-meta {
  display: grid;
  gap: 6px;
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px dashed #34233c55;
  color: #5b4e60;
  font-size: 13px;
  font-weight: 600;
}
.item-meta span { display: flex; align-items: center; gap: 6px; min-width: 0; overflow-wrap: anywhere; }
.item-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 9px;
  margin-top: auto;
  padding-top: 20px;
}
.pill.compact { min-height: 40px; padding: 0 16px; font-size: 13px; gap: 6px; }
.item-actions .pill.light,
.review-actions .pill.light { background: white; box-shadow: 0 0 0 1px #201a3021; }
.quiet-action {
  padding: 9px 7px;
  color: #65566a;
  font-size: 13px;
  font-weight: 750;
  text-decoration: underline;
  text-underline-offset: 4px;
}
.inline-confirm {
  margin-top: 16px;
  padding: 15px;
  border-radius: 18px;
  background: #f1ece2;
  display: grid;
  gap: 12px;
}
.inline-confirm strong { display: block; font-size: 14px; }
.inline-confirm p { margin-top: 4px; color: #675b69; font-size: 13px; line-height: 1.6; }
.confirm-actions { display: flex; flex-wrap: wrap; align-items: center; justify-content: flex-end; gap: 8px; }

.claim-list { display: grid; gap: 24px; }
.claim-card {
  position: relative;
  padding: clamp(22px, 2.8vw, 36px);
  border-radius: 8px 8px 42px 8px;
  background: var(--milk);
  box-shadow: 7px 9px 0 #201a3010, 0 22px 42px #46284620;
  transform: rotate(-.25deg);
}
.claim-card:nth-child(even) { transform: rotate(.25deg); }
.claim-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 22px; }
.claim-no { color: #8b2154; font-size: 12px; font-weight: 850; letter-spacing: .1em; text-transform: uppercase; }
.claim-head h2 { margin-top: 7px; font-size: clamp(29px, 3.2vw, 46px); line-height: 1.12; letter-spacing: -.055em; font-weight: 950; overflow-wrap: anywhere; }
.claim-head p { margin-top: 9px; color: #66576a; font-size: 13px; font-weight: 600; }
.claim-right { display: flex; align-items: center; gap: 12px; flex: none; }
.claim-symbol {
  width: 52px;
  height: 52px;
  display: grid;
  place-items: center;
  border-radius: 45% 55% 48% 52%;
  background: #ffe082;
  transform: rotate(8deg);
}
.claim-proof {
  margin-top: 22px;
  padding: 18px 20px;
  border-radius: 20px;
  background: #f2eee6;
}
.claim-proof > span { display: flex; flex-wrap: wrap; align-items: center; gap: 7px; font-size: 13px; font-weight: 850; color: #504357; }
.claim-proof small { color: #887c8c; font-weight: 500; margin-left: auto; }
.claim-proof p { margin-top: 10px; color: #4f4354; font-size: 15px; line-height: 1.75; white-space: pre-wrap; overflow-wrap: anywhere; }
.claim-guidance { display: flex; align-items: center; gap: 8px; margin-top: 18px; color: #64556a; font-size: 14px; font-weight: 650; }
.handover-panel {
  margin-top: 20px;
  padding: 20px;
  border-radius: 22px;
  background: #d8f3eb;
}
.handover-top { display: flex; justify-content: space-between; gap: 14px; align-items: center; font-size: 14px; }
.handover-top span { flex: none; padding: 5px 10px; border-radius: 99px; background: #fffdf5a6; font-size: 12px; font-weight: 800; }
.handover-steps { display: grid; grid-template-columns: 1fr auto 1fr; align-items: center; gap: 14px; margin-top: 20px; }
.handover-steps > div { display: flex; align-items: center; gap: 10px; opacity: .58; }
.handover-steps > div.confirmed { opacity: 1; }
.step-mark { width: 34px; height: 34px; display: grid; place-items: center; border-radius: 50%; background: #fffdf5a6; flex: none; }
.handover-steps strong, .handover-steps small { display: block; }
.handover-steps strong { font-size: 14px; }
.handover-steps small { margin-top: 2px; color: #53635e; font-size: 12px; }
.handover-line { width: clamp(34px, 8vw, 100px); height: 2px; background: repeating-linear-gradient(to right, #52776d66 0 7px, transparent 7px 12px); }
.handover-line.complete { background: #07584d; }
.handover-action { display: flex; justify-content: space-between; align-items: center; gap: 16px; margin-top: 18px; padding-top: 16px; border-top: 1px solid #5f8a7e3d; font-size: 13px; color: #405951; font-weight: 600; }
.claim-link { display: inline-flex; align-items: center; gap: 7px; margin-top: 20px; font-size: 14px; font-weight: 800; color: #6f1644; }
.claim-link:hover { text-decoration: underline; text-underline-offset: 4px; }

.workspace-tip {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  margin-top: 34px;
  padding: 18px 20px;
  border-radius: 22px;
  background: #fffdf594;
  color: #55485a;
  font-size: 13px;
  line-height: 1.75;
}
.workspace-tip > span { flex: none; width: 34px; height: 34px; display: grid; place-items: center; border-radius: 50%; background: var(--ink); color: white; }

.review-backdrop {
  position: fixed;
  z-index: 1000;
  inset: 0;
  display: grid;
  place-items: center;
  padding: 18px;
  background: #201a308f;
  backdrop-filter: blur(8px);
  animation: fadeIn .2s ease both;
}
.review-dialog {
  width: min(720px, 100%);
  max-height: min(86svh, 860px);
  overflow: auto;
  padding: clamp(24px, 3.4vw, 42px);
  border-radius: 14px 14px 50px 14px;
  background: var(--milk);
  box-shadow: 12px 16px 0 #201a3026, 0 36px 90px #17102266;
  animation: rise .32s var(--spring) both;
  outline: none;
}
.review-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 20px; }
.review-head h2 { font-size: clamp(29px, 4vw, 46px); line-height: 1.12; letter-spacing: -.055em; font-weight: 950; overflow-wrap: anywhere; }
.review-head p { margin-top: 9px; color: #66566a; font-size: 14px; }
.modal-close {
  flex: none;
  width: 44px;
  height: 44px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: var(--ink);
  color: white;
  transition: rotate .3s var(--spring);
}
.modal-close:hover { rotate: 90deg; }
.review-intro { margin-top: 18px; padding: 14px 16px; border-radius: 17px; background: #f0ece3; color: #5e5062; font-size: 14px; line-height: 1.7; }
.review-loading, .review-empty { display: grid; justify-items: center; gap: 12px; padding: 50px 16px 30px; text-align: center; color: #65566a; }
.review-empty h3 { font-size: 22px; color: var(--ink); }
.review-stack { display: grid; gap: 18px; margin-top: 22px; }
.review-card { padding: 20px; border-radius: 22px; background: #f3eee5; box-shadow: inset 0 0 0 1px #201a3010; }
.review-card-head { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 10px; }
.review-card-head strong { font-size: 16px; }
.review-proof { margin-top: 14px; padding: 15px; border-radius: 16px; background: var(--milk); }
.review-proof span { display: block; color: #765a71; font-size: 12px; font-weight: 800; }
.review-proof p { margin-top: 8px; font-size: 15px; line-height: 1.75; white-space: pre-wrap; overflow-wrap: anywhere; }
.review-actions, .review-handover { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; margin-top: 16px; }
.review-handover p { flex: 1 1 100%; color: #534657; font-size: 14px; font-weight: 700; }
.review-handover .waiting { color: #6f5b22; margin: 0; }
.review-result { margin-top: 15px; color: #66566a; font-size: 14px; font-weight: 700; }
.review-result.complete { color: #07584d; }
.review-error { margin-top: 18px; padding: 13px 15px; border-radius: 15px; background: #ffe2e5; color: #8b0e40; font-size: 14px; font-weight: 700; }
@keyframes spin { to { transform: rotate(360deg); } }
@keyframes wobble { 50% { transform: rotate(4deg) translateY(-6px); } }
@keyframes fadeIn { from { opacity: 0; } }
@keyframes rise { from { opacity: 0; transform: translateY(22px) scale(.97); } }

@media (max-width: 1080px) {
  .workspace-hero { align-items: flex-start; flex-direction: column; }
  .item-grid-studio { grid-template-columns: 1fr; }
  .recommendation-grid { grid-template-columns: 1fr; }
  .studio-item { grid-template-columns: minmax(180px, .38fr) minmax(0, 1fr); }
}
@media (max-width: 760px) {
  .workspace-studio { padding-top: 0; padding-bottom: 54px; }
  .workspace-hero { padding-top: 20px; padding-bottom: 34px; }
  .hero-copy h1 { font-size: clamp(44px, 13vw, 68px); }
  .hero-sticker { width: 68px; height: 68px; right: 3%; top: 6px; }
  .hero-sticker svg { width: 25px; height: 25px; }
  .studio-stats { grid-template-columns: 1fr; gap: 15px; }
  .recommendation-card { grid-template-columns: 78px minmax(0, 1fr); }
  .recommendation-art { width: 78px; height: 78px; }
  .stat-card { min-height: 132px; padding: 21px 24px; }
  .stat-card strong { font-size: 48px; }
  .stat-number { font-size: 100px; bottom: -18px; }
  .studio-toolbar { align-items: stretch; flex-direction: column; }
  .studio-tabs { width: 100%; }
  .studio-tabs button { flex: 1; min-width: 0; padding-inline: 10px; }
  .studio-refresh { align-self: flex-end; }
  .studio-item { grid-template-columns: 1fr; }
  .item-art { min-height: 250px; }
  .item-content { padding: 18px 6px 6px; }
  .item-actions { margin-top: 0; }
  .guest-poster { grid-template-columns: 1fr; padding: 22px 20px 28px; gap: 22px; }
  .guest-art { min-height: 190px; }
  .guest-art img { height: 155px; }
  .guest-copy h2 { font-size: 34px; }
  .guest-actions .pill { flex: 1; padding-inline: 14px; }
  .claim-head { flex-direction: column; }
  .claim-right { width: 100%; justify-content: space-between; }
  .claim-proof small { margin-left: 0; }
  .handover-top { align-items: flex-start; flex-direction: column; }
  .handover-action { align-items: flex-start; flex-direction: column; }
  .review-backdrop { padding: 10px; align-items: end; }
  .review-dialog { max-height: 90svh; border-radius: 28px 28px 10px 10px; padding: 24px 18px 30px; }
}
@media (prefers-reduced-motion: reduce) {
  .hero-sticker, .spinning { animation: none; }
}
</style>
