"""130 python2026 数据修复：官方账号替换占位账号、迁移今日签到、删除 2021级50班。

顺序（必须）：
  1) 整库备份并校验；
  2) 教师账号把 6 名正式学生加入拓展班；
  3) 把今日课的名单快照与签到从占位账号迁到正式账号（删学生前必须做，否则会被级联删除）；
  4) 管理员账号删除 29 个占位学生（保留 叶梓青 991230，待学校确认学籍）；
  5) 只读复核。

用法：python fix_python_class_data_130.py [--apply] [--skip-backup]
"""
from __future__ import annotations

import argparse
import base64
import json
import re
import shlex
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import remote130  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
SECRETS = ROOT / "contexts/secrets.local.md"
BASE = "http://10.52.1.130/prod-api"
BACKUP_ROOT = "/data/backups/xueyeceping"
RELEASE = "20261117_python_class_datafix_v1"
CONFIG = "/data/apps/xueyeceping/releases/20261008_seat_install_v1/config/application-druid.yml"
CLASS_ID = 4
LESSON_ID = 991091

# 正式学籍账号（姓名去序号后与名单一致）
OFFICIAL = {1541: "刘洋", 3478: "赖林乐", 3483: "刘宸辛", 3501: "杨欣怡", 14574: "陈含芊", 14610: "张宁"}
# 占位账号 -> 正式账号（今日课快照/签到迁移）
PLACEHOLDER_TO_OFFICIAL = {991229: 1541, 991231: 3478, 991232: 3483, 991233: 3501, 991239: 14574, 991240: 14610}
KEEP_PLACEHOLDER = 991230  # 叶梓青：正式学籍不存在，暂留
DELETE_PLACEHOLDERS = [sid for sid in list(range(991229, 991259)) if sid != KEEP_PLACEHOLDER]


def credentials() -> tuple[str, str]:
    text = SECRETS.read_text(encoding="utf-8")
    teacher = re.search(r"郑东旭教师账号：`([^`]+)`\s*/\s*`([^`]+)`", text)
    admin = re.search(r"## 平台管理员验收账号.*?用户名：`([^`]+)`\s*\n- 密码：`([^`]+)`", text, re.S)
    if not teacher or not admin:
        raise SystemExit("未能在 secrets.local.md 定位教师/管理员凭据")
    return (teacher.group(1), teacher.group(2)), (admin.group(1), admin.group(2))


class Api:
    def __init__(self):
        self.opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))

    def call(self, method, path, data=None, token=None, timeout=120):
        body = json.dumps(data).encode("utf-8") if data is not None else None
        request = urllib.request.Request(BASE + path, body, method=method)
        request.add_header("Content-Type", "application/json;charset=utf-8")
        if token:
            request.add_header("Authorization", "Bearer " + token)
        try:
            response = self.opener.open(request, timeout=timeout)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            raw = response.read(4 * 1024 * 1024)
        try:
            return response.code, json.loads(raw.decode("utf-8"))
        except (ValueError, UnicodeError):
            return response.code, {}

    def login(self, user, password):
        status, body = self.call("POST", "/login", {"username": user, "password": password})
        token = body.get("token") or (body.get("data") or {}).get("token")
        if status != 200 or body.get("code") != 200 or not token:
            raise SystemExit("登录失败：" + str(body.get("msg"))[:80])
        return token


def mysql(sql: str) -> str:
    script = f"""set -e
cfg={shlex.quote(CONFIG)}
u=$(awk '/username:/{{print $2; exit}}' "$cfg" | tr -d '"')
p=$(awk '/password:/{{print $2; exit}}' "$cfg" | tr -d '"')
umask 077
printf '[client]\\nuser=%s\\npassword=%s\\nhost=127.0.0.1\\n' "$u" "$p" >/tmp/.xyc-my.cnf
trap 'rm -f /tmp/.xyc-my.cnf' EXIT
mysql --defaults-extra-file=/tmp/.xyc-my.cnf --default-character-set=utf8mb4 -N -B ry-vue <<'SQL'
{sql}
SQL
"""
    encoded = base64.b64encode(script.encode("utf-8")).decode("ascii")
    jump, client, _ = remote130.connect()
    try:
        code, out, err = remote130.run(client, "echo %s | base64 -d | bash" % encoded, timeout=300)
    finally:
        client.close()
        jump.close()
    if code != 0:
        raise SystemExit("SQL 执行失败：" + err.strip()[:300])
    return out.strip()


def backup() -> dict:
    directory = f"{BACKUP_ROOT}/{time.strftime('%Y%m%d_%H%M%S')}_{RELEASE}"
    script = f"""
set -euo pipefail
umask 077
backup={shlex.quote(directory)}
mkdir "$backup"
cfg={shlex.quote(CONFIG)}
u=$(awk '/username:/{{print $2; exit}}' "$cfg" | tr -d '"')
p=$(awk '/password:/{{print $2; exit}}' "$cfg" | tr -d '"')
cnf=$(mktemp)
trap 'rm -f "$cnf"' EXIT
printf '[client]\\nuser=%s\\npassword=%s\\nhost=127.0.0.1\\n' "$u" "$p" > "$cnf"
mysqldump --defaults-extra-file="$cnf" --single-transaction --quick --routines --triggers --default-character-set=utf8mb4 ry-vue | gzip -9 > "$backup/database.sql.gz"
gzip -t "$backup/database.sql.gz"
zcat "$backup/database.sql.gz" | tail -1 | grep -q 'Dump completed'
sha256sum "$backup/database.sql.gz" | cut -d' ' -f1
stat -c %s "$backup/database.sql.gz"
"""
    jump, client, pw = remote130.connect()
    try:
        code, out, err = remote130.sudo(client, pw, script, timeout=1800)
    finally:
        client.close()
        jump.close()
    if code != 0:
        raise SystemExit("备份失败：" + err.strip()[:300])
    lines = [line.strip() for line in out.splitlines() if line.strip()]
    sha, size = lines[-2], lines[-1]
    if int(size) < 10_000_000:
        raise SystemExit("备份文件过小，停止")
    return {"dir": directory, "sha256": sha, "bytes": int(size)}


