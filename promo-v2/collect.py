import json
import shutil
import re
import hashlib
from collections import Counter, defaultdict
from archive import snapshot, ARCHIVE
from local import BASE, ROOT, OUT, local
import imageio_ffmpeg

ASSETS = BASE/'assets'
ASSETS.mkdir(exist_ok=True)


def drawings(rows):
    candidates = {}
    history = defaultdict(list)
    for row in rows:
        if row['submit_type']=='SUBMIT':
            history[(row['student_id'],row['question_id'])].append(row)
        code = row['source_code'].strip().replace('\r','')
        if row['submit_type']!='SUBMIT' or 'turtle' not in code or len(code)>350 or not re.fullmatch(r'[a-zA-Z0-9*+= \t\n(),._:-]+',code):
            continue
        compact = re.sub(r'\s+','',code)
        hit = re.fullmatch(r'fromturtleimport\*(?:speed\(\d+\))?([a-z][a-z0-9]*)=(\d{1,3})([a-z][a-z0-9]*)=(\d{1,3})for[a-z]inrange\((\d{1,3})\):(?:forward|fd)\(\1\)(right|left|rt|lt)\(\3\)(?:done\(\)|exitonclick\(\))?',compact)
        if not hit:
            continue
        length,angle,count = map(int,[hit[2],hit[4],hit[5]])
        if not (10<=count<=600 and length and angle%180 and hit[1] in ('s1','changdu','step','a','length') and hit[3] in ('s2','jiaodu','angle','b')):
            continue
        if hit[6] in ('left','lt'):
            angle *= -1
        key = length, angle, count
        candidates[key] = {'length':length,'angle':angle,'count':count,'code':code,'date':row['submitted_at'][:10]}
    print('turtle',list(candidates)[:25])
    counts = Counter()
    attempts = Counter()
    for group in history.values():
        ordered = sorted(group,key=lambda row:(row['submitted_at'],int(row['submission_id'])))
        if ordered[0]['status_code'] in ('SYNTAX_ERROR','WRONG_ANSWER','RUNTIME_ERROR','PARTIAL') and any(row['status_code']=='ACCEPTED' for row in ordered[1:]):
            counts[ordered[0]['question_id']]+=1
            if ordered[0]['question_id']=='1882':
                attempts[next(index for index,row in enumerate(ordered,1) if row['status_code']=='ACCEPTED')]+=1
    print('retry',counts)
    assert attempts=={2:3,3:2,4:1,5:1,6:2,7:1,9:2,16:1}
    return list(candidates.values()), dict(counts),dict(sorted(attempts.items()))


def sheets(rows):
    pool = []
    for row in rows:
        if row['lesson_id'] not in ['292','362'] or row['question_id']!='2028':
            continue
        graph = json.loads(row['document_json'])
        nodes = []
        edges = []
        mapping = {}
        for node in graph['nodes']:
            if not re.fullmatch(r'开始|结束|进入机房，安静做好|按要求操作电脑|双手离开鼠标和键盘|碰鼠标和键盘了吗？|老师在控制_*(?:电脑|屏幕|计算机)_*吗[？?]',node['text']):
                continue
            label = f'node{len(nodes)}'
            mapping[node['id']] = label
            nodes.append({'id':label,'type':node['type'],'x':round(node['x']),'y':round(node['y']),'text':node['text'],'properties':{}})
        for edge in graph['edges']:
            source = mapping.get(edge['sourceNodeId'])
            dest = mapping.get(edge['targetNodeId'])
            text = edge.get('text') or ''
            if source and dest and re.fullmatch(r'是|否|[YNyn]|有|没有|',text):
                edges.append({'id':f'edge{len(edges)}','type':'polyline','sourceNodeId':source,'targetNodeId':dest,'text':text,'properties':{}})
        if len(nodes)<6 or len(edges)<5:
            continue
        rank = sum(bool(edge['text']) for edge in edges)*3+len(edges)-sum(node['text'].count('_') for node in nodes)
        pool.append((rank,{'schemaVersion':'1.0','nodes':nodes,'edges':edges}))
    print('flow pool',len(pool))
    unique = []
    for rank, graph in sorted(pool,key=lambda pair:-pair[0]):
        if graph not in unique:
            unique.append(graph)
        if len(unique)==5:
            break
    if unique:
        print('fragment',[(node['text'],node['x'],node['y']) for node in unique[0]['nodes']],[(edge['sourceNodeId'],edge['targetNodeId'],edge['text']) for edge in unique[0]['edges']])
    return unique


