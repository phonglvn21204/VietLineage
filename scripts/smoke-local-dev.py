"""Check the local demo API and real MinIO I/O; never print credentials or signed URLs."""

import base64
import json
from pathlib import Path
import sys
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, urlopen


def main():
    env_file = Path(__file__).resolve().parents[1] / ".env.docker"
    settings = dict(
        line.split("=", 1)
        for line in env_file.read_text(encoding="utf-8-sig").splitlines()
        if line and not line.startswith("#") and "=" in line
    )
    api_base = "http://127.0.0.1:" + settings["LOCAL_API_PORT"]
    s3_base = "http://localhost:" + settings["LOCAL_MINIO_API_PORT"]
    passed = 0

    def check(label, condition):
        nonlocal passed
        if not condition:
            raise AssertionError(label)
        passed += 1
        print("PASS:", label)

    def http(url, method="GET", body=None, headers=None, expected=(200,)):
        request = Request(url, data=body, headers=headers or {}, method=method)
        try:
            with urlopen(request, timeout=20) as response:
                status, content = response.status, response.read()
        except HTTPError as error:
            status, content = error.code, error.read()
        if status not in expected:
            raise RuntimeError(f"{method} {urlsplit(url).path} returned HTTP {status}")
        return content

    def api(path, token=None, data=None, expected=(200,)):
        headers = {"Authorization": "Bearer " + token} if token else {}
        body = None
        if data is not None:
            headers["Content-Type"] = "application/json"
            body = json.dumps(data).encode("utf-8")
        content = http(api_base + path, "POST" if data is not None else "GET", body, headers, expected)
        return json.loads(content) if content else {}

    check("backend health", api("/actuator/health")["status"] == "UP")
    tokens = {}
    for account in ("owner", "reader", "outsider"):
        login = api("/api/v1/auth/login", data={
            "email": account + "@vietlineage.test",
            "password": settings["LOCAL_DEMO_PASSWORD"],
        })["data"]
        tokens[account] = login["accessToken"]
        check(account + " login", bool(tokens[account]))
    owner, reader, outsider = (tokens[name] for name in ("owner", "reader", "outsider"))

    def search(query, token=owner):
        return api("/api/v1/family-trees/900001/members/search?" + urlencode({"q": query}), token)["data"]

    check("search without accents", any(p["id"] == 901019 for p in search("tran minh an")["content"]))
    check("nickname search", any(p["id"] == 901019 for p in search("be an")["content"]))
    check("reader cannot search restricted profile", not search("Người chưa rõ tên", reader)["content"])
    api("/api/v1/family-members/901024", reader, expected=(404,))
    check("restricted profile detail denied", True)
    api("/api/v1/family-trees/900001/members/search?q=An", outsider, expected=(404,))
    check("outsider tree access denied", True)

    def kinship(tree, first, second, mode="BLOOD", **options):
        query = urlencode({"fromMemberId": first, "toMemberId": second, "mode": mode, **options})
        return api(f"/api/v1/family-trees/{tree}/kinship?{query}", owner)["data"]

    for region, title in ((1, "bác"), (2, "dì"), (3, "dì")):
        base = 900000 + region * 1000
        relation = kinship(900000 + region, base + 19, base + 14)
        check(f"region {region}: older maternal sister", any(
            r["fromCallsTo"].startswith(title + " (") for r in relation["relations"]
        ))
    north = kinship(900001, 901019, 901018, "FAMILY")
    south = kinship(900003, 903019, 903018, "FAMILY")
    check("northern spouse of mother's older sister", any(r["fromCallsTo"].startswith("bác (") for r in north["relations"]))
    check("southern spouse title and CON address", any(
        r["fromCallsTo"].startswith("dượng (") and r["toCallsFrom"] == "con"
        and r["toFromDescription"] == "cháu qua phối ngẫu" for r in south["relations"]
    ))
    reverse = kinship(900003, 903018, 903019, "FAMILY")
    check("reverse kinship labels", any(
        r["fromCallsTo"] == "con" and r["toCallsFrom"].startswith("dượng (")
        for r in reverse["relations"]
    ))
    selected = kinship(900001, 901019, 901014,
                       kinshipVocabulary="SOUTHERN", kinshipJuniorAddress="CON")
    check("same tree: regional query selection", selected["kinshipVocabulary"] == "SOUTHERN"
          and selected["kinshipJuniorAddress"] == "CON"
          and selected["ruleSetVersion"] == "vn-parent_order-southern-con-v2"
          and any(r["fromCallsTo"].startswith("dì (") and r["toCallsFrom"] == "con"
                  for r in selected["relations"]))
    selected_spouse = kinship(900001, 901019, 901018, "FAMILY",
                              kinshipVocabulary="SOUTHERN", kinshipJuniorAddress="CON")
    check("same tree: affinity query selection", any(
        r["type"] == "AFFINITY" and r["basis"] == "FAMILY_PATH" and r["fromCallsTo"].startswith("dượng (")
        and r["toCallsFrom"] == "con" for r in selected_spouse["relations"]
    ))
    restored = kinship(900001, 901019, 901018, "FAMILY")
    check("query selection does not mutate stored settings", restored == north)
    half = kinship(900001, 901019, 901026)
    check("half siblings", any(r["type"] == "HALF_SIBLINGS" for r in half["relations"]))
    for member, label in ((901023, "unknown birth/order"), (901028, "twins without order source")):
        relation = kinship(900001, 901019, member)
        check(label, any("SIBLING_ORDER_UNAVAILABLE" in r["missingFacts"] for r in relation["relations"]))
    adopted = kinship(900001, 901019, 901022, "FAMILY")
    check("adoption qualified in FAMILY", any("ADOPTIVE" in (r["basis"] or "") for r in adopted["relations"]))
    blood = kinship(900001, 901019, 901022)
    check("adoption does not create blood route", not blood["relations"])

    png = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jV4kAAAAASUVORK5CYII=")
    public_upload = api("/api/v1/storage/presigned-upload-url", owner, {
        "targetType": "USER_AVATAR", "fileName": "demo.png", "contentType": "image/png", "fileSize": len(png),
    })["data"]
    check("browser S3 endpoint", public_upload["uploadUrl"].startswith(s3_base + "/vietlineage-media/"))
    http(public_upload["uploadUrl"], "PUT", png, public_upload["requiredHeaders"], (200, 204))
    check("real public S3 upload/download", http(public_upload["publicUrl"]) == png)

    # Create a separate evidence on each run so a previously verified file is never replaced.
    source = api("/api/v1/family-trees/900001/evidence", owner, {
        "memberId": 901019, "title": "Local S3 smoke fixture", "sourceType": "DEMO",
        "description": "Synthetic image for local MinIO checks.", "visibility": "MEMBERS_ONLY",
    }, (201,))["data"]
    evidence_path = f"/api/v1/family-trees/900001/evidence/{source['id']}"
    private_upload = api(evidence_path + "/upload-url", owner, {
        "expectedVersion": source["version"], "contentType": "image/png", "fileSize": len(png),
    })["data"]
    check("private browser S3 endpoint", private_upload["url"].startswith(s3_base + "/vietlineage-evidence/"))
    http(private_upload["url"], "PUT", png, private_upload["requiredHeaders"], (200, 204))
    check("real private PUT", True)
    pending = urlsplit(private_upload["url"])
    http(s3_base + pending.path, expected=(403,))
    check("private anonymous GET denied", True)
    verified = api(evidence_path + "/verify-file", owner, {
        "expectedVersion": private_upload["evidenceVersion"],
    })["data"]
    check("real HEAD and conditional sealed COPY", verified["fileState"] == "VERIFIED")
    signed_download = api(evidence_path + "/download-url", reader)["data"]
    check("real authorized private download", http(signed_download["url"]) == png)
    sealed = urlsplit(signed_download["url"])
    check("sealed object has final evidence prefix", "/evidence/" in sealed.path and "/evidence-pending/" not in sealed.path)
    http(s3_base + sealed.path, expected=(403,))
    check("sealed anonymous GET denied", True)
    api(evidence_path + "/download-url", outsider, expected=(404,))
    check("outsider cannot request signed download", True)
    print(f"Local smoke: {passed}/{passed} PASS")


if __name__ == "__main__":
    try:
        main()
    except (AssertionError, RuntimeError, URLError, KeyError, OSError) as error:
        print("FAIL:", str(error), file=sys.stderr)
        sys.exit(1)
