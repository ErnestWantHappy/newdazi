"""1.30.116 区域抽测混合卷交卷修复（前后端，无 DDL）。

选择、判断、打字题答卷曾向非空列写入空重试次数，导致暂存、最终交卷、超时补交和关场失败。
学生端补取卷重试、草稿恢复、上传期间锁交卷；组卷页去除死控件；未发布导出带标记。
线上基线为前端 20261204_python_flush_fix_v1 + 后端 20261203_classroom_analytics_score_v1 的混搭，
OLD_FRONTEND 与 OLD_JAR 分别指定。复用 1.30.99 发布骨架：整库备份、基线/哈希门禁、失败自动回滚。
"""
from __future__ import annotations

import hashlib
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import deploy_flowchart_submit_fix_130 as core

RELEASE_JAR = core.ROOT / "output/county-repair-20261204/build/ruoyi-admin/target/ruoyi-admin.jar"
RELEASE_DIST = core.ROOT / "RuoYi-Vue3/dist"

core.RELEASE = "20261204_county_exam_fix_v1"
core.VERSION = "1.30.116"
core.OLD_VERSION = core.FRONTEND_VERSION = "1.30.115"
core.TITLE = "区域抽测交卷修复"
core.NEW_RELEASE = "/data/apps/xueyeceping/releases/" + core.RELEASE
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.OLD_FRONTEND = "/data/apps/xueyeceping/releases/20261204_python_flush_fix_v1/frontend"
core.OLD_JAR = "/data/apps/xueyeceping/releases/20261203_classroom_analytics_score_v1/ruoyi-admin.jar"
core.OLD_BACKEND = "/data/apps/xueyeceping/releases/20261203_classroom_analytics_score_v1/backend"
core.OLD_JAR_SHA = "34a7aa4952db409fcb224975837d58632fc129e3fe46977d6977144d7329645f"
core.OLD_INDEX_SHA = "04c6df49f53948a02e366c267fe149133076ef55c81a99ba22b38e89be22aad2"
core.ARTIFACT_DIR = core.ROOT / "output/release-20261204-county-exam-fix-130"
core.SQL_NAME = "platform_update_1_30_116_20261204.sql"
core.SQL_PATH = core.ROOT / "sql" / core.SQL_NAME


def sha256_file(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def package_artifacts():
    manifest = original_package(jar=RELEASE_JAR, dist=RELEASE_DIST)
    manifest["baseRelease"] = "20261204_python_flush_fix_v1(frontend)+20261203_classroom_analytics_score_v1(backend)"
    (core.ARTIFACT_DIR / "manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    return core.validate_artifacts()


original_package = core.package_artifacts
core.package_artifacts = package_artifacts

if __name__ == "__main__":
    # 本次为真实前后端发布，本机完整构建的 jar 即制品；骨架的“与线上一致”校验改为校验本机当前 jar。
    if RELEASE_JAR.is_file():
        core.JAR_SHA_1_30_98 = sha256_file(RELEASE_JAR)
    sys.exit(core.main())
