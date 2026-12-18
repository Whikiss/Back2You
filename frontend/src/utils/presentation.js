export function statusLabel(value) {
  return (
    {
      OPEN: "寻找中",
      IN_PROGRESS: "交接中",
      CLOSED: "已关闭",
      RETURNED: "已归还",
      PENDING: "待核验",
      APPROVED: "待交接",
      REJECTED: "未通过",
      COMPLETED: "已完成",
    }[value] || "状态待更新"
  );
}
export function categoryIcon(value = "") {
  if (/耳机/.test(value)) return "headphones";
  if (/手机|数码|电子|电脑/.test(value)) return "phone";
  if (/证|卡/.test(value)) return "card";
  if (/钥匙/.test(value)) return "key";
  if (/书|文具/.test(value)) return "book";
  if (/包|衣/.test(value)) return "bag";
  return "box";
}
export function dateLabel(value) {
  if (!value) return "时间未填写";
  const d = new Date(value);
  return Number.isNaN(d.getTime())
    ? "时间待确认"
    : new Intl.DateTimeFormat("zh-CN", {
        month: "long",
        day: "numeric",
      }).format(d);
}
