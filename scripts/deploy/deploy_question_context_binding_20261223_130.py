"""发布 1.30.134 班级题集稳定绑定、三表题库导入与情境选择题随机出题。

本次同时发布前后端并执行两份幂等 DDL 迁移：
1. sql/lesson_class_question_binding_v1.sql（班级题集稳定绑定）
2. sql/question_context_binding_v1.sql（轻量情境分组绑定）
先完成整库备份、制品校验和旧版本门禁，再执行迁移并切换。
失败时自动恢复旧前后端配置并撤下产品更新，不回灌整库，新增表列保留。
"""
from __future__ import annotations

import hashlib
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

core.RELEASE = "20261223_question_context_binding_v1"
core.VERSION = "1.30.134"
core.OLD_VERSION = "1.30.133"
core.FRONTEND_VERSION = "1.30.133"
core.TITLE = "班级题集稳定绑定、三表题库导入与情境选择题随机出题"
releases = "/data/apps/xueyeceping/releases/"
BASE_RELEASE = "20261218_seat_guard_typing_v1"
core.OLD_FRONTEND = releases + BASE_RELEASE + "/frontend"
core.OLD_JAR = releases + BASE_RELEASE + "/ruoyi-admin.jar"
core.OLD_BACKEND = releases + BASE_RELEASE + "/backend"
core.NEW_RELEASE = releases + core.RELEASE
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.OLD_JAR_SHA = "4b02a412f317a53603bd1bac66c2de4c2833c59a107a15b7d94fac7e1b3ebbda"
core.OLD_INDEX_SHA = "a3a920cb6195f86484c92bfcd240965ec4df306ee87268a52ee7076fc619f31d"
core.ARTIFACT_DIR = ROOT / "output/release-20261223-question-context-binding-130"
core.SQL_NAME = "platform_update_1_30_134_20261223.sql"
core.SQL_PATH = ROOT / "sql" / core.SQL_NAME
core.remote130 = remote130

MIGRATIONS = [
    "lesson_class_question_binding_v1.sql",
    "question_context_binding_v1.sql",
]
SQL_NAMES = [core.SQL_NAME]
SQL_PATHS = {
    **{name: ROOT / "sql" / name for name in MIGRATIONS},
    core.SQL_NAME: core.SQL_PATH,
}
ARTIFACT_NAMES = ("ruoyi-admin.jar", "frontend.tar.gz", "manifest.json", *MIGRATIONS, *SQL_NAMES)

BACKEND_SOURCES = (
    ROOT / "RuoYi-Vue/ruoyi-business/src/main/java/com/ruoyi/business/service/LessonClassQuestionBindingService.java",
    ROOT / "RuoYi-Vue/ruoyi-business/src/main/java/com/ruoyi/business/controller/QuestionContextController.java",
    ROOT / "RuoYi-Vue/ruoyi-business/src/main/java/com/ruoyi/business/utils/QuestionGroupShuffleUtil.java",
    ROOT / "RuoYi-Vue/ruoyi-business/src/main/java/com/ruoyi/business/service/QuestionWorkbookReader.java",
    ROOT / "RuoYi-Vue/ruoyi-business/src/main/java/com/ruoyi/business/service/QuestionWorkbookWriter.java",
    ROOT / "RuoYi-Vue/ruoyi-business/src/main/java/com/ruoyi/business/service/QuestionImportService.java",
)
FRONTEND_SOURCES = (
    ROOT / "RuoYi-Vue3/src/utils/questionGroupShuffle.js",
    ROOT / "RuoYi-Vue3/src/views/business/question/components/QuestionImportPreview.vue",
    ROOT / "RuoYi-Vue3/src/views/business/lesson/designer.vue",
    ROOT / "RuoYi-Vue3/src/views/business/countyExam/examDesigner.vue",
    ROOT / "RuoYi-Vue3/src/views/student/index.vue",
    ROOT / "RuoYi-Vue3/src/views/student/countyExam.vue",
)


def sha256_file(path):
    return core.sha256_file(path)


def _read_inner_jar(outer, prefix):
    nested_name = next(
        (name for name in outer.namelist() if name.startswith(prefix) and name.endswith(".jar")),
        None,
    )
    if not nested_name:
        raise core.DeployError(f"JAR 中缺少依赖包：{prefix}*.jar")
    return zipfile.ZipFile(io.BytesIO(outer.read(nested_name)))


def jar_contains_features(jar):
    with zipfile.ZipFile(jar) as outer:
        with _read_inner_jar(outer, "BOOT-INF/lib/ruoyi-business-") as biz_jar:
            biz_names = set(biz_jar.namelist())
            for req in (
                "com/ruoyi/business/service/LessonClassQuestionBindingService.class",
                "com/ruoyi/business/controller/QuestionContextController.class",
                "com/ruoyi/business/service/QuestionContextService.class",
                "com/ruoyi/business/utils/QuestionGroupShuffleUtil.class",
                "com/ruoyi/business/service/QuestionWorkbookReader.class",
                "com/ruoyi/business/service/QuestionWorkbookWriter.class",
            ):
                if req not in biz_names:
                    raise core.DeployError("JAR 缺少业务类：" + req)
            writer_bytes = biz_jar.read("com/ruoyi/business/service/QuestionWorkbookWriter.class")
            for marker in ("情境组号(同表分组用)", "打字时长(分钟,留空自动算)"):
                if marker.encode("utf-8") not in writer_bytes:
                    raise core.DeployError(f"JAR QuestionWorkbookWriter 缺少标记：{marker}")


