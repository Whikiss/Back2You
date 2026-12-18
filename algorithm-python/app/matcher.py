"""Explainable hybrid matching for campus lost-and-found records.

The module extracts small, public attributes from the free-form fields already
stored by the Java service. It combines hard compatibility checks with lexical
semantic similarity, attribute overlap, location hierarchy and time decay.
"""

from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timezone
from difflib import SequenceMatcher
import math
import os
import re
import unicodedata
from typing import Iterable

from app.embeddings import SEMANTIC_ALPHA, semantic_similarities

VISION_ALPHA = float(os.getenv("MATCHING_VISION_ALPHA", "0.18"))

ALGORITHM_VERSION = "hybrid-semantic-v3"
FALLBACK_VERSION = "hybrid-semantic-v2-fallback"

# Weights are intentionally versioned and kept here rather than learned online.
# The offline PSO experiment can compare alternatives without changing this file.
DEFAULT_WEIGHTS = {
    "category": 0.04,
    "kind": 0.16,
    "title": 0.20,
    "description": 0.16,
    "color": 0.10,
    "attributes": 0.10,
    "location": 0.16,
    "time": 0.08,
}
FEATURES = tuple(DEFAULT_WEIGHTS)
MIN_SCORE = 0.42
GENERIC_CATEGORIES = {"", "未分类", "其他", "其他物品", "unknown", "uncategorized", "none"}

SEMANTIC_REPLACEMENTS = [
    ("头戴式耳机", "耳机"), ("蓝牙耳机", "耳机"), ("无线耳机", "耳机"),
    ("耳麦", "耳机"), ("耳塞", "耳机"), ("airpods", "耳机"),
    ("双肩包", "背包"), ("书包", "背包"), ("backpack", "背包"),
    ("数码相机", "相机"), ("单反相机", "相机"), ("微单相机", "相机"),
    ("照相机", "相机"), ("camera", "相机"),
    ("保温杯", "水杯"), ("茶杯", "水杯"), ("随行杯", "水杯"),
    ("杯子", "水杯"), ("bottle", "水杯"), ("tumbler", "水杯"),
    ("折叠伞", "雨伞"), ("长柄伞", "雨伞"), ("遮阳伞", "雨伞"), ("umbrella", "雨伞"),
    ("耳机充电仓", "耳机盒"), ("充电仓", "耳机盒"), ("airpods case", "耳机盒"),
    ("校园一卡通", "校园卡"), ("饭卡", "校园卡"), ("一卡通", "校园卡"),
    ("笔记本电脑", "电脑"), ("macbook", "电脑"), ("laptop", "电脑"),
    ("平板电脑", "平板"), ("ipad", "平板"),
    ("钥匙串", "钥匙"), ("棒球帽", "帽子"), ("鸭舌帽", "帽子"),
]

KIND_PATTERNS = [
    ("耳机配件", r"耳机盒|耳机充电仓|充电仓|airpods case|earphone case"),
    ("手机配件", r"手机壳|手机膜|手机支架|phone case"),
    ("眼镜盒", r"眼镜盒|glasses case"),
    ("耳机", r"耳机|耳麦|耳塞|airpods|headphone|earphone|earbuds"),
    ("电脑", r"笔记本电脑|macbook|laptop|电脑|computer"),
    ("平板", r"平板电脑|ipad|平板"),
    ("手机", r"手机|iphone|smartphone"),
    ("手表", r"手表|腕表|手环|applewatch|smartwatch|watch"),
    ("相机", r"相机|单反|微单|照相机|camera"),
    ("背包", r"双肩包|书包|背包|backpack|bag"),
    ("钱包", r"钱包|卡包|wallet"),
    ("钥匙", r"钥匙|key|keys"),
    ("眼镜", r"眼镜|墨镜|spectacles|glasses"),
    ("笔记本", r"笔记本|记事本|笔记簿|notebook|notepad"),
    ("水杯", r"保温杯|水杯|杯子|茶杯|随行杯|bottle|cup|tumbler"),
    ("雨伞", r"雨伞|折叠伞|遮阳伞|太阳伞|umbrella"),
    ("校园卡", r"校园卡|饭卡|一卡通|校园一卡通|campus card"),
    ("身份证", r"身份证|identity card"),
    ("学生证", r"学生证|student card"),
    ("银行卡", r"银行卡|bank card|credit card"),
    ("帽子", r"帽子|棒球帽|鸭舌帽|cap|hat"),
    ("钢笔", r"钢笔|铅笔|圆珠笔|签字笔|水笔|毛笔|pen|pencil"),
    ("充电宝", r"充电宝|移动电源|power bank"),
    ("充电器", r"充电器|数据线|charger|cable"),
    ("电脑配件", r"鼠标|键盘|u盘|usb|mouse|keyboard"),
    ("衣物", r"外套|卫衣|夹克|毛衣|围巾|手套|衣服|jacket|coat|scarf|gloves"),
    ("鞋子", r"运动鞋|鞋子|球鞋|shoe|sneaker"),
    ("饰品", r"项链|手链|戒指|耳环|necklace|bracelet|ring"),
]

