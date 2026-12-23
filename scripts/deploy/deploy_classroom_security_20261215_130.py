"""发布 1.30.129 课堂本节机位保护、相同文件提醒与 Python 题库共享更新。

本次同时发布前后端并执行 classroom_seat_guard_duplicates_v1.sql，新增 5 张
独立表；先完成整库备份、制品校验和旧版本活动门禁，再迁移并切换。
失败时恢复旧前后端配置并撤下产品更新，不回灌整库，新增表保留。
"""
from __future__ import annotations

import io
import json
import re
import shlex
import shutil
import sys
import tarfile
import tempfile
import zipfile
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts/deploy"))

import deploy_flowchart_submit_fix_130 as core
import remote130

core.RELEASE = "20261215_classroom_security_v1"
core.VERSION = "1.30.129"
core.OLD_VERSION = "1.30.128"
core.FRONTEND_VERSION = "1.30.128"
core.TITLE = "课堂本节机位保护、相同文件提醒与 Python 题库共享更新"
releases = "/data/apps/xueyeceping/releases/"
core.OLD_FRONTEND = releases + "20261214_county_exam_perf_resilience_v1/frontend"
core.OLD_JAR = releases + "20261214_county_exam_perf_resilience_v1/ruoyi-admin.jar"
core.OLD_BACKEND = releases + "20261214_county_exam_perf_resilience_v1/backend"
core.NEW_RELEASE = releases + core.RELEASE
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.OLD_JAR_SHA = "02bee841f92798208b7b8db23b32ec7ef0366e1aa741e46cd5da605c932b039b"
core.OLD_INDEX_SHA = "30d25c3ea9998aad2421b5c50dcc2494d4ff4c9d8decc0d2b3174d9337fcf2bd"
core.ARTIFACT_DIR = ROOT / "output/release-20261215-classroom-security-130"
core.SQL_NAME = "platform_update_1_30_129_20261215.sql"
core.SQL_PATH = ROOT / "sql" / core.SQL_NAME
core.remote130 = remote130

BASE_RELEASE = "20261214_county_exam_perf_resilience_v1"
MIGRATION_NAME = "classroom_seat_guard_duplicates_v1.sql"
MIGRATION_PATH = ROOT / "sql" / MIGRATION_NAME
MIGRATIONS = [MIGRATION_NAME]
SQL_NAMES = [core.SQL_NAME]
SQL_PATHS = {
    MIGRATION_NAME: MIGRATION_PATH,
    core.SQL_NAME: core.SQL_PATH,
}
ARTIFACT_NAMES = ("ruoyi-admin.jar", "frontend.tar.gz", "manifest.json", *MIGRATIONS, *SQL_NAMES)

EXPECTED_COLUMNS = {
    "biz_lesson_seat_guard": {
        "lesson_id", "dept_id", "entry_year", "class_code", "enabled", "room_name",
        "confirmed_by", "confirmed_at", "updated_by", "updated_at",
    },
    "biz_lesson_seat_authorization": {
        "lesson_id", "dept_id", "entry_year", "class_code", "student_id", "device_id",
        "room_name", "seat_name", "local_ip", "approved_by", "approved_at",
    },
    "biz_lesson_seat_request": {
        "request_id", "lesson_id", "dept_id", "entry_year", "class_code", "student_id",
        "device_id", "room_name", "seat_name", "local_ip", "status", "reason",
        "requested_at", "handled_by", "handled_at", "handle_note",
    },
    "biz_lesson_seat_access_log": {
        "log_id", "lesson_id", "dept_id", "entry_year", "class_code", "student_id",
        "device_id", "room_name", "seat_name", "local_ip", "action", "resource_hint",
        "allowed", "reason", "occurred_at",
    },
    "biz_practical_duplicate_ack": {
        "dept_id", "entry_year", "class_code", "lesson_id", "question_id", "sha256",
        "acknowledged_by", "acknowledged_at",
    },
}
EXPECTED_INDEXES = {
    "biz_lesson_seat_guard": {"PRIMARY", "idx_seat_guard_class"},
    "biz_lesson_seat_authorization": {"PRIMARY", "uk_seat_auth_device", "uk_seat_auth_local_ip"},
    "biz_lesson_seat_request": {"PRIMARY", "idx_seat_request_class", "idx_seat_request_student"},
    "biz_lesson_seat_access_log": {"PRIMARY", "idx_seat_log_class"},
    "biz_practical_duplicate_ack": {"PRIMARY"},
}


def sha256_file(path):
    return core.sha256_file(path)


