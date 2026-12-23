"""发布 1.30.130 教师短信找回密码与安全手机号绑定。

本次同时发布前后端并执行 teacher_security_mobile_v1.sql，为 sys_user 新增
两列与唯一索引；先完成整库备份、制品校验和旧版本活动门禁，再迁移并切换。
发布时向环境文件写入 TEACHER_SMS_ENABLED=true 并在重启后用 /proc 核验。
失败时恢复旧前后端配置与环境变量并撤下产品更新，不回灌整库，新增列保留。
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

core.RELEASE = "20261216_teacher_sms_v1"
core.VERSION = "1.30.130"
core.OLD_VERSION = "1.30.129"
core.FRONTEND_VERSION = "1.30.129"
core.TITLE = "教师短信找回密码与安全手机号绑定"
releases = "/data/apps/xueyeceping/releases/"
BASE_RELEASE = "20261215_classroom_security_v1"
core.OLD_FRONTEND = releases + BASE_RELEASE + "/frontend"
core.OLD_JAR = releases + BASE_RELEASE + "/ruoyi-admin.jar"
core.OLD_BACKEND = releases + BASE_RELEASE + "/backend"
core.NEW_RELEASE = releases + core.RELEASE
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.OLD_JAR_SHA = "9237a67d87ae4e037daa62688914140edd5778525784d057f3e2fe677ccec01b"
core.OLD_INDEX_SHA = "066fb49492cf50078ec75295b5411e263bab91bbc327187e1d684ea93d3af6c6"
core.ARTIFACT_DIR = ROOT / "output/release-20261216-teacher-sms-130"
core.SQL_NAME = "platform_update_1_30_130_20261216.sql"
core.SQL_PATH = ROOT / "sql" / core.SQL_NAME
core.remote130 = remote130

MIGRATION_NAME = "teacher_security_mobile_v1.sql"
MIGRATION_PATH = ROOT / "sql" / MIGRATION_NAME
MIGRATIONS = [MIGRATION_NAME]
SQL_NAMES = [core.SQL_NAME]
SQL_PATHS = {
    MIGRATION_NAME: MIGRATION_PATH,
    core.SQL_NAME: core.SQL_PATH,
}
ARTIFACT_NAMES = ("ruoyi-admin.jar", "frontend.tar.gz", "manifest.json", *MIGRATIONS, *SQL_NAMES)

EXPECTED_COLUMNS = {
    "sys_user": {
        "security_mobile": ("varchar", 20, "YES"),
        "security_mobile_verified_at": ("datetime", 0, "YES"),
    },
}
EXPECTED_INDEX = ("uk_user_security_mobile", 0, 1)


def sha256_file(path):
    return core.sha256_file(path)


def jar_contains_features(jar):
    required_classes = {
        "BOOT-INF/classes/com/ruoyi/web/controller/system/TeacherMobileController.class",
        "BOOT-INF/classes/com/ruoyi/web/controller/system/TeacherRecoveryAccounts.class",
        "BOOT-INF/classes/com/ruoyi/web/controller/system/TeacherSmsCodes.class",
        "BOOT-INF/classes/com/ruoyi/web/controller/system/TeacherSmsGateway.class",
    }
    with zipfile.ZipFile(jar) as outer:
        names = set(outer.namelist())
        missing = sorted(required_classes - names)
        if missing:
            raise core.DeployError("JAR 缺少教师短信类：" + ", ".join(missing))
        controller = outer.read(
            "BOOT-INF/classes/com/ruoyi/web/controller/system/TeacherMobileController.class"
        )
        gateway = outer.read(
            "BOOT-INF/classes/com/ruoyi/web/controller/system/TeacherSmsGateway.class"
        )
        recovery = outer.read(
            "BOOT-INF/classes/com/ruoyi/web/controller/system/TeacherRecoveryAccounts.class"
        )
    if b"teacher/security" not in controller:
        raise core.DeployError("JAR 教师短信控制器缺少接口前缀标记")
    if b"sheetapi.xsedu.net.cn" not in gateway:
        raise core.DeployError("JAR 网关缺少短信服务地址标记")
    if b"security_mobile_verified_at" not in recovery:
        raise core.DeployError("JAR 找回账号缺少安全手机号列标记")


def dist_contains_features(dist):
    tokens = [
        "找回登录密码",
        "尚未绑定手机长号",
        "稍后再说",
        "teacher/security",
        "teacherBindPending",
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
    with tempfile.TemporaryDirectory(prefix="teacher-sms-", dir=directory.parent) as temp:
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
    rows = core.db_query(
        client,
        password,
        """
