"""1.30.127 前端热替换：区域抽测评卷支持网页作品在线预览。

仅替换前端静态资源并登记产品更新，后端 JAR、数据库结构和配置不变。
入口沿用统一发布骨架的 package → inspect → check → deploy；失败只恢复旧前端并撤下更新。
"""
from __future__ import annotations

import json
import re
import shlex
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import deploy_flowchart_submit_fix_130 as core
import remote130

core.RELEASE = "20261214_county_exam_html_preview_v1"
core.VERSION = "1.30.127"
core.OLD_VERSION = core.FRONTEND_VERSION = "1.30.126"
core.TITLE = "区域抽测评卷支持网页作品在线预览"
releases = "/data/apps/xueyeceping/releases/"
core.NEW_RELEASE = releases + core.RELEASE
core.NEW_FRONTEND = core.NEW_RELEASE + "/frontend"
core.OLD_FRONTEND = releases + "20261209_typing_rank_board_layout_v1/frontend"
core.OLD_JAR = releases + "20261208_password_lock_label_v1/ruoyi-admin.jar"
core.OLD_BACKEND = releases + "20261208_password_lock_label_v1/backend"
core.NEW_JAR = core.OLD_JAR
core.NEW_BACKEND = core.OLD_BACKEND
core.OLD_JAR_SHA = "e38cb0e418b61aaec774f06de0612b61ddf4aead6fe84e5e6059ac2484f92a79"
core.OLD_INDEX_SHA = "d79076fe7140741963131d04210b647dc17bd1ef8005607a0d9eaabd76d5d501"
core.JAR_SHA_1_30_98 = core.OLD_JAR_SHA
core.ARTIFACT_DIR = core.ROOT / "output/release-20261214-county-exam-html-preview-130"
core.SQL_NAME = "platform_update_1_30_127_20261214.sql"
core.SQL_PATH = core.ROOT / "sql" / core.SQL_NAME
core.remote130 = remote130

original_package = core.package_artifacts


def dist_contains_county_exam_html_preview(dist):
    """确认构建产物真的包含区域抽测 HTML 预览功能，而不是误发旧 dist。"""
    required = ("html-work-frame", "html-source-work", "网页效果", "网页可预览")
    found = {token: False for token in required}
    for path in dist.rglob("*"):
        if not path.is_file() or path.suffix.lower() not in {".js", ".css", ".html"}:
            continue
        text = path.read_text(encoding="utf-8", errors="ignore")
        for token in required:
            if token in text:
                found[token] = True
    missing = [token for token, present in found.items() if not present]
    if missing:
        raise core.DeployError("前端构建缺少区域抽测 HTML 预览标记：" + "、".join(missing))


