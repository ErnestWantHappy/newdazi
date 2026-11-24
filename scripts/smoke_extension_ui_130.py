"""130 线上教师端只读冒烟：拓展课成员管理账号/年级列、签到名单、Python 题单可见。

不新增/修改任何数据，只截图与读取。产物：output/playwright/extension-fix-130/
"""
from __future__ import annotations

import json
import re
from pathlib import Path

from playwright.sync_api import expect, sync_playwright

ROOT = Path(__file__).resolve().parents[1]
SECRETS = ROOT / "contexts/secrets.local.md"
OUT = ROOT / "output" / "playwright" / "extension-fix-130"


def credentials() -> tuple[str, str]:
    match = re.search(r"郑东旭教师账号：`([^`]+)`\s*/\s*`([^`]+)`", SECRETS.read_text(encoding="utf-8"))
    if not match:
        raise SystemExit("未找到教师凭据")
    return match.group(1), match.group(2)


def main() -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    username, password = credentials()
    result: dict = {"steps": {}}
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(headless=True)
        context = browser.new_context(viewport={"width": 1500, "height": 950})
        page = context.new_page()
        page.goto("http://10.52.1.130/login", wait_until="domcontentloaded")
        page.get_by_placeholder("账号").fill(username)
        page.get_by_placeholder("密码").fill(password)
        page.get_by_role("button", name="登 录").click()
        dialog = page.get_by_role("dialog", name="选择所属校区")
        try:
            expect(dialog).to_be_visible(timeout=8000)
            radio = dialog.get_by_role("radio", name="大目湾学校(小学部)")
            if not radio.is_checked():
                radio.click(force=True)
            dialog.get_by_role("button", name="确 定").click()
        except AssertionError:
            pass
        page.wait_for_url(re.compile(r"/(index|teacher-dashboard)"), timeout=30000)
        result["steps"]["login"] = True

        page.goto("http://10.52.1.130/teacher-dashboard/index", wait_until="domcontentloaded")
        expect(page.get_by_text("拓展课", exact=True).first).to_be_visible(timeout=30000)
        row = page.get_by_role("row", name=re.compile("python2026"))
        expect(row).to_be_visible(timeout=20000)
        result["steps"]["python2026"] = row.inner_text().replace("\n", " | ")[:200]

        row.get_by_role("button", name="成员管理").click()
        drawer = page.get_by_role("dialog", name=re.compile("成员管理"))
        expect(drawer.get_by_text("当前成员")).to_be_visible(timeout=20000)
        expect(drawer.locator("#extension-member-title .section-count")).to_have_text("30 人", timeout=20000)
        table = drawer.get_by_label("当前拓展班成员")
        headers = table.locator("thead th").all_inner_texts()
        first_rows = table.locator("tbody tr").all_inner_texts()
        result["steps"]["memberDrawer"] = {"headers": headers, "rows": [r.replace("\t", " | ") for r in first_rows[:6]]}
        assert any("登录账号" in h for h in headers), headers
        assert any("年级班级" in h for h in headers), headers
        page.screenshot(path=str(OUT / "01-members.png"), full_page=False)

        drawer.locator(".el-drawer__close-btn, .el-dialog__headerbtn").first.click()
        row.get_by_role("button", name="签到情况").click()
        signin = page.get_by_role("dialog", name=re.compile("签到与历史"))
        expect(signin).to_be_visible(timeout=20000)
        roster = signin.get_by_label("当前课签到名单")
        expect(roster).to_be_visible(timeout=20000)
        signin_headers = roster.locator("thead th").all_inner_texts()
        signin_rows = roster.locator("tbody tr").all_inner_texts()
        result["steps"]["signin"] = {"headers": signin_headers, "rows": [r.replace("\t", " | ") for r in signin_rows[:5]]}
        assert any("登录账号" in h for h in signin_headers), signin_headers
        assert any("年级班级" in h for h in signin_headers), signin_headers
        page.screenshot(path=str(OUT / "02-signin.png"))
        signin.locator(".el-dialog__headerbtn").first.click()

        page.goto("http://10.52.1.130/python-practice?extensionClassId=4", wait_until="domcontentloaded")
        expect(page.get_by_text("python2026 Python题单").first).to_be_visible(timeout=30000)
        result["steps"]["plans"] = page.get_by_text("python2026 Python题单").first.inner_text()
        page.screenshot(path=str(OUT / "03-plans.png"))

        page.goto("http://10.52.1.130/teacher-dashboard/index", wait_until="domcontentloaded")
        page.get_by_text("python2026", exact=True).first.click(button="left")
        result["ok"] = True
        context.close()
        browser.close()
    (OUT / "result.json").write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
