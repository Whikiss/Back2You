<script setup>
import { computed, ref } from "vue";
import { useRouter } from "vue-router";
import Icon from "../components/Icon.vue";
import { drafts, labels, publish, account } from "./store.js";

const props = defineProps({ type: { type: String, required: true } });
const router = useRouter();
const draft = drafts[props.type];
const eventName = props.type === "LOST" ? "丢失" : "拾到";
const error = ref("");
const busy = ref(false);
const now = new Date();
const maxTime = new Date(now - now.getTimezoneOffset() * 60000).toISOString().slice(0,16);
const ready = computed(() => draft.title.trim() && draft.location.trim() && draft.description.trim());
function photo(e) {
  const file = e.target.files[0];
  if (!file) return;
  e.target.value = "";
  if (!/^image\/(png|jpeg)$/.test(file.type) || file.size > 5 * 1024 * 1024) {
    error.value = "请选择 5 MB 以内的 JPG 或 PNG 照片";
    return;
  }
  error.value = "";
  remove();
  draft.photo = URL.createObjectURL(file);
  draft.file = file;
}
function remove() {
  if (draft.photo) URL.revokeObjectURL(draft.photo);
  draft.photo = "";
  draft.file = null;
}
async function submit() {
  if (!ready.value || busy.value) return;
  if (!account.value) { router.push({ path: "/login", query: { redirect: router.currentRoute.value.path } }); return; }
  busy.value = true;
  error.value = "";
  try {
    const id = await publish(props.type);
    router.replace("/matches/" + id);
  } catch (cause) { error.value = cause.message; }
  finally { busy.value = false; }
}
</script>
<template>
  <section class="page compose">
    <div class="visual">
      <RouterLink to="/" class="back"><Icon name="arrow-left"/>物品大厅</RouterLink>
      <h1>发布{{ labels[type] }}</h1>
      <div class="upload">
        <label class="pick">
          <img v-if="draft.photo" :src="draft.photo" alt="已选照片" class="photo" @error="remove(); error = '照片无法打开，请重新选择'">
          <img v-else :src="type === 'LOST' ? '/objects/empty.png' : '/objects/box.png'" alt="">
          <span class="pill light"><Icon name="plus"/>{{ draft.photo ? "更换照片" : "添加照片" }}</span>
          <input type="file" accept="image/jpeg,image/png" aria-label="物品照片" @change="photo">
        </label>
        <button v-if="draft.photo" class="link" @click="remove">移除</button>
      </div>
    </div>
    <form class="paper" @submit.prevent="submit">
      <label>物品名称<input v-model.trim="draft.title" required maxlength="48" placeholder="例如 黑色头戴式耳机"></label>
      <div class="pair">
        <label>{{ eventName }}地点<input v-model.trim="draft.location" required maxlength="64" placeholder="图书馆二楼"></label>
        <label>{{ eventName }}时间<input type="datetime-local" required :max="maxTime" v-model="draft.time"></label>
      </div>
      <label>物品特征<textarea required v-model.trim="draft.description" rows="3" maxlength="240" :placeholder="type === 'LOST' ? '颜色、款式、配件等' : '留一两个细节给失主核对'"></textarea></label>
      <p v-if="error" role="alert">{{ error }}</p>
      <p v-if="!account">登录后发布，已填写的内容会保留。</p>
      <button class="pill dark" :disabled="!ready || !draft.time || busy">{{ busy ? "正在保存…" : account ? "发布并查看匹配" : "登录后发布" }}<Icon name="arrow-right"/></button>
    </form>
  </section>
</template>
