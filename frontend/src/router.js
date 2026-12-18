import { createRouter, createWebHistory } from "vue-router";
import ExplorePage from "./pages/ExplorePage.vue";
export default createRouter({
  history: createWebHistory(),
  routes: [
    { path: "/", component: ExplorePage, meta: { title: "失物招领" } },
    {
      path: "/publish",
      component: () => import("./pages/PublishPage.vue"),
      meta: { title: "发布信息" },
    },
    {
      path: "/workspace",
      component: () => import("./pages/WorkspacePage.vue"),
      meta: { title: "个人中心" },
    },
    { path: "/:pathMatch(.*)*", redirect: "/" },
  ],
  scrollBehavior(to, from, saved) {
    if (to.path === from.path || to.query.item || from.query.item) return false;
    return saved || { top: 0 };
  },
});
