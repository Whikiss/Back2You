"""Load photographed demo listings through the real Back2You API."""
import argparse
import datetime as dt
import http.cookiejar
import json
import os
import urllib.error
import urllib.parse
import urllib.request
import uuid
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "scripts" / "demo-assets"
PASSWORD = os.environ.get("DEMO_ACCOUNT_PASSWORD", "Back2You-demo-2026")
USERS = {
    "LOST": ("campus_demo_lost", "林夏", "campus_demo_lost@example.invalid"),
    "FOUND": ("campus_demo_found", "陈屿", "campus_demo_found@example.invalid"),
}

# Ordered oldest to newest. The final six listings create a varied first carousel.
POSTS = [
    ("FOUND", "红色双肩包", "红色帆布双肩包，正面有浅色缝线和一个小拉链袋，里面装着几本练习册。已交到体育馆器材室。",
     "随身物品", "体育馆器材室", "backpack-1.jpg", 25),
    ("FOUND", "折叠雨伞", "米色折叠伞，木质伞柄，收拢后约二十厘米，放在二食堂服务台。",
     "随身物品", "二食堂服务台", "umbrella-1.jpg", 22),
    ("LOST", "蓝色棒球帽", "蓝色棉质棒球帽，帽檐有一处轻微折痕，可能落在球场边的长椅上。",
     "服饰", "篮球场西侧", "cap-1.jpg", 20),

    ("LOST", "黑色头戴式耳机", "黑色包耳式耳机，耳罩较厚，平时放在图书馆二楼靠窗座位。",
     "数码", "图书馆二楼", "headphones-1.jpg", 18),
    ("LOST", "银色数码相机", "银色卡片数码相机，镜头环有细小划痕，配一条黑色手腕绳。",
     "数码", "艺术楼一楼", "camera-1.jpg", 16),
    ("LOST", "黑框眼镜", "黑色全框眼镜，镜腿内侧有一点掉漆，装在米色眼镜盒里。",
     "随身物品", "教学楼 B203", "glasses-1.jpg", 14),
    ("LOST", "线圈笔记本", "B5 线圈笔记本，内页记着高数笔记，封面夹着一张课程表。",
     "书籍文具", "图书馆三楼", "notebook-1.jpg", 12),
    ("LOST", "银色自动机械手表", "银色表盘配深蓝色皮表带，表扣附近有细小磨损。",
     "数码", "东操场看台", "watch-1.jpg", 10),
    ("LOST", "黑色智能手机", "黑色直板手机，透明保护壳，锁屏是一张橙蓝色抽象壁纸。",
     "数码", "校车北站", "phone-1.jpg", 8),
    ("LOST", "钢笔", "白色笔杆配黑色握位，银色笔尖，笔帽顶端有一圈细金属边。",
     "书籍文具", "教学楼 A102", "pen-1.jpg", 7),
    ("LOST", "保温杯", "红色杯身，白色杯盖，底部有一圈黑色防滑垫。",
     "随身物品", "一食堂南门", "thermos-1.jpg", 6),

    ("FOUND", "钢笔", "在讲台旁捡到一支钢笔，黄色笔帽和笔杆，配有银色笔夹。",
     "书籍文具", "教学楼 A102 管理室", "pen-2.jpg", 5),
    ("FOUND", "保温杯", "银色不锈钢保温瓶，黑色杯盖，瓶身有一处轻微凹痕。",
     "随身物品", "一食堂服务台", "thermos-2.jpg", 4),

    ("FOUND", "黑色头戴式耳机", "黑色头戴式耳机，头梁为皮革包裹，耳罩外壳有金属网纹。",
     "数码", "图书馆二楼服务台", "headphones-2.jpg", 3),
    ("FOUND", "银色数码相机", "银色小型数码相机，旁边有棕色皮质相机包，已交到展厅前台。",
     "数码", "艺术楼展厅前台", "camera-2.jpg", 3),
    ("FOUND", "黑框眼镜", "黑色粗框眼镜，放在粉色眼镜布上，外面有一个硬质眼镜盒。",
     "随身物品", "教学楼 B203 值班室", "glasses-2.jpg", 2),
    ("FOUND", "线圈笔记本", "一摞线圈笔记本和课程讲义，最上面一本夹着蓝色分隔页。",
     "书籍文具", "图书馆三楼服务台", "notebook-2.jpg", 2),
    ("FOUND", "银色自动机械手表", "银色表盘、银色金属表带，表背有透明窗口，可正常走时。",
     "数码", "东操场器材室", "watch-2.jpg", 1),
    ("FOUND", "黑色智能手机", "黑色智能手机，屏幕上显示时间界面，在图书馆靠窗桌边捡到。",
     "数码", "图书馆一楼服务台", "phone-2.jpg", 1),
]


class ApiClient:
    def __init__(self, base):
        self.base = base.rstrip("/")
        self.opener = urllib.request.build_opener(
            urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar())
        )

    def request(self, path, method="GET", data=None, content_type="application/json", expected=200):
        headers = {}
        if method != "GET":
            token = self.request("/auth/csrf")
            headers[token["headerName"]] = token["token"]
        if data is not None and not isinstance(data, bytes):
            data = json.dumps(data).encode("utf-8")
        if data is not None:
            headers["Content-Type"] = content_type
        request = urllib.request.Request(
            self.base + path, data=data, method=method, headers=headers
        )
        try:
            with self.opener.open(request, timeout=20) as response:
                status, body = response.status, response.read()
        except urllib.error.HTTPError as error:
            status, body = error.code, error.read()
        allowed = {expected} if isinstance(expected, int) else set(expected)
        if status not in allowed:
            raise RuntimeError(f"{method} {path} returned {status}: {body[:300]!r}")
        if not body:
            return None
        try:
            return json.loads(body)
        except (ValueError, UnicodeDecodeError):
            return body