COLOR_PATTERNS = [
    ("粉", r"粉色|粉红|玫红|樱花粉|pink"),
    ("红", r"红色|大红|酒红|枣红|red"),
    ("橙", r"橙色|橘色|orange"),
    ("黄", r"黄色|鹅黄|亮黄|yellow"),
    ("绿", r"绿色|墨绿|浅绿|深绿|green"),
    ("蓝", r"蓝色|天蓝|浅蓝|深蓝|藏青|宝蓝|blue"),
    ("紫", r"紫色|浅紫|深紫|purple|violet"),
    ("黑", r"黑色|黑框|黑帽|黑壳|黑伞|黑带|炭黑|乌黑|墨黑|black"),
    ("白", r"白色|米白|乳白|白框|white"),
    ("灰", r"灰色|银灰|深灰|浅灰|grey|gray"),
    ("银", r"银色|银灰|silver"),
    ("金", r"金色|香槟金|golden|gold"),
    ("棕", r"棕色|咖啡色|卡其|棕褐|brown"),
    ("透明", r"透明|无色|clear|transparent"),
]

ATTRIBUTE_PATTERNS = {
    "透明": r"透明|clear|transparent",
    "硬壳": r"硬壳|硬质|hard shell",
    "头戴式": r"头戴式|头戴|over.?ear",
    "无线": r"无线|蓝牙|wireless|bluetooth",
    "长柄": r"长柄|long.?handle",
    "折叠": r"折叠|foldable|folding",
    "运动": r"运动|sport",
    "双肩": r"双肩|backpack",
    "棒球": r"棒球|鸭舌|baseball",
    "小熊挂件": r"小熊|bear",
    "星星": r"星星|星形|star",
    "电影票": r"电影票|电影",
    "手写字母": r"手写|字母|handwritten",
    "挂绳": r"挂绳|lanyard",
    "卡套": r"卡套|card holder",
    "金属": r"金属|metal",
    "皮质": r"皮质|皮革|leather",
    "塑料": r"塑料|plastic",
    "毛绒": r"毛绒|plush",
    "刻字": r"刻字|刻有|数字刻字|engrav",
    "银边": r"银边|银色边框|银色笔帽",
}

PLACE_PATTERNS = [
    ("校车北站", r"校车北站|北校车站|校车站.*北|north shuttle"),
    ("校车南站", r"校车南站|南校车站|校车站.*南|south shuttle"),
    ("一食堂", r"一食堂|第一食堂|一饭|dining hall 1|canteen 1"),
    ("二食堂", r"二食堂|第二食堂|二饭|dining hall 2|canteen 2"),
    ("三食堂", r"三食堂|第三食堂|三饭|dining hall 3|canteen 3"),
    ("图书馆", r"图书馆|library"),
    ("教学楼", r"教学楼|教学区|teaching building|classroom building"),
    ("实验楼", r"实验楼|laboratory building"),
    ("艺术楼", r"艺术楼|arts building"),
    ("体育馆", r"体育馆|gymnasium|gym"),
    ("东操场", r"东操场|操场东|east field"),
    ("西操场", r"西操场|操场西|west field"),
    ("篮球场", r"篮球场|basketball court"),
    ("校医院", r"校医院|学校医院|campus clinic|clinic"),
    ("活动中心", r"活动中心|学生活动中心|activity center"),
    ("行政楼", r"行政楼|办公楼|administration building"),
    ("宿舍", r"宿舍|dormitory|dorm"),
    ("校门", r"北门|南门|东门|西门|校门|gate"),
]

