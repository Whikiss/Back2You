<script setup>
import { computed, nextTick, onMounted, ref, shallowRef, watch } from "vue";
import { useRouter } from "vue-router";
import Icon from "../components/Icon.vue";
import { account, role, active, changeView, palette, records, resetBoard, refresh, logout, error, notice } from "./store.js";

const router = useRouter();
const displayed = shallowRef(router.currentRoute.value);
const main = ref();
const backdrop = computed(() => {
  const { path, params, name } = displayed.value;
  const item = name === "board" ? active.value : records.value.find(x => x.id === params.id);
  return palette[item?.art] || ({ "/lost": "#ffcada", "/found": "#a2e8dc", "/workspace": "#bcdcff",
    "/register": "#cbbdff", "/login": "#b8dffc" })[path] || "#ffda63";
});

// Keep the previous route mounted until the browser captures its geometry.
watch(router.currentRoute, route => {
  changeView(async () => {
    if (route !== router.currentRoute.value) return;
    displayed.value = route;
    await nextTick();
    window.scrollTo(0, 0);
    main.value?.focus({ preventScroll: true });
  });
});
onMounted(refresh);
function home() {
  if (displayed.value.name === "board") resetBoard();
}
</script>
<template>
  <div class="app" :style="{ '--sky': backdrop }">
    <header>
      <RouterLink to="/" class="brand" aria-label="Back2You 首页" @click="home">Back<span>2</span>You</RouterLink>
      <nav aria-label="发布">
        <RouterLink to="/lost" class="pill lost"><Icon name="search" :size="18"/>发布寻物</RouterLink>
        <RouterLink to="/found" class="pill found"><Icon name="plus" :size="20"/>发布招领</RouterLink>
      </nav>
      <div class="account">
        <template v-if="account"><RouterLink v-if="role === 'ADMIN'" to="/admin" class="account-center">管理</RouterLink><RouterLink to="/notifications" class="message-link" aria-label="消息通知"><Icon name="bell" :size="19"/></RouterLink><RouterLink to="/workspace" class="account-center">个人中心</RouterLink><b>{{ account }}</b><button aria-label="退出登录" @click="logout"><Icon name="logout"/></button></template>
        <template v-else><RouterLink to="/login">登录</RouterLink><RouterLink class="register" to="/register">注册</RouterLink></template>
      </div>
    </header>
    <div v-if="error || notice" class="service-message" role="status">{{ error || notice }}<button v-if="error" @click="refresh">重试</button><button @click="error = ''; notice = ''">关闭</button></div>
    <main ref="main" tabindex="-1">
      <RouterView :route="displayed" v-slot="{ Component }">
        <component :is="Component" :key="displayed.path" />
      </RouterView>
    </main>
  </div>
</template>
