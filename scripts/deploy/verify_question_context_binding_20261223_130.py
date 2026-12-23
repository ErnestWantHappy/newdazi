"""1.30.134 线上只读验收：版本、服务健康、两份DDL表结构、真实教师接口、4Sheet模板与题库联表查询。"""
from __future__ import annotations

import io
import json
import re
import shlex
import sys
import urllib.error
import urllib.request
import zipfile
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts/deploy"))

import deploy_question_context_binding_20261223_130 as deploy
import remote130

BASE = "http://10.52.1.130/prod-api"
SECRETS = ROOT / "contexts/secrets.local.md"
REPORT = ROOT / "output/release-20261223-question-context-binding-130/online-verification.json"
PREVIOUS_MAIN_PID = "22406"


class VerifyError(RuntimeError):
    pass


def teacher_credentials():
    text = SECRETS.read_text(encoding="utf-8")
    match = re.search(r"郑东旭教师账号：`([^`]+)`\s*/\s*`([^`]+)`", text)
    if not match:
        raise VerifyError("未找到正式教师凭据")
    return match.group(1), match.group(2)


class Api:
    def __init__(self):
        self.opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))

    def call(self, method, path, data=None, token=None):
        body = json.dumps(data).encode("utf-8") if data is not None else None
        request = urllib.request.Request(BASE + path, body, method=method)
        request.add_header("Content-Type", "application/json;charset=utf-8")
        if token:
            request.add_header("Authorization", "Bearer " + token)
        try:
            response = self.opener.open(request, timeout=60)
        except urllib.error.HTTPError as error:
            response = error
        except Exception:
            raise VerifyError("接口请求失败，原始网络异常已隐藏") from None
        with response:
            status = response.code
            raw = response.read()
        return status, raw


def login(api, user, password):
    status, raw = api.call("POST", "/login", {"username": user, "password": password})
    body = json.loads(raw.decode("utf-8"))
    nested = body.get("data") if isinstance(body.get("data"), dict) else {}
    token = body.get("token") or nested.get("token")
    if status != 200 or body.get("code") != 200 or not isinstance(token, str) or not token:
        raise VerifyError("登录失败")
    return token


def main():
    report = {"version": deploy.core.VERSION, "checkedAt": datetime.now().isoformat(timespec="seconds")}
    manifest = json.loads((deploy.core.ARTIFACT_DIR / "manifest.json").read_text(encoding="utf-8"))
    expected = {
        "frontendRoot": deploy.core.NEW_FRONTEND,
        "jar": deploy.core.NEW_JAR,
        "indexSha256": manifest["frontend"]["indexSha256"],
        "jarSha256": manifest["files"]["ruoyi-admin.jar"]["sha256"],
    }
    jump, client, password = remote130.connect()
    try:
        config = deploy.core.db_config_path(client)
        state = deploy.core.current_release(client)
        for key, value in expected.items():
            if state.get(key) != value:
                raise VerifyError(f"线上 {key} 与制品不一致")
        if (
            state.get("ActiveState") != "active"
            or state.get("SubState") != "running"
            or state.get("NRestarts") != "0"
            or state.get("MainPID") in ("0", PREVIOUS_MAIN_PID)
        ):
            raise VerifyError("正式后端服务状态或进程号异常")
        report["release"] = state

        deploy.verify_migrations(client, password, config)
        report["migrationsVerified"] = True

        updates = deploy.core.db_query(
            client,
            password,
            (
                "SELECT update_id,version_no,status,title FROM biz_platform_update "
                f"WHERE version_no='{deploy.core.VERSION}';"
            ),
            config,
        )
        if len(updates) != 1 or updates[0][1:3] != [deploy.core.VERSION, "PUBLISHED"]:
            raise VerifyError("产品更新未登记为 PUBLISHED")
        report["productUpdate"] = {"updateId": updates[0][0], "version": updates[0][1], "status": updates[0][2]}

        health_code, home_sha, _ = remote130.run(
            client,
            "test \"$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1/)\" = 200 "
            "&& test \"$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1/prod-api/captchaImage)\" = 200 "
            "&& curl -s http://127.0.0.1/ | sha256sum | cut -d' ' -f1",
            60,
        )
        if health_code != 0 or home_sha.strip() != expected["indexSha256"]:
            raise VerifyError("线上首页或验证码健康检查失败")
        report["httpHealth"] = {"homeStatus": 200, "captchaStatus": 200, "homeSha256": home_sha.strip()}

        env_code, env_out, _ = remote130.sudo(
            client,
            password,
            f"tr '\\0' '\\n' < /proc/{shlex.quote(state['MainPID'])}/environ | grep -E '^TEACHER_SMS_ENABLED=' || true",
            30,
        )
        if env_code != 0 or "TEACHER_SMS_ENABLED=true" not in env_out:
            raise VerifyError("环境变量 TEACHER_SMS_ENABLED=true 未保留")
        report["env"] = env_out.strip().splitlines()

        j_code, j_out, _ = remote130.sudo(
            client,
            password,
            "journalctl -u xueyeceping-130 --since '5 minutes ago' --no-pager | grep -c ' ERROR ' || true",
            30,
        )
        if j_code != 0:
            raise VerifyError("journalctl 读取失败")
        report["journalErrorCount5m"] = int(j_out.strip() or "0")
    finally:
        client.close()
        jump.close()

    api = Api()
    t_user, t_pw = teacher_credentials()
    token = login(api, t_user, t_pw)

    status_up, raw_up = api.call("GET", "/business/platform-update/list", token=token)
    body_up = json.loads(raw_up.decode("utf-8"))
    if status_up != 200 or body_up.get("code") != 200:
        raise VerifyError("平台更新列表接口异常")
    rows_up = body_up.get("rows") or body_up.get("data") or []
    matched = [r for r in rows_up if r.get("versionNo") == deploy.core.VERSION and r.get("status") == "PUBLISHED"]
    if not matched:
        raise VerifyError("教师接口未看到已发布的 1.30.134 更新记录")

    status_q, raw_q = api.call("GET", "/business/question/list?pageNum=1&pageSize=5", token=token)
    body_q = json.loads(raw_q.decode("utf-8"))
    if status_q != 200 or body_q.get("code") != 200:
        raise VerifyError("题库列表接口异常")

    status_tpl, raw_tpl = api.call("POST", "/business/question/importTemplate", token=token)
    if status_tpl != 200 or not raw_tpl.startswith(b"PK"):
        raise VerifyError("题库导入模板下载异常")
    with zipfile.ZipFile(io.BytesIO(raw_tpl)) as zf:
        wb_xml = zf.read("xl/workbook.xml").decode("utf-8", errors="ignore")
        for sheet_name in ("选择", "判断", "打字", "填写说明"):
            if sheet_name not in wb_xml:
                raise VerifyError(f"线上下载模板缺少工作表：{sheet_name}")

    report["teacherChecks"] = {
        "platformUpdateVisible": True,
        "questionListTotal": body_q.get("total"),
        "templateSheetsVerified": ["选择", "判断", "打字", "填写说明"],
        "templateBytes": len(raw_tpl),
    }

    REPORT.parent.mkdir(parents=True, exist_ok=True)
    REPORT.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except VerifyError as exc:
        print(str(exc), file=sys.stderr)
        raise SystemExit(1)
    except Exception as exc:
        print(f"1.30.134 线上验收失败：{type(exc).__name__}", file=sys.stderr)
        raise SystemExit(1)
