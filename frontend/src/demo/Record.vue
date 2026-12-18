<script setup>
import { computed, ref, watch } from "vue";
import { useRouter } from "vue-router";
import Icon from "../components/Icon.vue";
import { account, board, drafts, labels, picture, piece, records, platform, fetchRecord, fetchMatches, recordEvent } from "./store.js";
import { uploadItemPhoto } from "./service.js";
const props = defineProps({ id: String, matches: Boolean });
const router = useRouter();
const item = computed(() => records.value.find(row => row.id === props.id));
const results = ref([]), proof = ref(""), claiming = ref(false), loading = ref(true), busy = ref(false), error = ref(""), submitted = ref(false), available = ref(true);
const owned = computed(() => platform.mineIds.value.has(Number(props.id)));
const myClaim = computed(() => platform.myClaims.value.find(row => String(row.itemId) === props.id));
let viewRecordedFor = "";
async function recordView() {
  if (!account.value || viewRecordedFor === props.id) return;
  viewRecordedFor = props.id;
  await recordEvent("VIEW", { itemId: Number(props.id) });
}
async function load() {
  loading.value = true;
  error.value = "";
  try {
    await fetchRecord(props.id);
    const result = await fetchMatches(props.id);
    available.value = result.available;
    results.value = result.matches;
    await recordView();
  } catch (cause) { error.value = cause.message; }
  finally { loading.value = false; }
}
watch(() => props.id, load, { immediate: true });
watch(account, () => { if (account.value) recordView(); });
async function claim() {
  if (!account.value) { router.push({ path: "/login", query: { redirect: "/items/" + props.id } }); return; }
  busy.value = true;
  error.value = "";
  try {
    await platform.claim(item.value, proof.value);
    submitted.value = true;
    proof.value = "";
    await recordEvent("CLAIM", { itemId: Number(props.id) });
  }
  catch (cause) { error.value = cause.message; }
  finally { busy.value = false; }
}
async function upload(e) {
  const file = e.target.files[0];
  e.target.value = "";
  if (!file) return;
  busy.value = true;
  error.value = "";
  try { await uploadItemPhoto(props.id, file); await fetchRecord(props.id); }
  catch (cause) { error.value = cause.message; }
  finally { busy.value = false; }
}
function found() {
  if (!drafts.FOUND.title) drafts.FOUND.title = item.value.title;
  router.push("/found");
}
</script>
<template>
  <section v-if="item" class="page detail">
    <div class="visual">
      <RouterLink to="/" class="back"><Icon name="arrow-left"/>物品大厅</RouterLink>
      <img :src="picture(item)" :class="{ photo: item.photo }" :style="piece(item)" :alt="item.title" class="large">
      <div v-if="matches" class="identity"><span class="tag" :class="item.type">{{ labels[item.type] }}</span>
        <h2>{{ item.title }}</h2><span>{{ item.location }} · {{ item.time }}</span></div>
    </div>
    <article v-if="matches" class="paper results">
      <p v-if="loading" role="status">正在查询匹配…</p>
      <h1>匹配结果 <sup>{{ results.length }}</sup></h1>
      <p v-if="!available" role="status">匹配服务暂时不可用，请稍后重试。</p>
      <p v-else-if="!results.length && !loading">暂时没有匹配的{{ item.type === "LOST" ? "招领" : "寻物" }}信息</p>
      <RouterLink v-for="({item: other, reasons}, i) in results" :key="other.id"
        :to="'/items/' + other.id" class="candidate" :style="{ '--i': Math.min(i, 6) }" @click="board.id = other.id">
        <img :src="picture(other)" alt="" :style="piece(other)">
        <div><b>{{ labels[other.type] }} · {{ other.title }}</b><p>{{ other.location }} · {{ other.time }}</p>
          <div class="options"><span v-for="reason in reasons" :key="reason">{{ reason }}</span></div>
        </div>
        <Icon name="arrow-right"/>
      </RouterLink>
      <RouterLink :to="'/items/' + id" class="pill dark">查看{{ labels[item.type] }}详情 <Icon name="arrow-right"/></RouterLink>
    </article>
    <article v-else class="paper info">
      <div class="actions">
        <span class="tag" :class="item.type">{{ labels[item.type] }}</span>
      </div>
      <h1>{{ item.title }}</h1>
      <div class="facts"><Icon name="pin" :size="17"/>{{ item.location }}<time>{{ item.time }}</time></div>
      <p v-if="item.description" class="description">{{ item.description }}</p>
      <div class="actions">
        <template v-if="!owned && item.status === 'OPEN'">
          <button v-if="item.type === 'LOST'" class="pill dark" @click="found">我捡到了 <Icon name="arrow-right"/></button>
          <span v-else-if="submitted || myClaim" class="pill found" role="status">认领已提交 · {{ myClaim?.status === 'APPROVED' ? '待交接' : '待审核' }}</span>
          <button v-else-if="!claiming" class="pill dark" @click="account ? claiming = true : router.push({ path: '/login', query: { redirect: '/items/' + id } })">申请认领 <Icon name="arrow-right"/></button>
        </template>
        <RouterLink :to="'/matches/' + id" class="link">查看匹配（{{ results.length }}）</RouterLink>
      </div>
      <form v-if="claiming && !submitted && !myClaim" class="proof" @submit.prevent="claim">
        <label>认领凭证<textarea v-model="proof" rows="3" required maxlength="2000" placeholder="描述只有失主知道的细节"></textarea></label>
        <button class="pill dark" :disabled="!proof.trim() || busy">{{ busy ? "正在提交…" : "提交认领申请" }}</button>
      </form>
      <p v-if="owned">这是你发布的信息。<RouterLink to="/workspace">前往个人中心管理认领和交接</RouterLink></p>
      <label v-if="owned && item.status === 'OPEN'" class="link">{{ busy ? '正在上传…' : '添加或补传照片' }}<input type="file" accept="image/jpeg,image/png" :disabled="busy" aria-label="补传物品照片" @change="upload"></label>
      <RouterLink v-if="myClaim" class="link" :to="{ path: '/workspace', query: { tab: 'claims' } }">前往个人中心查看认领进度</RouterLink>
    </article>
    <p v-if="error" role="alert">{{ error }}<button class="link" @click="load">重新加载</button></p>
  </section>
  <div v-else class="empty">
    <h2>{{ loading ? "正在读取…" : "暂时无法查看物品" }}</h2><p v-if="error" role="alert">{{ error }}</p>
    <RouterLink to="/" class="pill dark">返回物品大厅</RouterLink>
  </div>
</template>
