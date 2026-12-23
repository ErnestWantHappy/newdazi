import hashlib
import json
from archive import snapshot, ARCHIVE
from audit_photos import remote130, read, OUT


def history(art):
    data=snapshot('student python_practice_submission')
    eligible={row['student_id'] for row in data['student'] if str(row['class_code']).isdigit() and 1<=int(row['class_code'])<=30 and str(row['entry_year']).isdigit() and 2017<=int(row['entry_year'])<=2026}
    rows=[row for row in data['python_practice_submission'] if row['student_id'] in eligible and row['submitted_at'].startswith('2026-08-26') and row['submit_type']=='SUBMIT' and row['source_code'].strip().replace('\r','')==art['code']]
    assert art['code'].splitlines()==['from turtle import *','speed(100)',f"s1 = {art['length']}",f"s2 = {art['angle']}",f"for i in range({art['count']}):",'    forward(s1)','    right(s2)','','done()']
    return dict(matches=len(rows),archive=hashlib.sha256(ARCHIVE.read_bytes()).hexdigest(),code=hashlib.sha256(art['code'].encode()).hexdigest())


def distribution():
    return """SELECT question_id,first_pass,COUNT(*) FROM (
        SELECT question_id,student_id,MIN(IF(status_code='ACCEPTED',attempt,NULL)) first_pass FROM (
        SELECT p.question_id,p.student_id,p.status_code,ROW_NUMBER() OVER (PARTITION BY p.question_id,p.student_id ORDER BY p.submitted_at,p.submission_id) attempt
        FROM biz_python_practice_submission p JOIN biz_student stu ON p.student_id=stu.student_id
        WHERE p.submit_type='SUBMIT' AND p.submitted_at>='2026-09-01' AND p.submitted_at<'2026-12-12'
        AND stu.class_code BETWEEN 1 AND 30 AND stu.entry_year BETWEEN 2017 AND 2026) ranked
        GROUP BY question_id,student_id HAVING MAX(IF(attempt=1 AND status_code IN ('SYNTAX_ERROR','WRONG_ANSWER','RUNTIME_ERROR','PARTIAL'),1,0))=1
        AND first_pass IS NOT NULL) passing GROUP BY question_id,first_pass ORDER BY question_id,first_pass"""


def profiles(rows):
    result={}
    for question,attempt,number in rows:
        result.setdefault(question,{})[attempt]=int(number)
    return result


def main():
    facts=json.loads((OUT.parent/'assets/facts.json').read_text(encoding='utf8'))
    print('archive',history(facts['art']))
    jump,client,password=remote130.connect()
    try:
        groups=profiles(read(client,password,distribution()))
        print('retry',sorted([(sum(counts.values()),key,counts) for key,counts in groups.items()],reverse=True)[:6])
        print('rubric',read(client,password,"SELECT GROUP_CONCAT(column_name) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name IN ('biz_student_answer','biz_scoring_detail') AND column_name REGEXP 'mark|review|comment|grad|check|teacher|evaluat|feedback'"))
    finally:
        client.close()
        jump.close()


if __name__=='__main__':
    try:
        main()
    except Exception as failure:
        print(type(failure).__name__)
        raise SystemExit(1)
