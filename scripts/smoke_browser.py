"""Browser regression against a disposable API stub. Never writes to the Java API."""

import json
import re
from datetime import datetime, timezone
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

from playwright.sync_api import expect, sync_playwright

BASE = "http://localhost:5173"
OUTPUT = Path(__file__).resolve().parents[1] / "test-results"
PASSWORD = "safe-password-123"


class ApiStub:
    def __init__(self):
        self.username = None
        self.users = {}
        self.items = []
        self.claims = []
        self.calls = []
        self.unhandled = []
        self.fail_next_list = False
        self.expire_next_publish = False
        self.token = "browser-test-csrf-token"

    def fixture(self, title, category, location, kind="FOUND"):
        item = dict(id=len(self.items) + 1, title=title, category=category, location=location,
                    type=kind, status="OPEN", description="仅用于浏览器回归的测试物品，公开描述不含私密核验特征。",
                    occurredAt=None, createdAt=datetime.now(timezone.utc).isoformat(), owner="fixture_owner")
        self.items.append(item)
        return item

    def __call__(self, route):
        request = route.request
        path = urlsplit(request.url).path.removeprefix("/api/v1")
        method = request.method
        self.calls.append((method, path))

        def respond(data=None, status=200, headers=None):
            route.fulfill(status=status, headers={"content-type": "application/json", **(headers or {})},
                          body="" if status == 204 else json.dumps(data, ensure_ascii=False))

        if method == "POST" and request.headers.get("x-xsrf-token") != self.token:
            self.unhandled.append(f"Missing CSRF header for {path}")
            return respond({"error": "invalid_csrf"}, 403)
        if path == "/auth/csrf":
            return respond({"headerName": "X-XSRF-TOKEN", "token": self.token},
                           headers={"set-cookie": f"XSRF-TOKEN={self.token}; Path=/"})
        if path == "/health":
            return respond({"service": "business-api", "status": "ok"})
        if path == "/auth/register" and method == "POST":
            data = request.post_data_json
            if data["username"] in self.users:
                return respond({"error": "conflict"}, 409)
            self.users[data["username"]] = {**data, "id": len(self.users) + 1, "role": "USER"}
            return respond({"id": self.users[data["username"]]["id"], "role": "USER"}, 201)
        if path == "/auth/login" and method == "POST":
            data = parse_qs(request.post_data or "")
            user = self.users.get(data.get("username", [""])[0])
            if user and user["password"] == data.get("password", [""])[0]:
                self.username = user["username"]
                return respond({"status": "authenticated"})
            return respond({"error": "invalid_credentials"}, 401)
        if path == "/auth/logout":
            self.username = None
            return respond(status=204)
        if path == "/auth/me":
            if not self.username:
                return respond({"error": "authentication_required"}, 401)
            user = self.users[self.username]
            return respond({key: user[key] for key in ["id", "username", "displayName", "role"]})
        if path == "/items" and method == "GET":
            if self.fail_next_list:
                self.fail_next_list = False
                return respond({"error": "test_unavailable"}, 500)
            return respond([item for item in self.items if item["status"] == "OPEN"])
        if path == "/items" and method == "POST" and self.expire_next_publish:
            self.expire_next_publish = False
            self.username = None
            return respond({"error": "authentication_required"}, 401)
        private = path in ["/items/mine", "/claims/mine"] or method == "POST" or path.endswith("/claims")
        if private and not self.username:
            return respond({"error": "authentication_required"}, 401)
        if path == "/items/mine":
            return respond([item for item in self.items if item["owner"] == self.username])
        if path == "/claims/mine":
            return respond([claim for claim in self.claims if claim["claimant"] == self.username])
        if path == "/items" and method == "POST":
            data = request.post_data_json
            item = {**data, "id": len(self.items) + 1, "status": "OPEN", "owner": self.username,
                    "createdAt": datetime.now(timezone.utc).isoformat()}
            self.items.append(item)
            return respond(item, 201, {"location": f"/api/v1/items/{item['id']}"})
        parts = path.strip("/").split("/")
        if len(parts) >= 2 and parts[0] == "items" and parts[1].isdigit():
            item = next((item for item in self.items if item["id"] == int(parts[1])), None)
            if not item:
                return respond({"error": "not_found"}, 404)
            if len(parts) == 2 and method == "GET":
                return respond(item)
            if parts[-1] == "claims":
                if method == "GET":
                    if item["owner"] != self.username:
                        return respond({"error": "forbidden"}, 403)
                    return respond([claim for claim in self.claims if claim["itemId"] == item["id"]])
                if item["status"] != "OPEN" or item["type"] != "FOUND" or item["owner"] == self.username:
                    return respond({"error": "conflict"}, 409)
                claim = dict(id=len(self.claims) + 1, itemId=item["id"], status="PENDING",
                             proofText=request.post_data_json["proofText"], ownerConfirmed=False,
                             claimantConfirmed=False, claimant=self.username,
                             createdAt=datetime.now(timezone.utc).isoformat())
                self.claims.append(claim)
                return respond(claim, 201)
            if parts[-1] == "close":
                assert item["owner"] == self.username
                item["status"] = "CLOSED"
                return respond(status=204)
        if len(parts) == 3 and parts[0] == "claims" and parts[1].isdigit():
            claim = next(claim for claim in self.claims if claim["id"] == int(parts[1]))
            item = next(item for item in self.items if item["id"] == claim["itemId"])
            if parts[-1] == "decision":
                assert item["owner"] == self.username
                claim["status"] = "APPROVED" if request.post_data_json["approve"] else "REJECTED"
                if request.post_data_json["approve"]:
                    item["status"] = "IN_PROGRESS"
                return respond(claim)
            if parts[-1] == "confirm":
                assert self.username in [item["owner"], claim["claimant"]]
                claim["ownerConfirmed" if self.username == item["owner"] else "claimantConfirmed"] = True
                if claim["ownerConfirmed"] and claim["claimantConfirmed"]:
                    claim["status"] = "COMPLETED"
                    item["status"] = "RETURNED"
                return respond(claim)
        self.unhandled.append(f"{method} {path}")
        respond({"error": "unhandled_test_route"}, 404)


