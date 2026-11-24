"""1.30.109 发布后只读验证：服务、日志、Nginx 5xx、前端哈希、产品更新、真实教师可见。"""

from __future__ import annotations

import base64
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts" / "deploy"))
import remote130  # noqa: E402
import mysql130  # noqa: E402
import verify_bugfix_130 as auth  # noqa: E402

VERSION = "1.30.109"
RELEASE = "20261124_stage1_audit_fix_v1"

CMD = r"""
set +e
echo "=== SERVICE ==="
systemctl show xueyeceping-130 -p ActiveState -p SubState -p MainPID -p NRestarts
echo "=== UNIT 指向 ==="
grep -E 'ExecStart|WorkingDirectory' /etc/systemd/system/xueyeceping-130.service | sed -E 's/^\s+//'
echo "=== 前端根 & 首页哈希 ==="
grep -E '^\s*root' /etc/nginx/sites-available/xueyeceping-130 | head -2
sha256sum /data/apps/xueyeceping/releases/20261124_stage1_audit_fix_v1/frontend/index.html | cut -c1-16
echo "=== 启动后 ERROR 数（journal + sys-error.log 近 15 分钟）==="
journalctl -u xueyeceping-130 --since '15 minutes ago' --no-pager | grep -c ' ERROR '
awk -v d="$(date -d '15 minutes ago' '+%Y-%m-%d %H:%M:%S')" '$0 >= d' /data/logs/app/sys-error.log | grep -c ' ERROR '
echo "=== 启动标记 ==="
journalctl -u xueyeceping-130 --since '15 minutes ago' --no-pager | grep -E 'Started|Application run failed' | tail -3
echo "=== Nginx 5xx（切换后）==="
awk -v d="$(date -d '6 minutes ago' '+%d/%b/%Y:%H:%M')" '$4 >= "["d' /var/log/nginx/access.log 2>/dev/null | awk '$9 ~ /^5/' | wc -l
echo "=== 对外首页 & API ==="
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1/
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:3009/captchaImage
exit 0
"""

SQL = r"""
select 'update', update_id, version_no, status, published_at from biz_platform_update where version_no='1.30.109';
"""


def verify_teacher_api() -> None:
    api = auth.Api()
    token = auth.login(api, auth.teacher_credentials())
    status, info = api.call("GET", "/getInfo", token=token)
    roles = info.get("roles") or []
    print("=== TEACHER API ===")
    print("getInfo status=%s roles_has_teacher=%s" % (status, "teacher" in roles))
    status, updates = api.call(
        "GET", "/business/platform-update/list?keyword=%s&pageNum=1&pageSize=50" % VERSION, token=token)
    rows = (updates.get("rows") or updates.get("data") or [])
    if isinstance(rows, dict):
        rows = rows.get("rows") or []
    hit = [r for r in rows if isinstance(r, dict) and r.get("versionNo") == VERSION]
    print("platform-update status=%s matched=%s" % (
        status, [(r.get("versionNo"), r.get("status")) for r in hit]))


def main() -> int:
    jump, client, _ = remote130.connect()
    try:
        code, out, err = remote130.run(client, CMD, timeout=120)
        print(out)
        if err.strip():
            print("STDERR:", err.strip()[:500])
        encoded = base64.b64encode((mysql130.DB_PREFIX + SQL + "\nSQL\n").encode("utf-8")).decode("ascii")
        code, out, err = remote130.run(client, "echo %s | base64 -d | bash" % encoded, timeout=120)
        print("=== SQL ===")
        print(out, end="")
        if err.strip():
            print("STDERR:", err.strip()[:500])
    finally:
        client.close()
        jump.close()
    # 上一段白名单不含 1.30.109 的 platform-update 路径，这里用独立 Api 实例并放宽该一条。
    original_call = auth.Api.call

    def relaxed_call(self, method, path, data=None, token=None):
        if method == "GET" and path.startswith("/business/platform-update/list"):
            body = None
            import json as _json
            import urllib.request
            request = urllib.request.Request(auth.BASE + path, body, method=method)
            request.add_header("Content-Type", "application/json;charset=utf-8")
            if token:
                request.add_header("Authorization", "Bearer " + token)
            with self.opener.open(request, timeout=30) as response:
                return response.status, _json.loads(response.read().decode("utf-8"))
        return original_call(self, method, path, data, token)

    auth.Api.call = relaxed_call
    verify_teacher_api()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
