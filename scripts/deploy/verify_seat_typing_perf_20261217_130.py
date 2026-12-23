"""1.30.131 线上只读验收：版本、环境变量、服务健康、前端标记、教师接口与诊断指标。"""
from __future__ import annotations

import json
import re
import shlex
import sys
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts/deploy"))

import deploy_seat_typing_perf_20261217_130 as deploy
import remote130

BASE = "http://10.52.1.130/prod-api"
SECRETS = ROOT / "contexts/secrets.local.md"
REPORT = ROOT / "output/release-20261217-seat-typing-perf-130/online-verification.json"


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

        pid = state.get("MainPID", "")
        if not pid.isdigit() or int(pid) == 0:
            raise VerifyError("无法读取后端进程号")
        env_out = deploy.core.run_checked(
            client,
            f"tr '\\0' '\\n' < /proc/{pid}/environ | grep -xF 'TEACHER_SMS_ENABLED=true'",
            "核对进程环境变量",
        )
        report["runtimeEnv"] = {"pid": pid, "TEACHER_SMS_ENABLED": bool(env_out.strip())}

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

        for token in ("找回登录密码", "typingRankEnabled", "char-current", "/business/classroom-guard/student/status"):
            code, _, _ = remote130.run(
                client,
                f"grep -R -qF {shlex.quote(token)} {shlex.quote(deploy.core.NEW_FRONTEND + '/static')}",
                timeout=30,
            )
            if code != 0:
                raise VerifyError(f"线上前端缺少功能标记：{token}")
        report["frontendFeatures"] = True

        error_code, error_output, _ = remote130.run(
            client,
            "journalctl -u xueyeceping-130 -p err --since '-5 minutes' --no-pager 2>/dev/null | head -20",
            timeout=30,
        )
        report["recentErrorLines"] = 0 if error_code == 0 and error_output.strip() in ("", "-- No entries --") else len(error_output.splitlines())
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
    sec_data = security.get("data") if isinstance(security.get("data"), dict) else {}
    sec_enabled = security.get("enabled") is True or sec_data.get("enabled") is True
    if security_status != 200 or security.get("code") != 200 or not sec_enabled:
        raise VerifyError("教师短信找回状态接口异常")

    update_status, updates = api.call(
        "GET", f"/business/platform-update/list?keyword={deploy.core.VERSION}&pageNum=1&pageSize=50", token=token
    )
    rows = updates.get("rows") if isinstance(updates.get("rows"), list) else []
    matched = [row for row in rows if isinstance(row, dict) and row.get("versionNo") == deploy.core.VERSION]
    if update_status != 200 or updates.get("code") != 200 or len(matched) != 1 or matched[0].get("status") != "PUBLISHED":
        raise VerifyError("真实教师接口未看到 PUBLISHED 产品更新")

    diag_status, diag = api.call("GET", "/monitor/diagnosis/summary?hours=168", token=token)
    diag_summary = {"http": diag_status, "code": diag.get("code")}
    if diag_status == 200 and diag.get("code") == 200:
        ddata = diag.get("data") if isinstance(diag.get("data"), dict) else diag
        conv = ddata.get("conversion") if isinstance(ddata.get("conversion"), dict) else {}
        diag_summary["conversion"] = {
            "attachmentExhaustedCount": conv.get("attachmentExhaustedCount"),
            "attachmentUnconvertibleCount": conv.get("attachmentUnconvertibleCount"),
            "countyRecoverableCount": conv.get("countyRecoverableCount"),
            "zombieBacklog": conv.get("zombieBacklog"),
            "recoverableTotalCount": conv.get("recoverableTotalCount"),
        }

    report["teacherApi"] = {
        "getInfoHttp": identity_status,
        "rolesHasTeacher": True,
        "securityStatusHttp": security_status,
        "securityEnabled": sec_enabled,
        "platformUpdateHttp": update_status,
        "matchedVersion": deploy.core.VERSION,
        "published": True,
    }
    report["diagnosisSummary"] = diag_summary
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
            print("1.30.131 线上验收失败（认证及原始异常已隐藏）", file=sys.stderr)
        raise SystemExit(1)
