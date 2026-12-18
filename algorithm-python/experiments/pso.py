"""Reproducible PSO weight search on authored synthetic pairs.

The experiment compares human baseline weights with PSO-tuned weights on a
separate validation and test split. Synthetic data never proves real accuracy
and the experiment does not rewrite the online default weights.
"""

import argparse
from datetime import datetime, timedelta
import json
from pathlib import Path
import random
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from app.main import MatchItem, _score
from app.matcher import DEFAULT_WEIGHTS, FEATURES

BASELINE = [DEFAULT_WEIGHTS[name] for name in FEATURES]
DELTA = timedelta(hours=1)

# title, description, paraphrased title, paraphrased description,
# location, same-kind but contradictory description, unrelated location
FIXTURES = [
    ("白色保温杯", "浅蓝色提环，杯底星形贴纸", "白色水杯", "杯底有星形贴纸，带浅蓝提环", "图书馆附近", "纯白色杯身，没有提环和贴纸", "二食堂入口"),
    ("黑色头戴式耳机", "左侧耳罩边缘有磨损", "黑色耳麦", "黑色耳罩左侧边缘磨损", "图书馆二楼", "全新耳罩，没有磨损", "东操场看台"),
    ("红色双肩包", "前袋拉链挂着小熊", "红色书包", "前袋挂着小熊挂件", "体育馆东门", "纯红色包身，没有任何挂件", "教学楼 A102"),
    ("蓝色长柄雨伞", "伞柄缠着白色胶带", "蓝色雨伞", "白色胶带缠在伞柄上", "二食堂入口", "短柄，没有缠过胶带", "体育馆"),
    ("银色数码相机", "镜头盖上贴着星星贴纸", "银色相机", "星星贴纸贴在镜头盖上", "艺术楼一楼", "黑色镜头盖，没有贴纸", "教学楼"),
    ("黑框眼镜", "最后一排桌肚里，没有眼镜盒", "黑框眼镜", "在教学楼 B203 最后一排桌肚发现，无眼镜盒", "教学楼 B203", "有眼镜盒，镜框为金属色", "二食堂"),
    ("粉色运动手表", "表带末端有一道小裂口", "粉色手表", "表带末端有小裂口", "东操场看台", "全新表带，没有裂痕", "二食堂"),
    ("黑色手机", "透明手机壳，背面夹着电影票", "黑色手机", "透明壳背面夹着一张电影票", "校车北站", "没有手机壳，屏幕有划痕", "体育馆"),
    ("蓝色校园卡", "装在蓝色卡套里，挂绳印着校名", "蓝色校园卡", "蓝色卡套，挂绳上有校名", "校医院门口", "裸卡，没有卡套和挂绳", "图书馆"),
    ("黑色帽子", "帽檐内侧有手写字母", "黑色棒球帽", "帽檐内侧写着手写字母", "篮球场西侧", "帽檐内侧没有任何标记", "图书馆"),
    ("黑色钢笔", "笔帽上有一圈银边，落在讲台附近", "黑色钢笔", "讲台附近，笔帽有一圈银边", "教学楼 A102", "普通笔帽，没有银边", "二食堂"),
    ("绿色硬壳笔记本", "夹着两张讲义，封底贴课程表", "绿色笔记本", "封底贴有课程表，里面夹两张讲义", "图书馆三楼", "软面空白本，没有夹页", "二食堂"),
]


def normalize(vector):
    total = sum(max(x, 0.01) for x in vector)
    return [max(x, 0.01) / total for x in vector]


