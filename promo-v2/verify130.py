import hashlib
import json
from datetime import datetime, timezone, timedelta
from contextlib import redirect_stdout
from io import StringIO
from archive import snapshot
from audit_photos import remote130, read, OUT
from collect import sheets, ASSETS
from practice import history, distribution, profiles


def matches():
    wanted=json.loads((ASSETS/'flow.json').read_text(encoding='utf-8'))
    hashes={}
    data=snapshot('flowchart_submission student')
    enrolled={person['student_id'] for person in data['student'] if str(person['class_code']).isdigit() and 1<=int(person['class_code'])<=30 and str(person['entry_year']).isdigit() and 2017<=int(person['entry_year'])<=2026}
    with redirect_stdout(StringIO()):
        for row in data['flowchart_submission']:
            if row['student_id'] not in enrolled or not row['submit_time'].startswith('2026-09'):
                continue
            item=sheets([row])
            if item and item[0] in wanted:
                hashes[wanted.index(item[0])]=hashlib.sha256(row['document_json'].encode()).hexdigest()
    assert len(set(hashes.values()))==5
    return ','.join(f"'{digest}'" for digest in hashes.values())


def main():
    facts=json.loads((ASSETS/'facts.json').read_text(encoding='utf-8'))
    archived=history(facts['art'])
    paths=matches()
    checks={
        'flow':f"""SELECT COUNT(DISTINCT SHA2(document_json,256)) FROM biz_flowchart_submission
            WHERE question_id=2028 AND lesson_id IN (292,362) AND submit_time>='2026-09-01' AND submit_time<'2026-10-01'
            AND SHA2(document_json,256) IN ({paths})""",
        'retry':distribution(),
        'classroom':"""SELECT COUNT(*),COUNT(DISTINCT student_id),SUM(blanks),SUM(practical),
            GROUP_CONCAT(FLOOR(TIMESTAMPDIFF(SECOND,first_at,submit_time)/60) ORDER BY submit_time) FROM (
            SELECT grouped.*,MIN(submit_time) OVER (PARTITION BY dept_id,entry_year,class_code,day_key,lesson_id) first_at FROM (
            SELECT ans.answer_id,ans.submit_time,ans.student_id,ans.lesson_id,usr.dept_id,stu.entry_year,stu.class_code,DATE(ans.submit_time) day_key,
            SUM(item.item_name LIKE '%填空%' AND detail.score IS NOT NULL) blanks,SUM(item.item_name LIKE '%操作%' AND detail.score IS NOT NULL) practical
            FROM biz_student_answer ans JOIN biz_scoring_detail detail USING(answer_id)
            JOIN biz_scoring_item item ON item.item_id=detail.item_id AND item.question_id=ans.question_id
            JOIN biz_student stu ON ans.student_id=stu.student_id JOIN sys_user usr ON usr.user_id=stu.user_id
            WHERE ans.question_id=712 AND ans.score IS NOT NULL AND ans.submit_time>='2026-03-01' AND ans.submit_time<'2026-04-01' AND stu.class_code<90
            GROUP BY ans.answer_id,ans.submit_time,ans.student_id,ans.lesson_id,usr.dept_id,stu.entry_year,stu.class_code,DATE(ans.submit_time) HAVING COUNT(*)=2) grouped
            ) cohort GROUP BY dept_id,entry_year,class_code,day_key,lesson_id HAVING COUNT(*)=45 AND COUNT(DISTINCT student_id)=45""",
        'cases':"""SELECT COUNT(DISTINCT c.case_id),COUNT(DISTINCT r.resource_id) FROM biz_textbook_case_resource r JOIN biz_textbook_case c USING(case_id)
            WHERE c.case_id IN (799,800,801) AND c.origin='RESEARCH_ACTIVITY' AND c.status='PUBLISHED' AND r.resource_id BETWEEN 2298 AND 2314"""
    }
    results={'archive_art':archived['matches']>0 and archived['archive']=='cb1e44eee34cf857951b0f3e1c2488869eb5d1cd1c218bc57663a8a1456dc1f6'}
    jump,client,password=remote130.connect()
    try:
        print('archive_art',results['archive_art'])
        for name,query in checks.items():
            try:
                rows=read(client,password,query)
                if name=='classroom':
                    parsed=[]
                    for row in rows:
                        stamps=row[4].split(',')
                        parsed.append([*map(int,row[:4]),[stamps.count(str(minute)) for minute in range(9)]])
                    results[name]=[45,45,45,45,facts['bins']] in parsed
                elif name=='retry':
                    current=profiles(rows)['992062']
                    results[name]=current==facts['attempts'] and sum(current.values())==facts['retried']==59 and current['2']==32
                elif name=='cases':
                    results[name]=rows==[['3','17']]
                else:
                    results[name]=int(rows[0][0]) >= (5 if name=='flow' else 1)
                print(name,results[name],len(rows))
            except Exception as failure:
                results[name]=None
                print(name,type(failure).__name__)
    finally:
        client.close()
        jump.close()
    stamp=datetime.now(timezone(timedelta(hours=8))).isoformat(timespec='seconds')
    (OUT/'verified.json').write_text(json.dumps(dict(at=stamp,checks=results,archive=archived,live_retry=current),indent=2))
    if not all(results.values()):
        raise SystemExit(2)


if __name__=='__main__':
    try:
        main()
    except Exception as failure:
        print(type(failure).__name__)
        raise SystemExit(1)
