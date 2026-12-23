from pathlib import Path
import re
import yaml
import pymysql
from contextlib import contextmanager
from collections import Counter
from urllib.parse import urlsplit

BASE = Path(__file__).resolve().parent
ROOT = BASE.parent
APP = ROOT / 'RuoYi-Vue'
OUT = BASE / 'build'
OUT.mkdir(exist_ok=True)


@contextmanager
def local():
    file = APP / 'ruoyi-admin/src/main/resources/application-druid.yml'
    config = yaml.safe_load(file.read_text(encoding='utf-8-sig'))['spring']['datasource']['druid']['master']
    uri = urlsplit(config['url'].removeprefix('jdbc:'))
    assert uri.hostname in ('localhost', '127.0.0.1') and uri.path == '/xueyeceping_server_20260729'
    with pymysql.connect(host='127.0.0.1', port=uri.port, user=config['username'], password=str(config['password']),
                         database=uri.path[1:], charset='utf8mb4', connect_timeout=4, read_timeout=12) as database:
        with database.cursor() as cursor:
            cursor.execute('START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY')
            def select(statement, args=None):
                assert statement.strip().upper().startswith('SELECT ')
                cursor.execute(statement, args)
                return cursor.fetchall()
            try:
                yield select
            finally:
                database.rollback()


def attachment(path):
    relative = re.sub(r'^.*?(?:/profile/|uploadPath/)', '', path.replace('\\', '/')).lstrip('/')
    for folder in (APP / 'uploadPath', ROOT / 'uploadPath'):
        target = (folder / relative).resolve()
        if target.is_relative_to(folder) and target.is_file():
            return target


def inspect(select):
    for statement in [
        'SELECT file_extension,count(*),min(create_time),max(create_time) FROM biz_practical_attachment GROUP BY 1',
        'SELECT question_type,count(*),count(typing_speed),min(submit_time),max(submit_time) FROM biz_student_answer JOIN biz_question USING(question_id) GROUP BY 1',
        'SELECT lesson_id,question_id,count(*),min(submit_time),max(submit_time) FROM biz_flowchart_submission GROUP BY 1,2',
        'SELECT post_type,count(*),count(distinct author_id),min(create_time),max(create_time) FROM biz_research_post WHERE del_flag=0 GROUP BY 1',
        'SELECT topic_type,count(*),count(distinct creator_id),min(create_time),max(create_time),sum(public_share_enabled) FROM biz_research_topic WHERE del_flag=0 GROUP BY 1',
        'SELECT resource_type,count(*),max(file_size) FROM biz_research_resource WHERE del_flag=0 GROUP BY 1',
        'SELECT category,count(*),sum(bytes) FROM biz_textbook_case_resource GROUP BY 1',
        'SELECT count(*),count(distinct answer_id) FROM biz_scoring_detail',
        'SELECT count(*),count(distinct lesson_id) FROM biz_student_answer WHERE typing_speed>0']:
        print(*[' '.join(map(str,row)) for row in select(statement)], sep='\n')
    groups = select('''SELECT answer.lesson_id,answer.question_id,file.file_extension,count(*),count(answer.score),min(answer.submit_time),max(answer.submit_time),min(file.resource_path),max(file.resource_path),min(lesson.lesson_title)
      FROM biz_practical_attachment file JOIN biz_student_answer answer ON answer.practical_version_id=file.version_id
      JOIN biz_lesson lesson ON lesson.lesson_id=answer.lesson_id GROUP BY 1,2,3 HAVING count(*)>10 ORDER BY 4 DESC''')
    for lesson,question,ext,total,graded,first,last,one,two,title in groups[:55]:
        keywords = re.findall('编程|算法|循环|数据|图形|流程|分支|判断|条件|海洋|智能|计算|输入|表格|图文|排版|程序|网络|排序|绘制|海报|设计|绘图|调查|制作|文件|文字|测试|练习|[Pp]ython|[Ss]cratch|[Ww]ord',title)
        print(lesson,question,ext,total,graded,str(first)[:10],str(last)[:10],int(bool(attachment(one)))+int(bool(attachment(two))),keywords)
    for file in [ROOT/'output/migrate-130-full.sql',ROOT/'output/playwright/county-exam-e2e-20261204/main-clone-source.sql',*list((ROOT/'output/high-school-textbook-pack-20261109/backups').glob('*/*.sql'))]:
        if not file.is_file():
            continue
        hits = Counter()
        with file.open('rb') as stream:
            for line in stream:
                hit = re.match(rb'INSERT INTO `biz_(programming_submission|flowchart_submission|python_practice_submission|research_resource|research_topic|practical_attachment)`',line)
                if hit:
                    hits[hit[1].decode()] += len(line)
        print(file.name,hits)


if __name__ == '__main__':
    with local() as query:
        inspect(query)
