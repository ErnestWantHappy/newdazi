"""本机真实接口冒烟：拓展班显示名、登录账号、年级换算、课时补人、Excel 导入归一化。

前置：本机 8080 后端为本轮新 jar、库已执行 sql/extension_member_display_name_v1.sql。
流程结束后归档并删除自建烟测拓展班，不触碰真实教师数据。
"""
from __future__ import annotations

import io
import json
import re
import subprocess
import urllib.error
import urllib.request
from datetime import date
from pathlib import Path

from openpyxl import Workbook

ROOT = Path(__file__).resolve().parents[1]
SECRETS = ROOT / "contexts/secrets.local.md"
BASE = "http://localhost:8080"
DB = "xueyeceping_server_20260729"
CLASS_NAME = "烟测拓展班20261117"
TEACHER = ("19157727791", "zdx5201ZDX!")
STUDENTS = {"包宇萱": 1521, "鲍泽毅": 1522, "陈静缘": 1523, "陈俊宇": 1524, "陈要数": 1525}
NEW_PLAN_PROBE = "/business/python-practice/teacher/plans?extensionClassId=%d"


class Api:
    def __init__(self):
        self.opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
        self.token = None

    def call(self, method, path, data=None, raw=None, content_type=None, timeout=90):
        body = raw if raw is not None else (json.dumps(data).encode("utf-8") if data is not None else None)
        request = urllib.request.Request(BASE + path, body, method=method)
        request.add_header("Content-Type", content_type or "application/json;charset=utf-8")
        if self.token:
            request.add_header("Authorization", "Bearer " + self.token)
        try:
            response = self.opener.open(request, timeout=timeout)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            text = response.read(4 * 1024 * 1024).decode("utf-8", "replace")
        try:
            return response.code, json.loads(text)
        except ValueError:
            return response.code, {"raw": text[:300]}

    def ok(self, payload, label):
        if payload.get("code") != 200:
            raise SystemExit("%s 失败：%s" % (label, str(payload)[:300]))
        return payload.get("data")


def upload(path, token, filename, content):
    boundary = "----smoke20261117"
    head = ("--%s\r\nContent-Disposition: form-data; name=\"file\"; filename=\"%s\"\r\n"
            "Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet\r\n\r\n"
            % (boundary, filename)).encode("utf-8")
    body = head + content + ("\r\n--%s--\r\n" % boundary).encode("utf-8")
    request = urllib.request.Request(BASE + path, body, method="POST")
    request.add_header("Content-Type", "multipart/form-data; boundary=" + boundary)
    request.add_header("Authorization", "Bearer " + token)
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    try:
        response = opener.open(request, timeout=120)
    except urllib.error.HTTPError as error:
        response = error
    with response:
        return json.loads(response.read(4 * 1024 * 1024).decode("utf-8"))


def excel_bytes(rows):
    book = Workbook()
    sheet = book.active
    sheet.title = "成员名单"
    sheet.append(["姓名", "入学年份", "班级"])
    for row in rows:
        sheet.append(list(row))
    buffer = io.BytesIO()
    book.save(buffer)
    return buffer.getvalue()


