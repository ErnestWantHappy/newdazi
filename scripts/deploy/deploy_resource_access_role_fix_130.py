"""1.30.104 教研图片教师/教研员权限修复发布入口。

在 1.30.103 已恢复管理员图片与文档转换的基础上，补全教师/教研员对
教研活动图片和用户头像的读取权限；前端沿用同一构建。
"""
from __future__ import annotations

import hashlib
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import deploy_flowchart_submit_fix_130 as core

RELEASE_JAR = core.ROOT / "RuoYi-Vue/ruoyi-admin/target/ruoyi-admin.jar"
RELEASE_DIST = core.ROOT / "RuoYi-Vue3/dist"

core.RELEASE = "20261120_resource_access_role_fix_v1"
core.VERSION = "1.30.104"
core.OLD_VERSION = core.FRONTEND_VERSION = "1.30.103"
core.TITLE = "教研图片教师权限修复"
core.NEW_RELEASE = "/data/apps/xueyeceping/releases/" + core.RELEASE
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.OLD_FRONTEND = "/data/apps/xueyeceping/releases/20261120_resource_access_fix_v1/frontend"
core.OLD_JAR = "/data/apps/xueyeceping/releases/20261120_resource_access_fix_v1/ruoyi-admin.jar"
core.OLD_BACKEND = "/data/apps/xueyeceping/releases/20261120_resource_access_fix_v1/backend"
core.OLD_JAR_SHA = "984dfaa8e247a0a7cfa29c61e69cc5c4b8c4966b3bcbea7cc43582fa0e76d51f"
core.OLD_INDEX_SHA = "aabc71b2d63ea8c598442d0d29d155a1014fe0c5eb80139c392e79cdff26a161"
core.ARTIFACT_DIR = core.ROOT / "output/release-20261120-resource-access-role-fix-130"
core.SQL_NAME = "platform_update_1_30_104_20261120.sql"
core.SQL_PATH = core.ROOT / "sql" / core.SQL_NAME


def sha256_file(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


core.JAR_SHA_1_30_98 = sha256_file(RELEASE_JAR)

if __name__ == "__main__":
    sys.exit(core.main())
