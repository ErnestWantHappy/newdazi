"""1.30.103 通用资源预览 404 修复发布入口。

复用 1.30.99 发布骨架（整库备份、基线/哈希门禁、失败自动回滚、产品更新登记）。
与骨架的差异只有发布常量：本次换后端 JAR，前端沿用 1.30.102 的构建。
同时修复服务器 Java 运行环境升级后旧进程无法 spawn 子进程导致的 LibreOffice 转换失败：
切换时重启后端即可让新 JVM 与新的 jspawnhelper 对齐，不额外改系统包。
"""
from __future__ import annotations

import hashlib
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import deploy_flowchart_submit_fix_130 as core

RELEASE_JAR = core.ROOT / "RuoYi-Vue/ruoyi-admin/target/ruoyi-admin.jar"
RELEASE_DIST = core.ROOT / "RuoYi-Vue3/dist"

core.RELEASE = "20261120_resource_access_fix_v1"
core.VERSION = "1.30.103"
core.OLD_VERSION = core.FRONTEND_VERSION = "1.30.102"
core.TITLE = "教研图片预览与文档转换恢复"
core.NEW_RELEASE = "/data/apps/xueyeceping/releases/" + core.RELEASE
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.OLD_FRONTEND = "/data/apps/xueyeceping/releases/20261117_textbook_typing_seat_v1/frontend"
core.OLD_JAR = "/data/apps/xueyeceping/releases/20261117_textbook_typing_seat_v1/ruoyi-admin.jar"
core.OLD_BACKEND = "/data/apps/xueyeceping/releases/20261117_textbook_typing_seat_v1/backend"
core.OLD_JAR_SHA = "4078de9d0669cdd70537155a5ae7a3a54411a776c71aa328120edd5273b18c17"
core.OLD_INDEX_SHA = "aabc71b2d63ea8c598442d0d29d155a1014fe0c5eb80139c392e79cdff26a161"
core.ARTIFACT_DIR = core.ROOT / "output/release-20261120-resource-access-fix-130"
core.SQL_NAME = "platform_update_1_30_103_20261120.sql"
core.SQL_PATH = core.ROOT / "sql" / core.SQL_NAME


def sha256_file(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


# 骨架默认只允许上传与 1.30.98 完全一致的 jar；本轮明确更换后端 JAR。
core.JAR_SHA_1_30_98 = sha256_file(RELEASE_JAR)

if __name__ == "__main__":
    sys.exit(core.main())