def jar_contains_features(jar):
    required_classes = {
        "com/ruoyi/business/service/ClassroomGuardService.class",
        "com/ruoyi/business/service/PracticalDuplicateService.class",
        "com/ruoyi/business/service/PasswordSecurityService.class",
        "com/ruoyi/business/service/ResearchActivityService.class",
        "com/ruoyi/business/security/PythonQuestionVisibility.class",
        "com/ruoyi/business/mapper/ClassroomSecurityMapper.class",
    }
    required_text = {
        "com/ruoyi/business/service/ClassroomGuardService.class": [
            "本节课已开启机位保护",
            "换机申请",
        ],
        "com/ruoyi/business/service/PracticalDuplicateService.class": [
            "当前没有该文件的重复组",
        ],
        "com/ruoyi/business/service/ResearchActivityService.class": [
            "clearPage",
        ],
    }
    with zipfile.ZipFile(jar) as outer:
        nested_name = next(
            (name for name in outer.namelist()
             if name.startswith("BOOT-INF/lib/ruoyi-business-") and name.endswith(".jar")),
            None,
        )
        if not nested_name:
            raise core.DeployError("JAR 中缺少 ruoyi-business 业务包")
        nested_bytes = outer.read(nested_name)
    with zipfile.ZipFile(io.BytesIO(nested_bytes)) as inner:
        names = set(inner.namelist())
        missing = sorted(required_classes - names)
        if missing:
            raise core.DeployError("JAR 缺少业务类：" + ", ".join(missing))
        for class_name, tokens in required_text.items():
            body = inner.read(class_name)
            missing_tokens = [token for token in tokens if token.encode("utf-8") not in body]
            if missing_tokens:
                raise core.DeployError(f"JAR {class_name} 校验失败：" + "；".join(missing_tokens))


def dist_contains_features(dist):
    tokens = [
        "发现相同作业文件",
        "本节换机申请",
        "隐藏测试点仅题目创建者或管理员可见",
        "仅控制其他教师能否选用",
    ]
    found = {token: False for token in tokens}
    for path in dist.rglob("*"):
        if not path.is_file() or path.suffix.lower() not in {".js", ".html"}:
            continue
        text = path.read_text(encoding="utf-8", errors="ignore")
        for token in tokens:
            if token in text:
                found[token] = True
    missing = [token for token, present in found.items() if not present]
    if missing:
        raise core.DeployError("前端制品缺少本次功能标记：" + "、".join(missing))


def validate_artifacts(directory=None):
    directory = Path(directory or core.ARTIFACT_DIR)
    path = directory / "manifest.json"
    if not path.is_file():
        raise core.DeployError(f"缺少制品清单：{path}")
    try:
        manifest = json.loads(path.read_text(encoding="utf-8"))
        if manifest["release"] != core.RELEASE or manifest["version"] != core.VERSION:
            raise core.DeployError("清单 release/version 与本次发布不符")
        if manifest.get("baseRelease") != BASE_RELEASE:
            raise core.DeployError("清单基线 release 不符")
        if manifest.get("databaseChanges") is not True:
            raise core.DeployError("本次发布必须标记数据库迁移")
        if manifest.get("migrations") != MIGRATIONS:
            raise core.DeployError("清单数据库迁移脚本不符")
        if manifest.get("productSql") != core.SQL_NAME:
            raise core.DeployError("清单产品更新 SQL 不符")
        if manifest.get("sql") != SQL_NAMES:
            raise core.DeployError("清单 SQL 顺序不符")
        if set(manifest["files"]) != set(name for name in ARTIFACT_NAMES if name != "manifest.json"):
            raise core.DeployError("清单文件集合不符")
        for name, entry in manifest["files"].items():
            target = directory / name
            if not target.is_file() or target.is_symlink():
                raise core.DeployError(f"缺少制品或制品为链接：{target}")
            if type(entry["bytes"]) is not int or entry["bytes"] <= 0:
                raise core.DeployError(f"制品大小必须为正整数：{name}")
            if not re.fullmatch(r"[0-9a-f]{64}", entry["sha256"]):
                raise core.DeployError(f"SHA-256 格式错误：{name}")
            if target.stat().st_size != entry["bytes"] or sha256_file(target) != entry["sha256"]:
                raise core.DeployError(f"制品大小或 SHA-256 不一致：{name}")
        for name, source in SQL_PATHS.items():
            if (directory / name).read_bytes() != source.read_bytes():
                raise core.DeployError(f"SQL 制品与仓库原文不一致：{name}")
        frontend = manifest["frontend"]
        if (
            frontend["archive"] != "frontend.tar.gz"
            or frontend["archiveBytes"] != manifest["files"]["frontend.tar.gz"]["bytes"]
            or frontend["archiveSha256"] != manifest["files"]["frontend.tar.gz"]["sha256"]
        ):
            raise core.DeployError("前端归档重复字段不一致")
        with tarfile.open(directory / "frontend.tar.gz", "r:gz") as archive:
            names, count, index_sha = set(), 0, None
            for member in archive:
                name = member.name.removeprefix("./")
                if name in ("", ".") and member.isdir():
                    continue
                if (
                    name.startswith("/")
                    or ".." in name.split("/")
                    or "\\" in name
                    or not (member.isfile() or member.isdir())
                    or name in names
                ):
                    raise core.DeployError("前端归档包含不安全或重复路径")
                names.add(name)
                if member.isfile():
                    count += 1
                    if name == "index.html":
                        index_sha = sha256_file_bytes(archive.extractfile(member).read())
            if count != frontend["fileCount"] or index_sha != frontend["indexSha256"]:
                raise core.DeployError("前端归档文件数或首页 SHA-256 不一致")
        return manifest
    except (OSError, ValueError, KeyError, TypeError, tarfile.TarError, zipfile.BadZipFile) as error:
        if isinstance(error, core.DeployError):
            raise
        raise core.DeployError("制品清单或归档不完整/格式错误，请重新生成并核对") from error