def snapshot_state() -> dict:
    out = mysql(
        "SELECT COUNT(*) FROM biz_extension_class_member WHERE extension_class_id=%d;"
        "SELECT COUNT(*) FROM biz_extension_lesson_member WHERE lesson_id=%d;"
        "SELECT COUNT(*) FROM biz_lesson_checkin WHERE lesson_id=%d;"
        "SELECT COUNT(*) FROM biz_student s JOIN sys_user u ON u.user_id=s.user_id WHERE u.dept_id=139 AND s.entry_year='2021' AND s.class_code='50';"
        "SELECT GROUP_CONCAT(CONCAT(s.student_id,':',u.nick_name) ORDER BY s.student_id SEPARATOR '|') FROM biz_student s JOIN sys_user u ON u.user_id=s.user_id WHERE u.dept_id=139 AND s.entry_year='2021' AND s.class_code='50';"
        % (CLASS_ID, LESSON_ID, LESSON_ID)
    )
    rows = out.splitlines()
    return {
        "members": int(rows[0]), "lessonSnapshot": int(rows[1]), "lessonCheckins": int(rows[2]),
        "class50Students": int(rows[3]), "class50Names": rows[4] if len(rows) > 4 else "",
    }


def migrate_lesson() -> dict:
    new_ids = ",".join(str(v) for v in PLACEHOLDER_TO_OFFICIAL.values())
    conflicts = mysql(
        f"SELECT (SELECT COUNT(*) FROM biz_extension_lesson_member WHERE lesson_id={LESSON_ID} AND student_id IN ({new_ids}))+"
        f"(SELECT COUNT(*) FROM biz_lesson_checkin WHERE lesson_id={LESSON_ID} AND student_id IN ({new_ids}));"
    ).strip()
    if conflicts != "0":
        raise SystemExit("正式账号已在今日课名单或签到中，停止自动迁移")
    pairs = ",".join(f"({old},{new})" for old, new in PLACEHOLDER_TO_OFFICIAL.items())
    mysql(f"""
CREATE TEMPORARY TABLE tmp_swap(old_id BIGINT PRIMARY KEY, new_id BIGINT NOT NULL);
INSERT INTO tmp_swap VALUES {pairs};
UPDATE biz_extension_lesson_member m JOIN tmp_swap t ON t.old_id=m.student_id
 SET m.student_id=t.new_id WHERE m.lesson_id={LESSON_ID};
UPDATE biz_lesson_checkin c JOIN tmp_swap t ON t.old_id=c.student_id
 SET c.student_id=t.new_id WHERE c.lesson_id={LESSON_ID};
UPDATE IGNORE biz_extension_plan_member pm JOIN tmp_swap t ON t.old_id=pm.student_id SET pm.student_id=t.new_id;
DROP TEMPORARY TABLE tmp_swap;
""")
    return {"conflicts": conflicts}


def apply(teacher_token: str, admin_token: str) -> dict:
    api = Api()
    result = {}
    status, body = api.call("POST", f"/business/extension/teacher/classes/{CLASS_ID}/members",
                            {"studentIds": sorted(OFFICIAL)}, token=teacher_token)
    result["addOfficial"] = {"http": status, "code": body.get("code"), "msg": body.get("msg")}
    if status != 200 or body.get("code") != 200:
        raise SystemExit("正式账号加入失败，停止后续删除")
    result["migrate"] = migrate_lesson()
    status, body = api.call("DELETE", "/business/student/" + ",".join(map(str, DELETE_PLACEHOLDERS)), token=admin_token)
    result["deletePlaceholders"] = {"http": status, "code": body.get("code"), "msg": body.get("msg")}
    return result


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--apply", action="store_true")
    parser.add_argument("--skip-backup", action="store_true")
    args = parser.parse_args()
    (teacher_user, teacher_pw), (admin_user, admin_pw) = credentials()
    api = Api()
    report: dict = {"release": RELEASE, "official": OFFICIAL, "keepPlaceholder": KEEP_PLACEHOLDER,
                    "deleteCount": len(DELETE_PLACEHOLDERS)}
    report["before"] = snapshot_state()
    if args.apply:
        if not args.skip_backup:
            report["backup"] = backup()
        teacher_token = api.login(teacher_user, teacher_pw)
        admin_token = api.login(admin_user, admin_pw)
        report["apply"] = apply(teacher_token, admin_token)
    report["after"] = snapshot_state()
    out = ROOT / "output" / "python-class-datafix-20261117"
    out.mkdir(parents=True, exist_ok=True)
    (out / ("report.json" if args.apply else "verify-before.json")).write_text(
        json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
