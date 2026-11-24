"""1.30.110 题库评分项空名称保存失败修复发布入口。

2026-11-25 定时巡检定位（教师 683484 保存文件操作题 500）：BizScoringItemMapper
动态 SQL 对空 item_name 跳列，数据库因该列非空无默认值拒绝。修复为保存前置校验
并给出可读提示。纯后端单文件改动 + 新增单测，前端与 1.30.109 完全一致，无 DDL。
复用 1.30.99 发布骨架（整库备份、基线/哈希门禁、失败自动回滚、产品更新登记）。
"""
from __future__ import annotations

import hashlib
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import deploy_flowchart_submit_fix_130 as core

RELEASE_JAR = core.ROOT / "RuoYi-Vue/ruoyi-admin/target/ruoyi-admin.jar"
RELEASE_DIST = core.ROOT / "RuoYi-Vue3/dist"

core.RELEASE = "20261125_scoring_item_name_guard_v1"
core.VERSION = "1.30.110"
core.OLD_VERSION = core.FRONTEND_VERSION = "1.30.109"
core.TITLE = "题库评分项保存提示修复"
core.NEW_RELEASE = "/data/apps/xueyeceping/releases/" + core.RELEASE
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.OLD_FRONTEND = "/data/apps/xueyeceping/releases/20261124_stage1_audit_fix_v1/frontend"
core.OLD_JAR = "/data/apps/xueyeceping/releases/20261124_stage1_audit_fix_v1/ruoyi-admin.jar"
core.OLD_BACKEND = "/data/apps/xueyeceping/releases/20261124_stage1_audit_fix_v1/backend"
core.OLD_JAR_SHA = "d160befc896c6cb03b25de4c220d58db20deb62b437dddc37ebae1df487ac9bc"
core.OLD_INDEX_SHA = "bb5b7490ad002ce8725a35f1a379c72d8dab68bd29f29c6212ab832fcf53bdf0"
core.ARTIFACT_DIR = core.ROOT / "output/release-20261125-scoring-item-name-130-v1"
core.SQL_NAME = "platform_update_1_30_110_20261125.sql"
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