_FILLER_WORDS = ("我的", "丢失", "遗失", "捡到", "捡拾", "拾到", "寻物", "招领", "一个", "一只", "一串", "一张", "附近", "可能", "大概", "左右")
_WEAK_AREAS = {"附近", "门口", "旁边", "周边", "一带"}


def normalize_text(value: str | None) -> str:
    return re.sub(r"\s+", "", unicodedata.normalize("NFKC", value or "").casefold())


def compact_text(value: str | None) -> str:
    return re.sub(r"[^0-9a-z\u4e00-\u9fff]+", "", normalize_text(value))


def canonicalize(value: str | None, *, strip_fillers: bool = False) -> str:
    text = compact_text(value)
    for source, target in SEMANTIC_REPLACEMENTS:
        text = text.replace(source, target)
    if strip_fillers:
        for word in _FILLER_WORDS:
            text = text.replace(word, "")
    return text


def text_similarity(left: str | None, right: str | None) -> float:
    a, b = canonicalize(left, strip_fillers=True), canonicalize(right, strip_fillers=True)
    if not a or not b:
        return 0.0
    if a == b:
        return 1.0
    sequence = SequenceMatcher(None, a, b).ratio()
    if len(a) == 1 or len(b) == 1:
        return sequence
    grams_a = {a[i:i + 2] for i in range(len(a) - 1)}
    grams_b = {b[i:i + 2] for i in range(len(b) - 1)}
    dice = 2 * len(grams_a & grams_b) / (len(grams_a) + len(grams_b))
    return max(sequence, dice)


def _first_match(patterns: Iterable[tuple[str, str]], text: str) -> str | None:
    for name, pattern in patterns:
        if re.search(pattern, text):
            return name
    return None


def _all_matches(patterns: Iterable[tuple[str, str]], text: str) -> frozenset[str]:
    return frozenset(name for name, pattern in patterns if re.search(pattern, text))


def _extract_kind(title: str, description: str) -> str | None:
    title_key = normalize_text(title)
    full_key = normalize_text(f"{title} {description}")
    return _first_match(KIND_PATTERNS, title_key) or _first_match(KIND_PATTERNS, full_key)


def _extract_attributes(title: str, description: str) -> frozenset[str]:
    text = normalize_text(f"{title} {description}")
    return frozenset(name for name, pattern in ATTRIBUTE_PATTERNS.items() if re.search(pattern, text))


def _extract_place(location: str) -> tuple[str | None, str]:
    text = normalize_text(location)
    building = _first_match(PLACE_PATTERNS, text)
    areas: list[str] = []
    numbers = {"一": "1", "二": "2", "两": "2", "三": "3", "四": "4", "五": "5", "六": "6"}
    for chinese, number in numbers.items():
        if re.search(fr"{chinese}楼", text):
            areas.append(f"{number}层")
    for number in re.findall(r"(?<![a-z0-9])([1-9])楼", text):
        areas.append(f"{number}层")
    room = re.search(r"(?<![a-z0-9])([a-z]\d{2,4})(?![a-z0-9])", text)
    if room:
        areas.append(room.group(1))
    for word in ("东门", "南门", "西门", "北门", "入口", "门口", "看台", "自习区", "展厅", "服务台", "值班室", "篮球场", "操场"):
        if word in text:
            areas.append(word)
    return building, "|".join(dict.fromkeys(areas))


def location_similarity(left: str | None, right: str | None) -> float:
    a, b = normalize_text(left), normalize_text(right)
    if not a or not b:
        return 0.5
    if a == b:
        return 1.0
    left_building, left_area = _extract_place(a)
    right_building, right_area = _extract_place(b)
    lexical = text_similarity(left, right)
    if left_building and right_building:
        if left_building != right_building:
            return round(min(0.25, lexical * 0.25), 4)
        if left_area and right_area:
            if left_area == right_area:
                return 1.0
            if left_area in _WEAK_AREAS or right_area in _WEAK_AREAS:
                return 0.88
            return 0.82
        if left_area or right_area:
            return 0.84 if max(left_area, right_area) not in _WEAK_AREAS else 0.88
        return max(0.84, lexical)
    if a in b or b in a:
        return 0.88
    # A recognised building and an unknown location can still be compared by text.
    if left_building or right_building:
        return min(0.55, lexical)
    return round(min(0.75, lexical), 4)


