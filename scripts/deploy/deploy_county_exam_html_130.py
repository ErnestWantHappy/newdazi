"""发布区域抽测网页作品和小数评分，沿用 130 的备份、切换与回退。"""
import json
import sys

import deploy_flowchart_submit_fix_130 as core

core.RELEASE = '20261207_county_exam_html_v1'
core.VERSION = '1.30.117'
core.OLD_VERSION = core.FRONTEND_VERSION = '1.30.116'
core.TITLE = '区域抽测网页作品与小数评分'
core.ARTIFACT_DIR = core.ROOT / 'output/release-20261207-county-exam-html-130-final'
core.SQL_NAME = 'platform_update_1_30_117_20261207.sql'
core.SQL_PATH = core.ROOT / 'sql' / core.SQL_NAME

releases = '/data/apps/xueyeceping/releases/'
old = releases + '20261204_county_exam_fix_v1'
core.OLD_FRONTEND = old + '/frontend'
core.OLD_BACKEND = old + '/backend'
core.OLD_JAR = old + '/ruoyi-admin.jar'
core.OLD_JAR_SHA = 'b9ac8c655c0d3e0cfbf3a4deeb2c54242ebaea6ce61ea708d9afbbfbe90cedd0'
core.OLD_INDEX_SHA = 'ec3e57a228d31429ff3263844741fed42afe989abd4f1f0086c32474c3f5895c'
core.NEW_RELEASE = releases + core.RELEASE
core.NEW_FRONTEND = core.NEW_RELEASE + '/frontend'
core.NEW_BACKEND = core.NEW_RELEASE + '/backend'
core.NEW_JAR = core.NEW_RELEASE + '/ruoyi-admin.jar'
jar = core.ROOT / 'RuoYi-Vue/ruoyi-admin/target/ruoyi-admin.jar'
migration = core.ROOT / 'sql/county_exam_decimal_grade_v1.sql'

original_package = core.package_artifacts
original_preflight = core.preflight
original_switch = core.switch
original_validate = core.validate_artifacts


def package():
    manifest = original_package(jar=jar, dist=core.ROOT / 'RuoYi-Vue3/dist')
    manifest.update(baseRelease='20261204_county_exam_fix_v1', databaseChanges=True,
                    migration={'name': migration.name, 'sha256': core.sha256_file(migration)})
    (core.ARTIFACT_DIR / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    return manifest


def validate(directory=None):
    manifest = original_validate(directory)
    if manifest.get('migration') != {'name': migration.name, 'sha256': core.sha256_file(migration)}:
        raise core.DeployError('小数评分迁移脚本与制品清单不一致')
    return manifest


def verify_schema(client, password, config):
    rows = core.db_query(client, password, '''
SELECT table_name, column_type, is_nullable, column_default FROM information_schema.columns
WHERE table_schema=DATABASE() AND column_name='score'
  AND table_name IN ('biz_county_exam_answer','biz_county_exam_grading_detail');
''', config)
    if {row[0] for row in rows} != {'biz_county_exam_answer', 'biz_county_exam_grading_detail'} or any(
            row[1] not in ('int', 'decimal(11,1)') or row[2] != 'YES' or row[3] not in ('0','0.0') for row in rows):
        raise core.DeployError('抽测两列评分结构与迁移基线不符')
    return all(row[1] == 'decimal(11,1)' for row in rows)


def preflight(client, password, config, require_absent=True, allow_activity=False):
    if allow_activity:
        raise core.DeployError('本轮发布必须避开课堂活动')
    state = original_preflight(client, password, config, require_absent=require_absent)
    active = core.db_query(client, password, "SELECT COUNT(*) FROM biz_county_exam WHERE status='1' AND del_flag='0';", config)
    if active != [['0']]:
        raise core.DeployError('存在进行中的抽测，停止切换')
    verify_schema(client, password, config)
    return state


def migrate_and_switch(client, password):
    # 主流程已完成整库备份和制品校验，旧版本可继续读取历史整数。
    # 回退时保留小数列，避免把已有的小数评分转成整数。
    config = core.db_config_path(client)
    if not verify_schema(client, password, config):
        core.db_query(client, password, 'SET SESSION lock_wait_timeout=5;\n' + migration.read_text(encoding='utf-8'), config)
    if not verify_schema(client, password, config):
        raise core.DeployError('抽测小数评分迁移后核对失败')
    print('两列小数评分迁移核对通过', flush=True)
    original_switch(client, password)


if __name__ == '__main__':
    core.package_artifacts = package
    if '--mode' in sys.argv and sys.argv[sys.argv.index('--mode') + 1] != 'package':
        core.validate_artifacts = validate
    core.preflight = preflight
    core.switch = migrate_and_switch
    if jar.is_file():
        core.JAR_SHA_1_30_98 = core.sha256_file(jar)
    sys.exit(core.main())
