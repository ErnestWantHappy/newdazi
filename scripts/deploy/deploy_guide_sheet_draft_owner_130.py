"""1.30.120 纯前端发布：修复电子导学单草稿归属判断拿不到模板 ID。

只切换 Nginx 前端目录，不重启后端、不改 systemd；产品更新 SQL 仅登记
biz_platform_update，不包含表结构变更。失败时自动恢复 Nginx 配置。
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import shlex
import shutil
import sys
import tarfile
import tempfile
import time
from datetime import datetime
from pathlib import Path

import deploy_flowchart_submit_fix_130 as core

core.RELEASE = "20261207_guide_sheet_draft_owner_v1"
core.VERSION = "1.30.120"
core.OLD_VERSION = "1.30.119"
core.FRONTEND_VERSION = "1.30.119"
core.TITLE = "电子导学单草稿归属判断修复"
core.NEW_RELEASE = f"/data/apps/xueyeceping/releases/{core.RELEASE}"
core.NEW_JAR = f"{core.NEW_RELEASE}/ruoyi-admin.jar"
core.NEW_BACKEND = f"{core.NEW_RELEASE}/backend"
core.NEW_FRONTEND = f"{core.NEW_RELEASE}/frontend"
core.OLD_FRONTEND = "/data/apps/xueyeceping/releases/20261207_grading_fullscreen_dialog_v1/frontend"
core.OLD_BACKEND = "/data/apps/xueyeceping/releases/20261207_county_exam_html_v1/backend"
core.OLD_JAR = "/data/apps/xueyeceping/releases/20261207_county_exam_html_v1/ruoyi-admin.jar"
core.OLD_JAR_SHA = "5bbe8cfc588ac99e61dbb236e991a2d9183a8993db2fbaa3512b640e5c9c4ddf"
core.OLD_INDEX_SHA = "4c37249e448282e1ae1866a06ca808c5c282ddbddde9d6d1e1e1404958a58fe7"
core.ARTIFACT_DIR = core.ROOT / "output/release-20261207-guide-sheet-draft-owner-130"
core.SQL_NAME = "platform_update_1_30_120_20261207.sql"
core.SQL_PATH = core.ROOT / "sql" / core.SQL_NAME

OLD_RELEASE = "/data/apps/xueyeceping/releases/20261207_grading_fullscreen_dialog_v1"
REMOTE130 = None


def package_artifacts(directory=None):
    dist = core.ROOT / "RuoYi-Vue3/dist"
    directory = Path(directory or core.ARTIFACT_DIR)
    if not (dist / "index.html").is_file():
        raise core.DeployError("缺少前端构建产物 dist/index.html")
    if not core.SQL_PATH.is_file():
        raise core.DeployError("缺少产品更新 SQL")
    if directory.exists():
        raise core.DeployError("制品目录已存在，拒绝覆盖")
    entries = sorted(dist.rglob("*"))
    if any(p.relative_to(dist).parts[0].lower() in ("output", "node_modules", ".git") for p in entries):
        raise core.DeployError("dist 内含 output/node_modules/.git，拒绝夹带开发产物")
    if any(p.is_symlink() or not (p.is_file() or p.is_dir()) for p in entries):
        raise core.DeployError("dist 中含链接或特殊文件，拒绝归档")
    directory.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="guide-sheet-owner-package-", dir=directory.parent) as temp:
        output = Path(temp)
        with tarfile.open(output / "frontend.tar.gz", "w:gz") as archive:
            for path in entries:
                if path.is_file():
                    archive.add(path, arcname=path.relative_to(dist).as_posix(), recursive=False)
        shutil.copyfile(core.SQL_PATH, output / core.SQL_NAME)
        files = {
            name: {"bytes": (output / name).stat().st_size, "sha256": core.sha256_file(output / name)}
            for name in ("frontend.tar.gz", core.SQL_NAME)
        }
        frontend = {
            "archive": "frontend.tar.gz",
            "archiveBytes": files["frontend.tar.gz"]["bytes"],
            "archiveSha256": files["frontend.tar.gz"]["sha256"],
            "indexSha256": core.sha256_file(dist / "index.html"),
            "fileCount": sum(p.is_file() for p in entries)
        }
        manifest = {
            "release": core.RELEASE,
            "version": core.VERSION,
            "baseRelease": "20261207_grading_fullscreen_dialog_v1",
            "createdAt": datetime.now().isoformat(timespec="seconds"),
            "scope": core.TITLE,
            "databaseChanges": False,
            "sql": [core.SQL_NAME],
            "files": files,
            "frontend": frontend,
            "backendJar": {
                "unchanged": True,
                "path": core.OLD_JAR,
                "bytes": 108392035,
                "sha256": core.OLD_JAR_SHA
            }
        }
        (output / "manifest.json").write_text(
            json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        validate_artifacts(output)
        shutil.copytree(output, directory)
    return manifest


def validate_artifacts(directory=None):
    directory = Path(directory or core.ARTIFACT_DIR)
    path = directory / "manifest.json"
    if not path.is_file():
        raise core.DeployError(f"缺少制品清单：{path}")
    try:
        manifest = json.loads(path.read_text(encoding="utf-8"))
        if manifest["release"] != core.RELEASE or manifest["version"] != core.VERSION:
            raise core.DeployError("清单 release/version 与本次发布不符")
        if manifest["sql"] != [core.SQL_NAME] or set(manifest["files"]) != {"frontend.tar.gz", core.SQL_NAME}:
            raise core.DeployError("清单只能包含前端归档和唯一产品更新 SQL")
        jar = manifest.get("backendJar", {})
        if jar.get("sha256") != core.OLD_JAR_SHA or not jar.get("unchanged"):
            raise core.DeployError("后端 JAR 基线记录不一致")
        for name, entry in manifest["files"].items():
            target = directory / name
            if not target.is_file() or target.is_symlink():
                raise core.DeployError(f"缺少制品或制品为链接：{target}")
            if type(entry["bytes"]) is not int or entry["bytes"] <= 0:
                raise core.DeployError(f"制品大小必须为正整数：{name}")
            if not re.fullmatch(r"[0-9a-f]{64}", entry["sha256"]):
                raise core.DeployError(f"SHA-256 格式错误：{name}")
            if target.stat().st_size != entry["bytes"] or core.sha256_file(target) != entry["sha256"]:
                raise core.DeployError(f"制品大小或 SHA-256 不一致：{name}")
        if (directory / core.SQL_NAME).read_bytes() != core.SQL_PATH.read_bytes():
            raise core.DeployError("SQL 制品与仓库原文不一致")
        frontend = manifest["frontend"]
        if frontend["archive"] != "frontend.tar.gz" or frontend["archiveBytes"] != manifest["files"]["frontend.tar.gz"]["bytes"] or frontend["archiveSha256"] != manifest["files"]["frontend.tar.gz"]["sha256"]:
            raise core.DeployError("前端归档重复字段不一致")
        if type(frontend["fileCount"]) is not int or frontend["fileCount"] <= 0:
            raise core.DeployError("前端文件数无效")
        with tarfile.open(directory / "frontend.tar.gz", "r:gz") as archive:
            names, count, index_sha = set(), 0, None
            for member in archive:
                name = member.name.removeprefix("./")
                if name in ("", ".") and member.isdir():
                    continue
                if name.startswith("/") or ".." in name.split("/") or "\\" in name or not (member.isfile() or member.isdir()) or name in names:
                    raise core.DeployError("前端归档包含不安全或重复路径")
                names.add(name)
                if member.isfile():
                    count += 1
                    if name == "index.html":
                        index_sha = hashlib.sha256(archive.extractfile(member).read()).hexdigest()
            if count != frontend["fileCount"] or index_sha != frontend["indexSha256"] or not index_sha:
                raise core.DeployError("前端归档文件数或首页 SHA-256 不一致")
        return manifest
    except (OSError, ValueError, KeyError, TypeError, tarfile.TarError) as error:
        raise core.DeployError("制品清单或归档不完整/格式错误，请重新生成并核对") from error


def preflight(client, password, config, require_absent=True):
    state = core.current_release(client)
    core.validate_baseline(state)
    if require_absent:
        core.run_checked(
            client,
            f"test ! -e {shlex.quote(core.NEW_RELEASE)} && test ! -L {shlex.quote(core.NEW_RELEASE)}",
            "新 release 已存在，禁止覆盖"
        )
    core.sudo_bash(client, password, "nginx -t", "Nginx 配置检查")
    rows = core.db_query(client, password, f"""
