"""本机真实端到端验收：拓展班成员抽屉的年级/班级筛选、模板下载、Excel 导入、手动加入。

前置：本机 8080 后端（含本轮改动）+ 80 前端 dev 已启动，本机库可写。
产物：output/playwright/extension-member-import-20261117/ 截图与结果 JSON。
结束后删除自建测试拓展班。
"""
from __future__ import annotations

import json
import re
import subprocess
import time
from pathlib import Path

from openpyxl import load_workbook
from playwright.sync_api import expect, sync_playwright

ROOT = Path(__file__).resolve().parents[1]
SECRETS = ROOT / "contexts/secrets.local.md"
OUT = ROOT / "output" / "playwright" / "extension-member-import-20261117"
CLASS_NAME = "E2E导入验证20261117"
DB = "xueyeceping_server_20260729"


def credentials() -> tuple[str, str]:
    match = re.search(r"郑东旭教师账号：`([^`]+)`\s*/\s*`([^`]+)`", SECRETS.read_text(encoding="utf-8"))
    if not match:
        raise SystemExit("未找到教师凭据")
    return match.group(1), match.group(2)


def row_count(table) -> int:
    return table.locator("tbody tr").count()


def main() -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    username, password = credentials()
    result: dict = {"class": CLASS_NAME, "steps": {}}
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(headless=True)
        context = browser.new_context(viewport={"width": 1440, "height": 900}, accept_downloads=True)
        page = context.new_page()
        page.goto("http://localhost/login", wait_until="domcontentloaded")
        page.get_by_placeholder("账号").fill(username)
        page.get_by_placeholder("密码").fill(password)
        page.get_by_role("button", name="登 录").click()
        # 同一教师可能挂多校区，登录后先选小学部
        school_dialog = page.get_by_role("dialog", name="选择所属校区")
        try:
            expect(school_dialog).to_be_visible(timeout=8000)
            radio = school_dialog.get_by_role("radio", name="大目湾学校(小学部)")
            if not radio.is_checked():
                radio.click(force=True)
            school_dialog.get_by_role("button", name="确 定").click()
        except AssertionError:
            pass
        page.wait_for_url(re.compile(r"/(index|teacher-dashboard)"), timeout=30000)
        result["steps"]["login"] = True

        page.goto("http://localhost/teacher-dashboard/index", wait_until="domcontentloaded")
        expect(page.get_by_text("拓展课", exact=True).first).to_be_visible(timeout=30000)

        # 建班
        page.get_by_role("button", name="新建拓展班").click()
        dialog = page.get_by_role("dialog", name="新建拓展班")
        dialog.get_by_label("班级名称").fill(CLASS_NAME)
        dialog.get_by_role("button", name="保存拓展班").click()
        row = page.get_by_role("row", name=re.compile(CLASS_NAME))
        expect(row).to_be_visible(timeout=15000)
        result["steps"]["createClass"] = True

        # 成员管理
        row.get_by_role("button", name="成员管理").click()
        drawer = page.get_by_role("dialog", name=re.compile("成员管理"))
        count_text = drawer.locator("#extension-member-title .section-count")
        expect(count_text).to_have_text("0 人", timeout=15000)
        page.screenshot(path=str(OUT / "01-drawer.png"))

        # 年级 + 班级筛选
        drawer.locator('[aria-label="按年级筛选"]').click(force=True)
        page.get_by_role("option", name=re.compile("2023级")).click()
        drawer.locator('[aria-label="按班级筛选"]').click(force=True)
        page.get_by_role("option", name=re.compile("2023级1班")).click()
        drawer.get_by_role("button", name="搜索").click()
        candidates = drawer.get_by_label("候选学生")
        expect(candidates.locator("tbody tr").first).to_be_visible(timeout=15000)
        rows = row_count(candidates)
        names = candidates.locator("tbody tr td:nth-child(2)").all_inner_texts()[:5]
        result["steps"]["filter"] = {"rows": rows, "names": names}
        assert rows == 45, f"筛选候选数应为45，实际{rows}"
        page.screenshot(path=str(OUT / "02-filter-2023-1.png"))

        # 手动加入 1 人
        candidates.locator("tbody tr").first.locator(".el-checkbox__inner").click(force=True)
        drawer.get_by_role("button", name=re.compile("加入所选")).click()
        expect(count_text).to_have_text("1 人", timeout=15000)
        result["steps"]["manualAdd"] = names[0]

        # 模板下载
        drawer.get_by_role("tab", name="Excel 导入").click()
        with page.expect_download() as download_info:
            drawer.get_by_role("button", name="下载导入模板").click()
        download = download_info.value
        template = OUT / "template.xlsx"
        download.save_as(str(template))
        book = load_workbook(template)
        headers = [cell.value for cell in book["成员名单"][1]][:3]
        result["steps"]["template"] = {"sheets": book.sheetnames, "headers": headers}
        assert headers == ["姓名", "入学年份", "班级"], headers

        # 填 2 个真实学生 + 1 个不存在，另加 1 个文件内重复
        sheet = book["成员名单"]
        for row_no, values in enumerate([
            ("02鲍泽毅", "2023", "1"),
            ("03陈静缘", "2023", "1"),
            ("02鲍泽毅", "2023", "1"),
            ("冒烟查无此人", "2023", "1"),
        ], start=2):
            for column, value in enumerate(values, start=1):
                sheet.cell(row=row_no, column=column, value=value)
        upload = OUT / "upload.xlsx"
        book.save(upload)

        drawer.locator('[aria-label="选择 Excel 文件"] input[type=file]').set_input_files(str(upload))
        drawer.get_by_role("button", name="开始导入").click()
        result_dialog = page.get_by_role("dialog", name="导入结果")
        expect(result_dialog).to_be_visible(timeout=30000)
        summary = result_dialog.locator(".import-result .el-alert__title").inner_text()
        counts = {
            "success": result_dialog.locator("#import-success-title .section-count").inner_text(),
            "skipped": result_dialog.locator("#import-skipped-title .section-count").inner_text(),
            "error": result_dialog.locator("#import-error-title .section-count").inner_text(),
        }
        result["steps"]["import"] = {"summary": summary, "counts": counts}
        page.screenshot(path=str(OUT / "03-import-result.png"))
        result_dialog.get_by_role("button", name="关闭").first.click()

        expect(count_text).to_have_text("3 人", timeout=15000)
        members = drawer.get_by_label("当前拓展班成员").locator("tbody tr td:nth-child(1)").all_inner_texts()
        result["steps"]["members"] = members
        page.screenshot(path=str(OUT / "04-members.png"))

        # 清理：关闭浏览器后按班名删除本机测试班
        context.close()
        browser.close()

    sql = (f"DELETE m FROM {DB}.biz_extension_class_member m JOIN {DB}.biz_extension_class c "
           f"ON c.extension_class_id=m.extension_class_id WHERE c.class_name='{CLASS_NAME}';"
           f"DELETE FROM {DB}.biz_extension_class WHERE class_name='{CLASS_NAME}';")
    cleaned = subprocess.run(["mysql", "-uroot", "-p123456", "-h127.0.0.1", "-N", "-B", "-e", sql],
                             capture_output=True, text=True)
    result["cleanup"] = {"rc": cleaned.returncode}
    (OUT / "result.json").write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
