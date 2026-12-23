# -*- coding: utf-8 -*-
"""
130 只读真实素材提取与脱敏脚本（绝不写库、不改配置、不打印任何密码或学生隐私）
"""
import base64
import hashlib
import json
import os
import re
import subprocess
import sys
import tempfile
import time
from pathlib import Path

import paramiko

ROOT = Path(__file__).resolve().parent.parent
REPO_ROOT = ROOT.parent
BUNDLE_DIR = ROOT / "data" / "real_bundle"
RAW_WORKS_DIR = ROOT / "build" / "raw_works"
RAW_RESEARCH_DIR = ROOT / "build" / "raw_research"
BUNDLE_DIR.mkdir(parents=True, exist_ok=True)
RAW_WORKS_DIR.mkdir(parents=True, exist_ok=True)
RAW_RESEARCH_DIR.mkdir(parents=True, exist_ok=True)

FP123 = "uXOH9wM5raU+ngVjFjZr3GtCK4rTL27ydlXCI3qR5yU"
FP130 = "DiFXqb+9fyOV/iZWLVSKjOe7UCPyX8lreNgjd20QfOI"


class PinnedPolicy(paramiko.MissingHostKeyPolicy):
    def __init__(self, expected: str):
        self.expected = expected

    def missing_host_key(self, client, hostname, key):
        actual = base64.b64encode(hashlib.sha256(key.asbytes()).digest()).decode().rstrip("=")
        if actual != self.expected:
            raise RuntimeError(f"SSH fingerprint mismatch for {hostname}")
        client.get_host_keys().add(hostname, key.get_name(), key)


def connect_130():
    sec = (REPO_ROOT / "contexts" / "secrets.local.md").read_text(encoding="utf-8")
    pw123 = re.search(r"内网服务器 10\.52\.1\.123.*?Windows 密码 \| `([^`]+)`", sec, re.S).group(1)
    pw130 = re.search(r"Ubuntu 扩展服务器 10\.52\.1\.130.*?SSH 密码：`([^`]+)`", sec, re.S).group(1)

    jump = paramiko.SSHClient()
    jump.set_missing_host_key_policy(PinnedPolicy(FP123))
    jump.connect("10.52.1.123", username="Administrator", password=pw123, look_for_keys=False, allow_agent=False, timeout=25)
    ch = jump.get_transport().open_channel("direct-tcpip", ("10.52.1.130", 22), ("127.0.0.1", 0))
    t = paramiko.SSHClient()
    t.set_missing_host_key_policy(PinnedPolicy(FP130))
    t.connect("10.52.1.130", username="admin2", password=pw130, sock=ch, look_for_keys=False, allow_agent=False, timeout=25)
    return jump, t


def sanitize_code(code: str) -> str:
    """去除可能含学生姓名/学号的注释行，保留纯粹算法逻辑。"""
    cleaned = []
    for line in (code or "").splitlines():
        s = line.strip()
        if s.startswith("#") and any(k in s for k in ["姓名", "学号", "班级", "名字", "作者", "学生"]):
            continue
        # 去除行内中文人名式注释
        line_no_pii = re.sub(r"#.*?(?:姓名|学号|班级|同学).*$", "", line)
        cleaned.append(line_no_pii.rstrip())
    return "\n".join(cleaned).strip()


def sanitize_text(txt: str) -> str:
    if not txt:
        return ""
    # 屏蔽可能出现的长数字学号或手机号
    txt = re.sub(r"\b\d{6,12}\b", "***", txt)
    return txt.strip()


def run_python_locally(source: str, stdin_text: str) -> dict:
    """在本地隔离临时文件中真实运行学生 Python 源码，取真实 stdout 与耗时。"""
    with tempfile.NamedTemporaryFile("w", suffix=".py", delete=False, encoding="utf-8") as tf:
        tf.write(source)
        tmp_path = tf.name
    t0 = time.perf_counter()
    try:
        proc = subprocess.run(
            [sys.executable, "-X", "utf8", tmp_path],
            input=stdin_text or "",
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            timeout=3,
        )
        elapsed_ms = round((time.perf_counter() - t0) * 1000, 1)
        return {
            "ok": proc.returncode == 0,
            "stdout": proc.stdout.strip()[:400],
            "elapsed_ms": elapsed_ms,
        }
    except Exception as exc:
        return {"ok": False, "stdout": "", "elapsed_ms": 0.0, "err": str(exc)}
    finally:
        if os.path.exists(tmp_path):
            os.unlink(tmp_path)


