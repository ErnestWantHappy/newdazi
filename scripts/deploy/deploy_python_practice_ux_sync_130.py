"""1.30.106 Python 刷题判题悬浮提示与题单实时同步发布入口。

复用 1.30.99 发布骨架（整库备份、基线/哈希门禁、失败自动回滚、产品更新登记）。
同时更新后端 JAR 与前端 dist 构建，无 DDL 变更。
"""
from __future__ import annotations

import hashlib
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import deploy_flowchart_submit_fix_130 as core

RELEASE_JAR = core.ROOT / "RuoYi-Vue/ruoyi-admin/target/ruoyi-admin.jar"
RELEASE_DIST = core.ROOT / "RuoYi-Vue3/dist"

core.RELEASE = "20261123_python_practice_ux_sync_v1"
core.VERSION = "1.30.106"
core.OLD_VERSION = core.FRONTEND_VERSION = "1.30.105"
core.TITLE = "Python 刷题判题悬浮提示与题单实时同步"
core.NEW_RELEASE = "/data/apps/xueyeceping/releases/" + core.RELEASE
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.OLD_FRONTEND = "/data/apps/xueyeceping/releases/20261120_libreoffice_diagnosis_v1/frontend"
core.OLD_JAR = "/data/apps/xueyeceping/releases/20261120_libreoffice_diagnosis_v1/ruoyi-admin.jar"
core.OLD_BACKEND = "/data/apps/xueyeceping/releases/20261120_libreoffice_diagnosis_v1/backend"
core.OLD_JAR_SHA = "26eecde6ad248409c73e8e1fcd5d083140d60589851678ac805b1e53dbbfa93c"
core.OLD_INDEX_SHA = "9132ac9981e685d7795fc238db36b30f0017b6660de089a00f434097e77d861f"
core.ARTIFACT_DIR = core.ROOT / "output/release-20261123-python-practice-ux-sync-130"
core.SQL_NAME = "platform_update_1_30_106_20261123.sql"
core.SQL_PATH = core.ROOT / "sql" / core.SQL_NAME


def sha256_file(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


if RELEASE_JAR.is_file():
    core.JAR_SHA_1_30_98 = sha256_file(RELEASE_JAR)

if __name__ == "__main__":
    if RELEASE_JAR.is_file():
        core.JAR_SHA_1_30_98 = sha256_file(RELEASE_JAR)
    sys.exit(core.main())