SELECT 'old', COUNT(*) FROM biz_platform_update WHERE version_no='{core.OLD_VERSION}' AND status='PUBLISHED';
SELECT 'new_conflict', COUNT(*) FROM biz_platform_update WHERE version_no='{core.VERSION}' AND title<>'{core.TITLE}';
SELECT 'new_count', COUNT(*) FROM biz_platform_update WHERE version_no='{core.VERSION}';
SELECT 'active_exam', COUNT(*) FROM biz_county_exam WHERE status='1' AND del_flag='0';
SELECT 'answer5', COUNT(*) FROM biz_student_answer WHERE submit_time>=NOW()-INTERVAL 5 MINUTE;
SELECT 'checkin10', COUNT(*) FROM biz_lesson_checkin WHERE checkin_time>=NOW()-INTERVAL 10 MINUTE;
SELECT 'judging', COUNT(*) FROM biz_programming_submission WHERE status_code IN ('WAITING','JUDGING');
SELECT 'ai', COUNT(*) FROM biz_practical_ai_job WHERE job_status IN ('PENDING','RUNNING','CANCEL_REQUESTED');
""", config)
    values = {row[0]: row[1] for row in rows}
    if values.get("old") != "1" or values.get("new_conflict") != "0" or values.get("new_count") not in ("0", "1"):
        raise core.DeployError("产品更新版本门禁未通过")
    if values.get("active_exam") != "0":
        raise core.DeployError("存在进行中的区域抽测，停止切换前端")
    return {"release": state, "activity": values}


def backup(client, password, config, baseline, manifest):
    directory = f"{core.BACKUP_ROOT}/{datetime.now():%Y%m%d_%H%M%S}_{core.RELEASE}"
    script = f"""