def package_artifacts():
    dist = core.ROOT / "RuoYi-Vue3/dist"
    if not (dist / "index.html").is_file():
        raise core.DeployError("找不到前端构建产物，请先运行 npm run build:prod")
    dist_contains_county_exam_html_preview(dist)
    manifest = original_package()
    manifest["baseRelease"] = "20261209_typing_rank_board_layout_v1"
    manifest["backendUnchanged"] = True
    (core.ARTIFACT_DIR / "manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    return core.validate_artifacts()


def stage(client, password, manifest):
    core.sudo_bash(
        client,
        password,
        f"set -e; mkdir {shlex.quote(core.NEW_RELEASE)}; chown admin2:admin2 {shlex.quote(core.NEW_RELEASE)}",
        "独占创建前端release",
    )
    for name in ("frontend.tar.gz", "manifest.json", core.SQL_NAME):
        core.upload_file(client, core.ARTIFACT_DIR / name, f"{core.NEW_RELEASE}/{name}")
    core.sudo_bash(
        client,
        password,
        f"""
set -euo pipefail
mkdir {shlex.quote(core.NEW_FRONTEND)}
cp -a {shlex.quote(core.OLD_FRONTEND + '/.')} {shlex.quote(core.NEW_FRONTEND + '/')}
tar --no-same-owner -xzf {shlex.quote(core.NEW_RELEASE + '/frontend.tar.gz')} -C {shlex.quote(core.NEW_FRONTEND)}
chown -R admin2:admin2 {shlex.quote(core.NEW_RELEASE)}
find {shlex.quote(core.NEW_RELEASE)} -type d -exec chmod 755 {{}} +
find {shlex.quote(core.NEW_RELEASE)} -type f -exec chmod 644 {{}} +
test "$(sha256sum {shlex.quote(core.NEW_FRONTEND + '/index.html')} | cut -d' ' -f1)" = {shlex.quote(manifest['frontend']['indexSha256'])}
""",
        "合并旧静态资源并核验新首页",
    )


def switch(client, password):
    source = f"""
from pathlib import Path
p=Path({core.SITE_PATH!r})
s=p.read_text()
old={core.OLD_FRONTEND!r}
assert s.count(old)==1, 'Nginx旧根出现次数异常'
p.write_text(s.replace(old,{core.NEW_FRONTEND!r}))
"""
    core.remote_python(client, password, source, "切换本项目前端目录")
    core.sudo_bash(client, password, "set -e; nginx -t; systemctl reload nginx", "Nginx平滑重载")


def wait_healthy(client, target, old_pid):
    deadline = time.monotonic() + 45
    while time.monotonic() < deadline:
        state = core.current_release(client)
        code, out, _ = remote130.run(
            client,
            "set -e; curl --max-time 5 -fsS http://127.0.0.1/ | sha256sum | cut -d' ' -f1; "
            "curl --max-time 5 -fsS -o /dev/null http://127.0.0.1/prod-api/captchaImage",
            timeout=15,
        )
        if (
            code == 0
            and all(state.get(k) == v for k, v in target.items())
            and out.strip() == target["indexSha256"]
            and state.get("ActiveState") == "active"
            and state.get("SubState") == "running"
            and state.get("MainPID") == old_pid
            and state.get("NRestarts") == "0"
        ):
            return state
        time.sleep(2)
    raise core.DeployError("前端热替换健康校验失败或后端进程发生变化")


def rollback(client, password, directory, manual=True):
    if not re.fullmatch(re.escape(core.BACKUP_ROOT) + r"/\d{8}_\d{6}_" + re.escape(core.RELEASE), directory):
        raise core.DeployError("备份路径不属于本release")
    current = core.current_release(client)
    source = f"""
import hashlib,json,pathlib
p=pathlib.Path({directory!r})
assert str(p.resolve())==str(p) and not p.is_symlink()
m=json.loads((p/'release.before.json').read_text())
assert m['backupDir']==str(p)
facts={{}}
for name in ('service.before','nginx.before','env.before','jar.before','index.before.html','database.sql.gz'):
    f=p/name
    assert f.is_file() and not f.is_symlink()
    h=hashlib.sha256()
    with f.open('rb') as s:
        for b in iter(lambda:s.read(1048576),b''):h.update(b)
    facts[name]={{'bytes':f.stat().st_size,'sha256':h.hexdigest()}}
assert {core.OLD_FRONTEND!r} in (p/'nginx.before').read_text()
print(json.dumps({{'metadata':m,'files':facts}}))
"""
    evidence = json.loads(core.remote_python(client, password, source, "核对回退备份归属和哈希"))
    core.validate_rollback(evidence["metadata"], current, evidence["files"], manual)
    core.sudo_bash(
        client,
        password,
        f"""
set -euo pipefail
cmp -s {shlex.quote(directory + '/env.before')} {shlex.quote(core.ENV_PATH)}
cmp -s {shlex.quote(directory + '/service.before')} {shlex.quote(core.UNIT_PATH)}
install -m 0644 -o root -g root {shlex.quote(directory + '/nginx.before')} {shlex.quote(core.SITE_PATH)}
nginx -t
systemctl reload nginx
""",
        "仅恢复旧前端Nginx配置",
    )
    return wait_healthy(
        client,
        {
            "jar": core.OLD_JAR,
            "frontendRoot": core.OLD_FRONTEND,
            "jarSha256": core.OLD_JAR_SHA,
            "indexSha256": core.OLD_INDEX_SHA,
        },
        current["MainPID"],
    )


core.package_artifacts = package_artifacts
core.stage = stage
core.switch = switch
core.wait_healthy = wait_healthy
core.rollback = rollback


if __name__ == "__main__":
    try:
        raise SystemExit(core.main())
    except core.DeployError as exc:
        print(str(exc), file=sys.stderr)
        raise SystemExit(1)
    except Exception:
        print("区域抽测 HTML 预览前端发布失败（认证及原始远程异常已隐藏）", file=sys.stderr)
        raise SystemExit(1)
