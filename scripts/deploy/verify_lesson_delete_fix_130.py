"""1.30.108 发布后只读验证：服务、日志、前端哈希、产品更新、课程 991066 现状。"""

from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts" / "deploy"))
import remote130  # noqa: E402
import mysql130  # noqa: E402
import base64  # noqa: E402


CMD = r"""
set +e
echo "=== SERVICE ==="
systemctl show xueyeceping-130 -p ActiveState -p SubState -p MainPID -p NRestarts
echo "=== UNIT 指向 ==="
grep -E 'ExecStart|WorkingDirectory' /etc/systemd/system/xueyeceping-130.service | sed -E 's/^\s+//'
echo "=== 前端根 & 首页哈希 ==="
grep -E '^\s*root' /etc/nginx/sites-available/xueyeceping-130 | head -2
sha256sum /data/apps/xueyeceping/releases/20261123_lesson_delete_fix_v1/frontend/index.html | cut -c1-16
echo "=== 启动后 ERROR 数（journal + sys-error.log 近 10 分钟）==="
journalctl -u xueyeceping-130 --since '10 minutes ago' --no-pager | grep -c ' ERROR '
awk -v d="$(date -d '10 minutes ago' '+%Y-%m-%d %H:%M:%S')" '$0 >= d' /data/logs/app/sys-error.log | grep -c ' ERROR '
echo "=== 启动标记 ==="
journalctl -u xueyeceping-130 --since '10 minutes ago' --no-pager | grep -E 'Started|Application run failed' | tail -3
echo "=== 对外首页 ==="
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1/
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:3009/captchaImage
exit 0
"""

SQL = r"""
select 'update', update_id, version_no, status, published_at from biz_platform_update where version_no='1.30.108';
select 'lesson_991066', lesson_id, lesson_title, status from biz_lesson where lesson_id=991066;
select 'next_ref_count', count(*) from biz_lesson_assignment_history where next_lesson_id=991066;
select 'answer_count', count(*) from biz_student_answer where lesson_id=991066;
"""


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
        return 0
    finally:
        client.close()
        jump.close()


if __name__ == "__main__":
    raise SystemExit(main())
