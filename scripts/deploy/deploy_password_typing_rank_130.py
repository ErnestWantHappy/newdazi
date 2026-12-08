"""发布 1.30.124 教师端密码安全、自由分组与课堂打字榜。

数据库只执行两份已验收的增量 SQL；失败时恢复旧前后端配置并撤下产品更新，
不回灌整库。实时打字榜依赖 Redis，不需要额外数据库迁移。
"""
from __future__ import annotations

import hashlib
import json
import re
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

core.RELEASE = "20261208_password_typing_rank_v1"
core.VERSION = "1.30.124"
core.OLD_VERSION = "1.30.123"
core.FRONTEND_VERSION = "1.30.123"
core.TITLE = "教师端密码安全、自由分组与课堂打字榜"
releases = "/data/apps/xueyeceping/releases/"
core.OLD_FRONTEND = releases + "20261208_companion_proxy_v1/frontend"
core.OLD_JAR = releases + "20261208_companion_proxy_v1/ruoyi-admin.jar"
# systemd 当前 WorkingDirectory 仍是该目录，切换时一并迁到新 release。
core.OLD_BACKEND = releases + "20261207_county_exam_html_v1/backend"
core.NEW_RELEASE = releases + core.RELEASE
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.OLD_JAR_SHA = "702aeca5df23de0b0c7ce3a4d6fd06fc558692310ae363b2f2e7f4d3f6b8d135"
core.OLD_INDEX_SHA = "a9aed2332c34d1e1c35a57959ae11249ff86c92b06e06c8d535c9598f92eaa1d"
core.ARTIFACT_DIR = ROOT / "output/release-20261208-password-typing-rank-130"
core.SQL_NAME = "platform_update_1_30_124_20261208.sql"
core.SQL_PATH = ROOT / "sql" / core.SQL_NAME
core.remote130 = remote130

MIGRATIONS = [
    "student_password_security_v1.sql",
    "typing_rank_history_v1.sql",
]
SQL_NAMES = MIGRATIONS + [core.SQL_NAME]
SQL_PATHS = {name: ROOT / "sql" / name for name in SQL_NAMES}
ARTIFACT_NAMES = ("ruoyi-admin.jar", "frontend.tar.gz", "manifest.json", *SQL_NAMES)


def sha256_file(path):
    return core.sha256_file(path)


def jar_contains_business_features(jar):
    """确认 fat jar 内确含本次新增类与核心业务文案。"""
    required_classes = {
        "com/ruoyi/business/controller/PasswordSecurityController.class",
        "com/ruoyi/business/controller/TypingRankStudentController.class",
        "com/ruoyi/business/controller/TypingRankTeacherController.class",
        "com/ruoyi/business/service/PasswordSecurityService.class",
        "com/ruoyi/business/service/TypingHistoryService.class",
        "com/ruoyi/business/service/TypingRankService.class",
    }
    required_text = [
        "当前班级已关闭学生自助修改密码".encode(),
        "本节课未开启打字实时榜".encode(),
    ]
    with zipfile.ZipFile(jar) as outer:
        nested_name = next(
            (name for name in outer.namelist()
             if name.startswith("BOOT-INF/lib/ruoyi-business-") and name.endswith(".jar")),
            None,
        )
        if not nested_name:
            raise core.DeployError("JAR 中缺少 ruoyi-business 业务包")
        nested_bytes = outer.read(nested_name)
    with zipfile.ZipFile(__import__("io").BytesIO(nested_bytes)) as inner:
        names = set(inner.namelist())
        missing = sorted(required_classes - names)
        if missing:
            raise core.DeployError("JAR 缺少本次新增类：" + ", ".join(missing))
        body = b"".join(inner.read(name) for name in required_classes)
    missing_text = [text.decode("utf-8", "replace") for text in required_text if text not in body]
    if missing_text:
        raise core.DeployError("JAR 业务字符串校验失败：" + "；".join(missing_text))


def dist_contains_features(dist):
    tokens = ["重置成员密码", "打字争霸榜", "按小组组数", "密码安全"]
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
        raise core.DeployError("前端制品缺少功能文案：" + "、".join(missing))


