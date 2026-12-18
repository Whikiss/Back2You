import { createApp } from "vue";
import App from "./App.vue";
import "./style.css";
import router from "./router";

router.afterEach((to) => {
  document.title = `${to.meta.title || "校园失物招领"} · Back2You`;
});

createApp(App).use(router).mount("#app");
