"""只读：下载线上当前 JAR 到本机临时目录，与新打包 JAR 逐条目比对 SHA-256，列出真实差异。"""

from __future__ import annotations

import hashlib
import sys
import tarfile
import zipfile
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts" / "deploy"))
import remote130  # noqa: E402


ONLINE_JAR = "/data/apps/xueyeceping/releases/20261123_excel_preview_fit_v1/ruoyi-admin.jar"
LOCAL_JAR = ROOT / "output/release-20261123-lesson-delete-fix-130/ruoyi-admin.jar"
WORK = ROOT / "output/jar-diff-20261123"


def entry_hashes(jar: Path) -> dict:
    result = {}
    with zipfile.ZipFile(jar) as outer:
        for info in outer.infolist():
            if info.is_dir():
                continue
            data = outer.read(info)
            # BOOT-INF/lib/*.jar 是嵌套 jar，展开一层再比，定位到具体模块
            if info.filename.startswith("BOOT-INF/lib/ruoyi-") and info.filename.endswith(".jar"):
                import io
                with zipfile.ZipFile(io.BytesIO(data)) as inner:
                    for sub in inner.infolist():
                        if not sub.is_dir() and not sub.filename.endswith("/"):
                            result[info.filename + "!" + sub.filename] = hashlib.sha256(inner.read(sub)).hexdigest()
            else:
                result[info.filename] = hashlib.sha256(data).hexdigest()
    return result


def main() -> int:
    WORK.mkdir(parents=True, exist_ok=True)
    online_local = WORK / "online-ruoyi-admin.jar"
    jump, client, password = remote130.connect()
    try:
        code, out, err = remote130.run(client, f"sha256sum {ONLINE_JAR} && stat -c %s {ONLINE_JAR}", timeout=60)
        if code:
            raise RuntimeError(err)
        print("线上 JAR:", out.strip())
        sftp = client.open_sftp()
        sftp.get(ONLINE_JAR, str(online_local))
        sftp.close()
    finally:
        client.close()
        jump.close()

    local_hash = hashlib.sha256(online_local.read_bytes()).hexdigest()
    print("下载后 SHA-256:", local_hash)
    online = entry_hashes(online_local)
    new = entry_hashes(LOCAL_JAR)

    only_online = sorted(set(online) - set(new))
    only_new = sorted(set(new) - set(online))
    changed = sorted(k for k in set(online) & set(new) if online[k] != new[k])

    # 只关心业务代码与资源；第三方依赖/清单差异单独归类
    def is_code(path: str) -> bool:
        return path.startswith("BOOT-INF/classes/") or "!BOOT-INF/classes/" in path or "!mapper/" in path

    print("\n=== 业务代码/资源：内容变化 ===")
    for k in changed:
        if is_code(k):
            print("  M", k.replace("BOOT-INF/lib/", "").replace("!BOOT-INF/classes/", "!"))
    print("\n=== 业务代码/资源：仅新 jar 有 ===")
    for k in only_new:
        if is_code(k):
            print("  A", k.replace("BOOT-INF/lib/", "").replace("!BOOT-INF/classes/", "!"))
    print("\n=== 业务代码/资源：仅线上 jar 有 ===")
    for k in only_online:
        if is_code(k):
            print("  D", k.replace("BOOT-INF/lib/", "").replace("!BOOT-INF/classes/", "!"))

    other_changed = [k for k in changed if not is_code(k)]
    other_new = [k for k in only_new if not is_code(k)]
    other_gone = [k for k in only_online if not is_code(k)]
    print(f"\n=== 非业务条目（依赖 jar/清单等）：变化 {len(other_changed)}，新增 {len(other_new)}，移除 {len(other_gone)} ===")
    for k in other_changed[:20]:
        print("  M", k)
    for k in other_new[:20]:
        print("  A", k)
    for k in other_gone[:20]:
        print("  D", k)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