def validate_artifacts(directory=None):
    directory = Path(directory or core.ARTIFACT_DIR)
    path = directory / "manifest.json"
    if not path.is_file():
        raise core.DeployError(f"缺少制品清单：{path}")
    try:
        manifest = json.loads(path.read_text(encoding="utf-8"))
        if manifest["release"] != core.RELEASE or manifest["version"] != core.VERSION:
            raise core.DeployError("清单 release/version 与本次发布不符")
        if manifest.get("baseRelease") != "20261208_companion_proxy_v1":
            raise core.DeployError("清单基线 release 不符")
        if manifest.get("migrations") != MIGRATIONS or manifest.get("productSql") != core.SQL_NAME:
            raise core.DeployError("清单 SQL 分类不符")
        if manifest.get("sql") != SQL_NAMES:
            raise core.DeployError("清单 SQL 顺序不符")
        if set(manifest["files"]) != set(n for n in ARTIFACT_NAMES if n != "manifest.json"):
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
                        index_sha = hashlib.sha256(archive.extractfile(member).read()).hexdigest()
            if count != frontend["fileCount"] or index_sha != frontend["indexSha256"]:
                raise core.DeployError("前端归档文件数或首页 SHA-256 不一致")
        return manifest
    except (OSError, ValueError, KeyError, TypeError, tarfile.TarError, zipfile.BadZipFile) as error:
        if isinstance(error, core.DeployError):
            raise
        raise core.DeployError("制品清单或归档不完整/格式错误，请重新生成并核对") from error