def check_overflow(page, label):
    assert page.evaluate("document.documentElement.scrollWidth <= innerWidth"), f"Horizontal overflow at {label}"


def screenshot(page, name):
    page.screenshot(path=str(OUTPUT / f"{name}.png"), full_page=True)


def auth(page, username, register=False):
    page.locator(".site-header").get_by_role("button", name="登录 / 注册").click()
    complete_auth(page, username, register)


def complete_auth(page, username, register=False):
    dialog = page.get_by_role("dialog")
    if register:
        dialog.get_by_role("button", name="注册", exact=True).click()
        dialog.get_by_label("显示名称", exact=True).fill("回归测试用户")
        dialog.get_by_label("邮箱（可选）", exact=True).fill(f"{username}@example.edu")
    dialog.get_by_label("用户名", exact=True).fill(username)
    dialog.get_by_label("密码", exact=True).fill(PASSWORD)
    dialog.locator(".auth-form button[type=submit]").click()
    expect(dialog).to_have_count(0)
    expect(page.locator(".account-label")).to_contain_text(username)


def logout(page):
    page.get_by_role("button", name="退出登录", exact=True).click()
    expect(page.locator(".site-header").get_by_role("button", name="登录 / 注册")).to_be_visible()


def draft(page, title="蓝色钥匙扣"):
    page.get_by_role("radio", name="我拾获了物品", exact=False).check()
    page.get_by_label("信息标题", exact=False).fill(title)
    page.get_by_label("物品类别", exact=False).select_option("钥匙")
    page.get_by_label("拾获地点", exact=False).fill("图书馆附近")
    page.get_by_label("公开描述", exact=False).fill("在阅览区附近拾获，蓝色织带附一把钥匙。")


