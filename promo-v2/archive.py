import re
import json
import hashlib
from collections import Counter, defaultdict
from local import ROOT, local

ARCHIVE = ROOT / 'output/migrate-130-full.sql'
ESC = {'r':'\r','n':'\n','t':'\t','0':'\0','Z':'\x1a'}
FIELD = re.compile(r"(?:'((?:[^'\\]|\\.)*)'|([^,()]*))([,)])")


def snapshot(tables):
    select = {('biz_'+name).encode():name for name in tables.split()}
    collected = defaultdict(list)
    schema = {}
    table = None
    with ARCHIVE.open('rb') as stream:
        for line in stream:
            if line.startswith(b'CREATE TABLE `'):
                table = select.get(line.split(b'`',2)[1])
                if table:
                    schema[table] = []
            elif table and line.startswith(b'  `'):
                schema[table].append(line.split(b'`',2)[1].decode())
            elif line.startswith(b'INSERT INTO `'):
                table = select.get(line.split(b'`',2)[1])
                if not table:
                    continue
                data = line.split(b' VALUES ',1)[1].decode('utf-8').strip().rstrip(';')
                pos = 0
                while pos<len(data):
                    assert data[pos]=='(', (table,pos)
                    pos += 1
                    columns = []
                    while True:
                        match = FIELD.match(data,pos)
                        assert match, (table,pos)
                        literal, raw, end = match.groups()
                        columns.append(re.sub(r'\\(.)',lambda token:ESC.get(token[1],token[1]),literal) if literal is not None else None if raw=='NULL' else raw)
                        pos = match.end()
                        if end==')':
                            break
                    assert len(columns)==len(schema[table]), table
                    collected[table].append(dict(zip(schema[table],columns)))
                    pos += 1
    return collected


def subject(text):
    return ' '.join(re.findall(r'信息科技|年级|教研|课堂|素养|技术|研讨|教学|观摩|培训|交流|活动|分享|评价|县|市|课例|实践|公开课|小学|初中|优质课|研训|研究|设计|资源|教材|人工智能|控制|系统|算法|循环|判断|排序|查找|测试|演示|体验|分支|变量|结构|Python|数据|编码|进制|计算|程序|[0-9]{4}年',text or ''))


def summary():
    data = snapshot('research_topic research_post research_resource flowchart_submission python_practice_submission programming_submission lesson question')
    for name,rows in data.items():
        print(name,len(rows),*rows[0].keys())
    for name in ('python_practice_submission','programming_submission','flowchart_submission'):
        rows = data[name]
        print(name,len(set(row.get('student_id') for row in rows)),Counter(row.get('status') for row in rows).most_common(10))
        for key in ['question_id','lesson_id','result_status','submission_type','submit_type','judge_status','verdict','plan_id']:
            if key in rows[0]:
                print(key,Counter(row[key] for row in rows).most_common(12))
        dates = [str(row.get('submit_time',row.get('create_time')))[:10] for row in rows]
        print(min(dates),max(dates))
    flow = json.loads(data['flowchart_submission'][0]['document_json'])
    print(list(flow),list(flow['nodes'][0]),list(flow['edges'][0]))
    for row in data['research_topic'][:20]:
        print(row['topic_id'],row['create_time'][:10],row['topic_type'],subject(row['title']),row['reply_count'],row['del_flag'])
    for row in data['research_post'][:20]:
        print(row['post_id'],row['topic_id'],row['post_type'],subject(row.get('course_title')),row['del_flag'])
    with local() as query:
        print('课例',query('SELECT origin,status,count(*) FROM biz_textbook_case group by 1,2'))
        print('打字',query('''SELECT question_id,count(distinct lesson_id),count(distinct student_id),count(*),min(submit_time),max(submit_time) FROM biz_student_answer WHERE typing_speed>0 and submit_time<'2026-07-01' GROUP BY 1 ORDER BY 2 DESC LIMIT 8'''))
        for question,items in query('''SELECT item.question_id,group_concat(distinct item.item_name) FROM biz_scoring_item item JOIN biz_scoring_detail detail USING(item_id) GROUP BY 1 ORDER BY count(*) DESC limit 12'''):
            print(question,re.sub(r'[^0-9一二三四五六七八九十题第小项目分对错判断填空选择结果正确操作步骤算法信息程序数据分析格式表格写出填写计算完成画图流程设计结构（）,.，、：。a-zA-Z ]','',items)[:65])


if __name__ == '__main__':
    summary()