def package_artifacts(directory=None):
    jar = ROOT / "RuoYi-Vue/ruoyi-admin/target/ruoyi-admin.jar"
    dist = ROOT / "RuoYi-Vue3/dist"
    directory = Path(directory or core.ARTIFACT_DIR)
    if not jar.is_file() or jar.is_symlink() or not (dist / "index.html").is_file():
        raise core.DeployError("打包输入缺失：请先完成后端打包和前端构建")
    for name, source in SQL_PATHS.items():
        if not source.is_file() or source.name != name:
            raise core.DeployError(f"SQL 输入缺失：{name}")
    jar_contains_business_features(jar)
    dist_contains_features(dist)
    entries = sorted(dist.rglob("*"))
    if any(p.relative_to(dist).parts[0].lower() in ("output", "node_modules", ".git") for p in entries):
        raise core.DeployError("dist 内含 output/node_modules/.git，拒绝夹带开发产物")
    if any(p.is_symlink() or not (p.is_file() or p.is_dir()) for p in entries):
        raise core.DeployError("dist 中含链接或特殊文件，拒绝归档")
    if directory.resolve().is_relative_to(dist.resolve()):
        raise core.DeployError("制品目录不得位于 dist 内")
    directory.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="password-rank-package-", dir=directory.parent) as temp:
        output = Path(temp)
        shutil.copyfile(jar, output / "ruoyi-admin.jar")
        for name, source in SQL_PATHS.items():
            shutil.copyfile(source, output / name)
        with tarfile.open(output / "frontend.tar.gz", "w:gz") as archive:
            for path in entries:
                if path.is_file():
                    archive.add(path, arcname=path.relative_to(dist).as_posix(), recursive=False)
        file_names = ["ruoyi-admin.jar", "frontend.tar.gz", *SQL_NAMES]
        files = {
            name: {"bytes": (output / name).stat().st_size, "sha256": sha256_file(output / name)}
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
            "baseRelease": "20261208_companion_proxy_v1",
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


def preflight(client, password, config, require_absent=True, allow_activity=False):
    state = core.current_release(client)
    core.validate_baseline(state)
    if require_absent:
        core.run_checked(
            client,
            f"test ! -e {core.shlex.quote(core.NEW_RELEASE)} && test ! -L {core.shlex.quote(core.NEW_RELEASE)}",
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
SELECT 'password_policy', COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='biz_class_password_policy';
SELECT 'password_audit', COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='biz_password_change_audit';
SELECT 'password_event', COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='biz_password_risk_event';
SELECT 'password_read', COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='biz_password_risk_read';
SELECT 'typing_record', COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='biz_typing_submit_record';
SELECT 'typing_rank_enabled', COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='biz_lesson_assignment' AND column_name='typing_rank_enabled';
SELECT 'answer5', COUNT(*) FROM biz_student_answer WHERE submit_time>=NOW()-INTERVAL 5 MINUTE;
SELECT 'checkin10', COUNT(*) FROM biz_lesson_checkin WHERE checkin_time>=NOW()-INTERVAL 10 MINUTE;
SELECT 'judging', COUNT(*) FROM biz_programming_submission WHERE status_code IN ('WAITING','JUDGING');
SELECT 'ai', COUNT(*) FROM biz_practical_ai_job WHERE job_status IN ('PENDING','RUNNING','CANCEL_REQUESTED');
""",
        config,
    )
    values = {row[0]: row[1] for row in rows}
    if values.get("old_published") != "1" or values.get("new_conflict") != "0" or values.get("new_count") not in ("0", "1"):
        raise core.DeployError("产品更新版本门禁未通过")
    schema_keys = (
        "password_policy",
        "password_audit",
        "password_event",
        "password_read",
        "typing_record",
        "typing_rank_enabled",
    )
    if require_absent and any(values.get(key) != "0" for key in schema_keys):
        raise core.DeployError("目标库已存在部分新结构，停止发布并人工核对")
    if not require_absent and any(values.get(key) != "1" for key in schema_keys):
        raise core.DeployError("增量 SQL 执行后结构回读不完整")
    if not allow_activity and any(values.get(k) != "0" for k in ("answer5", "checkin10", "judging", "ai")):
        raise core.DeployError("存在课堂活动或后台任务，停止发布")
    return {"release": state, "activity": values, "schema": {key: values.get(key) for key in schema_keys}}


def verify_schema(client, password, config):
    rows = core.db_query(
        client,
        password,
        """
SELECT 'password_policy_columns', COUNT(*) FROM information_schema.columns
 WHERE table_schema=DATABASE() AND table_name='biz_class_password_policy'
   AND column_name IN ('dept_id','entry_year','class_code','locked','update_by','update_time');
SELECT 'password_audit_columns', COUNT(*) FROM information_schema.columns
 WHERE table_schema=DATABASE() AND table_name='biz_password_change_audit'
   AND column_name IN ('request_ip','direct_ip','proxy_trusted','seat_device_id','risk_event_id');
SELECT 'password_event_columns', COUNT(*) FROM information_schema.columns
 WHERE table_schema=DATABASE() AND table_name='biz_password_risk_event'
   AND column_name IN ('source_type','source_key','target_count','target_students_json','status');
SELECT 'typing_record_columns', COUNT(*) FROM information_schema.columns
 WHERE table_schema=DATABASE() AND table_name='biz_typing_submit_record'
   AND column_name IN ('student_id','lesson_id','question_id','content_hash','typing_speed','submit_time');
SELECT 'typing_rank_enabled', COUNT(*) FROM information_schema.columns
 WHERE table_schema=DATABASE() AND table_name='biz_lesson_assignment' AND column_name='typing_rank_enabled';
""",
        config,
    )
    values = {row[0]: row[1] for row in rows}
    expected = {
        "password_policy_columns": "6",
        "password_audit_columns": "5",
        "password_event_columns": "5",
        "typing_record_columns": "6",
        "typing_rank_enabled": "1",
    }
    if values != expected:
        raise core.DeployError("增量 SQL 关键列回读不一致：" + json.dumps(values, ensure_ascii=False))


def stage(client, password, manifest):
    core.sudo_bash(
        client,
        password,
        f"set -e; mkdir {core.shlex.quote(core.NEW_RELEASE)}; chown admin2:admin2 {core.shlex.quote(core.NEW_RELEASE)}",
        "独占创建新release",
    )
    for name in ("ruoyi-admin.jar", "frontend.tar.gz", "manifest.json", *SQL_NAMES):
        core.upload_file(client, core.ARTIFACT_DIR / name, f"{core.NEW_RELEASE}/{name}")
    core.sudo_bash(
        client,
        password,
        f"""
set -euo pipefail
mkdir {core.shlex.quote(core.NEW_BACKEND)} {core.shlex.quote(core.NEW_FRONTEND)}
cp -a {core.shlex.quote(core.OLD_BACKEND + '/.')} {core.shlex.quote(core.NEW_BACKEND + '/')}
cp -a {core.shlex.quote(core.OLD_FRONTEND + '/.')} {core.shlex.quote(core.NEW_FRONTEND + '/')}
tar --no-same-owner -xzf {core.shlex.quote(core.NEW_RELEASE + '/frontend.tar.gz')} -C {core.shlex.quote(core.NEW_FRONTEND)}
chown -R admin2:admin2 {core.shlex.quote(core.NEW_RELEASE)}
find {core.shlex.quote(core.NEW_RELEASE)} -type d -exec chmod 755 {{}} +
find {core.shlex.quote(core.NEW_RELEASE)} -type f -exec chmod 644 {{}} +
test "$(sha256sum {core.shlex.quote(core.NEW_FRONTEND + '/index.html')} | cut -d' ' -f1)" = {core.shlex.quote(manifest['frontend']['indexSha256'])}
test "$(sha256sum {core.shlex.quote(core.NEW_JAR)} | cut -d' ' -f1)" = {core.shlex.quote(manifest['files']['ruoyi-admin.jar']['sha256'])}
""",
        "合并静态资源并验证首页/JAR",
    )
    config = core.db_config_path(client)
    for name in MIGRATIONS:
        core.db_query(client, password, SQL_PATHS[name].read_text(encoding="utf-8"), config)
    verify_schema(client, password, config)


def switch(client, password):
    core.sudo_bash(
        client,
        password,
        f"""
set -euo pipefail
grep -qF {core.shlex.quote(core.OLD_JAR)} {core.shlex.quote(core.UNIT_PATH)}
grep -qF {core.shlex.quote(core.OLD_BACKEND)} {core.shlex.quote(core.UNIT_PATH)}
grep -qF {core.shlex.quote(core.OLD_FRONTEND)} {core.shlex.quote(core.SITE_PATH)}
sed -i {core.shlex.quote('s#' + core.OLD_BACKEND + '#' + core.NEW_BACKEND + '#g;s#' + core.OLD_JAR + '#' + core.NEW_JAR + '#g')} {core.shlex.quote(core.UNIT_PATH)}
sed -i {core.shlex.quote('s#' + core.OLD_FRONTEND + '#' + core.NEW_FRONTEND + '#g')} {core.shlex.quote(core.SITE_PATH)}
sed -i 's#proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;#proxy_set_header X-Forwarded-For $remote_addr;#g' {core.shlex.quote(core.SITE_PATH)}
grep -qF 'proxy_set_header X-Forwarded-For $remote_addr;' {core.shlex.quote(core.SITE_PATH)}
nginx -t
systemctl daemon-reload
systemctl restart xueyeceping-130
systemctl reload nginx
""",
        "切换前后端、收紧代理来源头并重启",
        300,
    )


def register_update(client, password, config):
    core.db_query(client, password, core.SQL_PATH.read_text(encoding="utf-8"), config)
    rows = core.db_query(
        client,
        password,
        f"SELECT update_id,version_no,title,status FROM biz_platform_update WHERE version_no='{core.VERSION}';",
        config,
    )
    if len(rows) != 1 or rows[0][1:] != [core.VERSION, core.TITLE, "PUBLISHED"]:
        raise core.DeployError("产品更新登记冲突或状态不是PUBLISHED")
    return {"updateId": rows[0][0], "version": core.VERSION, "status": "PUBLISHED"}


core.validate_artifacts = validate_artifacts
core.package_artifacts = package_artifacts
core.preflight = preflight
core.stage = stage
core.switch = switch
core.register_update = register_update


if __name__ == "__main__":
    sys.exit(core.main())
