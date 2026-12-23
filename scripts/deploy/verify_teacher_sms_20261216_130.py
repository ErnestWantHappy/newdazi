"""1.30.130 线上只读验收：版本、迁移字段、开关、服务健康、前端标记和真实教师接口。"""
from __future__ import annotations

import json
import re
import sys
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts/deploy"))

import deploy_teacher_sms_20261216_130 as deploy
import remote130

BASE = "http://10.52.1.130/prod-api"
SECRETS = ROOT / "contexts/secrets.local.md"
REPORT = ROOT / "output/release-20261216-teacher-sms-130/online-verification.json"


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
            payload = json.loads(response.read().decode("utf-8"))
        return status, payload


def login(api):
    user, password = teacher_credentials()
    status, body = api.call("POST", "/login", {"username": user, "password": password})
    nested = body.get("data") if isinstance(body.get("data"), dict) else {}
    token = body.get("token") or nested.get("token")
    if status != 200 or body.get("code") != 200 or not isinstance(token, str) or not token:
        raise VerifyError("正式教师登录失败")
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
        if state.get("ActiveState") != "active" or state.get("SubState") != "running" or state.get("NRestarts") != "0":
            raise VerifyError("正式后端服务状态异常")
        report["release"] = state

        env = deploy.verify_runtime_env(client)
        if not env["TEACHER_SMS_ENABLED"]:
            raise VerifyError("后端进程未加载 TEACHER_SMS_ENABLED=true")
        report["runtimeEnv"] = env

        schema = deploy.verify_schema(client, password, config, require_present=True)
        report["schema"] = {
            "columns": schema["columns"],
            "index": schema["index"],
        }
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
            "set -e\n"
            "sha=$(curl --max-time 10 -fsS http://127.0.0.1/ | sha256sum | cut -d' ' -f1)\n"
            "home=$(curl --max-time 10 -fsS -o /dev/null -w '%{http_code}' http://127.0.0.1/)\n"
            "captcha=$(curl --max-time 10 -fsS -o /dev/null -w '%{http_code}' http://127.0.0.1/prod-api/captchaImage)\n"
            "printf '%s\\n%s\\n%s\\n' \"$sha\" \"$home\" \"$captcha\"",
            timeout=40,
        )
        lines = [line.strip() for line in home_sha.splitlines() if line.strip()]
        if health_code != 0 or len(lines) < 3 or lines[0] != expected["indexSha256"] or lines[1:] != ["200", "200"]:
            raise VerifyError("首页或验证码探活失败")
        report["health"] = {"homeSha256": lines[0], "homeHttp": int(lines[1]), "captchaHttp": int(lines[2])}

        for token in ("找回登录密码", "尚未绑定手机长号", "teacher/security"):
            code, _, _ = remote130.run(
                client,
                f"grep -R -qF {deploy.shlex.quote(token)} {deploy.shlex.quote(deploy.core.NEW_FRONTEND + '/static/js')}",
                timeout=30,
            )
            if code != 0:
                raise VerifyError(f"线上前端缺少功能标记：{token}")
        report["frontendFeatures"] = True
        error_code, error_output, _ = remote130.run(
            client,
            "journalctl -u xueyeceping-130 -p err --since '-10 minutes' --no-pager 2>/dev/null | head -20",
            timeout=30,
        )
        report["recentErrorLines"] = 0 if error_code == 0 and error_output.strip() in ("", "-- No entries --") else None
    finally:
        client.close()
        jump.close()

    api = Api()
    token = login(api)
    identity_status, identity = api.call("GET", "/getInfo", token=token)
    roles = identity.get("roles") if isinstance(identity.get("roles"), list) else []
    if identity_status != 200 or identity.get("code") != 200 or "teacher" not in roles:
        raise VerifyError("真实教师身份校验失败")
    security_status, security = api.call("GET", "/teacher/security/status", token=token)
    if security_status != 200 or security.get("code") != 200 or security.get("enabled") is not True:
        raise VerifyError("教师短信找回状态接口未返回启用")
    update_status, updates = api.call(
        "GET", "/business/platform-update/list?keyword=1.30.130&pageNum=1&pageSize=50", token=token
    )
    rows = updates.get("rows") if isinstance(updates.get("rows"), list) else []
    matched = [row for row in rows if isinstance(row, dict) and row.get("versionNo") == deploy.core.VERSION]
    if update_status != 200 or updates.get("code") != 200 or len(matched) != 1 or matched[0].get("status") != "PUBLISHED":
        raise VerifyError("真实教师接口未看到 PUBLISHED 产品更新")
    report["teacherApi"] = {
        "getInfoHttp": identity_status,
        "rolesHasTeacher": True,
        "securityStatusHttp": security_status,
        "securityEnabled": security.get("enabled"),
        "securityMaskedPresent": bool(security.get("masked")),
        "platformUpdateHttp": update_status,
        "matchedVersion": deploy.core.VERSION,
        "published": True,
    }
    report["result"] = "PASS"
    REPORT.parent.mkdir(parents=True, exist_ok=True)
    REPORT.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("VERIFY_OK")
    print("REPORT=" + str(REPORT))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Exception as exc:
        if isinstance(exc, VerifyError):
            print(str(exc), file=sys.stderr)
        else:
            print("线上验收失败（认证及原始异常已隐藏）", file=sys.stderr)
        raise SystemExit(1)
