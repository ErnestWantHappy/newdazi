"""1.30.114 课堂身份、Python 学情、题库引用与学生历史成绩分母（前后端，无 DDL）。

本次把 12-02、12-03 两批本机改动一起发布：
  - 课堂监控普通/分组视图统一以学号为主身份，机位/IP 降到第二行小字；
  - 拓展课操作行新增“Python 学情”，学情接口扩展账号、真实班级、座位号、矩阵与图表；
  - 题库 Python/画程题新增“引用”，他人公开题不复制隐藏测试点、参考代码与 analysis；
  - 学生历史成绩分母改为课程全部题目，漏做题显示 0/满分。
无表结构变更、不改成绩数据。复用 1.30.99 发布骨架（整库备份、基线/哈希门禁、失败自动回滚、产品更新登记）。
线上基线前后端同在 20261201_research_publish_entries_v1。
"""
from __future__ import annotations

import hashlib
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import deploy_flowchart_submit_fix_130 as core

RELEASE_JAR = core.ROOT / "RuoYi-Vue/ruoyi-admin/target/ruoyi-admin.jar"
RELEASE_DIST = core.ROOT / "RuoYi-Vue3/dist"

core.RELEASE = "20261203_classroom_analytics_score_v1"
core.VERSION = "1.30.114"
core.OLD_VERSION = core.FRONTEND_VERSION = "1.30.113"
core.TITLE = "课堂学号、Python学情、题库引用与成绩分母优化"
core.NEW_RELEASE = "/data/apps/xueyeceping/releases/" + core.RELEASE
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.OLD_FRONTEND = "/data/apps/xueyeceping/releases/20261201_research_publish_entries_v1/frontend"
core.OLD_JAR = "/data/apps/xueyeceping/releases/20261201_research_publish_entries_v1/ruoyi-admin.jar"
core.OLD_BACKEND = "/data/apps/xueyeceping/releases/20261201_research_publish_entries_v1/backend"
core.OLD_JAR_SHA = "06fb08dbd3887cfc43b29c41d78ce7ba30ecbf3ec6da9e64494793e5ec99e91a"
core.OLD_INDEX_SHA = "45124736b5f468569f5d286273d9eae9dcf89ca599b6ee05184866542046305a"
core.ARTIFACT_DIR = core.ROOT / "output/release-20261203-classroom-analytics-score-130-v1"
core.SQL_NAME = "platform_update_1_30_114_20261203.sql"
core.SQL_PATH = core.ROOT / "sql" / core.SQL_NAME


def sha256_file(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


# 本次为真实前后端发布，本机 jar 即制品；骨架的“与线上一致”校验在此改为校验本机当前 jar。
if RELEASE_JAR.is_file():
    core.JAR_SHA_1_30_98 = sha256_file(RELEASE_JAR)

if __name__ == "__main__":
    if RELEASE_JAR.is_file():
        core.JAR_SHA_1_30_98 = sha256_file(RELEASE_JAR)
    sys.exit(core.main())
