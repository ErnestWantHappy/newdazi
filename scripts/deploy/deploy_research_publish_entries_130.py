"""1.30.113 教研活动发布入口拆分发布入口（前后端，无 DDL）。

郑琦老师反馈"上传有问题、听课反思和课程资源分不开"。前端把详情页「发布留言」拆为三个独立
入口（发课堂反思/发活动纪实/发课程资源），弹窗内不再切换类型，课程资源增加前端必填校验，
附件合计超限提示带具体 MB；后端仅放宽 rar 的 MIME 白名单（RAR4/RAR5 文件头校验不变）。
无表结构、无接口语义变化，不改已发布数据。
复用 1.30.99 发布骨架（整库备份、基线/哈希门禁、失败自动回滚、产品更新登记）。
线上基线为"前端 1.30.112 目录 + 后端 1.30.110 目录"的混搭状态，OLD_* 按实际路径分别指定。
"""
from __future__ import annotations

import hashlib
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import deploy_flowchart_submit_fix_130 as core

RELEASE_JAR = core.ROOT / "RuoYi-Vue/ruoyi-admin/target/ruoyi-admin.jar"
RELEASE_DIST = core.ROOT / "RuoYi-Vue3/dist"

core.RELEASE = "20261201_research_publish_entries_v1"
core.VERSION = "1.30.113"
core.OLD_VERSION = core.FRONTEND_VERSION = "1.30.112"
core.TITLE = "教研活动发布入口优化"
core.NEW_RELEASE = "/data/apps/xueyeceping/releases/" + core.RELEASE
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.OLD_FRONTEND = "/data/apps/xueyeceping/releases/20261130_class_average_v1/frontend"
core.OLD_JAR = "/data/apps/xueyeceping/releases/20261125_scoring_item_name_guard_v1/ruoyi-admin.jar"
core.OLD_BACKEND = "/data/apps/xueyeceping/releases/20261125_scoring_item_name_guard_v1/backend"
core.OLD_JAR_SHA = "c4d8cd625c4d9c79593b4499b622f6bfeecae8854b600c5eb86127d28132980c"
core.OLD_INDEX_SHA = "f872470a43a589280ee6ce40d0d486a4eae453313bf5ff3b1e64b5967dd544af"
core.ARTIFACT_DIR = core.ROOT / "output/release-20261201-research-publish-130-v1"
core.SQL_NAME = "platform_update_1_30_113_20261201.sql"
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
