const API_BASE = "/api/v1";

export class ApiError extends Error {
  constructor(message, status = 0, data = null) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.data = data;
  }
}

const statusMessages = {
  400: "提交内容有误，请检查填写信息",
  401: "登录状态已失效，请重新登录",
  403: "当前操作未获授权，请刷新后重试",
  404: "这条信息不存在或已被移除",
  409: "当前状态已变化，请刷新后重试",
};

/** Same-origin JSON requests. HTTP and transport failures always reject. */
export async function apiRequest(path, options = {}) {
  const {
    method = "GET",
    body,
    form = false,
    headers = {},
    message,
    messages = {},
  } = options;
  let response;
  try {
    response = await fetch(`${API_BASE}${path}`, {
      method,
      credentials: "same-origin",
      cache: "no-store",
      headers: {
        Accept: "application/json",
        ...(body !== undefined
          ? {
              "Content-Type": form
                ? "application/x-www-form-urlencoded"
                : "application/json",
            }
          : {}),
        ...headers,
      },
      ...(body !== undefined
        ? { body: form ? new URLSearchParams(body) : JSON.stringify(body) }
        : {}),
    });
  } catch (cause) {
    const failure = new ApiError("网络连接失败，请检查连接后重试");
    failure.cause = cause;
    throw failure;
  }
  let data = null;
  let raw;
  try {
    raw = await response.text();
  } catch (cause) {
    const failure = new ApiError(
      "响应读取失败，请检查连接后重试",
      response.status,
    );
    failure.cause = cause;
    throw failure;
  }
  if (raw) {
    try {
      data = JSON.parse(raw);
    } catch {
      if (response.ok)
        throw new ApiError("服务器返回的数据无法读取，请重试", response.status);
    }
  }
  if (!response.ok) {
    throw new ApiError(
      messages[response.status] ||
        statusMessages[response.status] ||
        message ||
        "请求失败，请稍后重试",
      response.status,
      data,
    );
  }
  return data;
}

/** Every write obtains a fresh token, including each step of registration/login. */
export async function apiMutation(path, options = {}) {
  const token = await apiRequest("/auth/csrf", {
    message: "无法获取安全令牌，请重试",
  });
  if (!token?.headerName || !token?.token)
    throw new ApiError("安全令牌无效，请刷新后重试");
  options.beforeSend?.();
  return apiRequest(path, {
    ...options,
    method: "POST",
    headers: { ...options.headers, [token.headerName]: token.token },
  });
}

export function getItem(id) {
  return apiRequest(`/items/${encodeURIComponent(id)}`, {
    messages: { 404: "这条物品信息不存在或已被移除" },
  });
}