def main() -> int:
    api = Api()
    _, body = api.call("POST", "/login", {"username": TEACHER[0], "password": TEACHER[1]})
    api.token = body.get("token") or (body.get("data") or {}).get("token")
    if not api.token:
        raise SystemExit("教师登录失败")
    report = {"steps": {}}

    group = api.ok(api.call("POST", "/business/extension/teacher/classes", {"className": CLASS_NAME})[1], "建班")
    class_id = group["extension_class_id"]
    report["classId"] = class_id
    try:
        api.ok(api.call("POST", "/business/extension/teacher/classes/%d/members" % class_id,
                        {"studentIds": [STUDENTS["包宇萱"], STUDENTS["鲍泽毅"], STUDENTS["陈静缘"]]})[1], "加入成员")
        members = api.ok(api.call("GET", "/business/extension/teacher/classes/%d/members" % class_id)[1], "成员列表")
        report["steps"]["members"] = [
            {"name": m["student_name"], "userName": m["user_name"], "classLabel": m["class_label"],
             "grade": m["grade_name"], "displayName": m.get("display_name")}
            for m in members]
        assert all(m["user_name"] for m in members), "成员缺少登录账号"
        assert all(m["class_label"] == "四年级1班" for m in members), "年级换算错误"

        api.ok(api.call("PUT", "/business/extension/teacher/classes/%d/members/%d/name"
                        % (class_id, STUDENTS["包宇萱"]), {"displayName": "包宇萱（班内）"})[1], "改名")
        renamed = api.ok(api.call("GET", "/business/extension/teacher/classes/%d/members" % class_id)[1], "改名后成员")
        target = next(m for m in renamed if m["student_id"] == STUDENTS["包宇萱"])
        assert target["student_name"] == "包宇萱（班内）", target
        assert target["original_name"] == "01包宇萱", target
        report["steps"]["rename"] = {"shown": target["student_name"], "original": target["original_name"]}

        # 空串恢复学籍名
        api.ok(api.call("PUT", "/business/extension/teacher/classes/%d/members/%d/name"
                        % (class_id, STUDENTS["包宇萱"]), {"displayName": ""})[1], "清空显示名")
        restored = api.ok(api.call("GET", "/business/extension/teacher/classes/%d/members" % class_id)[1], "恢复后成员")
        target = next(m for m in restored if m["student_id"] == STUDENTS["包宇萱"])
        assert target["student_name"] == "01包宇萱" and target.get("display_name") is None, target
        report["steps"]["renameRestore"] = target["student_name"]

        lesson = api.ok(api.call("POST", "/business/extension/teacher/classes/%d/lessons" % class_id,
                                 {"lessonTitle": "烟测课", "lessonDate": date.today().isoformat()})[1], "建课时")
        lesson_id = lesson["lesson_id"]
        report["lessonId"] = lesson_id
        dash = api.ok(api.call("GET", "/business/extension/teacher/classes/%d/dashboard" % class_id)[1], "签到看板")
        assert dash["total"] == 3 and dash["absentMembers"] == [], dash.get("absentMembers")
        report["steps"]["roster"] = {"total": dash["total"], "absent": 0,
                                     "classLabels": sorted({r["class_label"] for r in dash["roster"]}),
                                     "userNames": sorted(r["user_name"] for r in dash["roster"])}

        # 建课后再加入 1 人：应出现在 absentMembers，补入后进入名单，重复补入幂等
        api.ok(api.call("POST", "/business/extension/teacher/classes/%d/members" % class_id,
                        {"studentIds": [STUDENTS["陈俊宇"]]})[1], "课后加成员")
        dash = api.ok(api.call("GET", "/business/extension/teacher/classes/%d/dashboard" % class_id)[1], "看板补人前")
        assert [m["student_id"] for m in dash["absentMembers"]] == [STUDENTS["陈俊宇"]], dash["absentMembers"]
        added = api.ok(api.call("POST", "/business/extension/teacher/classes/%d/lessons/%d/members"
                                % (class_id, lesson_id), {"studentIds": [STUDENTS["陈俊宇"]]})[1], "补入当前课")
        again = api.ok(api.call("POST", "/business/extension/teacher/classes/%d/lessons/%d/members"
                                % (class_id, lesson_id), {"studentIds": [STUDENTS["陈俊宇"]]})[1], "重复补入")
        dash = api.ok(api.call("GET", "/business/extension/teacher/classes/%d/dashboard" % class_id)[1], "看板补人后")
        assert added["added"] == 1 and again["added"] == 0, (added, again)
        assert dash["total"] == 4 and dash["absentMembers"] == [], dash.get("absentMembers")
        report["steps"]["lessonAddMembers"] = {"added": added["added"], "again": again["added"], "total": dash["total"]}

        # Excel 导入：已成员跳过、成功 1、文件内重复 1、查无此人 1
        payload = excel_bytes([("02鲍泽毅", "2023", "1"), ("05陈要数", "2023", "1"),
                               (" 05陈要数 ", "2023", "1"), ("冒烟查无此人", "2023", "1")])
        imported = upload("/business/extension/teacher/classes/%d/members/import" % class_id,
                          api.token, "smoke.xlsx", payload)
        data = api.ok(imported, "Excel 导入")
        counts = [data["successCount"], data["skippedCount"], data["errorCount"]]
        assert counts == [1, 2, 1], data
        assert data["success"][0]["studentId"] == STUDENTS["陈要数"], data["success"]
        report["steps"]["import"] = {"counts": counts, "message": data["message"],
                                     "statuses": [i["status"] for i in data["success"] + data["skipped"] + data["errors"]]}

        # 候选筛选：按年级/班级，标签应为四年级1班
        filters = api.ok(api.call("GET", "/business/extension/teacher/candidate-filters")[1], "筛选项")
        candidates = api.ok(api.call("GET", "/business/extension/teacher/candidates?keyword=&entryYear=2023&classCode=1")[1], "候选学生")
        report["steps"]["candidates"] = {"filterKeys": list(filters.keys()), "rows": len(candidates["items"]),
                                         "labels": sorted({c["class_label"] for c in candidates["items"]})[:2]}
        assert candidates["items"] and all(c["class_label"] == "四年级1班" for c in candidates["items"])

        # Python 题单：扩展班应出现在目标班级列表，且按 extensionClassId 过滤不报错
        classes = api.ok(api.call("GET", "/business/python-practice/teacher/classes")[1], "题单目标班级")
        matched = [c for c in classes if str(c.get("extension_class_id")) == str(class_id)]
        plans = api.ok(api.call("GET", NEW_PLAN_PROBE % class_id)[1], "题单过滤")
        report["steps"]["python"] = {"extensionClassInTargets": bool(matched),
                                     "targetLabel": matched[0].get("class_label") if matched else None,
                                     "plans": len(plans)}
        assert matched, "题单目标班级缺少拓展班"
    finally:
        try:
            api.call("POST", "/business/extension/teacher/classes/%d/archive" % class_id)
        except Exception:
            pass
        # 多表 DELETE 在未选库时连全限定表名也会报 1046，故把库名作为 mysql 的位置参数传入。
        sql = (f"DELETE lm FROM biz_extension_lesson_member lm JOIN biz_lesson l ON l.lesson_id=lm.lesson_id "
               f"WHERE l.extension_class_id={class_id};"
               f"DELETE a FROM biz_lesson_assignment a JOIN biz_lesson l ON l.lesson_id=a.lesson_id "
               f"WHERE l.extension_class_id={class_id};"
               f"DELETE FROM biz_lesson WHERE extension_class_id={class_id};"
               f"DELETE FROM biz_extension_class_member WHERE extension_class_id={class_id};"
               f"DELETE FROM biz_extension_class WHERE extension_class_id={class_id};")
        cleaned = subprocess.run(["mysql", "-uroot", "-p123456", "-h127.0.0.1", "-N", "-B", DB, "-e", sql],
                                 capture_output=True, text=True)
        report["cleanup"] = {"rc": cleaned.returncode, "err": cleaned.stderr.strip()[:200]}
    out = ROOT / "output" / "smoke-extension-20261117"
    out.mkdir(parents=True, exist_ok=True)
    (out / "result.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
