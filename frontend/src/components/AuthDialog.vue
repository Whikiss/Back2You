<script setup>
import { reactive, ref } from "vue";
import BaseModal from "./BaseModal.vue";
import Icon from "./Icon.vue";
import { usePlatform } from "../composables/usePlatform";
const emit = defineEmits(["close"]);
const { login, pending, error } = usePlatform();
const mode = ref("login");
const credentials = reactive({
  username: "",
  password: "",
  displayName: "",
  email: "",
});
function changeMode(value) {
  mode.value = value;
  error.value = "";
}
async function submit() {
  try {
    await login(credentials, mode.value === "register");
    credentials.password = "";
    emit("close");
  } catch {
    /* error presented below */
  }
}
</script>
<template>
  <BaseModal
    :title="mode === 'login' ? '登录' : '注册账号'"
    @close="emit('close')"
    ><p class="auth-intro">登录后可发布信息、提交认领申请和管理交接。</p>
    <div class="segmented auth-tabs" aria-label="账号操作">
      <button
        :class="{ selected: mode === 'login' }"
        :aria-pressed="mode === 'login'"
        :disabled="!!pending"
        @click="changeMode('login')"
      >
        登录</button
      ><button
        :class="{ selected: mode === 'register' }"
        :aria-pressed="mode === 'register'"
        :disabled="!!pending"
        @click="changeMode('register')"
      >
        注册
      </button>
    </div>
    <form class="auth-form stack" @submit.prevent="submit">
      <label class="field"
        >用户名<input
          v-model="credentials.username"
          autocomplete="username"
          required
          minlength="3"
          maxlength="50"
          pattern="[A-Za-z0-9_]{3,50}"
          placeholder="3–50 位字母、数字或下划线" /></label
      ><label v-if="mode === 'register'" class="field"
        >显示名称<input
          v-model="credentials.displayName"
          autocomplete="nickname"
          required
          maxlength="80"
          placeholder="请输入显示名称" /></label
      ><label v-if="mode === 'register'" class="field"
        >邮箱（可选）<input
          v-model="credentials.email"
          type="email"
          autocomplete="email"
          maxlength="120"
          placeholder="you@example.com" /></label
      ><label class="field"
        >密码<input
          v-model="credentials.password"
          type="password"
          :autocomplete="mode === 'login' ? 'current-password' : 'new-password'"
          required
          :minlength="mode === 'register' ? 10 : 1"
          maxlength="72"
          :placeholder="
            mode === 'register' ? '10–72 位，请使用独立密码' : '请输入密码'
          "
      /></label>
      <div v-if="error" class="error-banner" role="alert">{{ error }}</div>
      <button
        class="btn primary full-width"
        type="submit"
        :disabled="!!pending"
      >
        {{ pending ? "请稍候…" : mode === "login" ? "登录" : "注册并登录"
        }}<Icon name="arrow-right" :size="17" />
      </button>
    </form>
    <p class="auth-footnote">
      <Icon name="shield" :size="14" />认领核验说明仅对申请人与发布者可见
    </p></BaseModal
  >
</template>
