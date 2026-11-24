"""只读：比对两个前端 tar.gz 归档的逐文件 SHA-256，列出真实差异。用于发布前确认没有夹带未复核改动。"""

from __future__ import annotations

import hashlib
import re
import sys
import tarfile
from pathlib import Path


HASH_SUFFIX = re.compile(r"-[A-Za-z0-9_-]{8}(?=\.(js|css|woff2?|ttf|png|jpg|svg|gif|webp|ico)$)")
# chunk 内对其他 chunk 的引用形如 "./PythonTerminal-CzJtXnfn.js" 或 "static/js/index-CQz3NQvD.js"
HASH_REF = re.compile(rb"(-)[A-Za-z0-9_-]{8}(\.(?:js|css|woff2?|png|jpg|svg))")
# index.html 里对入口的 script/link 引用
SELF_HASH = re.compile(rb"-[A-Za-z0-9_-]{8}\.(js|css)")


def strip_hash(name: str) -> str:
    """Vite 在文件名末尾加 8 位内容哈希；去掉后才能按“逻辑路径”比对，不被哈希连锁变化淹没。"""
    parts = name.rsplit("/", 1)
    leaf = HASH_SUFFIX.sub("", parts[-1])
    return parts[0] + "/" + leaf if len(parts) == 2 else leaf


def archive_hashes(path: Path, normalize: bool = False) -> dict:
    result = {}
    with tarfile.open(path, "r:gz") as archive:
        for member in archive:
            name = member.name.removeprefix("./")
            if member.isfile() and not name.endswith(".gz"):
                data = archive.extractfile(member).read()
                if normalize and name.endswith((".js", ".css", ".html")):
                    # 把跨 chunk 的哈希引用（import("./x-HASH.js") / url(x-HASH.css)）替换掉，只剩实质代码差异
                    data = HASH_REF.sub(rb"\\1<HASH>\\2", data)
                    data = SELF_HASH.sub(rb"<HASH>", data)
                result[strip_hash(name)] = hashlib.sha256(data).hexdigest()
    return result


def main() -> int:
    if len(sys.argv) != 3:
        print("用法: python diff_frontend_archive.py <旧归档.tar.gz> <新归档.tar.gz>")
        return 2
    old = archive_hashes(Path(sys.argv[1]), normalize=True)
    new = archive_hashes(Path(sys.argv[2]), normalize=True)
    print(f"旧 {len(old)} 文件 / 新 {len(new)} 文件（已去掉 Vite 哈希后缀，忽略 .gz 副本）")
    changed = sorted(k for k in old.keys() & new.keys() if old[k] != new[k])
    added = sorted(new.keys() - old.keys())
    removed = sorted(old.keys() - new.keys())
    print(f"\n=== 内容变化 ({len(changed)}) ===")
    for k in changed:
        print("  M", k)
    print(f"=== 仅新有 ({len(added)}) ===")
    for k in added:
        print("  A", k)
    print(f"=== 仅旧有 ({len(removed)}) ===")
    for k in removed:
        print("  D", k)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