def _as_local_datetime(value: datetime | None) -> datetime | None:
    if value is None:
        return None
    if value.tzinfo is not None:
        return value.astimezone(timezone.utc).replace(tzinfo=None)
    return value


def time_similarity(left: datetime | None, right: datetime | None) -> float:
    a, b = _as_local_datetime(left), _as_local_datetime(right)
    if a is None or b is None:
        return 0.5
    hours = abs((a - b).total_seconds()) / 3600
    return math.exp(-hours / 72)


def category_similarity(left: str | None, right: str | None) -> float:
    a, b = normalize_text(left), normalize_text(right)
    if a in GENERIC_CATEGORIES or b in GENERIC_CATEGORIES:
        return 0.5
    return 1.0 if a == b else 0.0


def color_similarity(left: frozenset[str], right: frozenset[str]) -> float:
    if not left or not right:
        return 0.45 if left or right else 0.5
    intersection = left & right
    if not intersection:
        return 0.0
    return max(len(intersection) / len(left), len(intersection) / len(right))


def attribute_similarity(left: frozenset[str], right: frozenset[str]) -> float:
    if not left or not right:
        return 0.5
    union = left | right
    return len(left & right) / len(union) if union else 0.5


def _vision_strings(value, limit: int = 12) -> frozenset[str]:
    if not isinstance(value, list):
        return frozenset()
    result = set()
    for item in value[:limit]:
        text = canonicalize(str(item or ""))
        if text:
            result.add(text)
    return frozenset(result)


def vision_similarity(left: dict | None, right: dict | None) -> float | None:
    if not isinstance(left, dict) or not isinstance(right, dict):
        return None
    left_type = canonicalize(str(left.get("objectType") or ""))
    right_type = canonicalize(str(right.get("objectType") or ""))
    object_score = (1.0 if left_type == right_type else 0.0) if left_type and right_type else 0.45
    colors_left = _vision_strings(left.get("colors"))
    colors_right = _vision_strings(right.get("colors"))
    color_score = (len(colors_left & colors_right) / len(colors_left | colors_right)
                   if colors_left and colors_right else 0.45)
    materials_left = _vision_strings(left.get("materials"))
    materials_right = _vision_strings(right.get("materials"))
    material_score = (len(materials_left & materials_right) / len(materials_left | materials_right)
                      if materials_left and materials_right else 0.5)
    features_left = _vision_strings(left.get("features"), 16)
    features_right = _vision_strings(right.get("features"), 16)
    feature_score = (len(features_left & features_right) / len(features_left | features_right)
                     if features_left and features_right else 0.5)
    caption_score = text_similarity(str(left.get("caption") or ""), str(right.get("caption") or ""))
    score = (
        0.30 * object_score
        + 0.18 * color_score
        + 0.10 * material_score
        + 0.22 * feature_score
        + 0.20 * caption_score
    )
    return round(max(0.0, min(1.0, score)), 4)


@dataclass(frozen=True)
class ItemFeatures:
    kind: str | None
    colors: frozenset[str]
    attributes: frozenset[str]
    building: str | None
    area: str
    title_key: str
    description_key: str
    category_key: str
    occurred_at: datetime | None

    @classmethod
    def from_item(cls, item) -> "ItemFeatures":
        title = item.title or ""
        description = item.description or ""
        building, area = _extract_place(item.location or "")
        return cls(
            kind=_extract_kind(title, description),
            colors=_all_matches(COLOR_PATTERNS, normalize_text(f"{title} {description}")),
            attributes=_extract_attributes(title, description),
            building=building,
            area=area,
            title_key=canonicalize(title),
            description_key=canonicalize(description),
            category_key=normalize_text(item.category),
            occurred_at=_as_local_datetime(item.occurredAt),
        )


def compatible(reference: ItemFeatures, candidate: ItemFeatures) -> bool:
    if reference.kind and candidate.kind and reference.kind != candidate.kind:
        return False
    if reference.colors and candidate.colors and not (reference.colors & candidate.colors):
        return False
    return True


