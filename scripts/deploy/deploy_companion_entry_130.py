"""发布智能学伴平台入口（默认关闭），沿用 130 的备份、切换与回退。

本次同时更新前后端：后端只新增学伴接口与配置类，默认 enabled=false 时不改变
任何既有业务；前端新增的书架、阅读器、学生首页和课堂入口在目录为空时隐藏。
"""
import json
import sys

import deploy_flowchart_submit_fix_130 as core

core.RELEASE = '20261207_companion_entry_v1'
core.VERSION = '1.30.121'
core.OLD_VERSION = core.FRONTEND_VERSION = '1.30.120'
core.TITLE = '智能学伴平台入口（默认关闭）'
core.ARTIFACT_DIR = core.ROOT / 'output/release-20261207-companion-entry-130'
core.SQL_NAME = 'platform_update_1_30_121_20261207.sql'
core.SQL_PATH = core.ROOT / 'sql' / core.SQL_NAME

releases = '/data/apps/xueyeceping/releases/'
old = releases + '20261207_guide_sheet_draft_owner_v1'
core.OLD_FRONTEND = old + '/frontend'
core.OLD_BACKEND = old + '/backend'
core.OLD_JAR = releases + '20261207_county_exam_html_v1/ruoyi-admin.jar'
core.OLD_JAR_SHA = '5bbe8cfc588ac99e61dbb236e991a2d9183a8993db2fbaa3512b640e5c9c4ddf'
core.OLD_INDEX_SHA = 'c024baf2ce033e78042c2ae4ba477ec89dd5870c97bdb9e4cf8a21ef2bcdf1cb'
core.NEW_RELEASE = releases + core.RELEASE
core.NEW_FRONTEND = core.NEW_RELEASE + '/frontend'
core.NEW_BACKEND = core.NEW_RELEASE + '/backend'
core.NEW_JAR = core.NEW_RELEASE + '/ruoyi-admin.jar'

jar = core.ROOT / 'RuoYi-Vue/ruoyi-admin/target/ruoyi-admin.jar'
original_package = core.package_artifacts


def package():
    manifest = original_package(jar=jar, dist=core.ROOT / 'RuoYi-Vue3/dist')
    manifest.update(baseRelease='20261207_guide_sheet_draft_owner_v1', databaseChanges=False)
    (core.ARTIFACT_DIR / 'manifest.json').write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    return manifest


if __name__ == '__main__':
    core.package_artifacts = package
    if jar.is_file():
        core.JAR_SHA_1_30_98 = core.sha256_file(jar)
    sys.exit(core.main())