def main() -> None:
    jump, t = connect_130()
    print("Connected read-only to 130 via 123 jump host.")

    remote_script = r'''python3 - << "PYEOF"
import json, os, re, subprocess

yml = open("/data/apps/xueyeceping/releases/20261008_seat_install_v1/config/application-druid.yml").read()
usr = re.search(r"username:\s*(\S+)", yml).group(1)
pwd = re.search(r"password:\s*(\S+)", yml).group(1)

def q_rows(sql):
    p = subprocess.run(["mysql", "-u", usr, f"-p{pwd}", "ry-vue", "-N", "-B", "-e", sql], capture_output=True, text=True)
    if p.returncode != 0:
        raise RuntimeError(p.stderr.replace(pwd, "***"))
    rows = []
    for line in p.stdout.splitlines():
        if line:
            rows.append(line.split("\t"))
    return rows

# 1. Exact platform totals
totals_raw = q_rows("""
SELECT "schools_active", COUNT(*) FROM sys_dept WHERE status="0" AND del_flag="0" AND parent_id > 0
UNION ALL SELECT "students", COUNT(*) FROM biz_student
UNION ALL SELECT "lessons", COUNT(*) FROM biz_lesson
UNION ALL SELECT "answers", COUNT(*) FROM biz_student_answer
UNION ALL SELECT "practical_artifacts", COUNT(*) FROM biz_practical_artifact
UNION ALL SELECT "programming_subs", COUNT(*) FROM biz_programming_submission
UNION ALL SELECT "python_practice_subs", COUNT(*) FROM biz_python_practice_submission
UNION ALL SELECT "flowchart_subs", COUNT(*) FROM biz_flowchart_submission
UNION ALL SELECT "iot_events", COUNT(*) FROM biz_iot_event
UNION ALL SELECT "research_topics", COUNT(*) FROM biz_research_topic WHERE del_flag="0"
UNION ALL SELECT "research_posts", COUNT(*) FROM biz_research_post WHERE del_flag="0"
UNION ALL SELECT "textbook_books", COUNT(*) FROM biz_textbook_book
UNION ALL SELECT "textbook_pages", COUNT(*) FROM biz_textbook_page
UNION ALL SELECT "textbook_cases", COUNT(*) FROM biz_textbook_case
UNION ALL SELECT "textbook_resources", COUNT(*) FROM biz_textbook_case_resource
UNION ALL SELECT "ai_applied", COUNT(*) FROM biz_practical_ai_apply_audit
UNION ALL SELECT "scoring_details", COUNT(*) FROM biz_scoring_detail;
""")
totals = {k: int(v) for k, v in totals_raw}

# 2. Daily learning activity series (2026 real days)
daily_raw = q_rows("""
SELECT DATE(submit_time) d, COUNT(*) cnt
FROM biz_student_answer
WHERE submit_time >= '2026-01-01' AND submit_time <= '2026-12-31'
GROUP BY DATE(submit_time)
ORDER BY d ASC
""")
daily_series = [{"date": d, "count": int(c)} for d, c in daily_raw]

# 3. Anonymous student typing growth trajectories (no student_id exported!)
traj_raw = q_rows("""
SELECT GROUP_CONCAT(ROUND(typing_speed, 1) ORDER BY submit_time ASC SEPARATOR ',') speeds
FROM biz_typing_submit_record
WHERE typing_speed > 8 AND typing_speed < 180
GROUP BY student_id, question_id
HAVING COUNT(*) >= 4
ORDER BY MAX(typing_speed) - MIN(typing_speed) DESC
LIMIT 24
""")
trajectories = []
for (sp_str,) in traj_raw:
    arr = [float(x) for x in sp_str.split(",") if x]
    if len(arr) >= 4 and arr[-1] > arr[0] + 6:
        trajectories.append(arr[:10])
    if len(trajectories) >= 12:
        break

# 4. Real high-score Python works + sample input from test cases
py_raw = q_rows("""
SELECT s.submission_id, s.question_id, COALESCE(cfg.title, 'Python编程任务'),
       s.passed_case_count, s.total_case_count,
       REPLACE(REPLACE(TO_BASE64(s.source_code), '\n', ''), '\r', ''),
       COALESCE((SELECT REPLACE(REPLACE(TO_BASE64(tc.input_text), '\n', ''), '\r', '') FROM biz_programming_test_case tc WHERE tc.question_id = s.question_id AND tc.is_public = 1 LIMIT 1), '')
FROM biz_programming_submission s
LEFT JOIN biz_programming_question_config cfg ON cfg.question_id = s.question_id
WHERE s.status_code = 'AC'
  AND s.passed_case_count = s.total_case_count AND s.total_case_count >= 2
  AND CHAR_LENGTH(s.source_code) BETWEEN 140 AND 820
  AND s.source_code NOT LIKE '%input(%' OR (s.source_code LIKE '%print(%' AND CHAR_LENGTH(s.source_code) BETWEEN 140 AND 820)
ORDER BY s.submission_id DESC
LIMIT 30
""")

# 5. Real high-score flowchart submissions
fc_raw = q_rows("""
SELECT submission_id, COALESCE(suggested_score, 100), REPLACE(REPLACE(TO_BASE64(document_json), '\n', ''), '\r', '')
FROM biz_flowchart_submission
WHERE CHAR_LENGTH(document_json) BETWEEN 450 AND 4500
  AND COALESCE(suggested_score, 0) >= 80
ORDER BY submission_id DESC
LIMIT 12
""")

# 6. Real teacher scoring criteria & AI-applied feedback snippets (anonymized)
fb_raw = q_rows("""
SELECT item_name
FROM biz_scoring_item
WHERE CHAR_LENGTH(TRIM(item_name)) BETWEEN 6 AND 28
GROUP BY item_name
ORDER BY MAX(item_id) DESC LIMIT 20
""")

# 7. Real research topics (no test topic)
res_topics = q_rows("""
SELECT topic_id, title, DATE(activity_time), reply_count, view_count
FROM biz_research_topic
WHERE del_flag='0' AND title NOT LIKE '%测试%'
ORDER BY reply_count DESC, view_count DESC
LIMIT 12
""")

# 8. Real high-score student practical artifact PNG preview paths (diverse questions)
art_raw = q_rows("""
SELECT att.question_id_fix, att.preview_path, att.file_extension
FROM (
  SELECT v.artifact_id, a.question_id AS question_id_fix, pa.preview_path, pa.file_extension,
         ROW_NUMBER() OVER (PARTITION BY a.question_id ORDER BY v.version_id DESC) rn
  FROM biz_practical_submission_version v
  JOIN biz_practical_artifact a ON a.artifact_id = v.artifact_id
  JOIN biz_practical_attachment pa ON pa.version_id = v.version_id
  WHERE v.score_snapshot >= 85
    AND pa.preview_path IS NOT NULL AND pa.preview_path != ''
    AND pa.preview_path LIKE '%.png'
) att
WHERE att.rn <= 4
LIMIT 85
""")

# 9. List research-activity photos >= 45KB on disk
res_files = []
base_res = "/data/upload/upload/research-activity"
for dp, dn, fn in os.walk(base_res):
    for f in sorted(fn):
        if f.lower().endswith((".jpg", ".jpeg", ".png", ".webp")):
            full = os.path.join(dp, f)
            sz = os.path.getsize(full)
            if sz >= 45000:
                res_files.append((full, sz))
res_files.sort(key=lambda x: -x[1])

out = {
    "totals": totals,
    "daily_series": daily_series,
    "trajectories": trajectories,
    "py_raw": py_raw,
    "fc_raw": fc_raw,
    "fb_raw": [r[0] for r in fb_raw],
    "res_topics": res_topics,
    "art_paths": [r[1] for r in art_raw],
    "res_files": [f for f, _ in res_files[:180]],
}
print("JSON_BEGIN")
print(json.dumps(out, ensure_ascii=False))
PYEOF
'''

    _, stdout, stderr = t.exec_command(remote_script, timeout=60)
    raw_out = stdout.read().decode("utf-8", errors="ignore")
    err_out = stderr.read().decode("utf-8", errors="ignore").strip()
    if "JSON_BEGIN" not in raw_out:
        print("REMOTE_ERR:", err_out[:500])
        raise RuntimeError("Failed to extract JSON from 130")

    data = json.loads(raw_out.split("JSON_BEGIN", 1)[1].strip())

    # 1. Save real_metrics.json
    metrics = {
        "captured_at": "2026-12-13",
        "totals": data["totals"],
        "daily_series": data["daily_series"],
        "trajectories": data["trajectories"],
    }
    (BUNDLE_DIR / "real_metrics.json").write_text(json.dumps(metrics, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"Saved real_metrics.json (daily_points={len(metrics['daily_series'])}, trajectories={len(metrics['trajectories'])})")

    # 2. Decode, sanitize, and locally execute top Python works
    py_works = []
    seen_code_hashes = set()
    for row in data["py_raw"]:
        sid, qid, title, passed, total, b64_code, b64_in = row
        code = base64.b64decode(b64_code).decode("utf-8", errors="ignore")
        code = sanitize_code(code)
        if len(code.splitlines()) < 5 or len(code.splitlines()) > 18:
            continue
        ch = hashlib.md5(code.encode("utf-8")).hexdigest()
        if ch in seen_code_hashes:
            continue
        seen_code_hashes.add(ch)
        sample_in = base64.b64decode(b64_in).decode("utf-8", errors="ignore") if b64_in else ""
        exec_res = run_python_locally(code, sample_in)
        if not exec_res["ok"] or not exec_res["stdout"]:
            continue
        py_works.append({
            "title": sanitize_text(title),
            "passed": int(passed),
            "total": int(total),
            "code": code,
            "sample_input": sample_in.strip(),
            "stdout": sanitize_text(exec_res["stdout"]),
            "elapsed_ms": exec_res["elapsed_ms"],
        })
        if len(py_works) >= 6:
            break
    (BUNDLE_DIR / "real_python_works.json").write_text(json.dumps(py_works, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"Saved real_python_works.json ({len(py_works)} verified runnable student programs)")

    # 3. Decode & sanitize real student flowcharts
    flowcharts = []
    for row in data["fc_raw"]:
        sid, score, b64_json = row
        try:
            doc = json.loads(base64.b64decode(b64_json).decode("utf-8", errors="ignore"))
        except Exception:
            continue
        nodes = doc.get("nodes") or []
        edges = doc.get("edges") or []
        if len(nodes) >= 5 and len(edges) >= 4:
            clean_nodes = []
            for n in nodes:
                lbl = ""
                if isinstance(n.get("text"), dict):
                    lbl = n["text"].get("value", "")
                elif isinstance(n.get("text"), str):
                    lbl = n["text"]
                clean_nodes.append({
                    "id": n.get("id"),
                    "type": n.get("type", "rect"),
                    "x": float(n.get("x", 0)),
                    "y": float(n.get("y", 0)),
                    "text": sanitize_text(lbl) or "步骤",
                })
            clean_edges = [{"sourceNodeId": e.get("sourceNodeId"), "targetNodeId": e.get("targetNodeId")} for e in edges]
            flowcharts.append({"score": float(score), "nodes": clean_nodes, "edges": clean_edges})
        if len(flowcharts) >= 5:
            break
    (BUNDLE_DIR / "real_flowcharts.json").write_text(json.dumps(flowcharts, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"Saved real_flowcharts.json ({len(flowcharts)} real student flowcharts)")

    # 4. Save feedback & research topics
    feedback = [sanitize_text(x) for x in data["fb_raw"] if x]
    research_topics = [
        {"title": sanitize_text(r[1]), "date": r[2], "replies": int(r[3]), "views": int(r[4])}
        for r in data["res_topics"]
    ]
    (BUNDLE_DIR / "real_feedback.json").write_text(json.dumps(feedback[:12], ensure_ascii=False, indent=2), encoding="utf-8")
    (BUNDLE_DIR / "real_research_topics.json").write_text(json.dumps(research_topics, ensure_ascii=False, indent=2), encoding="utf-8")

    # 5. SFTP download real student artifact previews & research photos (dedup by sha256)
    sftp = t.open_sftp()

    works_downloaded = 0
    for idx, rel in enumerate(data["art_paths"]):
        # rel looks like /profile/upload/student-answer-artifact/...
        clean_rel = re.sub(r"^.*?/profile/", "", rel.lstrip("/"))
        remote_p = "/data/upload/" + clean_rel
        local_p = RAW_WORKS_DIR / f"work_{idx:03d}.png"
        try:
            sftp.get(remote_p, str(local_p))
            if local_p.stat().st_size < 35000:
                local_p.unlink()
            else:
                works_downloaded += 1
        except Exception:
            if local_p.exists():
                local_p.unlink()
    print(f"Downloaded {works_downloaded} real student artifact PNGs -> {RAW_WORKS_DIR}")

    seen_hashes = set()
    res_downloaded = 0
    for idx, remote_p in enumerate(data["res_files"]):
        ext = Path(remote_p).suffix.lower()
        local_p = RAW_RESEARCH_DIR / f"res_{idx:03d}{ext}"
        try:
            sftp.get(remote_p, str(local_p))
            h = hashlib.sha256(local_p.read_bytes()).hexdigest()
            if h in seen_hashes or local_p.stat().st_size < 45000:
                local_p.unlink()
            else:
                seen_hashes.add(h)
                res_downloaded += 1
        except Exception:
            if local_p.exists():
                local_p.unlink()
    print(f"Downloaded {res_downloaded} deduplicated real research photos -> {RAW_RESEARCH_DIR}")

    sftp.close()
    t.close()
    jump.close()


if __name__ == "__main__":
    main()