def sha256_file_bytes(data):
    import hashlib

    return hashlib.sha256(data).hexdigest()


def package_artifacts(directory=None):
    jar = ROOT / "RuoYi-Vue/ruoyi-admin/target/ruoyi-admin.jar"
    dist = ROOT / "RuoYi-Vue3/dist"
    directory = Path(directory or core.ARTIFACT_DIR)
    if not jar.is_file() or jar.is_symlink() or not (dist / "index.html").is_file():
        raise core.DeployError("打包输入缺失：请先完成后端打包和前端构建")
    for name, source in SQL_PATHS.items():
        if not source.is_file() or source.name != name:
            raise core.DeployError(f"SQL 输入缺失：{name}")
    jar_contains_features(jar)
    dist_contains_features(dist)
    entries = sorted(dist.rglob("*"))
    if any(
        p.relative_to(dist).parts[0].lower() in ("output", "node_modules", ".git")
        for p in entries
    ):
        raise core.DeployError("dist 内含 output/node_modules/.git，拒绝夹带开发产物")
    if any(p.is_symlink() or not (p.is_file() or p.is_dir()) for p in entries):
        raise core.DeployError("dist 中含链接或特殊文件，拒绝归档")
    if directory.resolve().is_relative_to(dist.resolve()):
        raise core.DeployError("制品目录不得位于 dist 内")
    directory.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="classroom-security-", dir=directory.parent) as temp:
        output = Path(temp)
        shutil.copyfile(jar, output / "ruoyi-admin.jar")
        for name, source in SQL_PATHS.items():
            shutil.copyfile(source, output / name)
        with tarfile.open(output / "frontend.tar.gz", "w:gz") as archive:
            for path in entries:
                if path.is_file():
                    archive.add(path, arcname=path.relative_to(dist).as_posix(), recursive=False)
        file_names = ["ruoyi-admin.jar", "frontend.tar.gz", *MIGRATIONS, *SQL_NAMES]
        files = {
            name: {
                "bytes": (output / name).stat().st_size,
                "sha256": sha256_file(output / name),
            }
            for name in file_names
        }
        frontend = {
            "archive": "frontend.tar.gz",
            "archiveBytes": files["frontend.tar.gz"]["bytes"],
            "archiveSha256": files["frontend.tar.gz"]["sha256"],
            "indexSha256": sha256_file(dist / "index.html"),
            "fileCount": sum(p.is_file() for p in entries),
        }
        manifest = {
            "release": core.RELEASE,
            "version": core.VERSION,
            "baseRelease": BASE_RELEASE,
            "createdAt": datetime.now().isoformat(timespec="seconds"),
            "scope": core.TITLE,
            "databaseChanges": True,
            "migrations": MIGRATIONS,
            "productSql": core.SQL_NAME,
            "sql": SQL_NAMES,
            "files": files,
            "frontend": frontend,
        }
        (output / "manifest.json").write_text(
            json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
        )
        validate_artifacts(output)
        if directory.exists():
            raise core.DeployError("制品目录已存在，拒绝覆盖")
        shutil.copytree(output, directory)
    return manifest


