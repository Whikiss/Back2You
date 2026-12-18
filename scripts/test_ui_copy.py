"""Static UI copy checks. Reads local frontend source only, with no browser or network."""

import html
from pathlib import Path
import re
import unittest


SOURCE_ROOT = Path(__file__).resolve().parents[1] / "frontend" / "src"
RETIRED_COPY = (
    "让走散的日常，重新回到身边。",
    "也许是一串钥匙，也许是一份珍贵的回忆。",
    "把寻找交给更多人，让善意连接每一次重逢。",
    "在校园，让好意有回音",
    "小物件，大牵挂",
    "每条线索，都有可能。",
    "你的小小善意，有人正在等。",
    "每一份失而复得，都从一条线索开始。",
    "从这里，传递一份善意。",
    "一次清晰的描述，可能就是一次重逢的开始。",
    "每一次寻找，都值得认真回应",
    "每一条可靠线索，都让团圆更近一步。",
    "第一条线索，等你留下",
    "换个线索，再找找看",
    "线索暂时没有送达",
    "服务可能正在休息，请稍后重试。",
    "让重逢，再近一步",
    "你的第一条线索，从这里开始",
    "LOST. FOUND. BACK TO YOU.",
    "A LITTLE LOST,",
    "LITTLE THINGS. BIG MEANING.",
)


def read_source(relative_path):
    return (SOURCE_ROOT / relative_path).read_text(encoding="utf-8-sig")


def template_source(relative_path):
    source = read_source(relative_path)
    return source.split("<template>", 1)[1].rsplit("</template>", 1)[0]


def compact_text(source):
    return re.sub(r"\s+", "", html.unescape(re.sub(r"<[^>]+>", "", source)))


class UiCopyTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.sources = {path.relative_to(SOURCE_ROOT).as_posix(): path.read_text(encoding="utf-8-sig")
                       for path in SOURCE_ROOT.rglob("*") if path.suffix in {".vue", ".js"}}
        if not cls.sources:
            raise AssertionError("No frontend Vue or JavaScript sources found")

    def test_retired_term_is_absent_from_frontend_sources(self):
        matches = [f"{name}:{number}" for name, source in self.sources.items()
                   for number, line in enumerate(source.splitlines(), 1) if "线索" in line]
        self.assertEqual(matches, [], "Retired UI term remains at " + ", ".join(matches))

    def test_retired_marketing_copy_is_absent(self):
        for name, source in self.sources.items():
            normalized = compact_text(source)
            for phrase in RETIRED_COPY:
                with self.subTest(file=name, phrase=phrase):
                    self.assertNotIn(compact_text(phrase), normalized)

    def test_home_places_search_and_filters_before_item_results(self):
        source = template_source("pages/ExplorePage.vue")
        positions = [source.index(marker) for marker in (
            "校园失物招领", 'aria-label="搜索物品、地点或关键词"',
            'class="filter-toolbar"', "<ItemCard",
        )]
        self.assertEqual(positions, sorted(positions))

    def test_home_removes_large_marketing_sections(self):
        source = template_source("pages/ExplorePage.vue")
        for class_name in ("home-hero", "hero-art", "discovery-aside", "aside-publish", "guide-card"):
            with self.subTest(class_name=class_name):
                self.assertNotRegex(source, rf'class="[^\"]*\b{re.escape(class_name)}\b')

    def test_home_uses_explicit_list_states_and_controls(self):
        source = template_source("pages/ExplorePage.vue")
        for text in ("校园失物招领", "全部信息", "刷新列表", "暂无失物或招领信息",
                     "没有找到符合条件的物品", "加载失败", "清除筛选", "重新加载"):
            with self.subTest(text=text):
                self.assertIn(text, source)

    def test_navigation_and_detail_use_current_names(self):
        source = template_source("App.vue")
        for text in ("失物招领", "个人中心", "发布信息", "物品详情"):
            with self.subTest(text=text):
                self.assertIn(text, source)
        for text in ("发现线索", "我的工作台", "线索详情"):
            self.assertNotIn(text, source)


if __name__ == "__main__":
    unittest.main(verbosity=2)
