"""按 python编程-原始.xlsx 序号重排 130 的 python2026 拓展班座位号。

只更新有效成员的 seat_no；叶梓青当前不在有效成员表，保留 2 号待补学籍。
更新通过现有教师接口逐项执行，开始前备份 extension_class_id=4 成员表。
"""
from __future__ import annotations

import json
import re
import sys
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CLASS_ID = 4
ROSTER = [
    "刘洋", "叶梓青", "赖林乐", "刘宸辛", "杨欣怡", "毕研浩", "石宇翔", "叶紫涵", "张洛嘉", "郑铭",
    "陈含芊", "张宁", "陈奕霖", "蒋昊哲", "陈泓博", "丁泽林", "王澍", "王其轩", "赵梦琪", "蔡沛铮",
    "陈以宸", "朱浩源", "程峻熙", "邵诚旭", "孙安然", "姜子墨", "史可言", "周子博", "楼子铭", "王家皓",
]
BASE = "http://10.52.1.130/prod-api"


class SeatOrderError(RuntimeError):
    pass


class Api:
    def __init__(self, token: str):
        self.token = token
        self.opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))

    def call(self, method: str, path: str, data=None):
        body = json.dumps(data, ensure_ascii=False).encode("utf-8") if data is not None else None
        request = urllib.request.Request(BASE + path, body, method=method)
        request.add_header("Content-Type", "application/json;charset=utf-8")
        request.add_header("Authorization", "Bearer " + self.token)
        try:
            response = self.opener.open(request, timeout=45)
        except urllib.error.HTTPError as error:
            response = error
        raw = response.read(4_000_000)
        try:
            payload = json.loads(raw.decode("utf-8"))
        except (ValueError, UnicodeError):
            payload = {}
        return response.code, payload


def login() -> Api:
    text = (ROOT / "contexts/secrets.local.md").read_text(encoding="utf-8")
    match = re.search(r"郑东旭教师账号：`([^`]+)`\s*/\s*`([^`]+)`", text)
    if not match:
        raise SeatOrderError("未能定位教师验收凭据")
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    request = urllib.request.Request(
        BASE + "/login",
        json.dumps({"username": match.group(1), "password": match.group(2)}).encode("utf-8"),
        method="POST",
    )
    request.add_header("Content-Type", "application/json;charset=utf-8")
    try:
        response = opener.open(request, timeout=45)
        payload = json.loads(response.read(1_000_000).decode("utf-8"))
    except Exception as error:
        raise SeatOrderError("教师账号登录失败") from error
    token = payload.get("token") or (payload.get("data") or {}).get("token")
    if not token or payload.get("code") != 200:
        raise SeatOrderError("教师账号登录未成功")
    return Api(token)


def members(api: Api) -> list[dict]:
    status, payload = api.call("GET", f"/business/extension/teacher/classes/{CLASS_ID}/members")
    if status != 200 or payload.get("code") != 200 or not isinstance(payload.get("data"), list):
        raise SeatOrderError("读取拓展班成员失败")
    return payload["data"]


def backup_member_table() -> dict:
    sys.path.insert(0, str(ROOT / "scripts/deploy"))
    import remote130
    import deploy_flowchart_submit_fix_130 as core

    core.remote130 = remote130
    jump, client, password = remote130.connect()
    stamp = datetime.now().strftime("%Y%m%d_%H%M%S")
    directory = f"/data/backups/xueyeceping/{stamp}_python2026_seat_order_v1"
    try:
        config = core.db_config_path(client)
        script = f"""
set -euo pipefail
umask 077
backup={directory!r}
mkdir -p "$backup"
cfg={config!r}
u=$(awk '/username:/{{print $2; exit}}' "$cfg" | tr -d '"')
p=$(awk '/password:/{{print $2; exit}}' "$cfg" | tr -d '"')
cnf=$(mktemp)
trap 'rm -f "$cnf"' EXIT
printf '[client]\\nuser=%s\\npassword=%s\\nhost=127.0.0.1\\n' "$u" "$p" > "$cnf"
mysqldump --defaults-extra-file="$cnf" --single-transaction --quick --default-character-set=utf8mb4 \\
  --where='extension_class_id={CLASS_ID}' ry-vue biz_extension_class_member > "$backup/biz_extension_class_member.sql"
test -s "$backup/biz_extension_class_member.sql"
chmod 600 "$backup/biz_extension_class_member.sql"
bytes=$(stat -c%s "$backup/biz_extension_class_member.sql")
sha=$(sha256sum "$backup/biz_extension_class_member.sql" | cut -d' ' -f1)
printf 'backupDir=%s\\nbytes=%s\\nsha256=%s\\n' "$backup" "$bytes" "$sha"
"""
        out = core.sudo_bash(client, password, script, "拓展班成员表备份")
        values = dict(line.split("=", 1) for line in out.splitlines() if "=" in line)
        if not values.get("sha256") or not values.get("bytes", "0").isdigit():
            raise SeatOrderError("远端备份信息不完整")
        return values
    finally:
        client.close()
        jump.close()


