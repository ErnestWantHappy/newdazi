"""只读：打印 130 最近 N 条 ERROR 的关键行（异常类型/Cause/SQL），不输出完整堆栈。"""

from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts" / "deploy"))
import remote130  # noqa: E402


CMD = r"""
set +e
echo "=== 最近 10 分钟 ERROR 概览 ==="
awk -v d="$(date -d '10 minutes ago' '+%Y-%m-%d %H:%M:%S')" '$0 >= d' /data/logs/app/sys-error.log | grep ' ERROR ' | cut -c1-220
echo "=== 最近 3 条 ERROR 的关键异常行 ==="
tail -n 600 /data/logs/app/sys-error.log | grep -A 15 ' ERROR ' | grep -E ' ERROR |^[a-z].*Exception|Cause:|### SQL:|### Cause' | tail -24 | cut -c1-260
exit 0
"""


def main() -> int:
    jump, client, _ = remote130.connect()
    try:
        code, out, err = remote130.run(client, CMD, timeout=60)
        print(out)
        if err.strip():
            print("STDERR:", err.strip()[:500])
        return 0
    finally:
        client.close()
        jump.close()


if __name__ == "__main__":
    raise SystemExit(main())
