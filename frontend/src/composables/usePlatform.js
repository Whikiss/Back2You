import { computed, ref } from "vue";
import {
  apiMutation,
  apiRequest,
  getItem as fetchItem,
} from "../api/client.js";

const account = ref(null);
const items = ref([]);
const myItems = ref([]);
const myClaims = ref([]);
const loading = ref(false);
const initializing = ref(false);
const pending = ref("");
const error = ref("");
const notice = ref("");
const selectedReviewItem = ref(null);
const reviewClaims = ref([]);
const reviewLoading = ref(false);
const mineIds = computed(() => new Set(myItems.value.map((item) => item.id)));

let sessionEpoch = 0;
let privateVersion = 0;
let publicVersion = 0;
let reviewVersion = 0;
let refreshVersion = 0;
let initialization = null;
let initialized = false;

function clearPrivate() {
  sessionEpoch += 1;
  privateVersion += 1;
  reviewVersion += 1;
  account.value = null;
  myItems.value = [];
  myClaims.value = [];
  selectedReviewItem.value = null;
  reviewClaims.value = [];
  reviewLoading.value = false;
}

function assertSession(epoch) {
  if (epoch !== sessionEpoch) {
    const failure = new Error("会话已变化，请重新操作");
    failure.superseded = true;
    throw failure;
  }
}

function report(cause) {
  const failure =
    cause instanceof Error ? cause : new Error("操作失败，请重试");
  if (!failure.superseded) error.value = failure.message;
  return failure;
}

async function sessionRequest(
  path,
  options = {},
  epoch = sessionEpoch,
  mutation = false,
) {
  assertSession(epoch);
  try {
    const result = await (mutation
      ? apiMutation(path, {
          ...options,
          beforeSend: () => assertSession(epoch),
        })
      : apiRequest(path, options));
    assertSession(epoch);
    return result;
  } catch (cause) {
    if (epoch !== sessionEpoch) {
      cause.superseded = true;
    } else if (cause.status === 401) {
      clearPrivate();
      cause.sessionExpired = true;
    }
    throw cause;
  }
}

async function loadItems() {
  const version = ++publicVersion;
  const epoch = sessionEpoch;
  loading.value = true;
  try {
    const result = await apiRequest("/items", {
      message: "暂时无法读取信息列表",
    });
    if (version === publicVersion) items.value = result;
    return result;
  } catch (cause) {
    if (cause.status === 401 && epoch === sessionEpoch) clearPrivate();
    throw cause;
  } finally {
    if (version === publicVersion) loading.value = false;
  }
}

async function loadPrivate(epoch) {
  const version = ++privateVersion;
  let current;
  try {
    current = await sessionRequest("/auth/me", {}, epoch);
  } catch (cause) {
    // An anonymous /me response is an expected result, unlike a network failure.
    if (cause.status === 401 && !cause.superseded) return null;
    throw cause;
  }
  if (version !== privateVersion) return current;
  if (account.value && account.value.id !== current.id) {
    // The server cookie may have changed in another tab.
    clearPrivate();
    epoch = sessionEpoch;
    return loadPrivate(epoch);
  }
  account.value = current;
  const results = await Promise.allSettled([
    sessionRequest("/items/mine", {}, epoch),
    sessionRequest("/claims/mine", {}, epoch),
  ]);
  if (epoch === sessionEpoch && version === privateVersion) {
    if (results[0].status === "fulfilled") myItems.value = results[0].value;
    if (results[1].status === "fulfilled") myClaims.value = results[1].value;
  }
  const failed =
    results.find(
      (result) => result.status === "rejected" && !result.reason.superseded,
    ) || results.find((result) => result.status === "rejected");
  if (failed) throw failed.reason;
  return current;
}

async function loadReview(item, epoch = sessionEpoch) {
  const version = ++reviewVersion;
  reviewLoading.value = true;
  try {
    const result = await sessionRequest(
      `/items/${encodeURIComponent(item.id)}/claims`,
      {},
      epoch,
    );
    if (version === reviewVersion && selectedReviewItem.value?.id === item.id)
      reviewClaims.value = result;
    return result;
  } finally {
    if (version === reviewVersion) reviewLoading.value = false;
  }
}

async function refresh() {
  const version = ++refreshVersion;
  const epoch = sessionEpoch;
  error.value = "";
  const results = await Promise.allSettled([loadItems(), loadPrivate(epoch)]);
  // Refresh only the currently open owner's review panel.
  if (epoch === sessionEpoch && account.value && selectedReviewItem.value) {
    const result = await Promise.allSettled([
      loadReview(selectedReviewItem.value, epoch),
    ]);
    results.push(...result);
  }
  const failed = results.find(
    (result) => result.status === "rejected" && !result.reason.superseded,
  );
  if (failed) {
    if (version === refreshVersion) throw report(failed.reason);
    throw failed.reason;
  }
  return {
    items: items.value,
    account: account.value,
    myItems: myItems.value,
    myClaims: myClaims.value,
  };
}

function initialize() {
  if (initialization) return initialization;
  if (initialized)
    return Promise.resolve({
      items: items.value,
      account: account.value,
      myItems: myItems.value,
      myClaims: myClaims.value,
    });
  initializing.value = true;
  initialization = refresh()
    .then((result) => {
      initialized = true;
      return result;
    })
    .finally(() => {
      initializing.value = false;
      initialization = null;
    });
  return initialization;
}

async function operate(name, task) {
  if (pending.value) throw report(new Error("上一项操作正在处理，请稍后重试"));
  pending.value = name;
  error.value = "";
  notice.value = "";
  try {
    return await task();
  } catch (cause) {
    throw report(cause);
  } finally {
    pending.value = "";
  }
}

