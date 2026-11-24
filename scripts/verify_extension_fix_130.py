"""1.30.101 线上验收：拓展课成员账号/年级、题单范围、显示名回填、产品更新可见。

只做两件写操作：把 python2026 成员昵称中的序号前缀清洗后写入拓展班内显示名（不改 sys_user.nick_name）；
其余全部只读。前置：1.30.101 已发布且 display_name 列已创建。
"""
from __future__ import annotations

import json
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SECRETS = ROOT / "contexts/secrets.local.md"
BASE = "http://10.52.1.130/prod-api"
CLASS_NAME = "python2026"


class Api:
    def __init__(self):
        self.opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
        self.token = None

    def call(self, method, path, data=None, token=None, timeout=90):
        body = json.dumps(data).encode("utf-8") if data is not None else None
        request = urllib.request.Request(BASE + path, body, method=method)
        request.add_header("Content-Type", "application/json;charset=utf-8")
        if token or self.token:
            request.add_header("Authorization", "Bearer " + (token or self.token))
        try:
            response = self.opener.open(request, timeout=timeout)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            raw = response.read(8 * 1024 * 1024)
        try:
            return response.code, json.loads(raw.decode("utf-8"))
        except (ValueError, UnicodeError):
            return response.code, {"raw": raw[:200].decode("utf-8", "replace")}

    def ok(self, payload, label):
        if isinstance(payload, tuple):
            payload = payload[1]
        if payload.get("code") != 200:
            raise SystemExit("%s 失败：%s" % (label, str(payload)[:300]))
        return payload.get("data")


def credentials() -> tuple[tuple[str, str], tuple[str, str]]:
    text = SECRETS.read_text(encoding="utf-8")
    teacher = re.search(r"郑东旭教师账号：`([^`]+)`\s*/\s*`([^`]+)`", text)
    admin = re.search(r"## 平台管理员验收账号.*?用户名：`([^`]+)`\s*\n- 密码：`([^`]+)`", text, re.S)
    if not teacher or not admin:
        raise SystemExit("未能在 secrets.local.md 定位教师/管理员凭据")
    return (teacher.group(1), teacher.group(2)), (admin.group(1), admin.group(2))


def login(api, user, password):
    status, body = api.call("POST", "/login", {"username": user, "password": password})
    token = body.get("token") or (body.get("data") or {}).get("token")
    if status != 200 or body.get("code") != 200 or not token:
        raise SystemExit("登录失败：" + str(body.get("msg"))[:80])
    return token


def clean_name(name):
    return re.sub(r"^[\d\s]+", "", name or "").strip()


def main() -> int:
    (teacher_user, teacher_pw), (admin_user, admin_pw) = credentials()
    api = Api()
    teacher = login(api, teacher_user, teacher_pw)
    admin = login(api, admin_user, admin_pw)
    report = {"teacherUser": teacher_user}

    classes = api.ok(api.call("GET", "/business/extension/teacher/classes", token=teacher), "拓展班列表")
    group = next((c for c in classes if c.get("class_name") == CLASS_NAME), None)
    if not group:
        raise SystemExit("未找到 " + CLASS_NAME)
    class_id = group["extension_class_id"]
    report["classId"] = class_id

    members = api.ok(api.call("GET", f"/business/extension/teacher/classes/{class_id}/members", token=teacher), "成员列表")
    report["memberCount"] = len(members)
    report["memberSample"] = [
        {"name": m["student_name"], "userName": m.get("user_name"), "classLabel": m.get("class_label"),
         "grade": m.get("grade_name"), "original": m.get("original_name"), "displayName": m.get("display_name")}
        for m in members[:5]]
    missing_account = [m.get("student_name") for m in members if not m.get("user_name")]
    bad_label = [m.get("student_name") for m in members if not m.get("class_label")]
    if missing_account or bad_label:
        raise SystemExit("成员缺少账号或年级班级：" + str((missing_account, bad_label)))

    dashboard = api.ok(api.call("GET", f"/business/extension/teacher/classes/{class_id}/dashboard", token=teacher), "签到看板")
    report["dashboard"] = {"total": dashboard.get("total"),
                           "rosterSample": [{k: r.get(k) for k in ("student_name", "user_name", "class_label")}
                                            for r in dashboard.get("roster", [])[:3]]}
    if not all(r.get("user_name") and r.get("class_label") for r in dashboard.get("roster", [])):
        raise SystemExit("签到名单缺少账号或班级")

    # 双角色教师应看到拓展班作为题单目标班级；题单列表应返回 extension 范围题单。
    targets = api.ok(api.call("GET", "/business/python-practice/teacher/classes", token=teacher), "题单目标班级")
    target = [c for c in targets if str(c.get("extension_class_id")) == str(class_id)]
    plans = api.ok(api.call("GET", f"/business/python-practice/teacher/plans?extensionClassId={class_id}", token=teacher), "拓展题单")
    report["python"] = {"extensionInTargets": bool(target),
                        "targetLabel": target[0].get("class_label") if target else None,
                        "plans": [{"id": p.get("plan_id"), "name": p.get("plan_name"), "scope": p.get("plan_scope"),
                                   "published": p.get("published_version_id") is not None} for p in plans]}
    if not target:
        raise SystemExit("题单目标班级仍缺少拓展班")
    if not plans:
        raise SystemExit("拓展题单列表为空")

    # 显示名回填：只改拓展班内显示名，昵称带“21刘洋”这类前缀的清洗为“刘洋”。
    cleaned = []
    for m in members:
        original = m.get("original_name") or ""
        value = clean_name(original)
        if value and value != original and m.get("display_name") != value:
            cleaned.append({"studentId": m["student_id"], "from": original, "to": value})
            api.ok(api.call("PUT", f"/business/extension/teacher/classes/{class_id}/members/{m['student_id']}/name",
                            {"displayName": value}, token=teacher), "设置显示名 " + original)
    refreshed = api.ok(api.call("GET", f"/business/extension/teacher/classes/{class_id}/members", token=teacher), "回填后成员")
    report["displayName"] = {
        "updated": len(cleaned), "changes": cleaned[:8],
        "names": [m.get("student_name") for m in refreshed],
        "stillPrefixed": [m.get("student_name") for m in refreshed if clean_name(m.get("student_name")) != m.get("student_name")],
    }

    # 该接口把 rows 放在响应顶层（data 为空），且字段为 camelCase。
    status, body = api.call("GET", "/business/platform-update/list", token=teacher)
    if status != 200 or body.get("code") != 200:
        raise SystemExit("产品更新列表读取失败")
    item = next((u for u in (body.get("rows") or []) if u.get("versionNo") == "1.30.101"), None)
    report["productUpdate"] = None if not item else {
        "id": item.get("updateId"), "version": item.get("versionNo"),
        "title": item.get("title"), "status": item.get("status")}
    if not item:
        raise SystemExit("真实教师看不到 1.30.101 产品更新")
    report["adminLogin"] = bool(admin)

    out = ROOT / "output/release-20261117-extension-fix-130"
    out.mkdir(parents=True, exist_ok=True)
    (out / "online-verification.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
