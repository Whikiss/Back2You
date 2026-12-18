import { createApp } from "vue";
import { createRouter, createWebHistory } from "vue-router";
import Demo from "./Demo.vue";
import Board from "./Board.vue";
import Publish from "./Publish.vue";
import Record from "./Record.vue";
import Account from "./Account.vue";
import Workspace from "./Workspace.vue";
import Notifications from "./Notifications.vue";
import Admin from "./Admin.vue";
import "./demo.css";

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    { path: "/", name: "board", component: Board, meta: { title: "失物招领" } },
    { path: "/workspace", name: "workspace", component: Workspace, meta: { title: "个人中心" } },
    { path: "/notifications", name: "notifications", component: Notifications, meta: { title: "消息通知" } },
    { path: "/admin", name: "admin", component: Admin, meta: { title: "管理后台" } },
    { path: "/lost", component: Publish, props: { type: "LOST" }, meta: { title: "发布寻物" } },
    { path: "/found", component: Publish, props: { type: "FOUND" }, meta: { title: "发布招领" } },
    { path: "/items/:id", component: Record, props: true, meta: { title: "物品详情" } },
    { path: "/matches/:id", component: Record, props: route => ({ id: route.params.id, matches: true }), meta: { title: "匹配结果" } },
    { path: "/login", component: Account, meta: { title: "登录" } },
    { path: "/register", component: Account, props: { register: true }, meta: { title: "注册" } },
    { path: "/:pathMatch(.*)*", redirect: "/" }
  ]
});
router.afterEach(to => { document.title = (to.meta.title || "失物招领") + " · Back2You"; });
const app = createApp(Demo).use(router);
router.isReady().then(() => app.mount("#app"));
