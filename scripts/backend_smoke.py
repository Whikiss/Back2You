"""Exercise the real backend, MySQL, algorithm and local mail sink without a browser."""
import argparse
import base64
import http.cookiejar
import json
import struct
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
import zlib


class Client:
    def __init__(self, base):
        self.base=base.rstrip("/")
        self.opener=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))

    def request(self,path,method="GET",data=None,content_type="application/json",expected=200):
        headers={}
        if method!="GET":
            token=self.request("/auth/csrf")
            headers[token["headerName"]]=token["token"]
        if data is not None and not isinstance(data,bytes):
            data=json.dumps(data).encode("utf-8")
        if data is not None: headers["Content-Type"]=content_type
        request=urllib.request.Request(self.base+path,data=data,method=method,headers=headers)
        try:
            with self.opener.open(request,timeout=10) as response:
                status=response.status
                body=response.read()
        except urllib.error.HTTPError as error:
            status=error.code
            body=error.read()
        assert status==expected,(method,path,status,body[:300])
        if not body: return None
        try: return json.loads(body)
        except (ValueError,UnicodeDecodeError): return body

    def account(self,name):
        self.request("/auth/register","POST",{"username":name,"password":"smoke-password-123",
            "displayName":"Integration test","email":name+"@example.invalid"},expected=201)
        self.request("/auth/login","POST",urllib.parse.urlencode({"username":name,"password":"smoke-password-123"}).encode(),
                     "application/x-www-form-urlencoded")


def image():
    def chunk(kind,data):
        return struct.pack(">I",len(data))+kind+data+struct.pack(">I",zlib.crc32(kind+data)&0xffffffff)
    return (b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",1,1,8,2,0,0,0))
            +chunk(b"IDAT",zlib.compress(b"\x00\x40\x80\x90"))+chunk(b"IEND",b""))


def run(base,mailpit):
    suffix=uuid.uuid4().hex[:10]
    owner,finder,outsider=Client(base),Client(base),Client(base)
    owner.account("lost_"+suffix)
    finder.account("found_"+suffix)
    outsider.account("other_"+suffix)
    fields={"title":"白色保温杯 "+suffix,"description":"浅蓝色提环，杯底星形贴纸",
            "category":"日常用品","location":"图书馆附近"}
    lost=owner.request("/items","POST",dict(fields,type="LOST"),expected=201)
    found=finder.request("/items","POST",dict(fields,type="FOUND"),expected=201)
    item_id=found["id"]
    boundary="back2you"+suffix
    multipart=(f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"test.png\"\r\n"
        "Content-Type: image/png\r\n\r\n").encode()+image()+f"\r\n--{boundary}--\r\n".encode()
    uploaded=finder.request(f"/items/{item_id}/images","POST",multipart,"multipart/form-data; boundary="+boundary)
    assert uploaded["url"].endswith(str(uploaded["id"]))
    matches=owner.request(f"/items/{lost['id']}/matches")
    assert matches["available"] and any(m["item"]["id"]==item_id for m in matches["matches"])
    page=owner.request("/items/search?"+urllib.parse.urlencode({"q":suffix,"size":1,"page":0}))
    assert page["totalElements"]==2 and len(page["content"])==1
    deadline=time.monotonic()+70
    mail=None
    while time.monotonic()<deadline:
        with urllib.request.urlopen(mailpit+"/api/v1/messages",timeout=5) as response:
            messages=json.load(response).get("messages",[])
        relevant=[message for message in messages if "发现相似" in message.get("Subject","")
                  and any(suffix in address.get("Address","") for address in message.get("To",[]))]
        for summary in relevant:
            with urllib.request.urlopen(mailpit+"/api/v1/message/"+summary["ID"],timeout=5) as response:
                candidate=json.load(response)
            if fields["title"] in candidate.get("Text","") and ("/api/v1/items/"+str(item_id)) in candidate.get("Text",""):
                mail=candidate
                break
        if mail is not None:
            break
        time.sleep(2)
    assert mail is not None,"Match email was not delivered to the local mail sink"
    assert fields["title"] in mail.get("Text","")
    assert 'src="cid:item-photo"' in mail.get("HTML",""),"Email should contain an inline photo"
    assert any(part.get("ContentID")=="item-photo" for part in mail.get("Inline",[]))
    assert "Private ownership proof" not in mail.get("Text","")
    claim=owner.request(f"/items/{item_id}/claims","POST",{"proofText":"Private ownership proof"},expected=201)
    claim_id=claim["id"]
    owner.request(f"/claims/{claim_id}/contacts",expected=403)
    outsider.request(f"/items/{item_id}/claims",expected=403)
    finder.request(f"/claims/{claim_id}/decision","POST",{"approve":True})
    assert owner.request(f"/claims/{claim_id}/contacts")["owner"]["email"].endswith("@example.invalid")
    outsider.request(f"/claims/{claim_id}/contacts",expected=403)
    owner.request(f"/claims/{claim_id}/confirm","POST")
    complete=finder.request(f"/claims/{claim_id}/confirm","POST")
    assert complete["status"]=="COMPLETED"
    assert finder.request(f"/items/{item_id}")["status"]=="RETURNED"
    assert owner.request(f"/claims/{claim_id}/confirm","POST")["status"]=="COMPLETED"
    owner.request(f"/items/{lost['id']}/close","POST",expected=204)

    # Credentials remain in the ignored local .env file and are never printed.
    from pathlib import Path
    if Path(".env").exists():
        config=dict(line.split("=",1) for line in Path(".env").read_text(encoding="utf-8-sig").splitlines()
                    if "=" in line and not line.lstrip().startswith("#"))
        if config.get("ADMIN_USERNAME") and config.get("ADMIN_PASSWORD"):
            admin=Client(base)
            admin.request("/auth/login","POST",urllib.parse.urlencode({
                "username":config["ADMIN_USERNAME"],"password":config["ADMIN_PASSWORD"]}).encode(),
                "application/x-www-form-urlencoded")
            owner.request("/admin/audit",expected=403)
            owner.request(f"/items/{item_id}/reports","POST",{"reason":"Integration test report"},expected=201)
            reports=admin.request("/admin/reports")
            report=next(row for row in reports if row["itemId"]==item_id)
            admin.request(f"/admin/reports/{report['id']}/resolve","POST",{"resolution":"Integration test verified"})
            admin.request(f"/admin/items/{item_id}/visibility","POST",{"hidden":True,"reason":"Integration test hide"})
            owner.request(f"/items/{item_id}",expected=404)
            owner.request(f"/items/{item_id}/images",expected=404)
            admin.request(f"/admin/items/{item_id}/visibility","POST",{"hidden":False,"reason":"Integration test restore"})
            owner.request(f"/items/{item_id}")
            other_id=outsider.request("/auth/me")["id"]
            admin.request(f"/admin/users/{other_id}/status","POST",{"disabled":True,"reason":"Integration test suspend"})
            outsider.request("/auth/me",expected=401)
            assert admin.request("/admin/audit")
            assert "matching" in admin.request("/admin/jobs")

    return {"result":"passed","lostItemId":lost["id"],"foundItemId":item_id,"claimId":claim_id,
            "emailId":mail.get("ID"),"checks":["MySQL","search","matching","photo","private contacts","handover","email","moderation"]}


if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--base-url",default="http://127.0.0.1:8081/api/v1")
    parser.add_argument("--mailpit-url",default="http://127.0.0.1:8025")
    args=parser.parse_args()
    print(json.dumps(run(args.base_url,args.mailpit_url),ensure_ascii=False,indent=2))

