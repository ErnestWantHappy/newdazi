"""发布 1.30.128 区域抽测下载提速与防卡顿稳定性优化。

本次发布前后端（后端修改 ResourceAccessService 消除题目素材下载全表慢 SQL，
前端抽测页暂停机位助手轮询并优化素材下载与作品上传防卡死）及产品更新登记，无 DDL 迁移。
失败时恢复旧前后端配置并撤下产品更新，不回灌整库。
"""
from __future__ import annotations

import hashlib
import io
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

core.RELEASE = "20261214_county_exam_perf_resilience_v1"
core.VERSION = "1.30.128"
core.OLD_VERSION = "1.30.127"
core.FRONTEND_VERSION = "1.30.127"
core.TITLE = "区域抽测下载提速与防卡顿稳定性优化"
releases = "/data/apps/xueyeceping/releases/"
core.OLD_FRONTEND = releases + "20261214_county_exam_html_preview_v1/frontend"
core.OLD_JAR = releases + "20261208_password_lock_label_v1/ruoyi-admin.jar"
core.OLD_BACKEND = releases + "20261208_password_lock_label_v1/backend"
core.NEW_RELEASE = releases + core.RELEASE
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.OLD_JAR_SHA = "e38cb0e418b61aaec774f06de0612b61ddf4aead6fe84e5e6059ac2484f92a79"
core.OLD_INDEX_SHA = "6605887a9b7c4973169fca21bc093a2bf1abe920d591d053481e540ed3a60e34"
core.ARTIFACT_DIR = ROOT / "output/release-20261214-county-exam-perf-resilience-130"
core.SQL_NAME = "platform_update_1_30_128_20261214.sql"
core.SQL_PATH = ROOT / "sql" / core.SQL_NAME
core.remote130 = remote130

MIGRATIONS = []
SQL_NAMES = [core.SQL_NAME]
SQL_PATHS = {name: ROOT / "sql" / name for name in SQL_NAMES}
ARTIFACT_NAMES = ("ruoyi-admin.jar", "frontend.tar.gz", "manifest.json", *SQL_NAMES)


def sha256_file(path):
    return core.sha256_file(path)


def jar_contains_features(jar):
    """确认 fat jar 内包含优化后的 ResourceAccessService 与既有 PasswordSecurityService。"""
    required_classes = {
        "com/ruoyi/business/service/ResourceAccessService.class",
        "com/ruoyi/business/service/PasswordSecurityService.class",
    }
    required_text = [
        b"resolveIndexedStudentAnswerId",
        b"isNormalizedPageImageResource",
    ]
    with zipfile.ZipFile(jar) as outer:
        nested_name = next(
            (
                name
                for name in outer.namelist()
                if name.startswith("BOOT-INF/lib/ruoyi-business-") and name.endswith(".jar")
            ),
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
        body = inner.read("com/ruoyi/business/service/ResourceAccessService.class")
    missing_text = [
        text.decode("utf-8", "replace") for text in required_text if text not in body
    ]
    if missing_text:
        raise core.DeployError("JAR ResourceAccessService 校验失败：" + "；".join(missing_text))


def dist_contains_features(dist):
    tokens = [
        "素材已开始下载",
        "上传超时",
        "html-work-frame",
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
        raise core.DeployError("前端制品缺少抽测优化标记：" + "、".join(missing))


def validate_artifacts(directory=None):
    directory = Path(directory or core.ARTIFACT_DIR)
    path = directory / "manifest.json"
    if not path.is_file():
        raise core.DeployError(f"缺少制品清单：{path}")
    try:
        manifest = json.loads(path.read_text(encoding="utf-8"))
        if manifest["release"] != core.RELEASE or manifest["version"] != core.VERSION:
            raise core.DeployError("清单 release/version 与本次发布不符")
        if manifest.get("baseRelease") != "20261214_county_exam_html_preview_v1":
            raise core.DeployError("清单基线 release 不符")
        if manifest.get("migrations") != MIGRATIONS:
            raise core.DeployError("本次发布不得包含数据库迁移")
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
    with tempfile.TemporaryDirectory(prefix="county-exam-perf-", dir=directory.parent) as temp:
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
            "baseRelease": "20261214_county_exam_html_preview_v1",
            "createdAt": datetime.now().isoformat(timespec="seconds"),
            "scope": core.TITLE,
            "databaseChanges": False,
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
            (
                f"test ! -e {core.shlex.quote(core.NEW_RELEASE)} && "
                f"test ! -L {core.shlex.quote(core.NEW_RELEASE)}"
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
            f"set -e; mkdir {core.shlex.quote(core.NEW_RELEASE)}; "
            f"chown admin2:admin2 {core.shlex.quote(core.NEW_RELEASE)}"
        ),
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


def switch(client, password):
    core.sudo_bash(
        client,
        password,
        f"""
set -euo pipefail
grep -qF {core.shlex.quote(core.OLD_JAR)} {core.shlex.quote(core.UNIT_PATH)}
grep -qF {core.shlex.quote(core.OLD_BACKEND)} {core.shlex.quote(core.UNIT_PATH)}
grep -qF {core.shlex.quote(core.OLD_FRONTEND)} {core.shlex.quote(core.SITE_PATH)}
grep -qF 'proxy_set_header X-Forwarded-For $remote_addr;' {core.shlex.quote(core.SITE_PATH)}
sed -i {core.shlex.quote('s#' + core.OLD_BACKEND + '#' + core.NEW_BACKEND + '#g;s#' + core.OLD_JAR + '#' + core.NEW_JAR + '#g')} {core.shlex.quote(core.UNIT_PATH)}
sed -i {core.shlex.quote('s#' + core.OLD_FRONTEND + '#' + core.NEW_FRONTEND + '#g')} {core.shlex.quote(core.SITE_PATH)}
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
        print("区域抽测优化发布失败（认证及原始远程异常已隐藏）", file=sys.stderr)
        raise SystemExit(1)
