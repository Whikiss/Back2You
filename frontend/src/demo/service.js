import { apiRequest, ApiError } from "../api/client.js";

const objects = [
  [/耳机|耳麦/i, "headphones"], [/包|书包/, "backpack"], [/相机/, "camera"],
  [/钥匙/, "key"], [/眼镜/, "glasses"], [/笔记本|书|文具/, "notebook"],
  [/手表/, "watch"], [/伞/, "umbrella"], [/手机/, "phone"], [/卡|证/, "card"],
  [/帽/, "cap"], [/笔/, "pen"],
];
export function toBoardItem(item) {
  return { ...item, id: String(item.id), art: objects.find(([pattern]) => pattern.test(item.title))?.[1] || "box",
    time: (item.occurredAt || item.createdAt || "").slice(5, 16).replace("T", " ") };
}
export function latestPublished(items, limit = 6) {
  return [...items].sort((left, right) => {
    const time = String(right.createdAt || "").localeCompare(String(left.createdAt || ""));
    return time || Number(right.id) - Number(left.id);
  }).slice(0, limit);
}
export async function uploadItemPhoto(id, file) {
  const csrf = await apiRequest("/auth/csrf");
  const form = new FormData();
  form.append("file", file);
  const response = await fetch(`/api/v1/items/${encodeURIComponent(id)}/images`, {
    method: "POST", credentials: "same-origin", headers: { [csrf.headerName]: csrf.token }, body: form,
  });
  if (!response.ok) throw new ApiError("照片上传失败，请选择 5 MB 以内的 JPG 或 PNG", response.status);
  return response.json();
}