def schema_snapshot(client, password, config):
    table_names = ",".join("'" + name + "'" for name in EXPECTED_COLUMNS)
    columns = core.db_query(
        client,
        password,
        f"""
SELECT table_name, column_name
FROM information_schema.columns
WHERE table_schema=DATABASE() AND table_name IN ({table_names})
ORDER BY table_name, ordinal_position;
""",
        config,
    )
    indexes = core.db_query(
        client,
        password,
        f"""
SELECT DISTINCT table_name, index_name
FROM information_schema.statistics
WHERE table_schema=DATABASE() AND table_name IN ({table_names});
""",
        config,
    )
    snapshot = {}
    for table, column in columns:
        snapshot.setdefault(table, {"columns": set(), "indexes": set()})["columns"].add(column)
    for table, index_name in indexes:
        snapshot.setdefault(table, {"columns": set(), "indexes": set()})["indexes"].add(index_name)
    return snapshot


def verify_schema(client, password, config, require_all=False):
    snapshot = schema_snapshot(client, password, config)
    existing = set(snapshot)
    if require_all and existing != set(EXPECTED_COLUMNS):
        raise core.DeployError("本次迁移的 5 张表未全部存在")
    for table in sorted(existing):
        if table not in EXPECTED_COLUMNS:
            raise core.DeployError(f"出现未知目标表：{table}")
        if snapshot[table]["columns"] != EXPECTED_COLUMNS[table]:
            raise core.DeployError(f"{table} 列结构与迁移脚本不一致")
        if require_all and snapshot[table]["indexes"] != EXPECTED_INDEXES[table]:
            raise core.DeployError(f"{table} 索引结构与迁移脚本不一致")
    if require_all:
        return snapshot
    auth_table = "biz_lesson_seat_authorization"
    if auth_table in existing:
        duplicates = core.db_query(
            client,
            password,
            f"""
SELECT COUNT(*) FROM (
  SELECT 1
  FROM {auth_table}
  WHERE local_ip IS NOT NULL AND TRIM(local_ip) <> ''
  GROUP BY lesson_id, dept_id, entry_year, class_code, local_ip
  HAVING COUNT(*) > 1
) duplicated;
""",
            config,
        )
        if not duplicates or duplicates[0][0] != "0":
            raise core.DeployError("授权表存在重复的非空 local_ip，不能补建唯一索引")
    return snapshot


def preflight(client, password, config, require_absent=True, allow_activity=False):
    state = core.current_release(client)
    core.validate_baseline(state)
    if require_absent:
        core.run_checked(
            client,
            (
                f"test ! -e {shlex.quote(core.NEW_RELEASE)} && "
                f"test ! -L {shlex.quote(core.NEW_RELEASE)}"
            ),
            "新release已存在，禁止覆盖",
        )
    core.sudo_bash(client, password, "nginx -t", "Nginx配置检查")
    rows = core.db_query(
        client,
        password,
        f"""
SELECT 'old_published', COUNT(*) FROM biz_platform_update WHERE version_no='{core.OLD_VERSION}' AND status='PUBLISHED';
SELECT 'new_conflict', COUNT(*) FROM biz_platform_update WHERE version_no='{core.VERSION}' AND title<>'{core.TITLE}';
SELECT 'new_count', COUNT(*) FROM biz_platform_update WHERE version_no='{core.VERSION}';
SELECT 'answer5', COUNT(*) FROM biz_student_answer WHERE submit_time>=NOW()-INTERVAL 5 MINUTE;
SELECT 'checkin10', COUNT(*) FROM biz_lesson_checkin WHERE checkin_time>=NOW()-INTERVAL 10 MINUTE;
SELECT 'judging', COUNT(*) FROM biz_programming_submission WHERE status_code IN ('WAITING','JUDGING');
SELECT 'ai', COUNT(*) FROM biz_practical_ai_job WHERE job_status IN ('PENDING','RUNNING','CANCEL_REQUESTED');
SELECT 'county_open', COUNT(*) FROM biz_county_exam WHERE status='1' AND del_flag='0';
""",
        config,
    )
    values = {row[0]: row[1] for row in rows}
    if (
        values.get("old_published") != "1"
        or values.get("new_conflict") != "0"
        or values.get("new_count") not in ("0", "1")
    ):
        raise core.DeployError("产品更新版本门禁未通过")
    if values.get("county_open") != "0":
        raise core.DeployError("存在进行中的区域抽测，停止发布")
    if not allow_activity and any(
        values.get(key) != "0" for key in ("answer5", "checkin10", "judging", "ai")
    ):
        raise core.DeployError("存在课堂活动或后台任务，停止发布")
    verify_schema(client, password, config, require_all=False)
    return {"release": state, "activity": values}