def dist_contains_features(dist):
    required_tokens = [
        "共用情境材料",
        "绑定共用情境",
        "randomContextCount",
    ]
    found = {token: False for token in required_tokens}
    for path in dist.rglob("*"):
        if not path.is_file() or path.suffix.lower() not in {".js", ".html", ".css"}:
            continue
        text = path.read_text(encoding="utf-8", errors="ignore")
        for token in required_tokens:
            if token in text:
                found[token] = True
    missing = [token for token, present in found.items() if not present]
    if missing:
        raise core.DeployError("前端制品缺少功能标记：" + "、".join(missing))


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
        if manifest.get("migrations") != MIGRATIONS:
            raise core.DeployError("清单 migrations 与预期不符")
        if manifest.get("productSql") != core.SQL_NAME:
            raise core.DeployError("清单产品更新 SQL 不符")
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
    for source in BACKEND_SOURCES:
        if not source.is_file():
            raise core.DeployError(f"缺少本轮后端源码：{source.name}")
        if source.stat().st_mtime > jar.stat().st_mtime:
            raise core.DeployError(f"后端 jar 早于源码 {source.name}，请重新打包后再发布")
    for source in FRONTEND_SOURCES:
        if not source.is_file():
            raise core.DeployError(f"缺少本轮前端源码：{source.name}")
        if source.stat().st_mtime > (dist / "index.html").stat().st_mtime:
            raise core.DeployError(f"前端 dist 早于源码 {source.name}，请重新构建后再发布")
    jar_contains_features(jar)
    dist_contains_features(dist)
    entries = sorted(dist.rglob("*"))
    if any(p.relative_to(dist).parts[0].lower() in ("output", "node_modules", ".git") for p in entries):
        raise core.DeployError("dist 内含 output/node_modules/.git，拒绝夹带开发产物")
    if any(p.is_symlink() or not (p.is_file() or p.is_dir()) for p in entries):
        raise core.DeployError("dist 中含链接或特殊文件，拒绝归档")
    if directory.resolve().is_relative_to(dist.resolve()):
        raise core.DeployError("制品目录不得位于 dist 内")
    directory.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="question-context-binding-", dir=directory.parent) as temp:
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


def verify_migrations(client, password, config):
    rows = core.db_query(
        client,
        password,
        """
SELECT table_name, column_name
FROM information_schema.columns
WHERE table_schema=DATABASE()
  AND (
    table_name IN ('biz_lesson_class_question','biz_lesson_class_question_migration','biz_question_context')
    OR (table_name='biz_question' AND column_name IN ('context_id','context_order'))
    OR (table_name='biz_lesson' AND column_name='random_context_count')
    OR (table_name='biz_county_exam' AND column_name='random_context_count')
    OR (table_name='biz_county_exam_paper_question' AND column_name IN ('context_id','context_order','context_content','context_media_json'))
  );
""",
        config,
    )
    found = {(r[0], r[1]) for r in rows}
    required = {
        ("biz_lesson_class_question", "id"),
        ("biz_lesson_class_question", "locked_at"),
        ("biz_lesson_class_question_migration", "batch"),
        ("biz_question_context", "context_id"),
        ("biz_question_context", "content"),
        ("biz_question_context", "media_json"),
        ("biz_question", "context_id"),
        ("biz_question", "context_order"),
        ("biz_lesson", "random_context_count"),
        ("biz_county_exam", "random_context_count"),
        ("biz_county_exam_paper_question", "context_id"),
        ("biz_county_exam_paper_question", "context_order"),
        ("biz_county_exam_paper_question", "context_content"),
        ("biz_county_exam_paper_question", "context_media_json"),
    }
    missing = sorted(required - found)
    if missing:
        raise core.DeployError(f"数据库迁移校验缺少列/表：{missing}")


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
        values.get(k) != "0" for k in ("answer5", "checkin10", "judging", "ai")
    ):
        raise core.DeployError("存在课堂活动或后台任务，停止发布")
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
    for name in MIGRATIONS:
        remote_sql = f"{core.NEW_RELEASE}/{name}"
        print(f"执行幂等迁移：{name}", flush=True)
        core.sudo_bash(
            client,
            password,
            f"""
set -euo pipefail
cfg={shlex.quote(config)}
u=$(awk '/username:/{{print $2; exit}}' "$cfg" | tr -d '"')
p=$(awk '/password:/{{print $2; exit}}' "$cfg" | tr -d '"')
umask 077
printf '[client]\\nuser=%s\\npassword=%s\\nhost=127.0.0.1\\n' "$u" "$p" >/tmp/.xyc-my.cnf
trap 'rm -f /tmp/.xyc-my.cnf' EXIT
mysql --defaults-extra-file=/tmp/.xyc-my.cnf --default-character-set=utf8mb4 ry-vue < {shlex.quote(remote_sql)}
""",
            f"执行迁移 {name}",
            300,
        )
    verify_migrations(client, password, config)
    print("数据库两份迁移及列索引回读校验通过", flush=True)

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
    except Exception as exc:
        print(f"1.30.134 发布失败：{type(exc).__name__}", file=sys.stderr)
        raise SystemExit(1)