SELECT 'col', column_name, data_type, COALESCE(character_maximum_length, 0), is_nullable
FROM information_schema.columns
WHERE table_schema=DATABASE() AND table_name='sys_user'
  AND column_name IN ('security_mobile','security_mobile_verified_at');
SELECT 'idx', index_name, non_unique, COUNT(*)
FROM information_schema.statistics
WHERE table_schema=DATABASE() AND table_name='sys_user' AND index_name='uk_user_security_mobile'
GROUP BY index_name, non_unique;
""",
        config,
    )
    columns = {}
    index = None
    for row in rows:
        if row[0] == "col":
            columns[row[1]] = (row[2], int(row[3]), row[4])
        elif row[0] == "idx":
            index = (row[1], int(row[2]), int(row[3]))
    return {"columns": columns, "index": index}


def verify_schema(client, password, config, require_present=None):
    snapshot = schema_snapshot(client, password, config)
    columns = snapshot["columns"]
    index = snapshot["index"]
    present = bool(columns) or index is not None
    if require_present is True:
        if columns != EXPECTED_COLUMNS["sys_user"]:
            raise core.DeployError("sys_user 安全手机号列与迁移脚本不一致")
        if index != EXPECTED_INDEX:
            raise core.DeployError("sys_user 安全手机号唯一索引与迁移脚本不一致")
    elif require_present is False:
        if present:
            raise core.DeployError("sys_user 已存在安全手机号列或索引，停止重复迁移")
    else:
        # 发布前允许“尚未迁移”或“已完整迁移”，拒绝半迁移状态。
        if present and (
            columns != EXPECTED_COLUMNS["sys_user"] or index != EXPECTED_INDEX
        ):
            raise core.DeployError("sys_user 安全手机号列或索引处于半迁移状态")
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
    verify_schema(client, password, config, require_present=None)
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
    verify_schema(client, password, config, require_present=True)
    print("数据库安全手机号列与唯一索引校验通过", flush=True)
    core.sudo_bash(
        client,
        password,
        f"""
set -euo pipefail
grep -qF {shlex.quote(core.OLD_JAR)} {shlex.quote(core.UNIT_PATH)}
grep -qF {shlex.quote(core.OLD_BACKEND)} {shlex.quote(core.UNIT_PATH)}
grep -qF {shlex.quote(core.OLD_FRONTEND)} {shlex.quote(core.SITE_PATH)}
grep -qF 'proxy_set_header X-Forwarded-For $remote_addr;' {shlex.quote(core.SITE_PATH)}
if grep -q '^TEACHER_SMS_ENABLED=' {shlex.quote(core.ENV_PATH)}; then
  sed -i 's/^TEACHER_SMS_ENABLED=.*/TEACHER_SMS_ENABLED=true/' {shlex.quote(core.ENV_PATH)}
else
  printf '\\nTEACHER_SMS_ENABLED=true\\n' >> {shlex.quote(core.ENV_PATH)}