def ensure_account(client, username, display_name, email):
    client.request(
        "/auth/register",
        "POST",
        {"username": username, "password": PASSWORD, "displayName": display_name, "email": email},
        expected={201, 409},
    )
    client.request(
        "/auth/login",
        "POST",
        urllib.parse.urlencode({"username": username, "password": PASSWORD}).encode(),
        "application/x-www-form-urlencoded",
    )


def upload_image(client, item_id, filename):
    image = (ASSETS / filename).read_bytes()
    boundary = "back2you-demo-" + uuid.uuid4().hex
    body = (
        f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="{filename}"\r\n'
        "Content-Type: image/jpeg\r\n\r\n"
    ).encode() + image + f"\r\n--{boundary}--\r\n".encode()
    return client.request(
        f"/items/{item_id}/images",
        "POST",
        body,
        f"multipart/form-data; boundary={boundary}",
        expected=200,
    )


def read_env(path):
    if not path.exists():
        return {}
    values = {}
    for line in path.read_text(encoding="utf-8-sig").splitlines():
        if "=" in line and not line.lstrip().startswith("#"):
            key, value = line.split("=", 1)
            values[key.strip()] = value.strip().strip("\"'")
    return values


def hide_synthetic_records(base_url, env_file):
    path = Path(env_file)
    config = read_env(path if path.is_absolute() else ROOT / path)
    username, password = config.get("ADMIN_USERNAME"), config.get("ADMIN_PASSWORD")
    if not username or not password:
        print("Legacy cleanup skipped: ADMIN_USERNAME/ADMIN_PASSWORD are not configured.")
        return 0
    admin = ApiClient(base_url)
    admin.request(
        "/auth/login",
        "POST",
        urllib.parse.urlencode({"username": username, "password": password}).encode(),
        "application/x-www-form-urlencoded",
    )

    def pages(path):
        rows, before = [], 0
        while True:
            page = admin.request(f"{path}?before={before}")
            if not page:
                return rows
            rows.extend(page)
            if len(page) < 50:
                return rows
            before = page[-1]["id"]

    users = {row["id"]: row["username"] for row in pages("/admin/users")}
    prefixes = (
        "campus_demo_", "lost_", "found_", "other_",
        "ui_owner_", "ui_claimant_", "ws_owner_", "ws_claimant_",
    )
    hidden = 0
    for item in pages("/admin/items"):
        owner = users.get(item["ownerId"], "")
        if item["hidden"] or not owner.startswith(prefixes):
            continue
        admin.request(
            f"/admin/items/{item['id']}/visibility",
            "POST",
            {"hidden": True, "reason": "Replace synthetic integration-test records with photographed demo listings"},
            expected=200,
        )
        hidden += 1
    return hidden


def seed(base_url):
    clients = {}
    for kind, (username, display_name, email) in USERS.items():
        client = ApiClient(base_url)
        ensure_account(client, username, display_name, email)
        clients[kind] = client

    existing = {kind: client.request("/items/mine") for kind, client in clients.items()}
    created = uploaded = skipped = 0
    for index, (kind, title, description, category, location, filename, hours_ago) in enumerate(POSTS):
        client = clients[kind]
        found = next(
            (row for row in existing[kind] if row["type"] == kind and row["title"] == title),
            None,
        )
        if found is None:
            occurred = (
                dt.datetime.now().replace(microsecond=0) - dt.timedelta(hours=hours_ago)
            ).isoformat()
            found = client.request(
                "/items",
                "POST",
                {
                    "type": kind,
                    "title": title,
                    "description": description,
                    "category": category,
                    "location": location,
                    "occurredAt": occurred,
                },
                expected=201,
            )
            existing[kind].insert(0, found)
            created += 1
        images = client.request(f"/items/{found['id']}/images")
        if not images:
            upload_image(client, found["id"], filename)
            uploaded += 1
        else:
            skipped += 1
        print(f"[{index + 1:02d}/{len(POSTS)}] {kind:5} {title} -> item {found['id']}")
    return {"created": created, "uploaded": uploaded, "unchanged": skipped}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default="http://127.0.0.1:8081/api/v1")
    parser.add_argument("--env-file", default=".env", help="File containing ADMIN_USERNAME and ADMIN_PASSWORD.")
    parser.add_argument(
        "--hide-legacy",
        action="store_true",
        help="Hide records owned by known integration-test accounts before seeding.",
    )
    args = parser.parse_args()
    missing = [filename for *_, filename, _ in POSTS if not (ASSETS / filename).is_file()]
    if missing:
        raise SystemExit("Missing demo images: " + ", ".join(missing))
    hidden = hide_synthetic_records(args.base_url, args.env_file) if args.hide_legacy else 0
    result = seed(args.base_url)
    print(json.dumps({"hiddenLegacy": hidden, **result}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
