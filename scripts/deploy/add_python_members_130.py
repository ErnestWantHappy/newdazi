"""给 130 正式环境「python2026」拓展班后台添加 30 名成员。

步骤：
  1) backup：整库备份到 /data/backups/xueyeceping/<时间戳>_python_class_members_v1/ 并校验 SHA-256；
  2) apply：以郑东旭教师本人账号调用正式接口把学生加入拓展班（等价于页面操作）；
  3) verify：只读复核成员名单与副作用。

凭据只从 contexts/secrets.local.md 读取，绝不打印。默认只做 backup+verify，写操作需显式 --apply。
"""
from __future__ import annotations

import argparse
import base64
import hashlib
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
RELEASE = "20261117_python_class_members_v1"
CONFIG = "/data/apps/xueyeceping/releases/20261008_seat_install_v1/config/application-druid.yml"
CLASS_ID = 4
# 23 名按「姓名+入学年份+班级」命中行政班账号；7 名在正式学籍中不存在，只能用教师 10-12 自建的 python 课账号。
ADMIN_ACCOUNTS = [8886, 8912, 8921, 8923, 8928, 9355, 16034, 16071, 16086, 16091,
                  20331, 20343, 20374, 20379, 20396, 20430, 20438, 20503, 20542,
                  22126, 22129, 22178, 22198]
PLACEHOLDER_ACCOUNTS = [991229, 991230, 991231, 991232, 991233, 991239, 991240]
STUDENT_IDS = sorted(ADMIN_ACCOUNTS + PLACEHOLDER_ACCOUNTS)


def teacher_credentials() -> tuple[str, str]:
    text = SECRETS.read_text(encoding="utf-8")
    match = re.search(r"郑东旭教师账号：`([^`]+)`\s*/\s*`([^`]+)`", text)
    if not match:
        raise SystemExit("未能在 secrets.local.md 中定位郑东旭账号")
    return match.group(1), match.group(2)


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


def login(api: Api) -> str:
    username, password = teacher_credentials()
    status, body = api.call("POST", "/login", {"username": username, "password": password})
    token = body.get("token") or (body.get("data") or {}).get("token")
    if status != 200 or body.get("code") != 200 or not token:
        raise SystemExit("教师登录失败，响应已隐藏")
    return token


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
    jump, client, _ = remote130.connect()
    try:
        code, out, err = remote130.sudo(client, remote130.secrets()[1], script, timeout=1800)
    finally:
        client.close()
        jump.close()
    if code != 0:
        raise SystemExit("整库备份失败：" + err.strip()[:300])
    lines = [line.strip() for line in out.splitlines() if line.strip()]
    sha, size = lines[-2], lines[-1]
    if int(size) < 10_000_000:
        raise SystemExit("备份文件过小，停止")
    return {"dir": directory, "sha256": sha, "bytes": int(size)}


def verify_members() -> dict:
    sql = (
        "SELECT COUNT(*) FROM biz_extension_class_member WHERE extension_class_id=%d;"
        "SELECT s.student_id,u.nick_name,s.entry_year,s.class_code,s.student_no,m.create_by "
        "FROM biz_extension_class_member m JOIN biz_student s ON s.student_id=m.student_id "
        "JOIN sys_user u ON u.user_id=s.user_id WHERE m.extension_class_id=%d ORDER BY s.entry_year,s.class_code+0,u.nick_name;"
    ) % (CLASS_ID, CLASS_ID)
    jump, client, _ = remote130.connect()
    try:
        code, out, err = remote130.run(client, _mysql_command(sql), timeout=120)
    finally:
        client.close()
        jump.close()
    if code != 0:
        raise SystemExit("成员复核失败：" + err.strip()[:300])
    rows = [line.split("\t") for line in out.splitlines() if line.strip()]
    count = int(rows[0][0])
    members = [dict(zip(("student_id", "name", "entry_year", "class_code", "student_no", "create_by"), row)) for row in rows[1:]]
    return {"count": count, "members": members}


def _mysql_command(sql: str) -> str:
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
    return "echo %s | base64 -d | bash" % encoded


def apply() -> dict:
    api = Api()
    token = login(api)
    status, classes = api.call("GET", "/business/extension/teacher/classes", token=token)
    if status != 200 or classes.get("code") != 200:
        raise SystemExit("读取拓展班列表失败")
    target = next((row for row in classes.get("data") or [] if int(row.get("extension_class_id", 0)) == CLASS_ID), None)
    if target is None:
        raise SystemExit("当前账号下找不到目标拓展班")
    status, result = api.call("POST", f"/business/extension/teacher/classes/{CLASS_ID}/members", {"studentIds": STUDENT_IDS}, token=token)
    return {"class": {k: target.get(k) for k in ("extension_class_id", "class_name", "dept_id", "owner_user_id", "status")},
            "httpStatus": status, "code": result.get("code"), "msg": result.get("msg")}


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--apply", action="store_true", help="执行备份与成员写入")
    parser.add_argument("--skip-backup", action="store_true")
    args = parser.parse_args()
    report: dict = {"release": RELEASE, "classId": CLASS_ID, "studentIds": STUDENT_IDS, "adminAccounts": len(ADMIN_ACCOUNTS), "placeholderAccounts": len(PLACEHOLDER_ACCOUNTS)}
    if args.apply:
        if not args.skip_backup:
            report["backup"] = backup()
        report["apply"] = apply()
    report["verify"] = verify_members()
    out = ROOT / "output" / "python-class-members-20261117"
    out.mkdir(parents=True, exist_ok=True)
    (out / ("report.json" if args.apply else "verify-before.json")).write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps({k: v for k, v in report.items() if k != "verify"}, ensure_ascii=False, indent=2))
    print("members:", report["verify"]["count"])
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
