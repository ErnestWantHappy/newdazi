"""Excel 批改预览独立后端发布，复用正式基线检查、备份与回退。"""
import shlex
import sys

import deploy_flowchart_submit_fix_130 as core

core.RELEASE = "20261123_excel_preview_fit_v1"
core.VERSION = "1.30.107"
core.OLD_VERSION = core.FRONTEND_VERSION = "1.30.106"
core.TITLE = "Excel 作业批改预览适应页宽"
old_root = "/data/apps/xueyeceping/releases/20261123_python_practice_ux_sync_v1"
core.OLD_JAR = old_root + "/ruoyi-admin.jar"
core.OLD_BACKEND = old_root + "/backend"
core.NEW_RELEASE = "/data/apps/xueyeceping/releases/" + core.RELEASE
core.NEW_JAR = core.NEW_RELEASE + "/ruoyi-admin.jar"
core.NEW_BACKEND = core.NEW_RELEASE + "/backend"
core.NEW_FRONTEND = core.OLD_FRONTEND = old_root + "/frontend"
core.OLD_JAR_SHA = "caa8a91e6cbce1cd1e164653a3d60f7eebdfff0f5fa21ea5afa736a7811507c2"
core.OLD_INDEX_SHA = "4ae9e8639672338ef69e3da870ee15f5b15e472b4cd616e7787f2cbd724e2fec"
core.ARTIFACT_DIR = core.ROOT / "output/release-20261123-excel-preview-130"
core.SQL_NAME = "platform_update_1_30_107_20261123.sql"
core.SQL_PATH = core.ROOT / "sql" / core.SQL_NAME


def stage(client, password, manifest):
    quote = shlex.quote
    core.sudo_bash(client, password, f"""
set -euo pipefail
mkdir {quote(core.NEW_RELEASE)}
chown admin2:admin2 {quote(core.NEW_RELEASE)}
mkdir {quote(core.NEW_BACKEND)}
cp -a {quote(core.OLD_BACKEND + '/.')} {quote(core.NEW_BACKEND + '/')}
chown -R admin2:admin2 {quote(core.NEW_BACKEND)}
""", "独占创建后端 release")
    for name in ("ruoyi-admin.jar", "manifest.json", core.SQL_NAME):
        core.upload_file(client, core.ARTIFACT_DIR / name, f"{core.NEW_RELEASE}/{name}")


def switch(client, password):
    quote = shlex.quote
    replace = f"s#{core.OLD_BACKEND}#{core.NEW_BACKEND}#g;s#{core.OLD_JAR}#{core.NEW_JAR}#g"
    core.sudo_bash(client, password, f"""
set -euo pipefail
grep -qF {quote(core.OLD_JAR)} {quote(core.UNIT_PATH)}
grep -qF {quote(core.OLD_BACKEND)} {quote(core.UNIT_PATH)}
sed -i {quote(replace)} {quote(core.UNIT_PATH)}
systemctl daemon-reload
systemctl restart xueyeceping-130
""", "切换并重启学业测评后端", 300)


core.stage = stage
core.switch = switch

if __name__ == "__main__":
    try:
        sys.exit(core.main())
    except core.DeployError as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
    except Exception:
        print("发布操作失败（远程认证与原始异常已隐藏）", file=sys.stderr)
        sys.exit(1)