set -euo pipefail
umask 077
backup={shlex.quote(directory)}
mkdir "$backup"
cp -a {shlex.quote(core.SITE_PATH)} "$backup/nginx.before"
cp -a {shlex.quote(core.UNIT_PATH)} "$backup/service.before"
cp -a {shlex.quote(core.ENV_PATH)} "$backup/env.before"
cp -a {shlex.quote(core.OLD_FRONTEND + '/index.html')} "$backup/index.before.html"
cfg={shlex.quote(config)}
u=$(awk '/username:/{{print $2; exit}}' "$cfg" | tr -d '"')
p=$(awk '/password:/{{print $2; exit}}' "$cfg" | tr -d '"')
cnf=$(mktemp)
trap 'rm -f "$cnf"' EXIT
printf '[client]\\nuser=%s\\npassword=%s\\nhost=127.0.0.1\\n' "$u" "$p" > "$cnf"
mysqldump --defaults-extra-file="$cnf" --single-transaction --quick --routines --triggers --default-character-set=utf8mb4 ry-vue | gzip -9 > "$backup/database.sql.gz"
mysqldump --defaults-extra-file="$cnf" --single-transaction --quick --default-character-set=utf8mb4 ry-vue biz_platform_update | gzip -9 > "$backup/platform_update.before.sql.gz"
gzip -t "$backup/database.sql.gz" "$backup/platform_update.before.sql.gz"
"""
    core.sudo_bash(client, password, script, "整库、发布配置与更新记录备份", 600)
    metadata = {
        "release": core.RELEASE,
        "version": core.VERSION,
        "backupDir": directory,
        "baseline": baseline["release"],
        "target": {
            "frontendRoot": core.NEW_FRONTEND,
            "indexSha256": manifest["frontend"]["indexSha256"]
        }
    }
    source = f"""
