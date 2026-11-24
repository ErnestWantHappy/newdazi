"""本机真实接口冒烟：拓展班候选筛选 + Excel 成员导入。

只连本机 8080 与 xueyeceping_server_20260729，跑完删除自建测试拓展班，不碰 130。
用法：python scripts/prepare_extension_import_smoke.py [--run]
"""
from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
import urllib.error
import urllib.request
import uuid
from pathlib import Path

from openpyxl import Workbook

ROOT = Path(__file__).resolve().parents[1]
SECRETS = ROOT / "contexts/secrets.local.md"
BASE = "http://localhost:8080"
OUT = ROOT / "output" / "extension-import-smoke-20261117"
DB = "xueyeceping_server_20260729"


def teacher_credentials() -> tuple[str, str]:
    match = re.search(r"郑东旭教师账号：`([^`]+)`\s*/\s*`([^`]+)`", SECRETS.read_text(encoding="utf-8"))
    if not match:
        raise SystemExit("未找到教师凭据")
    return match.group(1), match.group(2)


def call(opener, method, path, data=None, token=None, content_type="application/json;charset=utf-8", raw=None):
    body = raw if raw is not None else (json.dumps(data).encode("utf-8") if data is not None else None)
    request = urllib.request.Request(BASE + path, body, method=method)
    if body is not None:
        request.add_header("Content-Type", content_type)
    if token:
        request.add_header("Authorization", "Bearer " + token)
    try:
        response = opener.open(request, timeout=120)
    except urllib.error.HTTPError as error:
        response = error
    with response:
        text = response.read().decode("utf-8", "replace")
    try:
        return response.code, json.loads(text)
    except ValueError:
        return response.code, {"raw": text[:200]}


def multipart(path: Path) -> tuple[bytes, str]:
    boundary = "----smoke" + uuid.uuid4().hex
    chunks = []
    for name, value in (("file", path.name),):
        chunks.append(("--" + boundary + "\r\n").encode())
        chunks.append((f'Content-Disposition: form-data; name="{name}"; filename="{value}"\r\n').encode())
        chunks.append(b"Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet\r\n\r\n")
        chunks.append(path.read_bytes())
        chunks.append(b"\r\n")
    chunks.append(("--" + boundary + "--\r\n").encode())
    return b"".join(chunks), "multipart/form-data; boundary=" + boundary


def build_workbook(path: Path, rows: list[tuple[str, str, str]]) -> None:
    book = Workbook()
    sheet = book.active
    sheet.title = "成员"
    sheet.append(["姓名", "入学年份", "班级"])
    for row in rows:
        sheet.append(list(row))
    path.parent.mkdir(parents=True, exist_ok=True)
    book.save(path)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--run", action="store_true")
    args = parser.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)

    username, password = teacher_credentials()
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    status, body = call(opener, "POST", "/login", {"username": username, "password": password})
    token = body.get("token") or (body.get("data") or {}).get("token")
    if status != 200 or not token:
        print("LOGIN FAILED", status, body.get("code"))
        return 1
    print("login ok")

    # 1) 筛选选项
    status, body = call(opener, "GET", "/business/extension/teacher/candidate-filters", token=token)
    filters = body.get("data") or {}
    print("filters", status, body.get("code"), "valid=", filters.get("valid"), "years=",
          [item.get("label") for item in filters.get("entryYears") or []])
    year = next((item.get("value") for item in filters.get("entryYears") or [] if item.get("value") == "2023"), None)
    if not year:
        print("NO 2023 YEAR, abort")
        return 1

    # 2) 年级+班级筛选候选（LIMIT 前过滤）
    status, body = call(opener, "GET", f"/business/extension/teacher/candidates?entryYear={year}&classCode=1", token=token)
    items = (body.get("data") or {}).get("items") or []
    print("candidates", status, body.get("code"), "count=", len(items),
          "allMatch=", all(str(i.get("entry_year")) == year and str(i.get("class_code")) == "1" for i in items))

    if not args.run:
        return 0

    # 3) 建测试拓展班（本机）
    status, body = call(opener, "POST", "/business/extension/teacher/classes", {"className": "冒烟导入验证20261117", "remark": "本机冒烟，结束即清理"}, token=token)
    klass = body.get("data") or {}
    class_id = klass.get("extension_class_id")
    if status != 200 or not class_id:
        print("CREATE CLASS FAILED", status, body.get("msg"))
        return 1
    print("class", class_id, klass.get("class_name"), "code", klass.get("class_code"))

    # 4) 真实导入：2 成功 + 1 重复跳过 + 1 未找到
    xlsx = OUT / "members.xlsx"
    build_workbook(xlsx, [("01包宇萱", "2023", "1"), ("02鲍泽毅", "2023", "1"),
                          ("01包宇萱", "2023", "1"), ("冒烟查无此人", "2023", "1")])
    raw, content_type = multipart(xlsx)
    status, body = call(opener, "POST", f"/business/extension/teacher/classes/{class_id}/members/import",
                        token=token, content_type=content_type, raw=raw)
    data = body.get("data") or {}
    print("import", status, body.get("code"), "success=", data.get("successCount"),
          "skipped=", data.get("skippedCount"), "error=", data.get("errorCount"))
    print("message:", body.get("msg"))
    for item in data.get("errors") or []:
        print("  error row", item.get("row"), item.get("name"), item.get("message"))

    status, body = call(opener, "GET", f"/business/extension/teacher/classes/{class_id}/members", token=token)
    members = body.get("data") or []
    print("members", status, len(members), [m.get("student_name") for m in members])

    # 5) 清理本机测试数据（只删本次自建班）
    sql = (f"DELETE FROM {DB}.biz_extension_class_member WHERE extension_class_id={int(class_id)};"
           f"DELETE FROM {DB}.biz_extension_class WHERE extension_class_id={int(class_id)} AND class_name='冒烟导入验证20261117';")
    cleaned = subprocess.run(["mysql", "-uroot", "-p123456", "-h127.0.0.1", "-N", "-B", "-e", sql],
                             capture_output=True, text=True)
    print("cleanup rc", cleaned.returncode, cleaned.stderr.strip()[:120] or "ok")
    (OUT / "smoke.json").write_text(json.dumps({
        "filters": filters, "classId": class_id, "import": data,
        "members": [m.get("student_name") for m in members],
    }, ensure_ascii=False, indent=2), encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
