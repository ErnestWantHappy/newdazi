"""1.30.108 课程删除修复 + Excel 图片导入审计修复 + Python 运行审计修复发布入口。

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

core.RELEASE = "20261123_lesson_delete_fix_v1"
core.VERSION = "1.30.108"
core.OLD_VERSION = core.FRONTEND_VERSION = "1.30.107"
core.TITLE = "修复被课堂推进过的课程无法删除"
core.NEW_RELEASE = "/data/apps/xueyeceping/releases/" + core.RELEASE
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.OLD_FRONTEND = "/data/apps/xueyeceping/releases/20261123_python_practice_ux_sync_v1/frontend"
core.OLD_JAR = "/data/apps/xueyeceping/releases/20261123_excel_preview_fit_v1/ruoyi-admin.jar"
core.OLD_BACKEND = "/data/apps/xueyeceping/releases/20261123_excel_preview_fit_v1/backend"
core.OLD_JAR_SHA = "81fdf188f459bb7bdbd3f4c7acc131a2a318b98e8c6fae32eadce166d00ad38e"
core.OLD_INDEX_SHA = "4ae9e8639672338ef69e3da870ee15f5b15e472b4cd616e7787f2cbd724e2fec"
core.ARTIFACT_DIR = core.ROOT / "output/release-20261123-lesson-delete-fix-130-v2"
core.SQL_NAME = "platform_update_1_30_108_20261123.sql"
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