def stage(client, password, manifest):
    core.sudo_bash(
        client,
        password,
        (
            f"set -e; mkdir {shlex.quote(core.NEW_RELEASE)}; "
            f"chown admin2:admin2 {shlex.quote(core.NEW_RELEASE)}"
        ),
        "独占创建新release",
    )
    for name in ("ruoyi-admin.jar", "frontend.tar.gz", "manifest.json", *MIGRATIONS, *SQL_NAMES):
        core.upload_file(client, core.ARTIFACT_DIR / name, f"{core.NEW_RELEASE}/{name}")
    core.sudo_bash(
        client,
        password,
        f"""
set -euo pipefail
mkdir {shlex.quote(core.NEW_BACKEND)} {shlex.quote(core.NEW_FRONTEND)}
cp -a {shlex.quote(core.OLD_BACKEND + '/.')} {shlex.quote(core.NEW_BACKEND + '/')}
cp -a {shlex.quote(core.OLD_FRONTEND + '/.')} {shlex.quote(core.NEW_FRONTEND + '/')}
tar --no-same-owner -xzf {shlex.quote(core.NEW_RELEASE + '/frontend.tar.gz')} -C {shlex.quote(core.NEW_FRONTEND)}
chown -R admin2:admin2 {shlex.quote(core.NEW_RELEASE)}
find {shlex.quote(core.NEW_RELEASE)} -type d -exec chmod 755 {{}} +
find {shlex.quote(core.NEW_RELEASE)} -type f -exec chmod 644 {{}} +
test "$(sha256sum {shlex.quote(core.NEW_FRONTEND + '/index.html')} | cut -d' ' -f1)" = {shlex.quote(manifest['frontend']['indexSha256'])}
test "$(sha256sum {shlex.quote(core.NEW_JAR)} | cut -d' ' -f1)" = {shlex.quote(manifest['files']['ruoyi-admin.jar']['sha256'])}
""",
        "合并静态资源并验证首页/JAR",
    )


def switch(client, password):
    config = core.db_config_path(client)
    migration_sql = MIGRATION_PATH.read_text(encoding="utf-8")
    core.db_query(client, password, "SET SESSION lock_wait_timeout=15;\n" + migration_sql, config)
    verify_schema(client, password, config, require_all=True)
    print("数据库 5 张新表和索引校验通过", flush=True)
    core.sudo_bash(
        client,
        password,
        f"""
set -euo pipefail
grep -qF {shlex.quote(core.OLD_JAR)} {shlex.quote(core.UNIT_PATH)}
grep -qF {shlex.quote(core.OLD_BACKEND)} {shlex.quote(core.UNIT_PATH)}
grep -qF {shlex.quote(core.OLD_FRONTEND)} {shlex.quote(core.SITE_PATH)}
grep -qF 'proxy_set_header X-Forwarded-For $remote_addr;' {shlex.quote(core.SITE_PATH)}
sed -i {shlex.quote('s#' + core.OLD_BACKEND + '#' + core.NEW_BACKEND + '#g;s#' + core.OLD_JAR + '#' + core.NEW_JAR + '#g')} {shlex.quote(core.UNIT_PATH)}
sed -i {shlex.quote('s#' + core.OLD_FRONTEND + '#' + core.NEW_FRONTEND + '#g')} {shlex.quote(core.SITE_PATH)}
nginx -t
systemctl daemon-reload
systemctl restart xueyeceping-130
systemctl reload nginx
""",
        "切换前后端并重启",
        300,
    )


def register_update(client, password, config):
    core.db_query(client, password, core.SQL_PATH.read_text(encoding="utf-8"), config)
    rows = core.db_query(
        client,
        password,
        (
            "SELECT update_id,version_no,title,status "
            f"FROM biz_platform_update WHERE version_no='{core.VERSION}';"
        ),
        config,
    )
    if len(rows) != 1 or rows[0][1:] != [core.VERSION, core.TITLE, "PUBLISHED"]:
        raise core.DeployError("产品更新登记冲突或状态不是PUBLISHED")
    return {
        "updateId": rows[0][0],
        "version": core.VERSION,
        "status": "PUBLISHED",
    }


core.validate_artifacts = validate_artifacts
core.package_artifacts = package_artifacts
core.preflight = preflight
core.stage = stage
core.switch = switch
core.register_update = register_update


if __name__ == "__main__":
    try:
        raise SystemExit(core.main())
    except core.DeployError as exc:
        print(str(exc), file=sys.stderr)
        raise SystemExit(1)
    except Exception:
        print("课堂安全发布失败（认证及原始远程异常已隐藏）", file=sys.stderr)
        raise SystemExit(1)
