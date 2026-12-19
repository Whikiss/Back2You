import unittest
from pydantic import ValidationError

from app.embeddings import encoder_status, semantic_similarities
from app.main import ALGORITHM_VERSION, FALLBACK_VERSION, MatchItem, MatchRequest, app, health, rank_matches


class HealthTest(unittest.TestCase):
    def test_health_payload(self):
        payload = health()
        self.assertEqual(payload["service"], "algorithm-api")
        self.assertEqual(payload["status"], "ok")
        self.assertIn(payload["algorithmVersion"], {ALGORITHM_VERSION, FALLBACK_VERSION})
        self.assertIn("semanticModelAvailable", payload)

    def test_health_route_registered(self):
        self.assertTrue(any(route.path == "/internal/v1/health" for route in app.routes))


class MatchingTest(unittest.TestCase):
    def test_rank_matches_returns_explanations_and_excludes_same_type(self):
        reference = MatchItem(id=1, type="LOST", title="白色保温杯",
                              description="浅蓝色提环，杯底星形贴纸", category="日常用品",
                              location="图书馆附近")
        candidates = [
            MatchItem(id=2, type="FOUND", title="白色保温杯", description="浅蓝色提环，杯底有星形贴纸",
                      category="日常用品", location="图书馆自习区"),
            MatchItem(id=3, type="FOUND", title="一串钥匙", description="银色钥匙",
                      category="钥匙", location="教学楼"),
            MatchItem(id=4, type="LOST", title="白色保温杯", description="浅蓝色提环",
                      category="日常用品", location="图书馆"),
        ]
        payload = rank_matches(MatchRequest(reference=reference, candidates=candidates))
        self.assertIn(payload["algorithmVersion"], {"hybrid-semantic-v3", "hybrid-semantic-v2-fallback"})
        self.assertEqual([match["candidateId"] for match in payload["matches"]], [2])
        self.assertIn("类别相同", payload["matches"][0]["reasons"])
        self.assertIn("物品类型一致", payload["matches"][0]["reasons"])
        self.assertIn("title", payload["matches"][0]["signals"])

    def test_neural_semantic_similarity_separates_synonym_from_unrelated_object(self):
        if not encoder_status(load=True)["available"]:
            self.skipTest("Optional local semantic model is not installed")
        values = semantic_similarities(
            "黑色头戴式耳机。左侧耳罩有磨损。地点：图书馆二楼",
            ["黑色耳麦。黑色耳罩磨损。地点：图书馆二楼", "白色保温杯。杯底有星星贴纸。地点：图书馆二楼"],
        )
        self.assertIsNotNone(values)
        related, unrelated = values
        self.assertGreater(related[0], unrelated[0] + 0.15)
        self.assertGreater(related[1], 0.5)

    def test_qwen_vision_features_contribute_an_explainable_image_signal(self):
        reference = MatchItem(
            id=1, type="LOST", title="黑色头戴式耳机", description="左侧耳罩有磨损",
            category="未分类", location="图书馆二楼",
            vision={"objectType": "头戴式耳机", "colors": ["黑色"], "materials": ["塑料"],
                    "brand": "", "shape": "弧形头梁", "features": ["左耳罩磨损", "黑色耳垫"],
                    "caption": "黑色头戴式耳机，左侧耳罩边缘磨损"},
        )
        candidate = MatchItem(
            id=2, type="FOUND", title="黑色耳麦", description="黑色耳罩左侧磨损",
            category="未分类", location="图书馆二楼",
            vision={"objectType": "耳机", "colors": ["黑"], "materials": ["塑料"],
                    "brand": "", "shape": "弧形头梁", "features": ["左耳罩磨损", "黑色耳垫"],
                    "caption": "黑色头戴式耳麦，左侧有磨损痕迹"},
        )
        payload = rank_matches(MatchRequest(reference=reference, candidates=[candidate]))
        match = payload["matches"][0]
        self.assertGreater(match["signals"]["vision"], 0.65)
        self.assertIn("图片外观相似", match["reasons"])

    def test_semantic_aliases_and_structured_features_raise_a_complete_match(self):
        reference = MatchItem(
            id=1, type="LOST", title="黑色头戴式耳机",
            description="左侧耳罩边缘有磨损，可能忘在图书馆二楼。",
            category="未分类", location="图书馆二楼", occurredAt="2026-12-18T10:40:00",
        )
        candidates = [
            MatchItem(
                id=2, type="FOUND", title="黑色耳麦",
                description="在图书馆二楼靠窗自习桌捡到，黑色耳罩左侧边缘有磨损。",
                category="未分类", location="图书馆二楼", occurredAt="2026-12-18T09:10:00",
            ),
            MatchItem(
                id=3, type="FOUND", title="黑色耳机盒",
                description="黑色无线耳机充电仓，里面有两只耳机。",
                category="未分类", location="图书馆二楼", occurredAt="2026-12-18T10:00:00",
            ),
            MatchItem(
                id=4, type="FOUND", title="白色耳麦",
                description="白色头戴式耳机，左侧耳罩有磨损。",
                category="未分类", location="图书馆二楼", occurredAt="2026-12-18T10:00:00",
            ),
        ]
        payload = rank_matches(MatchRequest(reference=reference, candidates=candidates))
        self.assertEqual([match["candidateId"] for match in payload["matches"]], [2])
        match = payload["matches"][0]
        self.assertGreater(match["score"], 0.85)
        self.assertEqual(match["signals"]["kind"], 1.0)
        self.assertEqual(match["signals"]["color"], 1.0)
        self.assertIn("名称相似", match["reasons"])
        self.assertIn("地点相近", match["reasons"])

    def test_location_hierarchy_and_time_are_scored_without_penalising_missing_time(self):
        reference = MatchItem(
            id=1, type="LOST", title="蓝色长柄雨伞", description="伞柄缠着白色胶带",
            category="未分类", location="二食堂南门", occurredAt="2026-12-18T12:00:00",
        )
        same_building = MatchItem(
            id=2, type="FOUND", title="蓝色折叠伞", description="伞柄有白色胶带",
            category="未分类", location="二食堂入口", occurredAt="2026-12-18T13:00:00",
        )
        far_place = MatchItem(
            id=3, type="FOUND", title="蓝色折叠伞", description="伞柄有白色胶带",
            category="未分类", location="东操场看台", occurredAt="2026-12-25T12:00:00",
        )
        payload = rank_matches(MatchRequest(reference=reference, candidates=[far_place, same_building]))
        self.assertEqual(payload["matches"][0]["candidateId"], 2)
        self.assertGreater(payload["matches"][0]["signals"]["location"], 0.8)
        self.assertGreater(payload["matches"][0]["signals"]["time"], 0.95)

    def test_rejects_more_than_two_hundred_candidates(self):
        reference = MatchItem(id=1, type="LOST", title="伞", description="黑色",
                              category="日常用品", location="图书馆")
        candidates = [MatchItem(id=i + 2, type="FOUND", title="伞", description="黑色",
                                category="日常用品", location="图书馆") for i in range(201)]
        with self.assertRaises(ValidationError):
            MatchRequest(reference=reference, candidates=candidates)


if __name__ == "__main__":
    unittest.main()
