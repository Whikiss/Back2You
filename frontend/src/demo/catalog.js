export const categories = ["数码", "随身物品", "证件", "书籍文具", "服饰"];

export const items = [
  {
    id: "headphones", art: "headphones", title: "黑色头戴式耳机",
    type: "FOUND", category: "数码", location: "图书馆二楼", time: "今天 14:20",
    description: "在靠窗的自习桌上捡到，左耳罩边缘有磨损。",
  },
  {
    id: "backpack", art: "backpack", title: "红色双肩包",
    type: "LOST", category: "随身物品", location: "体育馆东门", time: "今天 13:56",
    description: "放在门口的长椅上，前袋拉链挂着一只小熊。",
  },
  {
    id: "camera", art: "camera", title: "数码相机",
    type: "FOUND", category: "数码", location: "艺术楼一楼", time: "今天 13:12",
    description: "在展厅门口捡到，镜头盖上贴着一枚星星。",
  },
  {
    id: "key", art: "key", title: "宿舍钥匙",
    type: "LOST", category: "随身物品", location: "一食堂南门", time: "今天 12:40",
    description: "钥匙圈上挂着一枚蓝色门禁扣。",
  },
  {
    id: "glasses", art: "glasses", title: "黑框眼镜",
    type: "FOUND", category: "随身物品", location: "教学楼 B203", time: "今天 11:50",
    description: "下课后在最后一排的桌肚里发现的，没有眼镜盒。",
  },
  {
    id: "notebook", art: "notebook", title: "硬壳笔记本",
    type: "LOST", category: "书籍文具", location: "图书馆三楼", time: "今天 10:25",
    description: "里面夹着两张高数讲义，封底贴了课程表。",
  },
  {
    id: "watch", art: "watch", title: "运动手表",
    type: "LOST", category: "数码", location: "东操场看台", time: "今天 09:32",
    description: "跑步前摘下来的，表带末端有一道小裂口。",
  },
  {
    id: "umbrella", art: "umbrella", title: "长柄雨伞",
    type: "FOUND", category: "随身物品", location: "二食堂入口", time: "今天 08:16",
    description: "伞柄缠了白色胶带，已交给食堂服务台。",
  },
  {
    id: "phone", art: "phone", title: "手机",
    type: "FOUND", category: "数码", location: "校车北站", time: "昨天 20:05",
    description: "透明手机壳，背面夹着一张电影票。已交到北门值班室。",
  },
  {
    id: "card", art: "card", title: "校园卡",
    type: "LOST", category: "证件", location: "校医院门口", time: "昨天 18:42",
    description: "装在透明卡套里，挂绳上印着校名。",
  },
  {
    id: "cap", art: "cap", title: "棒球帽",
    type: "FOUND", category: "服饰", location: "篮球场西侧", time: "昨天 17:10",
    description: "在场边的石凳上捡到，帽檐内侧有手写字母。",
  },
  {
    id: "pen", art: "pen", title: "钢笔",
    type: "LOST", category: "书籍文具", location: "教学楼 A102", time: "昨天 15:30",
    description: "笔帽上有一圈银边，可能落在讲台附近。",
  },
];

function normalize(value = "") {
  return value.normalize("NFKC").toLowerCase().replace(/\s+/g, "");
}

export function searchItems(list, { type = "ALL", category = "", query = "" } = {}) {
  const terms = query.trim().split(/\s+/).map(normalize);
  return list.filter((item) => {
    if (type !== "ALL" && item.type !== type) return false;
    if (category && item.category !== category) return false;
    const text = normalize([item.title, item.description, item.category, item.location].join("|"));
    return terms.every((term) => text.includes(term));
  });
}

// Only compare the named object. A camera mentioned inside a bag is not a camera listing.
const names = [
  ["耳机盒", /耳机盒|耳机充电仓/],
  ["耳机", /耳机|耳麦|airpods/],
  ["背包", /双肩包|背包|书包/],
  ["相机", /相机|单反|微单/],
  ["钥匙", /钥匙/],
  ["眼镜", /眼镜|墨镜/],
  ["电脑", /电脑|macbook/],
  ["笔记本", /笔记本|记事本|笔记簿/],
  ["手表", /手表|腕表|applewatch/],
  ["雨伞", /伞/],
  ["手机", /手机|iphone/],
  ["校园卡", /校园卡|一卡通|饭卡/],
  ["帽子", /帽子|球帽|鸭舌帽/],
  ["钢笔", /钢笔|自来水笔/],
];

function objectName(title) {
  const text = normalize(title);
  const entry = names.find(([, pattern]) => pattern.test(text));
  if (entry) return entry[0];
  return text.length > 1 && !categories.includes(text) ? text : "";
}

function commonPlace(left, right) {
  if (!left || !right) return "";
  if (normalize(left) === normalize(right)) return left;
  const place = /图书馆|体育馆|艺术楼|[一二三四五]食堂|教学楼|[东西南北]操场|校医院|篮球场/;
  const building = left.match(place)?.[0];
  return building && right.includes(building) ? building : "";
}

export function matchItems(source, list) {
  const opposite = source.type === "LOST" ? "FOUND" : "LOST";
  const name = objectName(source.title);
  if (!name) return [];
  const color = /[黑白红橙黄绿蓝紫粉灰银金棕](?=色|框|帽|伞)/;
  const hue = source.title.match(color)?.[0];
  const results = [];
  for (const item of list) {
    if (item.type !== opposite || item.id === source.id || objectName(item.title) !== name) continue;
    const otherHue = item.title.match(color)?.[0];
    if (hue && otherHue && hue !== otherHue) continue;
    const reasons = [name];
    if (hue && hue === otherHue) reasons.push(hue + "色");
    const place = commonPlace(source.location, item.location);
    if (place) reasons.push(place);
    results.push({ item, reasons });
  }
  return results.sort((a, b) => b.reasons.length - a.reasons.length);
}
