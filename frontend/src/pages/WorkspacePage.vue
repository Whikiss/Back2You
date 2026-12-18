<script setup>
import { computed, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import Icon from "../components/Icon.vue";
import { usePlatform } from "../composables/usePlatform";

const emit = defineEmits(["require-auth", "review", "detail"]);
const {
  account,
  items,
  myItems,
  myClaims,
  loading,
  initializing,
  pending,
  close,
  confirm,
  refresh,
} = usePlatform();
const route = useRoute();
const router = useRouter();
const tab = ref(route.query.tab === "claims" ? "claims" : "items");
const closeTarget = ref(null);
const handoverTarget = ref(null);
const localBusy = ref(false);
const busy = computed(() => Boolean(pending.value || localBusy.value));
const openCount = computed(
  () => myItems.value.filter((item) => item.status === "OPEN").length,
);
const handoverCount = computed(
  () => myClaims.value.filter((claim) => claim.status === "APPROVED").length,
);
const returnedCount = computed(
  () => myItems.value.filter((item) => item.status === "RETURNED").length,
);
const itemMap = computed(
  () =>
    new Map(
      [...items.value, ...myItems.value].map((item) => [String(item.id), item]),
    ),
);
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
const welcomeName = computed(
  () => account.value?.displayName || account.value?.username || "同学",
);
const showLoading = computed(
  () =>
    initializing.value ||
    (loading.value && !myItems.value.length && !myClaims.value.length),
);

function formatDate(value) {
  if (!value) return "时间未记录";
  const date = new Date(value);
  return Number.isNaN(date.getTime())
    ? "时间未记录"
    : date.toLocaleDateString("zh-CN", {
        year: "numeric",
        month: "2-digit",
        day: "2-digit",
      });
}
function getClaimItem(claim) {
  return itemMap.value.get(String(claim.itemId));
}
function claimTitle(claim) {
  return getClaimItem(claim)?.title || `物品信息 #${claim.itemId}`;
}
function statusClass(status) {
  return (
    {
      OPEN: "active",
      IN_PROGRESS: "waiting",
      RETURNED: "complete",
      CLOSED: "closed",
      PENDING: "waiting",
      APPROVED: "active",
      REJECTED: "closed",
      COMPLETED: "complete",
    }[status] || "closed"
  );
}
function showDetail(claim) {
  const item = getClaimItem(claim);
  if (item) emit("detail", item);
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
  const value =
    event.key === "Home"
      ? "items"
      : event.key === "End"
        ? "claims"
        : tab.value === "items"
          ? "claims"
          : "items";
  selectTab(value);
  event.currentTarget.parentElement
    .querySelector(`[data-tab="${value}"]`)
    ?.focus();
}
async function closeItem(item) {
  if (busy.value) return;
  localBusy.value = true;
  try {
    await close(item);
    closeTarget.value = null;
  } catch {
  } finally {
    localBusy.value = false;
  }
}
async function confirmHandover(claim) {
  if (busy.value) return;
  localBusy.value = true;
  try {
    await confirm(claim);
    handoverTarget.value = null;
  } catch {
  } finally {
    localBusy.value = false;
  }
}
async function reload() {
  if (busy.value || loading.value) return;
  localBusy.value = true;
  try {
    await refresh();
  } catch {
  } finally {
    localBusy.value = false;
  }
}
watch(tab, () => {
  closeTarget.value = null;
  handoverTarget.value = null;
});
watch(account, () => {
  closeTarget.value = null;
  handoverTarget.value = null;
});
watch(
  () => route.query.tab,
  (value) => {
    tab.value = value === "claims" ? "claims" : "items";
  },
);
</script>

<template>
  <div class="workspace-page">
    <header class="page-heading workspace-heading">
      <div>
        <h1>个人中心</h1>
        <p class="muted">
          {{
            account
              ? `${welcomeName}，查看和管理你的发布与认领。`
              : "登录后管理发布和认领。"
          }}
        </p>
      </div>
      <a class="btn primary" href="/#/found"
        ><Icon name="plus" :size="17" /> 发布信息</a
      >
    </header>

    <section
      v-if="showLoading"
      class="panel empty-state workspace-empty"
      aria-live="polite"
    >
      <span class="empty-illustration"
        ><Icon name="refresh" :size="30" class="loading-icon"
      /></span>
      <h2>正在加载记录</h2>
      <p>正在读取发布记录和认领状态。</p>
    </section>
    <section v-else-if="!account" class="panel empty-state workspace-empty">
      <span class="empty-illustration"><Icon name="user" :size="35" /></span>

      <h2>登录后管理发布和认领</h2>
      <p>登录后可查看发布记录、审核认领申请和确认交接。</p>
      <button class="btn primary" type="button" @click="emit('require-auth')">
        登录 / 注册 <Icon name="arrow-right" :size="16" /></button
      ><a class="workspace-browse" href="/">查看失物招领</a>
    </section>

    <template v-else>
      <section class="workspace-stats" aria-label="发布与认领概览">
        <div class="stat-card">
          <span class="stat-icon blue"><Icon name="list" :size="20" /></span>
          <div>
            <span>公开展示中</span
            ><strong>{{ openCount }}<small>条信息</small></strong>
          </div>
          <span class="stat-background">01</span>
        </div>
        <div class="stat-card">
          <span class="stat-icon amber"><Icon name="clock" :size="20" /></span>
          <div>
            <span>我的待交接</span
            ><strong>{{ handoverCount }}<small>件物品</small></strong>
          </div>
          <span class="stat-background">02</span>
        </div>
        <div class="stat-card">
          <span class="stat-icon green"><Icon name="check" :size="20" /></span>
          <div>
            <span>已归还</span
            ><strong>{{ returnedCount }}<small>件物品</small></strong>
          </div>
          <span class="stat-background">03</span>
        </div>
      </section>

      <div class="workspace-toolbar">
        <div class="workspace-tabs" role="tablist" aria-label="个人中心记录">
          <button
            id="my-items-tab"
            data-tab="items"
            type="button"
            role="tab"
            :tabindex="tab === 'items' ? 0 : -1"
            :aria-selected="tab === 'items'"
            aria-controls="my-items-panel"
            :class="{ selected: tab === 'items' }"
            @click="selectTab('items')"
            @keydown="handleTabKey"
          >
            我的发布 <span>{{ myItems.length }}</span></button
          ><button
            id="my-claims-tab"
            data-tab="claims"
            type="button"
            role="tab"
            :tabindex="tab === 'claims' ? 0 : -1"
            :aria-selected="tab === 'claims'"
            aria-controls="my-claims-panel"
            :class="{ selected: tab === 'claims' }"
            @click="selectTab('claims')"
            @keydown="handleTabKey"
          >
            我的认领 <span>{{ myClaims.length }}</span>
          </button>
        </div>
        <button
          class="btn quiet refresh-button"
          type="button"
          :disabled="busy || loading"
          @click="reload"
        >
          <Icon
            name="refresh"
            :size="15"
            :class="{ 'loading-icon': loading }"
          />{{ loading ? "更新中" : "刷新记录" }}
        </button>
      </div>

      <section
        v-if="tab === 'items'"
        id="my-items-panel"
        role="tabpanel"
        aria-labelledby="my-items-tab"
        class="workspace-list"
      >
        <div v-if="!myItems.length" class="panel empty-state workspace-empty">
          <span class="empty-illustration"><Icon name="box" :size="34" /></span>
          <h2>暂无发布记录</h2>
          <p>丢失或拾获物品后，可以发布失物或招领信息。</p>
          <a class="btn primary" href="/#/found"
            ><Icon name="plus" :size="16" /> 发布信息</a
          >
        </div>
        <article
          v-for="item in myItems"
          :key="item.id"
          class="panel workspace-card item-row"
        >
          <div class="item-row-main">
            <div
              class="item-symbol"
              :class="item.type === 'LOST' ? 'lost' : 'found'"
            >
              <Icon
                :name="item.type === 'LOST' ? 'search' : 'box'"
                :size="28"
              />
            </div>
            <div class="item-summary">
              <div class="row-badges">
                <span class="item-kind">{{
                  item.type === "LOST" ? "寻物启事" : "拾物招领"
                }}</span><span
                  class="status-badge"
                  :class="statusClass(item.status)"
                  ><span></span
                  >{{ itemStatuses[item.status] || "状态待更新" }}</span
                >
              </div>
              <button
                type="button"
                class="item-title-button"
                @click="emit('detail', item)"
              >
                <h2>{{ item.title }}</h2>
              </button>
              <div class="row-meta">
                <span><Icon name="pin" :size="13" />{{ item.location }}</span>
                <span><Icon name="clock" :size="13" />{{
                    formatDate(item.createdAt)
                  }} 发布</span>
              </div>
            </div>
            <div class="row-actions">
              <button
                v-if="
                  item.type === 'FOUND' &&
                  ['OPEN', 'IN_PROGRESS'].includes(item.status)
                "
                class="btn secondary"
                type="button"
                :disabled="busy"
                @click="emit('review', item)"
              >
                {{ item.status === "IN_PROGRESS" ? "跟进交接" : "查看认领申请"
                }}<Icon name="arrow-right" :size="14" /></button
              ><button
                v-else
                class="btn secondary"
                type="button"
                @click="emit('detail', item)"
              >
                查看详情<Icon name="arrow-right" :size="14" /></button
              ><button
                v-if="item.status === 'OPEN' && closeTarget !== item.id"
                class="btn quiet close-button"
                type="button"
                :disabled="busy"
                @click="closeTarget = item.id"
              >
                关闭信息
              </button>
            </div>
          </div>
          <div
            v-if="closeTarget === item.id"
            class="inline-confirm"
            role="group"
            :aria-label="`确认关闭${item.title}`"
          >
            <div>
              <strong>确认关闭这条信息？</strong>
              <p>关闭后将不再公开展示，也无法接收新的认领申请。</p>
            </div>
            <div class="inline-actions">
              <button
                class="btn quiet"
                type="button"
                :disabled="busy"
                @click="closeTarget = null"
              >
                暂不关闭</button
              ><button
                class="btn secondary danger-action"
                type="button"
                :disabled="busy"
                @click="closeItem(item)"
              >
                {{ busy ? "正在处理…" : "确认关闭" }}
              </button>
            </div>
          </div>
        </article>
      </section>

      <section
        v-else
        id="my-claims-panel"
        role="tabpanel"
        aria-labelledby="my-claims-tab"
        class="workspace-list"
      >
        <div v-if="!myClaims.length" class="panel empty-state workspace-empty">
          <span class="empty-illustration"
            ><Icon name="search" :size="34"
          /></span>
          <h2>暂无认领申请</h2>
          <p>在招领信息中找到自己的物品后，可以提交认领申请和核验说明。</p>
          <a class="btn primary" href="/"
            >浏览失物招领 <Icon name="arrow-right" :size="16"
          /></a>
        </div>
        <article
          v-for="claim in myClaims"
          :key="claim.id"
          class="panel workspace-card claim-record"
        >
          <div class="claim-record-heading">
            <div>
              <div class="row-badges">
                <span class="item-kind">认领申请 #{{ claim.id }}</span
                ><span class="status-badge" :class="statusClass(claim.status)"
                  ><span></span
                  >{{ claimStatuses[claim.status] || "状态待更新" }}</span
                >
              </div>
              <button
                v-if="getClaimItem(claim)"
                class="item-title-button"
                type="button"
                @click="showDetail(claim)"
              >
                <h2>{{ claimTitle(claim) }}</h2>
              </button>
              <h2 v-else class="claim-title">{{ claimTitle(claim) }}</h2>
              <p class="claim-date">
                {{ formatDate(claim.createdAt) }} 提交申请
              </p>
            </div>
            <span class="claim-symbol"
              ><Icon
                :name="claim.status === 'COMPLETED' ? 'check' : 'shield'"
                :size="23"
            /></span>
          </div>
          <div class="my-proof">
            <div class="proof-label">
              <Icon name="shield" :size="14" /><span>我提交的核验说明</span
              ><span class="private-label">仅你与发布者可见</span>
            </div>
            <p>{{ claim.proofText }}</p>
          </div>
          <p v-if="claim.status === 'PENDING'" class="claim-guidance">
            <Icon name="clock" :size="15" /> 申请已提交，等待发布者审核。
          </p>
          <p v-else-if="claim.status === 'REJECTED'" class="claim-guidance">
            认领申请未通过审核，可继续浏览其他招领信息。
          </p>
          <div
            v-if="['APPROVED', 'COMPLETED'].includes(claim.status)"
            class="handover-section"
          >
            <div class="handover-top">
              <strong>{{
                claim.status === "COMPLETED"
                  ? "物品已完成交接"
                  : "核验已通过，等待双方确认交接"
              }}</strong><span
                >{{
                  Number(Boolean(claim.ownerConfirmed)) +
                  Number(Boolean(claim.claimantConfirmed))
                }}/2 已确认</span
              >
            </div>
            <div class="handover-progress">
              <div :class="{ confirmed: claim.ownerConfirmed }">
                <span class="progress-mark"
                  ><Icon
                    :name="claim.ownerConfirmed ? 'check' : 'clock'"
                    :size="14" /></span
                ><span
                  >发布者<small>{{
                    claim.ownerConfirmed ? "已确认交接" : "等待确认"
                  }}</small></span
                >
              </div>
              <span
                class="progress-connector"
                :class="{ complete: claim.status === 'COMPLETED' }"
              ></span>
              <div :class="{ confirmed: claim.claimantConfirmed }">
                <span class="progress-mark"
                  ><Icon
                    :name="claim.claimantConfirmed ? 'check' : 'clock'"
                    :size="14" /></span
                ><span
                  >我<small>{{
                    claim.claimantConfirmed ? "已确认交接" : "等待确认"
                  }}</small></span
                >
              </div>
            </div>
            <div
              v-if="
                claim.status === 'APPROVED' &&
                !claim.claimantConfirmed &&
                handoverTarget !== claim.id
              "
              class="handover-action"
            >
              <span>请在实际收到物品后确认。</span
              ><button
                class="btn primary"
                type="button"
                :disabled="busy"
                @click="handoverTarget = claim.id"
              >
                我已收到物品 <Icon name="check" :size="15" />
              </button>
            </div>
          </div>
          <div
            v-if="
              handoverTarget === claim.id &&
              claim.status === 'APPROVED' &&
              !claim.claimantConfirmed
            "
            class="inline-confirm handover-confirm"
            role="group"
            aria-label="确认已收到物品"
          >
            <div>
              <strong>已经当面核对并收到物品了吗？</strong>
              <p>双方确认后，这次交接将标记为完成。</p>
            </div>
            <div class="inline-actions">
              <button
                class="btn quiet"
                type="button"
                :disabled="busy"
                @click="handoverTarget = null"
              >
                还没有</button
              ><button
                class="btn primary"
                type="button"
                :disabled="busy"
                @click="confirmHandover(claim)"
              >
                {{ busy ? "正在确认…" : "确认已收到" }}
              </button>
            </div>
          </div>
        </article>
      </section>

      <div class="workspace-tip">
        <Icon name="shield" :size="17" />
        <p>请在校园公共场所核验并交接物品，实际交接后双方分别确认。</p>
      </div>
    </template>
  </div>
</template>

<style scoped>
.heading-dot {
  color: #3156d8;
}
.workspace-heading {
  margin-bottom: 29px;
}
.workspace-stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 18px;
  margin-bottom: 32px;
}
.stat-card {
  border: 1px solid #e8e9ee;
  background: #fff;
  border-radius: 13px;
  padding: 24px;
  display: flex;
  align-items: center;
  gap: 16px;
  position: relative;
  overflow: hidden;
}
.stat-icon {
  width: 46px;
  height: 46px;
  display: grid;
  place-items: center;
  border-radius: 12px;
  flex-shrink: 0;
}
.stat-icon.blue {
  background: #edf1ff;
  color: #3158d7;
}
.stat-icon.amber {
  background: #fbf3e7;
  color: #ba8b40;
}
.stat-icon.green {
  background: #edf5ef;
  color: #5a9774;
}
.stat-card > div {
  position: relative;
  z-index: 1;
}
.stat-card > div > span {
  font-size: 14px;
  color: #969aa6;
  display: block;
  margin-bottom: 8px;
}
.stat-card strong {
  font-size: 27px;
  line-height: 1;
  font-weight: 600;
  letter-spacing: -1px;
}
.stat-card small {
  font-size: 13px;
  font-weight: 400;
  letter-spacing: 0;
  color: #989eab;
  margin-left: 10px;
}
.stat-background {
  position: absolute;
  right: 11px;
  bottom: -12px;
  font-size: 69px;
  font-weight: 700;
  letter-spacing: -5px;
  line-height: 1;
  color: #f7f8fc;
  pointer-events: none;
}
.workspace-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-bottom: 1px solid #e2e5ec;
  margin-bottom: 20px;
  gap: 12px;
}
.workspace-tabs {
  display: flex;
  gap: 27px;
  align-items: center;
}
.workspace-tabs > button {
  background: none;
  border: 0;
  border-bottom: 2px solid transparent;
  color: #8e95a3;
  padding: 0 0 17px;
  cursor: pointer;
  font-size: 14px;
  font-weight: 600;
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: -1px;
}
.workspace-tabs > button.selected {
  color: #3157d8;
  border-bottom-color: #3157d8;
}
.workspace-tabs > button > span {
  font-size: 13px;
  background: #edf0f5;
  color: #949bad;
  border-radius: 5px;
  min-width: 19px;
  line-height: 18px;
  font-weight: 400;
  padding: 0 4px;
}
.workspace-tabs > button.selected > span {
  background: #e9edff;
  color: #3157d8;
}
.refresh-button {
  font-size: 14px !important;
  margin-bottom: 13px;
  padding: 4px 0 !important;
  min-height: 0 !important;
}
.workspace-list {
  display: grid;
  gap: 14px;
}
.item-row {
  padding: 24px !important;
}
.item-row-main {
  display: flex;
  align-items: center;
  gap: 20px;
  min-width: 0;
}
.item-symbol {
  width: 79px;
  height: 79px;
  display: grid;
  place-items: center;
  flex-shrink: 0;
  border-radius: 13px;
}
.item-symbol.lost {
  color: #607bc9;
  background: #edf1fb;
}
.item-symbol.found {
  color: #70927a;
  background: #eef3ed;
}
.item-summary {
  min-width: 0;
  flex: 1;
}
.row-badges {
  display: flex;
  gap: 11px;
  align-items: center;
  flex-wrap: wrap;
}
.item-kind {
  font-size: 13px;
  color: #9298a7;
}
.status-badge {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 11px;
  padding: 4px 7px;
  border-radius: 5px;
  white-space: nowrap;
}
.status-badge > span {
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: currentColor;
}
.status-badge.active {
  background: #eff2fc;
  color: #5571c3;
}
.status-badge.waiting {
  background: #fcf4e6;
  color: #ae8b4b;
}
.status-badge.complete {
  background: #edf6ee;
  color: #658e6a;
}
.status-badge.closed {
  background: #f1f2f5;
  color: #969ca8;
}
.item-title-button {
  padding: 0;
  border: 0;
  background: none;
  cursor: pointer;
  text-align: left;
  color: inherit;
  max-width: 100%;
}
.item-title-button:hover {
  color: #3156d8;
}
.item-title-button h2,
.claim-title {
  font-size: 16px;
  font-weight: 600;
  line-height: 1.6;
  margin: 8px 0 10px;
  overflow-wrap: anywhere;
}
.row-meta {
  display: flex;
  gap: 16px;
  flex-wrap: wrap;
  font-size: 13px;
  color: #989daa;
  line-height: 1.8;
}
.row-meta > span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 100%;
  overflow-wrap: anywhere;
}
.row-meta svg {
  flex-shrink: 0;
}
.row-actions {
  display: flex;
  align-items: flex-end;
  gap: 6px;
  flex-direction: column;
  flex-shrink: 0;
  margin-left: 8px;
}
.row-actions .btn {
  font-size: 14px;
  min-height: 34px;
  padding: 8px 12px;
}
.row-actions .close-button {
  color: #9a9fad;
  font-size: 13px;
  min-height: 23px;
  padding: 4px 2px;
}
.inline-confirm {
  margin-top: 20px;
  border-top: 1px solid #eceef3;
  padding-top: 18px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 18px;
}
.inline-confirm strong {
  font-size: 14px;
  font-weight: 600;
  color: #6b5860;
}
.inline-confirm p {
  color: #9597a3;
  font-size: 13px;
  line-height: 1.8;
  margin: 5px 0 0;
}
.inline-confirm .inline-actions {
  flex-shrink: 0;
  display: flex;
  gap: 8px;
  align-items: center;
}
.inline-confirm .btn {
  font-size: 14px;
  min-height: 33px;
  padding: 8px 12px;
}
.danger-action {
  color: #a76b65 !important;
  border-color: #e8d7d4 !important;
  background: #fffbfa !important;
}
.workspace-empty {
  min-height: 340px;
  padding: 58px 24px !important;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
}
.workspace-empty h2 {
  font-size: 20px;
  margin: 19px 0 10px;
  font-weight: 600;
}
.workspace-empty p:not(.eyebrow) {
  font-size: 12px;
  line-height: 1.9;
  max-width: 390px;
  color: #9299a8;
  margin: 0 0 24px;
}
.workspace-empty .eyebrow {
  font-size: 10px;
  margin: 24px 0 -8px;
}
.workspace-empty .btn {
  font-size: 14px;
}
.empty-illustration {
  height: 78px;
  width: 78px;
  border-radius: 24px;
  background: #eff2fb;
  color: #6580cf;
  display: grid;
  place-items: center;
  transform: rotate(-5deg);
}
.empty-illustration > svg {
  transform: rotate(5deg);
}
.workspace-browse {
  font-size: 14px;
  margin-top: 18px;
  color: #929aad;
  text-decoration: none;
}
.workspace-browse:hover {
  color: #3156d8;
}
.claim-record {
  padding: 26px !important;
}
.claim-record-heading {
  display: flex;
  justify-content: space-between;
  gap: 20px;
  align-items: center;
}
.claim-date {
  font-size: 13px;
  color: #9ba1ae;
  margin: 0;
}
.claim-symbol {
  width: 46px;
  height: 46px;
  display: grid;
  place-items: center;
  border: 1px solid #edf0f6;
  border-radius: 50%;
  color: #7c91c7;
  flex-shrink: 0;
}
.my-proof {
  border: 1px solid #edf0f4;
  background: #fafbfc;
  border-radius: 9px;
  padding: 16px 18px;
  margin-top: 21px;
}
.proof-label {
  display: flex;
  align-items: center;
  gap: 6px;
  color: #727d94;
  font-size: 13px;
  line-height: 1.6;
  flex-wrap: wrap;
}
.private-label {
  font-size: 12px;
  color: #a2a8b4;
  margin-left: auto;
}
.my-proof p {
  font-size: 14px;
  line-height: 1.9;
  color: #747e91;
  margin: 9px 0 0;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.claim-guidance {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  font-size: 14px;
  color: #989eac;
  line-height: 1.9;
  margin: 18px 0 0;
}
.claim-guidance svg {
  flex-shrink: 0;
  margin-top: 2px;
}
.handover-section {
  padding-top: 20px;
}
.handover-top {
  display: flex;
  justify-content: space-between;
  gap: 15px;
  align-items: center;
  font-size: 13px;
  color: #929aaa;
}
.handover-top strong {
  font-size: 14px;
  font-weight: 500;
  color: #68768f;
}
.handover-progress {
  display: flex;
  align-items: center;
  max-width: 390px;
  margin: 23px 0;
}
.handover-progress > div {
  display: flex;
  gap: 9px;
  align-items: center;
  flex-shrink: 0;
  color: #9098a9;
  font-size: 14px;
}
.progress-mark {
  width: 29px;
  height: 29px;
  display: grid;
  place-items: center;
  background: #f1f3f8;
  border-radius: 50%;
  color: #a5adbd;
}
.handover-progress small {
  display: block;
  font-size: 12px;
  color: #a2a9b6;
  margin-top: 5px;
}
.handover-progress > div.confirmed {
  color: #577968;
}
.confirmed .progress-mark {
  color: #628b70;
  background: #ebf4ed;
}
.confirmed small {
  color: #8baf97;
}
.progress-connector {
  height: 1px;
  background: #e9ecf3;
  flex: 1;
  margin: 0 17px;
}
.progress-connector.complete {
  background: #bfd7c6;
}
.handover-action {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 15px;
}
.handover-action > span {
  font-size: 13px;
  color: #a1a7b4;
}
.handover-action .btn {
  font-size: 14px;
  min-height: 35px;
  padding: 8px 13px;
}
.handover-confirm {
  margin-top: 2px;
}
.handover-confirm strong {
  color: #657391;
}
.workspace-tip {
  display: flex;
  gap: 9px;
  align-items: flex-start;
  justify-content: center;
  color: #a0a7b4;
  font-size: 13px;
  margin-top: 28px;
  line-height: 1.9;
  padding: 0 15px;
}
.workspace-tip p {
  margin: 0;
}
.workspace-tip svg {
  flex-shrink: 0;
  margin-top: 1px;
}
.loading-icon {
  animation: spin 1.6s linear infinite;
}
@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}
@media (prefers-reduced-motion: reduce) {
  .loading-icon {
    animation: none;
  }
}
@media (max-width: 1000px) {
  .stat-card {
    padding: 21px 17px;
    gap: 12px;
  }
  .stat-card small {
    margin-left: 7px;
  }
  .item-row-main {
    gap: 15px;
  }
  .item-symbol {
    width: 65px;
    height: 72px;
  }
  .row-meta {
    gap: 8px 13px;
  }
  .item-row {
    padding: 20px !important;
  }
  .row-actions {
    margin-left: 0;
  }
  .item-title-button h2 {
    font-size: 16px;
  }
}
@media (max-width: 750px) {
  .workspace-stats {
    gap: 10px;
  }
  .stat-card {
    padding: 18px 13px;
    gap: 10px;
  }
  .stat-icon {
    width: 34px;
    height: 37px;
    border-radius: 9px;
  }
  .stat-card strong {
    font-size: 24px;
  }
  .stat-card small {
    display: block;
    margin: 7px 0 0;
    font-size: 12px;
  }
  .stat-card > div > span {
    font-size: 13px;
  }
  .stat-background {
    font-size: 55px;
  }
  .item-row-main {
    flex-wrap: wrap;
  }
  .item-summary {
    flex-basis: calc(100% - 85px);
  }
  .row-actions {
    flex-direction: row;
    align-items: center;
    justify-content: flex-end;
    width: 100%;
    margin-top: 2px;
  }
  .row-actions .close-button {
    margin-left: 5px;
  }
  .inline-confirm {
    align-items: flex-start;
    flex-direction: column;
  }
  .inline-confirm .inline-actions {
    align-self: flex-end;
  }
  .private-label {
    width: 100%;
    margin-left: 20px;
  }
}
@media (max-width: 480px) {
  .workspace-stats {
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 8px;
    margin-bottom: 27px;
  }
  .stat-card {
    padding: 15px 10px;
    display: block;
  }
  .stat-icon {
    width: 29px;
    height: 29px;
    margin-bottom: 11px;
  }
  .stat-icon svg {
    width: 16px;
    height: 16px;
  }
  .stat-card strong {
    font-size: 22px;
  }
  .stat-card > div > span {
    font-size: 12px;
  }
  .stat-card small {
    margin-left: 5px;
    display: inline;
    font-size: 11px;
  }
  .stat-background {
    font-size: 41px;
    right: 5px;
    bottom: -5px;
  }
  .workspace-tabs {
    gap: 20px;
  }
  .workspace-tabs > button {
    font-size: 14px;
  }
  .refresh-button {
    font-size: 13px !important;
    gap: 5px !important;
  }
  .item-row {
    padding: 18px !important;
  }
  .item-symbol {
    width: 52px;
    height: 66px;
  }
  .item-summary {
    flex-basis: calc(100% - 68px);
  }
  .row-meta {
    font-size: 12px;
    gap: 4px 10px;
  }
  .item-title-button h2,
  .claim-title {
    font-size: 15px;
  }
  .workspace-empty {
    min-height: 350px;
    padding: 44px 24px !important;
  }
  .workspace-empty h2 {
    font-size: 17px;
  }
  .workspace-empty p:not(.eyebrow) {
    font-size: 11px;
  }
  .claim-record {
    padding: 20px !important;
  }
  .my-proof {
    padding: 14px;
  }
  .handover-top {
    align-items: flex-start;
  }
  .handover-top strong {
    font-size: 13px;
  }
  .handover-top > span {
    white-space: nowrap;
    font-size: 12px;
  }
  .handover-action {
    align-items: flex-start;
    flex-direction: column;
  }
  .handover-action .btn {
    align-self: flex-end;
  }
  .claim-symbol {
    width: 38px;
    height: 38px;
  }
  .workspace-tip {
    font-size: 12px;
    padding: 0;
  }
}
</style>