def score_item(reference, candidate, weights: dict[str, float] | None = None,
               semantic: tuple[float, float] | None = None) -> dict | None:
    """Return an explainable score, or None when hard constraints reject it."""
    if candidate.id == reference.id or candidate.type == reference.type:
        return None
    left = ItemFeatures.from_item(reference)
    right = ItemFeatures.from_item(candidate)
    if not compatible(left, right):
        return None

    category = category_similarity(reference.category, candidate.category)
    kind = 1.0 if left.kind and right.kind and left.kind == right.kind else 0.45
    title = text_similarity(reference.title, candidate.title)
    description = text_similarity(reference.description, candidate.description)
    color = color_similarity(left.colors, right.colors)
    attributes = attribute_similarity(left.attributes, right.attributes)
    location = location_similarity(reference.location, candidate.location)
    time = time_similarity(left.occurred_at, right.occurred_at)
    signals = {
        "category": round(category, 4),
        "kind": round(kind, 1),
        "title": round(title, 4),
        "description": round(description, 4),
        "color": round(color, 4),
        "attributes": round(attributes, 4),
        "location": round(location, 4),
        "time": round(time, 4),
    }
    active_weights = weights or DEFAULT_WEIGHTS
    rule_score = sum(active_weights[name] * signals[name] for name in FEATURES)
    if semantic is None:
        score = rule_score
    else:
        semantic_cosine, semantic_value = semantic
        signals["semantic"] = round(semantic_value, 4)
        signals["semanticCosine"] = round(semantic_cosine, 4)
        score = rule_score * (1 - SEMANTIC_ALPHA) + semantic_value * SEMANTIC_ALPHA
    vision_value = vision_similarity(getattr(reference, "vision", None), getattr(candidate, "vision", None))
    if vision_value is not None:
        signals["vision"] = vision_value
        score = score * (1 - VISION_ALPHA) + vision_value * VISION_ALPHA

    reasons = []
    if category == 1:
        reasons.append("类别相同")
    if kind == 1:
        reasons.append("物品类型一致")
    if color >= 1:
        reasons.append("颜色一致")
    elif color >= 0.6 and (left.colors & right.colors):
        reasons.append("颜色相近")
    if attributes >= 0.35 and left.attributes and right.attributes:
        reasons.append("外观特征相似")
    if title >= 0.55:
        reasons.append("名称相似")
    if description >= 0.30:
        reasons.append("描述特征相似")
    if location >= 0.68:
        reasons.append("地点相近")
    if time >= 0.75 and left.occurred_at and right.occurred_at:
        reasons.append("时间接近")
    if semantic is not None and semantic[0] >= 0.62:
        reasons.append("语义向量相近")
    if vision_value is not None and vision_value >= 0.62:
        reasons.append("图片外观相似")

    return {
        "candidateId": candidate.id,
        "score": round(score, 4),
        "reasons": reasons,
        "signals": signals,
    }


def rank_candidates(reference, candidates: list, limit: int = 20, *, min_score: float = MIN_SCORE) -> dict:
    eligible = [candidate for candidate in candidates
                if candidate.id != reference.id and candidate.type != reference.type]
    reference_text = _embedding_text(reference)
    candidate_texts = [_embedding_text(candidate) for candidate in eligible]
    similarities = semantic_similarities(reference_text, candidate_texts)
    rows = []
    for index, candidate in enumerate(eligible):
        row = score_item(reference, candidate, semantic=similarities[index] if similarities else None)
        if row is not None and row["score"] >= min_score:
            rows.append(row)
    rows.sort(key=lambda row: (-row["score"], row["candidateId"]))
    return {
        "algorithmVersion": ALGORITHM_VERSION if similarities is not None else FALLBACK_VERSION,
        "matches": rows[:limit],
    }


def _embedding_text(item) -> str:
    caption = ""
    if isinstance(getattr(item, "vision", None), dict):
        caption = str(item.vision.get("caption") or "")
    return f"{item.title}。{item.description}。地点：{item.location}。{caption}"


# Kept as a small compatibility alias for existing tests and experiment scripts.
_score = score_item
_normalized = canonicalize

