<script setup>
import { computed, onMounted, ref, watch } from "vue";
import { RouterView, useRoute, useRouter } from "vue-router";
import Icon from "./components/Icon.vue";
import BaseModal from "./components/BaseModal.vue";
import AuthDialog from "./components/AuthDialog.vue";
import ItemCard from "./components/ItemCard.vue";
import { usePlatform } from "./composables/usePlatform";
import { statusLabel, dateLabel } from "./utils/presentation";
const platform = usePlatform();
const {
  account,
  pending,
  error,
  notice,
  mineIds,
  selectedReviewItem,
  reviewClaims,
  reviewLoading,
} = platform;
const route = useRoute(),
  router = useRouter();
const authOpen = ref(false),
  detail = ref(null),
  detailLoading = ref(false),
  detailError = ref(""),
  proof = ref(""),
  claiming = ref(false);
let detailRequest = 0;
const isOwner = computed(
  () => detail.value && mineIds.value.has(detail.value.id),
);
const canClaim = computed(
  () =>
    detail.value?.type === "FOUND" &&
    detail.value?.status === "OPEN" &&
    !isOwner.value,
);
function openDetail(item) {
  window.location.assign(`/#/items/${encodeURIComponent(item.id)}`);
}
function closeDetail() {
  const query = { ...route.query };
  delete query.item;
  router.replace({ path: route.path, query });
}
watch(
  () => route.query.item,
  async (id) => {
    const request = ++detailRequest;
    detail.value = null;
    detailError.value = "";
    proof.value = "";
    claiming.value = false;
    if (!id) {
      detailLoading.value = false;
      return;
    }
    detailLoading.value = true;
    try {
      const item = await platform.getItem(id);
      if (request === detailRequest) detail.value = item;
    } catch (cause) {
      if (request === detailRequest) detailError.value = cause.message;
    } finally {
      if (request === detailRequest) detailLoading.value = false;
    }
  },
  { immediate: true },
);
async function submitClaim() {
  if (!account.value) {
    authOpen.value = true;
    return;
  }
  try {
    await platform.claim(detail.value, proof.value);
    await router.push("/workspace?tab=claims");
  } catch {}
}
async function run(operation) {
  try {
    await operation();
  } catch {}
}
watch(account, (value, oldValue) => {
  if (!value) {
    claiming.value = false;
    if (oldValue && error.value) authOpen.value = true;
  }
});
onMounted(() => run(platform.initialize));
</script>
<template>
  <a class="skip-link" href="#main-content">跳到主要内容</a>
  <header class="site-header">
    <div class="header-inner">
      <a class="brand" href="/" aria-label="Back2You 首页"
        ><span class="brand-symbol"><Icon name="return" :size="23" /></span
        ><span
          >Back<span class="brand-two">2</span>You<span class="brand-period"
            >.</span
          ></span
        ></a
      >
      <nav class="main-nav" aria-label="主导航">
        <a href="/" :class="{ active: route.path === '/' }"
          >失物招领<span class="nav-dot"></span></a
        ><a
          href="/workspace"
          :class="{ active: route.path === '/workspace' }"
          >个人中心<span class="nav-dot"></span
        ></a>
      </nav>
      <div class="header-actions">
        <template v-if="account"
          ><span class="account-label"
            ><span class="avatar">{{
              account.username.slice(0, 1).toUpperCase()
            }}</span
            ><span>{{ account.username }}</span></span
          ><button
            class="icon-button logout-button"
            aria-label="退出登录"
            title="退出登录"
            :disabled="!!pending"
            @click="run(platform.logout)"
          >
            <Icon name="logout" :size="18" /></button></template
        ><button v-else class="login-button" @click="authOpen = true">
          登录 / 注册</button
        ><a
          class="btn primary header-publish"
          href="/#/found"
          aria-label="发布信息"
          ><Icon name="plus" :size="17" /><span>发布信息</span></a
        >
      </div>
    </div>
  </header>
  <div v-if="notice" class="toast" role="status">
    <Icon name="check" :size="18" /><span>{{ notice }}</span
    ><button class="icon-button" aria-label="关闭提示" @click="notice = ''">
      <Icon name="close" :size="16" />
    </button>
  </div>
  <main id="main-content" class="main-content" tabindex="-1">
    <div
      v-if="error && !authOpen && !route.query.item && !selectedReviewItem"
      class="error-banner"
      role="alert"
    >
      <span>{{ error }}</span><button class="text-button" @click="error = ''">
        关闭
      </button>
    </div>
    <RouterView v-slot="{ Component }"
      ><component
        :is="Component"
        @require-auth="authOpen = true"
        @detail="openDetail"
        @review="(item) => run(() => platform.review(item))"
    /></RouterView>
  </main>
  <footer class="site-footer">
    <a class="footer-brand" href="/">Back2You<span>.</span></a>
    <p>校园失物招领平台</p>
    <span class="footer-caption"
      >校园失物招领 · {{ new Date().getFullYear() }}</span
    >
  </footer>
  <AuthDialog v-if="authOpen" @close="authOpen = false" />
  <BaseModal
    v-if="route.query.item && !authOpen"
    title="物品详情"
    class="detail-modal"
    @close="closeDetail"
  >
    <div
      v-if="detailLoading"
      class="skeleton-stack"
      aria-label="正在读取物品信息"
      role="status"
    >
      <div class="skeleton tall"></div>
      <div class="skeleton"></div>
      <div class="skeleton"></div>
    </div>
    <div v-else-if="detailError" class="empty-state">
      <Icon name="search" :size="36" />
      <h3>暂时无法查看这条信息</h3>
      <p>{{ detailError }}</p>
      <button class="btn secondary" @click="closeDetail">返回列表</button>
    </div>
    <template v-else-if="detail">
      <ItemCard :item="detail" :interactive="false" :owned="isOwner" />
      <div class="detail-description">
        <h3>物品描述</h3>
        <p>{{ detail.description }}</p>
        <p class="muted small">发生时间 · {{ dateLabel(detail.occurredAt) }}</p>
      </div>
      <div class="privacy-note">
        <Icon name="shield" :size="19" />
        <p>请在公共场所核验并交接。不要向陌生人提供密码、证件号码或转账。</p>
      </div>
      <div v-if="error" class="error-banner" role="alert">{{ error }}</div>
      <template v-if="canClaim"
        ><form
          v-if="claiming && account"
          class="claim-form stack"
          @submit.prevent="submitClaim"
        >
          <label class="field"
            >描述只有物主能核实的细节<textarea
              v-model="proof"
              required
              minlength="1"
              maxlength="5000"
              rows="4"
              placeholder="例如内侧标记、未公开的配件或其他可核验特征"
            ></textarea>
          </label>
          <p class="muted small">这段说明仅对你和发布者可见。</p>
          <button class="btn primary" :disabled="!!pending">
            {{ pending ? "正在提交…" : "提交认领申请"
            }}<Icon name="arrow-right" :size="17" />
          </button>
        </form>
        <button
          v-else
          class="btn primary full-width"
          @click="account ? (claiming = true) : (authOpen = true)"
        >
          {{ account ? "这是我的，申请认领" : "登录后申请认领"
          }}<Icon name="arrow-right" :size="18" /></button
      ></template>
      <p v-else-if="isOwner" class="muted small">
        这是你发布的信息，可前往「个人中心」管理。
      </p>
      <p v-else class="muted small">
        {{
          detail.type === "LOST"
            ? "如果你捡到了类似物品，可以发布一条招领信息，方便失主查看。"
            : "当前状态为" + statusLabel(detail.status) + "，暂时无法申请认领。"
        }}
      </p>
    </template>
  </BaseModal>
  <BaseModal
    v-if="selectedReviewItem"
    title="认领申请"
    @close="selectedReviewItem = null"
  >
    <p class="muted">
      {{ selectedReviewItem.title }} · 核验通过后，再安排线下交接。
    </p>
    <p v-if="reviewLoading" class="loading-copy" role="status">正在读取申请…</p>
    <div v-else-if="!reviewClaims.length" class="empty-state compact">
      <Icon name="shield" :size="36" />
      <h3>还没有认领申请</h3>
      <p>收到申请后，核验说明会显示在这里。</p>
      <button
        class="btn secondary"
        @click="run(() => platform.review(selectedReviewItem))"
      >
        刷新申请
      </button>
    </div>
    <div v-for="claim in reviewClaims" :key="claim.id" class="review-card">
      <div class="row-between">
        <strong>申请 #{{ claim.id }}</strong
        ><span class="badge">{{ statusLabel(claim.status) }}</span>
      </div>
      <p class="proof-text">{{ claim.proofText }}</p>
      <div v-if="claim.status === 'PENDING'" class="inline-actions">
        <button
          class="btn primary"
          :disabled="!!pending"
          @click="run(() => platform.decide(claim, selectedReviewItem, true))"
        >
          同意认领</button
        ><button
          class="btn secondary"
          :disabled="!!pending"
          @click="run(() => platform.decide(claim, selectedReviewItem, false))"
        >
          拒绝申请
        </button>
      </div>
      <div v-if="claim.status === 'APPROVED'" class="stack">
        <p class="muted small">
          发布者{{ claim.ownerConfirmed ? "已确认" : "待确认" }} · 认领人{{
            claim.claimantConfirmed ? "已确认" : "待确认"
          }}
        </p>
        <button
          v-if="!claim.ownerConfirmed"
          class="btn primary"
          :disabled="!!pending"
          @click="run(() => platform.confirm(claim, selectedReviewItem))"
        >
          确认已交接
        </button>
        <p v-else class="success-text">你已确认交接，等待对方确认。</p>
      </div>
    </div>
    <div v-if="error" class="error-banner" role="alert">{{ error }}</div>
  </BaseModal>
</template>