def put_seat(api: Api, student_id: int, seat_no: int) -> None:
    status, payload = api.call(
        "PUT", f"/business/extension/teacher/classes/{CLASS_ID}/members/{student_id}/seat",
        {"seatNo": seat_no},
    )
    if status != 200 or payload.get("code") != 200:
        message = str(payload.get("msg") or payload.get("message") or "接口未成功")[:120]
        raise SeatOrderError(f"座位号更新失败（学生ID={student_id}，座位号={seat_no}）：{message}")


def main() -> int:
    if len(ROSTER) != 30 or len(set(ROSTER)) != 30:
        raise SeatOrderError("工作簿名单序号或姓名有重复")
    api = login()
    initial = members(api)
    names = [row.get("student_name") for row in initial]
    if len(initial) != 29 or len(set(names)) != 29 or set(names) != set(ROSTER) - {"叶梓青"}:
        raise SeatOrderError("线上当前成员与工作簿不一致；拒绝更新")
    by_name = {row["student_name"]: row for row in initial}
    if any(not isinstance(row.get("seat_no"), int) for row in initial):
        raise SeatOrderError("当前座位号存在空值或非整数；拒绝更新")
    old_seats = [row["seat_no"] for row in initial]
    if len(set(old_seats)) != len(old_seats) or set(old_seats) != set(range(1, 30)):
        raise SeatOrderError("当前座位号已偏离预期1–29基线；拒绝更新")

    plan = {
        row["student_id"]: {"name": name, "old": row["seat_no"], "target": index + 1}
        for index, name in enumerate(ROSTER)
        if name != "叶梓青"
        for row in [by_name[name]]
    }
    report = {
        "startedAt": datetime.now().isoformat(timespec="seconds"),
        "classId": CLASS_ID,
        "workbookName": "python编程-原始.xlsx",
        "workbookSequenceCount": len(ROSTER),
        "activeMemberCount": len(initial),
        "reservedMissingStudent": {"name": "叶梓青", "seatNo": 2},
        "changes": [
            {"name": row["name"], "from": row["old"], "to": row["target"]}
            for row in sorted(plan.values(), key=lambda item: item["target"])
            if row["old"] != row["target"]
        ],
        "operations": [],
    }
    report["backup"] = backup_member_table()
    print("BACKUP_OK=" + json.dumps(report["backup"], ensure_ascii=False), flush=True)

    current = {student_id: item["old"] for student_id, item in plan.items()}
    target = {student_id: item["target"] for student_id, item in plan.items()}
    while any(current[sid] != target[sid] for sid in current):
        occupied = {seat: sid for sid, seat in current.items()}
        ready = next(
            (sid for sid in current if current[sid] != target[sid] and target[sid] not in occupied),
            None,
        )
        if ready is not None:
            destination = target[ready]
        else:
            # 剩余变化是封闭环；借用暂存号拆环，现有接口仍负责班级锁与重复号校验。
            ready = next((sid for sid in current if current[sid] != target[sid] and current[sid] != 999), None)
            if ready is None:
                raise SeatOrderError("座位号重排无法继续，检查到暂存号冲突")
            destination = 999
        source = current[ready]
        try:
            put_seat(api, ready, destination)
        except SeatOrderError:
            # 网络断开时先重读，确认刚才请求是否已落库；不盲目重放未知状态。
            refreshed = members(api)
            actual = {row.get("student_id"): row.get("seat_no") for row in refreshed}
            if actual.get(ready) != destination:
                raise
            current = {sid: actual[sid] for sid in current}
        else:
            current[ready] = destination
        report["operations"].append({"name": plan[ready]["name"], "from": source, "to": destination})
        print("SEAT_UPDATED=" + json.dumps(report["operations"][-1], ensure_ascii=False), flush=True)

    final_rows = members(api)
    final_by_name = {row.get("student_name"): row for row in final_rows}
    bad = [
        {"name": item["name"], "expected": item["target"],
         "actual": final_by_name.get(item["name"], {}).get("seat_no")}
        for item in plan.values()
        if final_by_name.get(item["name"], {}).get("seat_no") != item["target"]
    ]
    final_seats = [row.get("seat_no") for row in final_rows]
    if bad or len(final_rows) != 29 or len(set(final_seats)) != 29 or 2 in final_seats or 30 not in final_seats:
        report["state"] = "VERIFY_FAILED"
        report["verificationErrors"] = bad
        raise SeatOrderError("线上复核失败，已保留发布前备份及逐步操作记录")

    report["state"] = "VERIFIED"
    report["verifiedAt"] = datetime.now().isoformat(timespec="seconds")
    report["final"] = [
        {"sequence": item["target"], "name": item["name"], "seatNo": item["target"]}
        for item in sorted(plan.values(), key=lambda row: row["target"])
    ]
    output = ROOT / "output/python2026-seat-order-130"
    output.mkdir(parents=True, exist_ok=True)
    result_path = output / "seat-order-result.json"
    result_path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("SEAT_ORDER_VERIFIED=" + json.dumps({
        "members": len(final_rows), "seatRange": [1, 30], "reservedSeat": 2,
        "changed": len(report["changes"]), "operations": len(report["operations"]),
        "backupDir": report["backup"]["backupDir"], "backupSha256": report["backup"]["sha256"],
        "report": str(result_path.relative_to(ROOT)),
    }, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except SeatOrderError as error:
        print(str(error), file=sys.stderr)
        raise SystemExit(1)
