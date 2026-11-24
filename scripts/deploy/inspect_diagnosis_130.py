"""130 每日只读巡检：诊断中心 summary/events + 服务健康。

只登录和 GET，不写任何业务数据；凭据只从 contexts/secrets.local.md 读取，绝不打印。
产物落 output/daily-inspection/<日期>/，供定时巡检任务每日复用。
"""
from __future__ import annotations

import json
import re
import sys
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(Path(__file__).resolve().parent))
import remote130  # noqa: E402  复用 123 跳板通道，凭据同样只读 secrets

BASE = "http://10.52.1.130/prod-api"
SERVICE = "xueyeceping-130"
TODAY = datetime.now().strftime("%Y-%m-%d")
OUT_DIR = ROOT / "output" / "daily-inspection" / TODAY


def researcher_creds():
    text = (ROOT / "contexts" / "secrets.local.md").read_text(encoding="utf-8")
    match = re.search(r"教研员账号：`([^`]+)` / `([^`]+)`", text)
    if not match:
        raise RuntimeError("secrets 中未找到 130 教研员账号条目")
    return match.group(1), match.group(2)


def call(method, path, data=None, token=None):
    body = json.dumps(data).encode("utf-8") if data is not None else None
    req = urllib.request.Request(BASE + path, data=body, method=method)
    req.add_header("Content-Type", "application/json;charset=utf-8")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=180) as resp:
            return resp.status, json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        return exc.code, json.loads(exc.read().decode("utf-8", "replace"))


def brief(row, keys):
    return {k: row.get(k) for k in keys if row.get(k) is not None}


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    facts = {"date": TODAY, "checkedAt": datetime.now().isoformat(timespec="seconds")}

    # 一、登录（教研员，诊断接口需要 admin/researcher）
    user, password = researcher_creds()
    status, body = call("POST", "/login", {"username": user, "password": password})
    token = body.get("token") or (body.get("data") or {}).get("token")
    if status != 200 or not token:
        print("登录失败，HTTP", status, "业务码", body.get("code"))
        return 1
    print("登录：OK")

    # 二、诊断报告与时间线（只 GET）
    status, summary = call("GET", "/monitor/diagnosis/summary?hours=24", token=token)
    (OUT_DIR / "diagnosis_summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
    if status != 200 or summary.get("code") != 200:
        print("summary 拉取失败，HTTP", status, "业务码", summary.get("code"))
        return 1
    data = summary.get("data") or {}

    status, events = call("GET", "/monitor/diagnosis/events?hours=24", token=token)
    (OUT_DIR / "diagnosis_events.json").write_text(
        json.dumps(events, ensure_ascii=False, indent=2), encoding="utf-8")
    # 兼容两种返回：顶层 list，或 dict 的 rows / data 字段
    if isinstance(events, list):
        ev_rows = events
    elif isinstance(events, dict):
        payload = events.get("rows")
        if not isinstance(payload, list):
            payload = events.get("data")
        ev_rows = payload if isinstance(payload, list) else []
    else:
        ev_rows = []
    print(f"summary：OK  events：HTTP {status} 共 {len(ev_rows)} 条")

    # 三、关键块摘要（打印 + 落盘，全部来自诊断数据本身）
    errors = data.get("errors") or []
    tips = data.get("businessTips") or []
    slow_ops = data.get("slowOperations") or []
    slow_sql = data.get("slowSql") or []
    advice = data.get("adviceSummary") or []
    top_if = data.get("topInterfaces") or []
    server = data.get("server") or {}
    cache = data.get("cache") or {}

    print(f"系统异常(actionable)：{len(errors)} 条；业务提示：{len(tips)} 条")
    for row in errors[:10]:
        print("  -", json.dumps(brief(row, ("occurredAt", "requestUri", "message", "level")), ensure_ascii=False)[:240])
    print(f"慢接口：{len(slow_ops)} 条")
    for row in slow_ops[:5]:
        print("  -", json.dumps(brief(row, ("requestUri", "avgMillis", "maxMillis", "count")), ensure_ascii=False)[:240])
    print(f"Druid 慢 SQL：{len(slow_sql)} 条")
    for row in slow_sql[:5]:
        print("  -", json.dumps(brief(row, ("sql", "executeMillis", "count")), ensure_ascii=False)[:240])
    print("诊断建议：", json.dumps(advice, ensure_ascii=False)[:600])
    print("Top 接口：", json.dumps([brief(r, ("name", "count", "avgMillis")) for r in top_if[:3]], ensure_ascii=False)[:300])
    print(f"server.degraded={data.get('serverDegraded')} redisAvailable={cache.get('available')} "
          f"mem={server.get('mem', {}).get('usage') if isinstance(server.get('mem'), dict) else '?'}")

    facts["diagnosis"] = {
        "errors": len(errors), "businessTips": len(tips),
        "slowOperations": len(slow_ops), "slowSql": len(slow_sql),
        "events": len(ev_rows),
    }

    # 四、服务健康（SSH 只读：systemd 状态 + 近 24h 错误日志统计）
    try:
        jump, target, pw130 = remote130.connect()
        code, show, _ = remote130.run(
            target, f"systemctl show {SERVICE} -p ActiveState -p SubState -p MainPID -p NRestarts")
        show = show.strip()
        print("systemd：", show.replace("\n", " "))
        code, err_log, _ = remote130.run(
            target,
            f"journalctl -u {SERVICE} --since '24 hours ago' --no-pager | grep -c -iE 'ERROR|Exception' || true")
        err_log = err_log.strip()
        code, tail, _ = remote130.run(
            target,
            "journalctl -u " + SERVICE + " --since '24 hours ago' --no-pager -g 'ERROR' | tail -20 || true")
        tail = tail.strip()
        print(f"journalctl 近24h ERROR/Exception 行数：{err_log}")
        if tail:
            print("ERROR 尾部摘录：")
            print("\n".join(tail.splitlines()[-10:]))
        facts["service"] = {"systemd": show.replace("\n", "; "), "errorLines": err_log}
        (OUT_DIR / "service_log_tail.txt").write_text(tail, encoding="utf-8")
        target.close()
        jump.close()
    except Exception as exc:
        print("SSH 健康核对失败：", type(exc).__name__)
        facts["service"] = {"sshError": type(exc).__name__}

    (OUT_DIR / "facts.json").write_text(json.dumps(facts, ensure_ascii=False, indent=2), encoding="utf-8")
    print("产物目录：", OUT_DIR)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
