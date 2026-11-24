"""1.30.101 拓展课修复发布：后端 jar + 前端 dist + 成员显示名列。

复用 1.30.99 发布骨架（整库备份、SHA-256 门禁、失败自动回滚、产品更新登记）。
与骨架的差异：
  1) 本次含后端变更，jar 使用干净工作树 D:\\dmwprogram\\newdazipingtai\\newdazi-release-130101 的产物，
     避免把工作区里未收口的教材选字/打字时长改动带进正式环境；
  2) 切换前先执行 sql/extension_member_display_name_v1.sql（幂等 DDL），再重启新后端；
  3) manifest 标记 databaseChanges=true，制品内附显示名 SQL 供审计。
"""
from __future__ import annotations

import hashlib
import json
import shlex
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import deploy_flowchart_submit_fix_130 as core

WORKTREE = Path("D:/dmwprogram/newdazipingtai/newdazi-release-130101")
RELEASE_JAR = WORKTREE / "RuoYi-Vue/ruoyi-admin/target/ruoyi-admin.jar"
RELEASE_DIST = WORKTREE / "RuoYi-Vue3/dist"

core.RELEASE = "20261117_extension_fix_v1"
core.VERSION = "1.30.101"
core.OLD_VERSION = core.FRONTEND_VERSION = "1.30.100"
core.TITLE = "拓展课成员与Python题单修复"
core.NEW_RELEASE = "/data/apps/xueyeceping/releases/" + core.RELEASE
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.OLD_FRONTEND = "/data/apps/xueyeceping/releases/20261116_python_validation_hint_v1/frontend"
core.OLD_JAR = "/data/apps/xueyeceping/releases/20261113_flowchart_submit_fix_v1/ruoyi-admin.jar"
core.OLD_BACKEND = "/data/apps/xueyeceping/releases/20261113_flowchart_submit_fix_v1/backend"
core.OLD_JAR_SHA = "e5abdc7b946994a01aee6e52436941057ab6132d0bc0b162cb22e4aa5f59cef6"
core.OLD_INDEX_SHA = "ecf709ba03627a62c4532b837f2afceeada1371e7aada59b38e94904552684d3"
core.ARTIFACT_DIR = core.ROOT / "output/release-20261117-extension-fix-130"
core.SQL_NAME = "platform_update_1_30_101_20261117.sql"
core.SQL_PATH = core.ROOT / "sql" / core.SQL_NAME
DISPLAY_SQL = core.ROOT / "sql/extension_member_display_name_v1.sql"
CONFIG = ""
_original_package = core.package_artifacts
_original_preflight = core.preflight
_original_stage = core.stage


def sha256_file(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


class DeployError(core.DeployError):
    pass


def package_artifacts():
    if not RELEASE_JAR.is_file() or not (RELEASE_DIST / "index.html").is_file():
        raise DeployError("干净工作树缺少 jar 或 dist：请先在该工作树完成打包与构建")
    if not DISPLAY_SQL.is_file():
        raise DeployError("缺少成员显示名迁移 SQL")
    # 骨架函数会强制 jar 等于线上 1.30.98（纯前端发布约束）；本次允许换 jar，改为锁定本轮制品。
    core.JAR_SHA_1_30_98 = sha256_file(RELEASE_JAR)
    manifest = _original_package(jar=RELEASE_JAR, dist=RELEASE_DIST)
    manifest["baseRelease"] = "20261116_python_validation_hint_v1"
    manifest["databaseChanges"] = True
    manifest["tableSql"] = {"name": DISPLAY_SQL.name, "sha256": sha256_file(DISPLAY_SQL)}
    (core.ARTIFACT_DIR / "manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    (core.ARTIFACT_DIR / DISPLAY_SQL.name).write_bytes(DISPLAY_SQL.read_bytes())
    return core.validate_artifacts()


def preflight(client, password, config, require_absent=True, allow_activity=False):
    global CONFIG
    CONFIG = config
    return _original_preflight(client, password, config, require_absent=require_absent, allow_activity=allow_activity)


def stage(client, password, manifest):
    _original_stage(client, password, manifest)
    # 新后端读取 display_name；必须先加列再切换，旧前端/旧后端在切换前不会用到该列。
    core.db_query(client, password, DISPLAY_SQL.read_text(encoding="utf-8"), CONFIG)
    rows = core.db_query(client, password, """
SELECT COUNT(*) FROM information_schema.columns
WHERE table_schema=DATABASE() AND table_name='biz_extension_class_member' AND column_name='display_name';
SELECT COUNT(*) FROM biz_extension_class_member WHERE display_name IS NOT NULL;
""", CONFIG)
    if rows[0][0] != "1":
        raise DeployError("成员显示名列创建后未找到")
    print("DISPLAY_NAME_SQL_OK=" + json.dumps({"column": 1, "customized": int(rows[1][0])}))


core.package_artifacts = package_artifacts
core.preflight = preflight
core.stage = stage

if __name__ == "__main__":
    sys.exit(core.main())