async function syncAfterMutation(epoch, success) {
  notice.value = success;
  try {
    await refresh();
    if (!account.value && epoch !== sessionEpoch) {
      const failure = new Error("操作已完成，但登录状态已失效，请重新登录");
      failure.sessionExpired = true;
      throw failure;
    }
    assertSession(epoch);
  } catch (cause) {
    // The write already succeeded. Returning its result lets forms reset and
    // prevents a failed follow-up read from encouraging duplicate submissions.
    if (!cause.superseded) {
      error.value =
        cause.sessionExpired || cause.status === 401
          ? `${success}，但登录状态已失效，请重新登录`
          : `${success}，但刷新失败，请重新加载列表`;
    }
  }
}

function login(credentials, register = false) {
  return operate(register ? "register" : "login", async () => {
    // Block old private responses while retaining the current account on transport failure.
    sessionEpoch += 1;
    privateVersion += 1;
    reviewVersion += 1;
    reviewLoading.value = false;
    const epoch = sessionEpoch;
    if (register) {
      await sessionRequest(
        "/auth/register",
        {
          body: {
            username: credentials.username?.trim(),
            password: credentials.password,
            displayName: credentials.displayName?.trim(),
            email: credentials.email?.trim() || null,
          },
          messages: {
            409: "用户名或邮箱已注册",
            400: "注册失败，请检查填写内容",
          },
        },
        epoch,
        true,
      );
    }
    await sessionRequest(
      "/auth/login",
      {
        form: true,
        body: {
          username: credentials.username?.trim() || "",
          password: credentials.password || "",
        },
        messages: {
          401: register
            ? "注册成功，但自动登录失败，请重新登录"
            : "账号或密码错误",
        },
      },
      epoch,
      true,
    );
    clearPrivate();
    const authenticatedEpoch = sessionEpoch;
    await loadPrivate(authenticatedEpoch);
    if (!account.value) throw new Error("登录会话未能建立，请重试");
    assertSession(authenticatedEpoch);
    notice.value = `欢迎回来，${account.value.username}`;
    return account.value;
  });
}

function logout() {
  return operate("logout", async () => {
    const epoch = sessionEpoch;
    // Invalidate in-flight private reads immediately, retaining local data if transport fails.
    sessionEpoch += 1;
    privateVersion += 1;
    reviewVersion += 1;
    reviewLoading.value = false;
    await sessionRequest("/auth/logout", {}, epoch + 1, true);
    clearPrivate();
    notice.value = "已退出登录";
    return true;
  });
}

function publish(draft) {
  return operate("publish", async () => {
    const epoch = sessionEpoch;
    const result = await sessionRequest(
      "/items",
      { body: { ...draft, occurredAt: draft.occurredAt || null } },
      epoch,
      true,
    );
    await syncAfterMutation(epoch, "信息已发布");
    return result;
  });
}

function claim(item, proofText) {
  return operate(`claim:${item.id}`, async () => {
    const epoch = sessionEpoch;
    const result = await sessionRequest(
      `/items/${encodeURIComponent(item.id)}/claims`,
      {
        body: { proofText: proofText.trim() },
        messages: { 409: "这条信息暂时无法认领，或你已提交过申请" },
      },
      epoch,
      true,
    );
    await syncAfterMutation(epoch, "认领申请已提交，请等待发布者核验");
    return result;
  });
}

async function review(item) {
  error.value = "";
  if (selectedReviewItem.value?.id !== item.id) reviewClaims.value = [];
  selectedReviewItem.value = item;
  try {
    return await loadReview(item);
  } catch (cause) {
    throw report(cause);
  }
}

function decide(claim, item, approve) {
  return operate(`decide:${claim.id}`, async () => {
    const epoch = sessionEpoch;
    const result = await sessionRequest(
      `/claims/${encodeURIComponent(claim.id)}/decision`,
      { body: { approve } },
      epoch,
      true,
    );
    if (item && !selectedReviewItem.value) selectedReviewItem.value = item;
    await syncAfterMutation(
      epoch,
      approve ? "已同意认领，等待双方确认交接" : "已拒绝这条认领申请",
    );
    return result;
  });
}

function confirm(claim, item = null) {
  return operate(`confirm:${claim.id}`, async () => {
    const epoch = sessionEpoch;
    const result = await sessionRequest(
      `/claims/${encodeURIComponent(claim.id)}/confirm`,
      {},
      epoch,
      true,
    );
    if (item && !selectedReviewItem.value) selectedReviewItem.value = item;
    await syncAfterMutation(epoch, "已记录交接确认");
    return result;
  });
}

function close(item) {
  return operate(`close:${item.id}`, async () => {
    const epoch = sessionEpoch;
    await sessionRequest(
      `/items/${encodeURIComponent(item.id)}/close`,
      {},
      epoch,
      true,
    );
    await syncAfterMutation(epoch, "信息已关闭");
    return true;
  });
}

async function getItem(id) {
  const epoch = sessionEpoch;
  try {
    return await fetchItem(id);
  } catch (cause) {
    if (cause.status === 401 && epoch === sessionEpoch) clearPrivate();
    throw report(cause);
  }
}

const platform = {
  account,
  items,
  myItems,
  myClaims,
  loading,
  initializing,
  pending,
  error,
  notice,
  selectedReviewItem,
  reviewClaims,
  reviewLoading,
  mineIds,
  initialize,
  refresh,
  login,
  logout,
  publish,
  claim,
  review,
  decide,
  confirm,
  close,
  getItem,
};

/** Shared across routes and components for the lifetime of the application. */
export function usePlatform() {
  return platform;
}