def classwork(query):
    marks = query('''SELECT ans.question_id,usr.dept_id,stu.entry_year,stu.class_code,ans.answer_id,ans.submit_time,item.order_num,item.item_name,detail.score,item.item_score
        ,ans.lesson_id,ans.student_id FROM biz_student_answer ans JOIN biz_scoring_detail detail USING(answer_id)
        JOIN biz_scoring_item item ON item.item_id=detail.item_id AND item.question_id=ans.question_id
        JOIN biz_student stu ON ans.student_id=stu.student_id JOIN sys_user usr ON usr.user_id=stu.user_id
        WHERE ans.question_id IN (835,657,908,882,1280,1281,712,419) AND ans.score IS NOT NULL AND ans.submit_time<'2026-07-01' AND stu.class_code<90
        ORDER BY ans.submit_time,item.order_num''')
    cohorts = defaultdict(lambda:defaultdict(dict))
    for question,school,year,group,answer,stamp,order,name,mark,top,lesson,student in marks:
        cohorts[question,school,year,group,stamp.date()][answer][name] = (stamp,mark,top,lesson,student)
    samples = {}
    for identity, responses in sorted(cohorts.items(),key=lambda pair:(-len(pair[1]),str(pair[0]))):
        question = identity[0]
        if len(responses)<22 or question in samples:
            continue
        rubric = list(next(iter(responses.values())))
        if len(rubric)<2 or any(set(row)!=set(rubric) for row in responses.values()):
            continue
        stamps = [row[rubric[0]][0] for row in responses.values()]
        if (max(stamps)-min(stamps)).total_seconds()>3000:
            continue
        timing = Counter(int((stamp-min(stamps)).total_seconds()//60) for stamp in stamps)
        items = [sum(row[name][1] is not None for row in responses.values()) for name in rubric]
        variety = [len({row[name][1] for row in responses.values() if row[name][1] is not None}) for name in rubric]
        safe = [''.join(re.findall('填空题|操作题|选择题|第[一二三四五六七八九十]题|判断题|连线题|简答题|小题|第一|第二|第三|图表|计算|数据|任务|设计|编码|作品|表格|完成|正确|ASCII|二进制|转换',name)) for name in rubric]
        samples[question] = dict(question=question,month=str(identity[-1])[:7],total=len(responses),bins=[timing[index] for index in range(max(timing)+1)],items=items,labels=safe,variety=variety)
        samples[question]['lessons']=len({row[rubric[0]][3] for row in responses.values()})
        samples[question]['students']=len({row[rubric[0]][4] for row in responses.values()})
        print('class',samples[question])
    return samples


def main():
    data = snapshot('flowchart_submission python_practice_submission research_post research_topic student')
    school = {row['student_id']:row for row in data['student'] if str(row['class_code']).isdigit() and 1<=int(row['class_code'])<=30 and str(row['entry_year']).isdigit() and 2017<=int(row['entry_year'])<=2026}
    submitted = data['python_practice_submission']
    print('dates',Counter(row['submitted_at'][:10] for row in submitted if row['student_id'] in school).most_common(16))
    print('turtle cohort',Counter((row['student_id'] in school,row['submitted_at'][:10],row['submit_type']) for row in submitted if 'turtle' in row['source_code']).most_common(12))
    for key in ['flowchart_submission','python_practice_submission']:
        data[key]=[row for row in data[key] if row['student_id'] in school and (key=='flowchart_submission' or '2026-08-23'<=row['submitted_at'][:10]<='2026-08-26')]
    drawings_out,counts,attempts=drawings(data['python_practice_submission'])
    sheets_out=sheets(data['flowchart_submission'])
    for row in data['research_post']:
        if row['topic_id']=='12' and row['post_type'] in ('MOMENT','RESOURCE'):
            print('research',row['post_type'],row['post_id'],row['create_time'][:10],len(re.findall('<img',row['content_html'] or '')),re.findall('公开课|资料|资源|教学|语音合成|课件|课例|分享',row['content_text'] or ''))
    with local() as query:
        samples = classwork(query)
        grouped = query("SELECT origin,count(*) FROM biz_textbook_case WHERE status='PUBLISHED' GROUP BY origin")
    classroom=samples[712]
    assert classroom['labels']==['填空题','操作题'] and sum(classroom['bins'])==classroom['total']==45
    assert classroom['month']=='2026-03' and classroom['items']==[45,45] and classroom['bins']==[3,1,2,4,2,14,14,4,1]
    assert classroom['lessons']==1 and classroom['students']==45
    assert counts['1882']==13 and classroom['variety']==[7,3]
    assert set(counts) and drawings_out and len(sheets_out)==5
    artwork=next(drawing for drawing in drawings_out if (drawing['length'],drawing['angle'],drawing['count'])==(25,401,100))
    assert artwork['date']=='2026-08-26' and artwork['code'].splitlines()==['from turtle import *','speed(100)','s1 = 25','s2 = 401','for i in range(100):','    forward(s1)','    right(s2)','','done()']
    assert '语音合成' in next(row['content_text'] for row in data['research_post'] if row['post_id']=='15')
    release=(ROOT/'contexts/research-to-textbook-cases/tasks.md').read_text(encoding='utf-8')
    assert '3节课例' in release and '17个' in release and '返回成语现场' in release
    facts={'art':{key:value for key,value in artwork.items() if key!='date'},'retried':counts['1882'],'attempts':attempts,'month':classroom['month'],'bins':classroom['bins'],'total':classroom['total'],'rubric':classroom['labels'],'graded':classroom['items'],'titles':['语音合成','返回成语现场','返回成语现场'],'resources':17}
    (OUT/'archive-facts.json').write_text(json.dumps(facts,ensure_ascii=False),encoding='utf-8')
    (OUT/'selection.json').write_text(json.dumps(dict(drawings=drawings_out,history=counts,flows=sheets_out,samples=samples,cases=dict(grouped)),ensure_ascii=False),encoding='utf-8')
    (ASSETS/'flow.json').write_text(json.dumps(sheets_out,ensure_ascii=False),encoding='utf-8')
    (OUT/'environment.json').write_text(json.dumps({'ffmpeg':imageio_ffmpeg.get_ffmpeg_exe()}),encoding='utf-8')
    print('snapshot sha256',hashlib.sha256(ARCHIVE.read_bytes()).hexdigest())
    for folder in ('fonts','brand','licenses'):
        shutil.copytree(ROOT/'promo-cinematic/assets'/folder,ASSETS/folder,dirs_exist_ok=True)


if __name__=='__main__':
    main()
