<script setup>
import { reactive, ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import Icon from "../components/Icon.vue";
import { platform, refresh } from "./store.js";
const props = defineProps({ register: Boolean });
const router = useRouter();
const route = useRoute();
const credentials = reactive({ username: "", password: "", displayName: "", email: "" });
const error = ref("");
const busy = ref(false);
async function enter() {
  busy.value = true;
  error.value = "";
  try {
    await platform.login(credentials, props.register);
    credentials.password = "";
    await refresh();
    const target = String(route.query.redirect || "");
    router.replace(/^\/(lost|found|workspace|notifications|admin|items\/\d+)$/.test(target) ? target : "/");
  } catch (cause) { error.value = cause.message; }
  finally { busy.value = false; }
}
</script>
<template>
  <section class="page profile">
    <div class="visual">
      <RouterLink to="/" class="back"><Icon name="arrow-left"/>物品大厅</RouterLink>
      <img class="large" :src="register ? '/objects/mail.png' : '/objects/key.png'" alt="">
    </div>
    <form class="paper" @submit.prevent="enter">
      <h1>{{ register ? '注册账号' : '登录' }}</h1>
      <label>用户名<input v-model.trim="credentials.username" required minlength="3" maxlength="50" pattern="[A-Za-z0-9_]{3,50}" autocomplete="username" placeholder="3–50 位字母、数字或下划线" :disabled="!!busy"></label>
      <label v-if="register">显示名称<input v-model.trim="credentials.displayName" required maxlength="80" autocomplete="nickname" :disabled="!!busy"></label>
      <label v-if="register">邮箱（选填）<input v-model.trim="credentials.email" type="email" maxlength="120" autocomplete="email" :disabled="!!busy"></label>
      <label>密码<input v-model="credentials.password" type="password" required :minlength="register ? 10 : 1" maxlength="72" :autocomplete="register ? 'new-password' : 'current-password'" :placeholder="register ? '至少 10 位，请使用独立测试密码' : '请输入密码'" :disabled="!!busy"></label>
      <p v-if="register">当前为本机测试环境，邮件仅发送到本地测试收件箱。</p>
      <p role="alert" v-if="error">{{ error }}</p>
      <button class="pill dark" :disabled="!!busy">{{ busy ? '正在处理…' : register ? '注册并登录' : '登录' }}<Icon name="arrow-right"/></button>
      <RouterLink class="link" :to="register ? '/login' : '/register'">{{ register ? '已有账号，去登录' : '创建账号' }}</RouterLink>
    </form>
  </section>
</template>
