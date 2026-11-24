"""1.30.102 电子教材选字、课程打字时长、画程预览与拓展课座位号发布。

复用 1.30.99 发布骨架（整库备份、SHA-256 门禁、失败自动回滚、产品更新登记）。
与骨架的差异：
  1) 本次含后端和前端变更，jar/dist 直接取当前工作树；两轮全量测试与构建已通过；
  2) 切换前依次执行打字时长列、座位号列两个幂等迁移（必须先于新后端）；
  3) manifest 标记 databaseChanges=true，并附两份表结构 SQL 供审计。
教材页文字包不属于 release 制品，已单独上传到共享教材目录并逐文件校验。
"""
from __future__ import annotations

import hashlib
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import deploy_flowchart_submit_fix_130 as core

RELEASE_JAR = core.ROOT / "RuoYi-Vue/ruoyi-admin/target/ruoyi-admin.jar"
RELEASE_DIST = core.ROOT / "RuoYi-Vue3/dist"

core.RELEASE = "20261117_textbook_typing_seat_v1"
core.VERSION = "1.30.102"
core.OLD_VERSION = core.FRONTEND_VERSION = "1.30.101"
core.TITLE = "电子教材选字、课程时长与拓展课座位号"
core.NEW_RELEASE = "/data/apps/xueyeceping/releases/" + core.RELEASE
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.OLD_FRONTEND = "/data/apps/xueyeceping/releases/20261117_extension_fix_v1/frontend"
core.OLD_JAR = "/data/apps/xueyeceping/releases/20261117_extension_fix_v1/ruoyi-admin.jar"
core.OLD_BACKEND = "/data/apps/xueyeceping/releases/20261117_extension_fix_v1/backend"
core.OLD_JAR_SHA = "73be7a80855ab153bfaa8ce53ec0f2f1dcf1487c38ff25f200820ebb002442e4"
core.OLD_INDEX_SHA = "872ef98cf4a287f5dd48e05ee40b0e032d1016c59b0077f140f9577de7d2627d"
core.ARTIFACT_DIR = core.ROOT / "output/release-20261117-textbook-typing-seat-130"
core.SQL_NAME = "platform_update_1_30_102_20261117.sql"
core.SQL_PATH = core.ROOT / "sql" / core.SQL_NAME
TYPING_SQL = core.ROOT / "sql/lesson_typing_duration_override_v1.sql"
SEAT_SQL = core.ROOT / "sql/extension_member_seat_no_v1.sql"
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
        raise DeployError("缺少 jar 或 dist：请先完成后端打包与前端构建")
    for path in (TYPING_SQL, SEAT_SQL):
        if not path.is_file():
            raise DeployError("缺少迁移 SQL：" + path.name)
    # 骨架默认禁止换 jar（历史上是纯前端发布）；本轮改为锁定当前制品。
    core.JAR_SHA_1_30_98 = sha256_file(RELEASE_JAR)
    manifest = _original_package(jar=RELEASE_JAR, dist=RELEASE_DIST)
    manifest["baseRelease"] = "20261117_extension_fix_v1"
    manifest["databaseChanges"] = True
    manifest["tableSql"] = [
        {"name": TYPING_SQL.name, "sha256": sha256_file(TYPING_SQL)},
        {"name": SEAT_SQL.name, "sha256": sha256_file(SEAT_SQL)},
    ]
    (core.ARTIFACT_DIR / "manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    for path in (TYPING_SQL, SEAT_SQL):
        (core.ARTIFACT_DIR / path.name).write_bytes(path.read_bytes())
    return core.validate_artifacts()


def preflight(client, password, config, require_absent=True, allow_activity=False):
    global CONFIG
    CONFIG = config
    return _original_preflight(client, password, config, require_absent=require_absent, allow_activity=allow_activity)


def stage(client, password, manifest):
    _original_stage(client, password, manifest)
    # 两个列都必须先于新后端存在；迁移只加可空列，旧后端在切换前不受影响。
    core.db_query(client, password, TYPING_SQL.read_text(encoding="utf-8"), CONFIG)
    core.db_query(client, password, SEAT_SQL.read_text(encoding="utf-8"), CONFIG)
    rows = core.db_query(client, password, """
SELECT 'typing_column', COUNT(*) FROM information_schema.columns
WHERE table_schema=DATABASE() AND table_name='biz_lesson_question' AND column_name='typing_duration_override';
SELECT 'typing_invalid', COUNT(*) FROM biz_lesson_question
WHERE typing_duration_override IS NOT NULL AND (typing_duration_override<1 OR typing_duration_override>30);
SELECT 'seat_column', COUNT(*) FROM information_schema.columns
WHERE table_schema=DATABASE() AND table_name='biz_extension_class_member' AND column_name='seat_no';
SELECT 'seat_unassigned', COUNT(*) FROM biz_extension_class_member WHERE seat_no IS NULL;
SELECT 'seat_duplicates', COUNT(*) FROM (
  SELECT extension_class_id,seat_no FROM biz_extension_class_member
  GROUP BY extension_class_id,seat_no HAVING COUNT(*)>1
) duplicated;
SELECT 'python2026_seats', COUNT(*), MIN(seat_no), MAX(seat_no), COUNT(DISTINCT seat_no)
FROM biz_extension_class_member m JOIN biz_extension_class c ON c.extension_class_id=m.extension_class_id
WHERE c.class_name='python2026';
""", CONFIG)
    values = {row[0]: row[1:] for row in rows}
    if values.get("typing_column") != ["1"] or values.get("typing_invalid") != ["0"]:
        raise DeployError("打字时长列迁移后检未通过")
    if values.get("seat_column") != ["1"] or values.get("seat_unassigned") != ["0"] or values.get("seat_duplicates") != ["0"]:
        raise DeployError("座位号列迁移后检未通过")
    print("DB_MIGRATION_OK=" + json.dumps({k: v for k, v in values.items()}, ensure_ascii=False))


core.package_artifacts = package_artifacts
core.preflight = preflight
core.stage = stage

if __name__ == "__main__":
    sys.exit(core.main())