fi
sed -i {shlex.quote('s#' + core.OLD_BACKEND + '#' + core.NEW_BACKEND + '#g;s#' + core.OLD_JAR + '#' + core.NEW_JAR + '#g')} {shlex.quote(core.UNIT_PATH)}
sed -i {shlex.quote('s#' + core.OLD_FRONTEND + '#' + core.NEW_FRONTEND + '#g')} {shlex.quote(core.SITE_PATH)}
nginx -t
systemctl daemon-reload
systemctl restart xueyeceping-130
systemctl reload nginx
""",
        "写入开关、切换前后端并重启",
        300,
    )


def verify_runtime_env(client):
    pid = core.current_release(client).get("MainPID", "")
    if not pid.isdigit() or int(pid) == 0:
        raise core.DeployError("无法读取后端进程号")
    out = core.run_checked(
        client,
        f"tr '\\0' '\\n' < /proc/{pid}/environ | grep -xF 'TEACHER_SMS_ENABLED=true'",
        "核对进程环境变量",
    )
    return {"pid": pid, "TEACHER_SMS_ENABLED": bool(out.strip())}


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


def rollback(client, password, directory, manual=True):
    # 与基线版本不同：本次发布会向环境文件追加开关，回滚时必须一并恢复 env.before。
    if not re.fullmatch(re.escape(core.BACKUP_ROOT) + r"/\d{8}_\d{6}_" + re.escape(core.RELEASE), directory):
        raise core.DeployError("备份路径必须是本release在正式备份根下的时间戳目录")
    current = core.current_release(client)
    source = f"""
import hashlib,json,pathlib
p=pathlib.Path({directory!r})
assert str(p.resolve())==str(p) and not p.is_symlink()
m=json.loads((p/'release.before.json').read_text(encoding='utf-8'))
assert m['backupDir']==str(p)
facts={{}}
for name in ('service.before','nginx.before','env.before','jar.before','index.before.html','database.sql.gz'):
    f=p/name
    assert f.is_file() and not f.is_symlink()
    h=hashlib.sha256()
    with f.open('rb') as s:
        for b in iter(lambda:s.read(1048576),b''):h.update(b)
    facts[name]={{'bytes':f.stat().st_size,'sha256':h.hexdigest()}}
assert {core.OLD_JAR!r} in (p/'service.before').read_text()
assert {core.OLD_BACKEND!r} in (p/'service.before').read_text()
assert {core.OLD_FRONTEND!r} in (p/'nginx.before').read_text()
print(json.dumps({{'metadata':m,'files':facts}}))
"""
    evidence = json.loads(core.remote_python(client, password, source, "核对备份真实归属与完整性"))
    core.validate_rollback(evidence["metadata"], current, evidence["files"], manual)
    core.sudo_bash(
        client,
        password,
        f"""
set -euo pipefail
install -m 0600 -o root -g root {shlex.quote(directory + '/env.before')} {shlex.quote(core.ENV_PATH)}
install -m 0644 -o root -g root {shlex.quote(directory + '/service.before')} {shlex.quote(core.UNIT_PATH)}
install -m 0644 -o root -g root {shlex.quote(directory + '/nginx.before')} {shlex.quote(core.SITE_PATH)}
nginx -t
systemctl daemon-reload
systemctl restart xueyeceping-130
systemctl reload nginx
""",
        "恢复已核验的旧配置",
        300,
    )
    return core.wait_healthy(
        client,
        {
            "jar": core.OLD_JAR,
            "frontendRoot": core.OLD_FRONTEND,
            "jarSha256": core.OLD_JAR_SHA,
            "indexSha256": core.OLD_INDEX_SHA,
        },
        current["MainPID"],
    )


def main(argv=None):
    global remote130
    core.validate_artifacts = validate_artifacts
    core.package_artifacts = package_artifacts
    core.preflight = preflight
    core.stage = stage
    core.switch = switch
    core.register_update = register_update
    core.rollback = rollback
    base_health = core.wait_healthy

    def wait_and_env(client, target, old_pid):
        health = base_health(client, target, old_pid)
        # 仅在切到新版本时核验开关，回滚到旧版本不要求该变量存在。
        if target.get("jar") == core.NEW_JAR:
            env = verify_runtime_env(client)
            if not env["TEACHER_SMS_ENABLED"]:
                raise core.DeployError("后端进程未加载 TEACHER_SMS_ENABLED=true")
            health["runtimeEnv"] = env
        return health

    # core.main 使用模块内 wait_healthy 全局名，临时替换为带环境核验的版本
    core.wait_healthy = wait_and_env
    try:
        return core.main(argv)
    finally:
        core.wait_healthy = base_health


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except core.DeployError as exc:
        print(str(exc), file=sys.stderr)
        raise SystemExit(1)
    except Exception:
        print("教师短信发布失败（认证及原始远程异常已隐藏）", file=sys.stderr)
        raise SystemExit(1)