import hashlib,json,pathlib
p=pathlib.Path({directory!r})
m=json.loads({json.dumps(metadata)!r})
m['files']={{}}
for name in ('nginx.before','service.before','env.before','index.before.html','platform_update.before.sql.gz','database.sql.gz'):
    f=p/name
    h=hashlib.sha256()
    with f.open('rb') as s:
        for b in iter(lambda:s.read(1048576),b''): h.update(b)
    m['files'][name]={{'bytes':f.stat().st_size,'sha256':h.hexdigest()}}
(p/'release.before.json').write_text(json.dumps(m,indent=2)+'\\n',encoding='utf-8')
print(json.dumps({{'dir':str(p),'files':m['files']}}))
"""
    return json.loads(core.remote_python(client, password, source, "记录备份哈希"))


def stage(client, password, manifest):
    core.sudo_bash(
        client, password,
        f"set -e; mkdir {shlex.quote(core.NEW_RELEASE)}; chown admin2:admin2 {shlex.quote(core.NEW_RELEASE)}",
        "独占创建新 release"
    )
    copy_script = "\n".join([
        "set -euo pipefail",
        f"cp -a {shlex.quote(OLD_RELEASE + '/.')} {shlex.quote(core.NEW_RELEASE + '/')}",
        f"rm -f {shlex.quote(core.NEW_RELEASE + '/frontend.tar.gz')} {shlex.quote(core.NEW_RELEASE + '/manifest.json')} {shlex.quote(core.NEW_RELEASE + '/' + core.SQL_NAME)}"
    ])
    core.sudo_bash(client, password, copy_script, "复制当前 release 的完整目录结构", 600)
    for name in ("frontend.tar.gz", "manifest.json", core.SQL_NAME):
        core.upload_file(client, core.ARTIFACT_DIR / name, f"{core.NEW_RELEASE}/{name}")
    extract_script = "\n".join([
        "set -euo pipefail",
        f"mkdir -p {shlex.quote(core.NEW_FRONTEND)}",
        f"tar --no-same-owner -xzf {shlex.quote(core.NEW_RELEASE + '/frontend.tar.gz')} -C {shlex.quote(core.NEW_FRONTEND)}",
        f"chown -R admin2:admin2 {shlex.quote(core.NEW_RELEASE)}",
        f"find {shlex.quote(core.NEW_RELEASE)} -type d -exec chmod 755 {{}} +",
        f"find {shlex.quote(core.NEW_RELEASE)} -type f -exec chmod 644 {{}} +",
        f"test \"$(sha256sum {shlex.quote(core.NEW_FRONTEND + '/index.html')} | cut -d' ' -f1)\" = {shlex.quote(manifest['frontend']['indexSha256'])}"
    ])
    core.sudo_bash(client, password, extract_script, "叠加前端静态资源并验证首页")


def switch(client, password):
    script = "\n".join([
        "set -euo pipefail",
        f"grep -qF {shlex.quote(core.OLD_FRONTEND)} {shlex.quote(core.SITE_PATH)}",
        f"sed -i {shlex.quote('s#' + core.OLD_FRONTEND + '#' + core.NEW_FRONTEND + '#g')} {shlex.quote(core.SITE_PATH)}",
        "nginx -t",
        "systemctl reload nginx"
    ])
    core.sudo_bash(client, password, script, "切换 Nginx 前端目录", 120)


def wait_healthy(client, manifest, old_pid):
    deadline = time.monotonic() + 90
    target = {
        "frontendRoot": core.NEW_FRONTEND,
        "indexSha256": manifest["frontend"]["indexSha256"],
        "jarSha256": core.OLD_JAR_SHA
    }
    command = (
        "set -e; curl --max-time 10 -fsS http://127.0.0.1/ | sha256sum | cut -d' ' -f1; "
        "curl --max-time 10 -fsS -o /dev/null -w '%{http_code}' http://127.0.0.1/prod-api/captchaImage"
    )
    while time.monotonic() < deadline:
        state = core.current_release(client)
        code, output, _ = REMOTE130.run(client, command, timeout=30)
        if code == 0:
            lines = output.strip().splitlines()
            healthy = (
                len(lines) >= 2
                and state.get("jar") == core.OLD_JAR
                and all(state.get(key) == value for key, value in target.items())
                and lines[0] == target["indexSha256"]
                and lines[1] == "200"
                and state.get("ActiveState") == "active"
                and state.get("SubState") == "running"
                and state.get("NRestarts") == "0"
                and state.get("MainPID") == old_pid
            )
            if healthy:
                return state
        time.sleep(3)
    raise core.DeployError("首页/验证码/后端进程健康检查超时")


def register_update(client, password, config):
    core.db_query(client, password, core.SQL_PATH.read_text(encoding="utf-8"), config)
    rows = core.db_query(
        client, password,
        f"SELECT update_id,version_no,title,status FROM biz_platform_update WHERE version_no='{core.VERSION}';",
        config
    )
    if len(rows) != 1 or rows[0][1:] != [core.VERSION, core.TITLE, "PUBLISHED"]:
        raise core.DeployError("产品更新登记失败或状态不是 PUBLISHED")
    return {"updateId": rows[0][0], "version": core.VERSION, "status": "PUBLISHED"}


def draft_update(client, password, config):
    core.db_query(
        client, password,
        f"UPDATE biz_platform_update SET status='DRAFT',update_time=NOW() WHERE version_no='{core.VERSION}' AND title='{core.TITLE}';",
        config
    )


def rollback(client, password, directory, manual=True):
    if not re.fullmatch(re.escape(core.BACKUP_ROOT) + r"/\d{8}_\d{6}_" + re.escape(core.RELEASE), directory):
        raise core.DeployError("备份路径必须是本 release 在正式备份根下的时间戳目录")
    current = core.current_release(client)
    source = f"""