def main():
    OUTPUT.mkdir(exist_ok=True)
    stub = ApiStub()
    results = []
    errors, console_errors, expected_api_logs = [], [], []
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(headless=True)
        context = browser.new_context(viewport={"width": 1440, "height": 1000})
        context.route("**/api/v1/**", stub)
        page = context.new_page()
        page.on("pageerror", lambda error: errors.append(str(error)))
        # Expected anonymous-session and injected API failures produce Chromium resource logs.
        def record_console(message):
            if message.type != "error":
                return
            if re.fullmatch(r"Failed to load resource: the server responded with a status of (401|500) \(.*\)", message.text):
                expected_api_logs.append(message.text)
            else:
                console_errors.append(message.text)
        page.on("console", record_console)
        try:
            page.goto(BASE)
            expect(page.get_by_role("heading", name="暂无失物或招领信息")).to_be_visible()
            results.append("Anonymous empty state")
            for data in [("银色无线耳机", "数码产品", "教学楼一层"), ("米白色帆布包", "包袋", "操场", "LOST"),
                         ("校园卡保护套", "证件卡片", "校园食堂"), ("绿色笔记本", "书本文具", "图书馆", "LOST")]:
                stub.fixture(*data)
            page.get_by_role("button", name="刷新列表", exact=True).click()
            expect(page.get_by_role("button", name="查看银色无线耳机的详情")).to_be_visible()
            screenshot(page, "desktop-explore")
            search = page.get_by_role("searchbox", name="搜索物品、地点或关键词")
            search.fill("不存在的物品xyz")
            expect(page.get_by_role("heading", name="没有找到符合条件的物品")).to_be_visible()
            page.get_by_role("button", name="清除筛选", exact=True).click()
            expect(search).to_have_value("")
            page.get_by_role("button", name="寻物启事", exact=True).click()
            expect(page.locator(".item-grid .item-card")).to_have_count(2)
            page.get_by_role("button", name="全部信息", exact=True).click()
            page.get_by_label("筛选物品类别").select_option("数码产品")
            expect(page.locator(".item-grid .item-card")).to_have_count(1)
            page.get_by_label("筛选物品类别").select_option("")
            results.append("Search, type/category filters and no-result recovery")
            trigger = page.get_by_role("button", name="查看银色无线耳机的详情")
            trigger.click()
            expect(page.get_by_role("dialog")).to_be_visible()
            assert page.evaluate("document.querySelector('dialog').contains(document.activeElement)")
            for _ in range(8):
                page.keyboard.press("Tab")
                # Native modal dialogs can yield document focus to browser chrome.
                # Body is allowed during that boundary, underlying page controls are not.
                assert page.evaluate("document.activeElement === document.body || document.querySelector('dialog').contains(document.activeElement)"), "Focus reached an underlying page control"
            page.keyboard.press("Escape")
            expect(page.get_by_role("dialog")).to_have_count(0)
            expect(trigger).to_be_focused()
            results.append("Detail API, native-dialog focus containment, Escape and focus return")
            page.locator(".site-header").get_by_role("link", name="发布信息", exact=True).click()
            draft(page)
            page.get_by_role("button", name="登录并发布", exact=True).click()
            complete_auth(page, "test_owner", register=True)
            expect(page.get_by_label("信息标题", exact=False)).to_have_value("蓝色钥匙扣")
            screenshot(page, "desktop-publish")
            page.get_by_role("button", name="确认发布", exact=True).click()
            expect(page.get_by_role("heading", name="蓝色钥匙扣", exact=True)).to_be_visible()
            assert stub.items[-1]["type"] == "FOUND"
            logout(page)
            page.get_by_role("link", name="失物招领", exact=True).click()
            auth(page, "test_claimant", register=True)
            page.get_by_role("button", name="查看蓝色钥匙扣的详情").click()
            page.get_by_role("button", name="这是我的，申请认领", exact=True).click()
            page.get_by_label("描述只有物主能核实的细节").fill("把手内侧有一处小小的缝线标记")
            page.get_by_role("button", name="提交认领申请", exact=True).click()
            expect(page.get_by_role("tab", name="我的认领")).to_have_attribute("aria-selected", "true")
            expect(page.get_by_text("申请已提交，等待发布者审核。", exact=False)).to_be_visible()
            logout(page)
            auth(page, "test_owner")
            page.get_by_role("tab", name="我的发布").click()
            page.get_by_role("button", name="查看认领申请", exact=True).click()
            expect(page.get_by_text("把手内侧有一处小小的缝线标记", exact=True)).to_be_visible()
            page.get_by_role("button", name="同意认领", exact=True).click()
            page.get_by_role("button", name="确认已交接", exact=True).click()
            expect(page.get_by_text("你已确认交接，等待对方确认。", exact=True)).to_be_visible()
            screenshot(page, "desktop-owner-review")
            page.keyboard.press("Escape")
            logout(page)
            page.set_viewport_size({"width": 390, "height": 844})
            auth(page, "test_claimant")
            page.get_by_role("tab", name="我的认领").click()
            page.get_by_role("button", name="我已收到物品", exact=True).click()
            page.get_by_role("button", name="确认已收到", exact=True).click()
            expect(page.get_by_text("物品已完成交接", exact=True)).to_be_visible()
            assert stub.claims[0]["status"] == "COMPLETED" and stub.items[-1]["status"] == "RETURNED"
            screenshot(page, "mobile-workspace")
            check_overflow(page, "390 workspace")
            results.append("Registration, preserved anonymous draft, FOUND publish, private claim, owner approval and both handovers")
            page.set_viewport_size({"width": 1440, "height": 1000})
            page.locator(".site-header").get_by_role("link", name="发布信息", exact=True).click()
            draft(page, "断会话保留草稿")
            stub.expire_next_publish = True
            before = len(stub.items)
            page.get_by_role("button", name="确认发布", exact=True).click()
            expect(page.get_by_role("dialog")).to_be_visible()
            expect(page.locator(".account-label")).to_have_count(0)
            expect(page.get_by_label("信息标题", exact=False)).to_have_value("断会话保留草稿")
            complete_auth(page, "test_claimant")
            page.get_by_role("button", name="确认发布", exact=True).click()
            expect(page.get_by_role("heading", name="断会话保留草稿", exact=True)).to_be_visible()
            assert len(stub.items) == before + 1
            results.append("401 publish clears private session, requests login, retains draft and recovers without duplicate write")
            logout(page)
            stub.fail_next_list = True
            page.goto(BASE)
            expect(page.get_by_role("heading", name="加载失败")).to_be_visible()
            screenshot(page, "desktop-api-error")
            page.get_by_role("button", name="重新加载", exact=True).click()
            expect(page.get_by_role("button", name="查看银色无线耳机的详情")).to_be_visible()
            results.append("Injected initial list HTTP 500 and explicit retry")
            for width, height, name in [(1440, 1000, "desktop"), (390, 844, "mobile"), (320, 740, "narrow")]:
                page.set_viewport_size({"width": width, "height": height})
                for path, suffix in [("/", "explore"), ("/publish", "publish"), ("/workspace", "workspace")]:
                    page.goto(BASE + path)
                    expect(page.locator("h1")).to_be_visible()
                    check_overflow(page, f"{width} {path}")
                    screenshot(page, f"{name}-{suffix}")
                page.locator(".site-header").get_by_role("button", name="登录 / 注册").click()
                check_overflow(page, f"{width} auth")
                screenshot(page, f"{name}-auth")
                page.keyboard.press("Escape")
            results.append("1440/390/320 explore, publish, anonymous workspace and auth dialog horizontal overflow checks")
            assert not errors, errors
            assert not console_errors, console_errors
            assert not stub.unhandled, stub.unhandled
            results.append("No page errors, unexpected console errors or unhandled API routes, all POSTs carry fresh CSRF token")
            (OUTPUT / "frontend-regression.json").write_text(json.dumps({"passed": results, "apiCalls": len(stub.calls), "pageErrors": errors, "consoleErrors": console_errors, "expectedApiLogs": expected_api_logs}, ensure_ascii=False, indent=2), encoding="utf-8")
            print("Browser regression passed\n" + "\n".join(f"- {result}" for result in results))
        except Exception as failure:
            (OUTPUT / "frontend-regression.json").write_text(json.dumps({
                "status": "failed", "passedSoFar": results, "failure": str(failure),
                "apiCalls": len(stub.calls), "pageErrors": errors,
                "consoleErrors": console_errors, "expectedApiLogs": expected_api_logs,
                "unhandledApiRoutes": stub.unhandled,
            }, ensure_ascii=False, indent=2), encoding="utf-8")
            screenshot(page, "frontend-failure")
            (OUTPUT / "frontend-failure.html").write_text(page.content(), encoding="utf-8")
            raise
        finally:
            context.close()
            browser.close()


if __name__ == "__main__":
    main()
