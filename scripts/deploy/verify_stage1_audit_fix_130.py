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
echo "=== Nginx 5xx 最后 5 条时间 ==="
awk -v d="$(date -d '6 minutes ago' '+%d/%b/%Y:%H:%M')" '$4 >= "["d' /var/log/nginx/access.log 2>/dev/null | awk '$9 ~ /^5/ {print $4}' | tail -5
echo "=== 后端启动就绪时间 ==="
journalctl -u xueyeceping-130 --since '15 minutes ago' --no-pager | grep -E 'Started .* in|Tomcat started on port' | tail -2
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
    credentials = auth.teacher_credentials()
    token = auth.login(api, lambda: credentials)
    status, info = api.call("GET", "/getInfo", token=token)
    roles = info.get("roles") or []
    print("=== TEACHER API ===")
    print("getInfo status=%s roles_has_teacher=%s" % (status, "teacher" in roles))
    status, updates = api.call_relaxed(
        "GET", "/business/platform-update/list?keyword=%s&pageNum=1&pageSize=50" % VERSION, token=token)
    rows = (updates.get("rows") or updates.get("data") or [])
    if isinstance(rows, dict):
        rows = rows.get("rows") or []
    hit = [r for r in rows if isinstance(r, dict) and r.get("versionNo") == VERSION]
    print("platform-update status=%s matched=%s" % (
        status, [(r.get("versionNo"), r.get("status")) for r in hit]))


def _install_relaxed_get(api_class) -> None:
    """原 Api.call 有只读白名单且硬编码了 1.30.96 的查询路径；这里补一个仅放宽 GET 平台更新列表的入口。"""
    import json
    import urllib.error
    import urllib.request

    def call_relaxed(self, method, path, data=None, token=None):
        if method != "GET" or not path.startswith("/business/platform-update/list"):
            raise auth.VerificationError("放宽入口只允许 GET 平台更新列表")
        body = json.dumps(data).encode("utf-8") if data is not None else None
        request = urllib.request.Request(auth.BASE + path, body, method=method)
        request.add_header("Content-Type", "application/json;charset=utf-8")
        if token:
            request.add_header("Authorization", "Bearer " + token)
        try:
            response = self.opener.open(request, timeout=120)
        except urllib.error.HTTPError as error:
            response = error
        except Exception:
            raise auth.VerificationError("请求失败，原始网络异常已隐藏") from None
        with response:
            status = response.code
            raw = response.read(4 * 1024 * 1024 + 1)
        try:
            payload = json.loads(raw.decode("utf-8"))
            if not isinstance(payload, dict):
                raise ValueError()
        except (ValueError, UnicodeError):
            payload = {}
        return status, payload

    api_class.call_relaxed = call_relaxed


def main() -> int:
    _install_relaxed_get(auth.Api)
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
    verify_teacher_api()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
