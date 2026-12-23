"""1.30.132 线上只读验收：版本、环境变量、服务健康、前端标记、独立会话隔离及真实教师接口。"""
from __future__ import annotations

import json
import re
import shlex
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts/deploy"))

import deploy_session_typing_draft_20261217_130 as deploy
import remote130

BASE = "http://10.52.1.130/prod-api"
SECRETS = ROOT / "contexts/secrets.local.md"
REPORT = ROOT / "output/release-20261217-session-typing-draft-130/online-verification.json"
CLONED_CLIENT_HEADER = "00112233445566778899aabbccddeeff"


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

    def call(self, method, path, data=None, token=None, headers=None):
        body = json.dumps(data).encode("utf-8") if data is not None else None
        request = urllib.request.Request(BASE + path, body, method=method)
        request.add_header("Content-Type", "application/json;charset=utf-8")
        if token:
            request.add_header("Authorization", "Bearer " + token)
        if headers:
            for k, v in headers.items():
                request.add_header(k, v)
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


def login(api, extra_headers=None):
    user, password = teacher_credentials()
    status, body = api.call(
        "POST",
        "/login",
        {"username": user, "password": password},
        headers=extra_headers,
    )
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
        if (
            state.get("ActiveState") != "active"
            or state.get("SubState") != "running"
            or state.get("NRestarts") != "0"
            or state.get("MainPID") in ("0", "3291")
        ):
            raise VerifyError("正式后端服务状态或进程号异常")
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

        for token in (
            "typing:draft:v1:",
            "已恢复上次未提交的打字内容",
            "登录状态已过期，当前提交未生效",
            "登录状态已失效，请重新登录后再上传作品",
        ):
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
        if report["recentErrorLines"] != 0:
            raise VerifyError("近5分钟服务日志存在 ERROR")
    finally:
        client.close()
        jump.close()

    api = Api()
    # 验证携带相同 X-Login-Client 连续登录获得独立会话，且第二端退出不误杀第一端。
    token1 = login(api, extra_headers={"X-Login-Client": CLONED_CLIENT_HEADER})
    token2 = None
    try:
        time.sleep(3.5)
        token2 = login(api, extra_headers={"X-Login-Client": CLONED_CLIENT_HEADER})
        if token1 == token2:
            raise VerifyError("同 X-Login-Client 登录仍复用同一 Token")
        logout2_status, logout2_body = api.call("POST", "/logout", token=token2)
        if logout2_status != 200 or logout2_body.get("code") != 200:
            raise VerifyError("第二端退出接口返回异常")
        token2 = None

        identity_status, identity = api.call("GET", "/getInfo", token=token1)
        roles = identity.get("roles") if isinstance(identity.get("roles"), list) else []
        if identity_status != 200 or identity.get("code") != 200 or "teacher" not in roles:
            raise VerifyError("第二端退出后第一端 /getInfo 被误杀或失效")

        security_status, security = api.call("GET", "/teacher/security/status", token=token1)
        sec_data = security.get("data") if isinstance(security.get("data"), dict) else {}
        sec_enabled = security.get("enabled") is True or sec_data.get("enabled") is True
        if security_status != 200 or security.get("code") != 200 or not sec_enabled:
            raise VerifyError("教师短信找回状态接口异常")

        update_status, updates = api.call(
            "GET", f"/business/platform-update/list?keyword={deploy.core.VERSION}&pageNum=1&pageSize=50", token=token1
        )
        rows = updates.get("rows") if isinstance(updates.get("rows"), list) else []
        matched = [row for row in rows if isinstance(row, dict) and row.get("versionNo") == deploy.core.VERSION]
        if update_status != 200 or updates.get("code") != 200 or len(matched) != 1 or matched[0].get("status") != "PUBLISHED":
            raise VerifyError("真实教师接口未看到 PUBLISHED 产品更新")
    finally:
        if token2:
            try:
                api.call("POST", "/logout", token=token2)
            except Exception:
                pass
        try:
            api.call("POST", "/logout", token=token1)
        except Exception:
            pass

    report["teacherApi"] = {
        "independentTokensUnderSameClient": True,
        "survivesPeerLogout": True,
        "getInfoHttp": identity_status,
        "rolesHasTeacher": True,
        "securityStatusHttp": security_status,
        "securityEnabled": sec_enabled,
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
            print("1.30.132 线上验收失败（认证及原始异常已隐藏）", file=sys.stderr)
        raise SystemExit(1)
