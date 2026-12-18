"""Local database-backed UI integration smoke. Creates test users, completes a handover and closes its lost record."""
import base64
import http.cookiejar
import json
import urllib.request
import uuid
from pathlib import Path

BASE = "http://127.0.0.1:5173/api/v1"
class Session:
    def __init__(self):
        self.client = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
    def call(self, path, body=None, form=False, raw=None, content_type=None):
        headers = {"Accept": "application/json"}
        if body is not None or raw is not None:
            csrf = self.call("/auth/csrf")
            headers[csrf["headerName"]] = csrf["token"]
            headers["Content-Type"] = content_type or ("application/x-www-form-urlencoded" if form else "application/json")
            if raw is None:
                raw = (urllib.parse.urlencode(body) if form else json.dumps(body)).encode()
        request = urllib.request.Request(BASE + path, data=raw, headers=headers)
        with self.client.open(request, timeout=15) as response:
            data = response.read()
            return json.loads(data) if data and response.headers.get_content_type() == "application/json" else data
    def register(self, username):
        self.call("/auth/register", {"username": username, "password": "LocalSmokeOnly2026!", "displayName": "联调测试"})
        self.call("/auth/login", {"username": username, "password": "LocalSmokeOnly2026!"}, form=True)

if __name__ == "__main__":
    suffix = uuid.uuid4().hex[:8]
    owner, claimant = Session(), Session()
    owner.register("ui_owner_" + suffix)
    claimant.register("ui_claimant_" + suffix)
    fields = dict(title="黑色耳机 " + suffix, description="用于本地联调，黑色耳罩", category="未分类", location="图书馆二楼", occurredAt="2026-12-17T12:00:00")
    found = owner.call("/items", dict(fields, type="FOUND"))
    lost = claimant.call("/items", dict(fields, type="LOST"))
    assert found["occurredAt"] == fields["occurredAt"]
    assert claimant.call(f"/items/{lost['id']}")["occurredAt"] == fields["occurredAt"]
    png = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aM1kAAAAASUVORK5CYII=")
    boundary = "Smoke" + suffix
    multipart = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"smoke.png\"\r\nContent-Type: image/png\r\n\r\n").encode() + png + (f"\r\n--{boundary}--\r\n").encode()
    image = owner.call(f"/items/{found['id']}/images", raw=multipart, content_type="multipart/form-data; boundary=" + boundary)
    assert owner.call(f"/items/{found['id']}/images")[0]["id"] == image["id"]
    assert owner.call(image["url"].removeprefix("/api/v1")).startswith(b"\x89PNG")
    matches = claimant.call(f"/items/{lost['id']}/matches")
    assert matches["available"] and any(row["item"]["id"] == found["id"] for row in matches["matches"])
    claim = claimant.call(f"/items/{found['id']}/claims", {"proofText": "仅供本地联调的核验细节"})
    owner.call(f"/claims/{claim['id']}/decision", {"approve": True})
    owner.call(f"/claims/{claim['id']}/confirm", {})
    completed = claimant.call(f"/claims/{claim['id']}/confirm", {})
    assert completed["status"] == "COMPLETED"
    assert owner.call(f"/items/{found['id']}")["status"] == "RETURNED"
    claimant.call(f"/items/{lost['id']}/close", {})
    result = {"passed": True, "checks": ["register", "session", "publish", "local-time-roundtrip", "image-upload", "image-read", "server-matching", "claim", "approval", "both-handover-confirmations", "close"], "foundId": found["id"], "lostId": lost["id"], "claimId": claim["id"], "testRecordsClosed": True}
    Path("test-results/frontend-smoke.json").write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(result, ensure_ascii=False))