def make_samples():
    samples = []
    started = datetime(2026, 12, 18, 9, 0)
    for fixture_index, fixture in enumerate(FIXTURES):
        title, description, alt_title, alt_description, location, wrong_description, wrong_location = fixture
        for variant in range(4):
            query_id = fixture_index * 100 + variant * 10 + 1
            query = MatchItem(
                id=query_id, type="LOST",
                title=title if variant % 2 == 0 else alt_title,
                description=description if variant % 2 == 0 else alt_description,
                category="未分类", location=location, occurredAt=started + timedelta(hours=variant),
            )
            relevant = MatchItem(
                id=query_id + 1, type="FOUND",
                title=alt_title if variant % 2 == 0 else title,
                description=alt_description if variant % 2 == 0 else description,
                category="未分类", location=location, occurredAt=query.occurredAt + DELTA,
            )
            competitor = MatchItem(
                id=query_id + 2, type="FOUND", title=title, description=wrong_description,
                category="未分类", location=wrong_location, occurredAt=query.occurredAt + timedelta(hours=96),
            )
            unrelated = MatchItem(
                id=query_id + 3, type="FOUND", title="宿舍钥匙", description="钥匙圈挂蓝色门禁扣",
                category="未分类", location=location, occurredAt=query.occurredAt,
            )
            rows = [row for candidate in (relevant, competitor, unrelated) if (row := _score(query, candidate)) is not None]
            samples.append({
                "fixture": fixture_index, "query": query_id, "relevant": relevant.id, "rows": rows,
            })
    return samples


def evaluate(samples, weights):
    reciprocal, at1, at3 = [], [], []
    for sample in samples:
        ranked = sorted(sample["rows"], key=lambda row: (
            -sum(weights[i] * row["signals"][name] for i, name in enumerate(FEATURES)), row["candidateId"]))
        position = next(i + 1 for i, row in enumerate(ranked) if row["candidateId"] == sample["relevant"])
        reciprocal.append(1 / position)
        at1.append(int(position == 1))
        at3.append(int(position <= 3))
    count = max(1, len(samples))
    return {
        "mrr": round(sum(reciprocal) / count, 6),
        "recallAt1": round(sum(at1) / count, 6),
        "recallAt3": round(sum(at3) / count, 6),
        "queryCount": len(samples),
    }


def optimize(samples, seed=42, particles=32, iterations=80):
    rng = random.Random(seed)
    positions = [BASELINE.copy()] + [normalize([rng.random() for _ in FEATURES]) for _ in range(particles - 1)]
    velocities = [[0.0] * len(FEATURES) for _ in positions]
    best = [p.copy() for p in positions]

    def objective(weights):
        train = evaluate(samples, weights)
        return train["mrr"] + 0.25 * train["recallAt1"] - 0.001 * sum((a - b) ** 2 for a, b in zip(weights, BASELINE))

    global_best = max(best, key=objective).copy()
    history = []
    for _ in range(iterations):
        for n, position in enumerate(positions):
            for i in range(len(FEATURES)):
                velocities[n][i] = (
                    0.7 * velocities[n][i]
                    + 1.4 * rng.random() * (best[n][i] - position[i])
                    + 1.4 * rng.random() * (global_best[i] - position[i])
                )
            positions[n] = normalize([max(0.01, min(1, a + b)) for a, b in zip(position, velocities[n])])
            if objective(positions[n]) > objective(best[n]):
                best[n] = positions[n].copy()
            if objective(best[n]) > objective(global_best):
                global_best = best[n].copy()
        history.append(round(evaluate(samples, global_best)["mrr"], 6))
    return global_best, history


def run(seed=42):
    samples = make_samples()
    training = [s for s in samples if s["fixture"] < 6]
    validation = [s for s in samples if 6 <= s["fixture"] < 9]
    test = [s for s in samples if s["fixture"] >= 9]
    weights, history = optimize(training, seed)
    return {
        "dataset": "authored-synthetic-v2",
        "warning": "Forty-eight synthetic query groups across twelve item templates. This is a regression benchmark, not real-world accuracy evidence.",
        "seed": seed,
        "particles": 32,
        "iterations": 80,
        "features": list(FEATURES),
        "trainingQueries": [s["query"] for s in training],
        "validationQueries": [s["query"] for s in validation],
        "testQueries": [s["query"] for s in test],
        "baseline": {
            "weights": dict(zip(FEATURES, BASELINE)),
            "validation": evaluate(validation, BASELINE),
            "test": evaluate(test, BASELINE),
        },
        "pso": {
            "weights": dict(zip(FEATURES, weights)),
            "validation": evaluate(validation, weights),
            "test": evaluate(test, weights),
        },
        "trainingMrrHistory": history,
        "onlineWeightsChanged": False,
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--output", type=Path, default=Path("experiments/results.json"))
    args = parser.parse_args()
    result = run(args.seed)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({key: value for key, value in result.items() if key != "trainingMrrHistory"}, ensure_ascii=False, indent=2))