import hashlib,json,pathlib
p=pathlib.Path({directory!r})
m=json.loads((p/'release.before.json').read_text(encoding='utf-8'))
facts={{}}
for name in ('nginx.before','service.before','env.before','index.before.html','platform_update.before.sql.gz','database.sql.gz'):
    f=p/name
    h=hashlib.sha256()
    with f.open('rb') as s:
        for b in iter(lambda:s.read(1048576),b''): h.update(b)
    facts[name]={{'bytes':f.stat().st_size,'sha256':h.hexdigest()}}
assert m['backupDir']==str(p)
print(json.dumps({{'metadata':m,'files':facts}}))
"""
    evidence = json.loads(core.remote_python(client, password, source, "核对备份归属"))
    metadata, files = evidence["metadata"], evidence["files"]
    if metadata.get("release") != core.RELEASE or metadata.get("version") != core.VERSION:
        raise core.DeployError("备份不属于本 release")
    if files != metadata.get("files") or files.get("index.before.html", {}).get("sha256") != core.OLD_INDEX_SHA:
        raise core.DeployError("备份文件与记录不匹配")
    if manual and current.get("frontendRoot") != core.NEW_FRONTEND:
        raise core.DeployError("当前不是本 release，拒绝回滚其他版本")
    script = "\n".join([
        "set -euo pipefail",
        f"cmp -s {shlex.quote(directory + '/env.before')} {shlex.quote(core.ENV_PATH)}",
        f"install -m 0644 -o root -g root {shlex.quote(directory + '/nginx.before')} {shlex.quote(core.SITE_PATH)}",
        "nginx -t",
        "systemctl reload nginx"
    ])
    core.sudo_bash(client, password, script, "恢复旧 Nginx 前端目录", 120)
    deadline = time.monotonic() + 60
    command = (
        "set -e; curl --max-time 10 -fsS http://127.0.0.1/ | sha256sum | cut -d' ' -f1; "
        "curl --max-time 10 -fsS -o /dev/null -w '%{http_code}' http://127.0.0.1/prod-api/captchaImage"
    )
    while time.monotonic() < deadline:
        state = core.current_release(client)
        code, output, _ = REMOTE130.run(client, command, timeout=30)
        if code == 0:
            lines = output.strip().splitlines()
            healthy = (
                state.get("frontendRoot") == core.OLD_FRONTEND
                and state.get("indexSha256") == core.OLD_INDEX_SHA
                and len(lines) >= 2
                and lines[0] == core.OLD_INDEX_SHA
                and lines[1] == "200"
            )
            if healthy:
                return state
        time.sleep(3)
    raise core.DeployError("回滚后健康检查超时")


def main(argv=None):
    global REMOTE130
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--mode", choices=["inspect", "package", "check", "deploy", "rollback"], default="inspect")
    parser.add_argument("--backup-dir", default="")
    args = parser.parse_args(argv)
    if args.mode == "package":
        manifest = package_artifacts()
        print("PACKAGE_OK=" + json.dumps(manifest["frontend"], ensure_ascii=False))
        return 0
    manifest = validate_artifacts() if args.mode in ("check", "deploy") else None
    if args.mode == "rollback" and not args.backup_dir:
        raise core.DeployError("回退必须提供 --backup-dir")
    sys.path.insert(0, str(core.ROOT / "scripts/deploy"))
    import remote130 as transport
    REMOTE130 = transport
    core.remote130 = transport
    jump, client, password = transport.connect()
    try:
        if args.mode == "inspect":
            state = core.current_release(client)
            print("CURRENT=" + json.dumps(state, ensure_ascii=False))
            print("EXPECTED=" + json.dumps({
                "frontendRoot": core.OLD_FRONTEND,
                "indexSha256": core.OLD_INDEX_SHA,
                "jar": core.OLD_JAR,
                "jarSha256": core.OLD_JAR_SHA
            }, ensure_ascii=False))
            return 0
        config = core.db_config_path(client)
        if args.mode == "rollback":
            health = rollback(client, password, args.backup_dir)
            draft_update(client, password, config)
            core.write_state("rollback-state.json", {"state": "ROLLED_BACK", "health": health})
            print("ROLLBACK_OK")
            return 0
        baseline = preflight(client, password, config)
        if args.mode == "check":
            print("CHECK_OK=" + json.dumps(baseline, ensure_ascii=False))
            return 0
        info = backup(client, password, config, baseline, manifest)
        print("BACKUP=" + json.dumps(info), flush=True)
        stage(client, password, manifest)
        preflight(client, password, config, require_absent=False)
        core.sudo_bash(
            client, password,
            f"cmp -s {shlex.quote(info['dir'] + '/env.before')} {shlex.quote(core.ENV_PATH)}",
            "核对环境未漂移"
        )
        try:
            switch(client, password)
            health = wait_healthy(client, manifest, baseline["release"]["MainPID"])
            update = register_update(client, password, config)
            core.write_state("remote-state.json", {
                "release": core.RELEASE,
                "version": core.VERSION,
                "backup": info,
                "health": health,
                "productUpdate": update
            })
            print("DEPLOY_OK=" + json.dumps(update, ensure_ascii=False))
            return 0
        except Exception:
            print("DEPLOY_FAILED（原始异常隐藏）", file=sys.stderr)
            try:
                health = rollback(client, password, info["dir"], manual=False)
                draft_update(client, password, config)
                core.write_state("rollback-state.json", {"state": "AUTO_ROLLED_BACK", "health": health})
                print("AUTO_ROLLBACK_OK")
            except Exception:
                raise core.DeployError("发布失败且自动回滚未完成，请核对当前版本与备份") from None
            raise core.DeployError("发布失败，已自动回滚") from None
    finally:
        client.close()
        jump.close()


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except core.DeployError as error:
        print(str(error), file=sys.stderr)
        raise SystemExit(1)
    except Exception:
        print("发布操作失败（认证及原始远程异常已隐藏）", file=sys.stderr)
        raise SystemExit(1)
