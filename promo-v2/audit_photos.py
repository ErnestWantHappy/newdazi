import json
import sys
from pathlib import Path
from local import ROOT, OUT

sys.path.insert(0,str(ROOT/'scripts/deploy'))
import remote130
from update_case_summary_130 import db_query, db_config_path


def read(client, password, query):
    assert query.upper().strip().startswith('SELECT ') and ';' not in query
    statement='START TRANSACTION READ ONLY;\n'+query+';\nROLLBACK;'
    return db_query(client,password,statement,'read_film_photo_totals',db_config_path(client))


def main():
    jump,client,password=remote130.connect()
    try:
        checks={
            'columns':"SELECT TABLE_NAME,GROUP_CONCAT(COLUMN_NAME ORDER BY ORDINAL_POSITION) FROM information_schema.columns WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME IN ('biz_research_post','biz_research_topic','biz_research_resource') AND COLUMN_NAME NOT REGEXP 'token|password' GROUP BY TABLE_NAME",
            'permissions':"SELECT COUNT(*) FROM information_schema.columns WHERE TABLE_SCHEMA=DATABASE() AND (table_name REGEXP 'consent|portrait|media_release|copyright' OR column_name REGEXP 'portrait|publicity|copyright|consent|commercial_use|photo_release|promotion_permission' OR column_comment REGEXP '外宣|对外宣传|肖像|照片授权|图像授权|版权同意')",
            'posts':"""SELECT p.post_type,count(*),sum((length(p.content_html)-length(replace(p.content_html,'<img','')))/4),sum(p.content_text REGEXP '宣传授权|已获授权|同意公开|肖像|对外宣传|同意使用|获准发布|授权发布|允许转载|授权使用|同意发布|用于宣传|授权书'),sum(p.content_text REGEXP '禁止转载|未经授权|禁止外传|不可外传|不对外') FROM biz_research_post p JOIN biz_research_topic t USING(topic_id) WHERE p.del_flag='0' AND t.del_flag='0' GROUP BY p.post_type""",
            'topics':"SELECT count(*),sum(public_share_enabled),sum(content_html REGEXP '宣传授权|已获授权|同意公开|肖像|对外宣传|同意使用|获准发布|授权发布|允许转载|授权使用|同意发布|用于宣传|授权书'),sum((length(content_html)-length(replace(content_html,'<img','')))/4) FROM biz_research_topic WHERE del_flag='0'",
            'events':"SELECT t.topic_id, DATE_FORMAT(t.create_time,'%Y-%m'),count(*),sum((length(p.content_html)-length(replace(p.content_html,'<img','')))/4), t.public_share_enabled FROM biz_research_post p JOIN biz_research_topic t USING(topic_id) WHERE p.del_flag='0' AND t.del_flag='0' AND p.post_type='MOMENT' AND p.content_html LIKE '%<img%' GROUP BY t.topic_id,DATE_FORMAT(t.create_time,'%Y-%m'),t.public_share_enabled ORDER BY 4 DESC LIMIT 32"
        }
        checks['topics']=checks['topics'].replace('sum(public_share_enabled)',"sum(public_share_enabled='Y')")
        checks['attachments']="SELECT COUNT(*),SUM(CONCAT_WS(' ',r.resource_name,r.original_file_name,r.description) REGEXP '肖像|授权|对外宣传|版权|同意书|承诺书|禁止转载|不可外传') FROM biz_research_resource r JOIN biz_research_post p USING(post_id) JOIN biz_research_topic t USING(topic_id) WHERE p.del_flag='0' AND r.del_flag='0' AND t.del_flag='0'"
        results={}
        for name,query in checks.items():
            results[name]=read(client,password,query)
            print(name,results[name])
        (OUT/'audit.json').write_text(json.dumps(results,ensure_ascii=False,indent=2),encoding='utf-8')
    finally:
        client.close()
        jump.close()


if __name__=='__main__':
    try:
        main()
    except Exception as error:
        print(type(error).__name__)
        raise SystemExit(1)
