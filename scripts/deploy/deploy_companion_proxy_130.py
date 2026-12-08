"""发布 1.30.123 智能学伴全校全8册同源反代与师生入口改造，沿用 130 的备份、切换与自动回退。"""
import json
import sys

import deploy_flowchart_submit_fix_130 as core

core.RELEASE = '20261208_companion_proxy_v1'
core.VERSION = '1.30.123'
core.OLD_VERSION = core.FRONTEND_VERSION = '1.30.122'
core.TITLE = '小学信息智能学伴全校全8册同源反代上线'
core.ARTIFACT_DIR = core.ROOT / 'output/release-20261208-companion-proxy-130'
core.SQL_NAME = 'platform_update_1_30_123_20261208.sql'
core.SQL_PATH = core.ROOT / 'sql' / core.SQL_NAME

releases = '/data/apps/xueyeceping/releases/'
old = releases + '20261207_companion_pilot_fix_v1'
core.OLD_FRONTEND = old + '/frontend'
core.OLD_BACKEND = old + '/backend'
core.OLD_JAR = old + '/ruoyi-admin.jar'
core.OLD_JAR_SHA = '0f69af30c9d80ab53a33f01ef817a03133c5929a0948d2462a879c95419aceb9'
core.OLD_INDEX_SHA = 'a26ddb7f52c435e8c2a00d878a50cf948d1b11b5a361a1259b4db57a05ad97e3'
core.NEW_RELEASE = releases + core.RELEASE
core.NEW_FRONTEND = core.NEW_RELEASE + '/frontend'
core.NEW_BACKEND = core.NEW_RELEASE + '/backend'
core.NEW_JAR = core.NEW_RELEASE + '/ruoyi-admin.jar'

jar = core.ROOT / 'RuoYi-Vue/ruoyi-admin/target/ruoyi-admin.jar'
original_package = core.package_artifacts


def package():
    manifest = original_package(jar=jar, dist=core.ROOT / 'RuoYi-Vue3/dist')
    manifest.update(baseRelease='20261207_companion_pilot_fix_v1', databaseChanges=False)
    (core.ARTIFACT_DIR / 'manifest.json').write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    return manifest


if __name__ == '__main__':
    core.package_artifacts = package
    if jar.is_file():
        core.JAR_SHA_1_30_98 = core.sha256_file(jar)
    sys.exit(core.main())
