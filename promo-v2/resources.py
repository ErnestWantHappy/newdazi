import hashlib
import io
import json
import zipfile
from xml.etree import ElementTree
from local import ROOT, BASE


def digest(content):
    return hashlib.sha256(content).hexdigest()


def read_slide(content, page):
    with zipfile.ZipFile(io.BytesIO(content)) as deck:
        root = ElementTree.fromstring(deck.read(f'ppt/slides/slide{page}.xml'))
        return ''.join(node.text or '' for node in root.iter('{http://schemas.openxmlformats.org/drawingml/2006/main}t'))


def main():
    folder = ROOT/'output/teaching-resource-audit-20261130'
    catalog = json.loads((folder/'database.json').read_text(encoding='utf-8-sig'))['cases']
    rows = {row[6]:row for row in catalog if row[2] in (799,800,801)}
    assert sorted(rows) == list(range(2298,2315)) and len({row[10] for row in rows.values()}) == 17
    assert all(row[3]=='RESEARCH_ACTIVITY' for row in rows.values())
    assert all((row[0],row[1],row[4]) == (('xxkj-8-1-2026','lesson-2','语音合成') if row[2]==799 else ('xxkj-4-0-2026','lesson-17','返回成语现场')) for row in rows.values())
    archive = next((folder/'sources').rglob(rows[2308][10].split('/')[-1]))
    assert digest(archive.read_bytes()) == archive.stem and archive.stat().st_size==rows[2308][12]
    with zipfile.ZipFile(archive) as pack:
        audio_deck = pack.read(next(name for name in pack.namelist() if name.endswith('.pptx')))
    originals = ROOT/'output/teaching-ppt-compression-20261130/originals'
    decks = {2301:audio_deck, **{key:(originals/f'case-{key}.pptx').read_bytes() for key in [2310,2313]}}
    extracts = {2301:{7:['语速','朗读'],9:['语音合成','音色'],10:['文本','语调']},2310:{5:['成语故事','连环画'],8:['分镜','画面'],11:['配音','旁白']},2313:{12:['人工智能','小组'],14:['提示词','画面'],15:['小组','音频']}}
    for key, deck in decks.items():
        assert digest(deck)==rows[key][10].split('/')[-1].split('.')[0] and len(deck)==rows[key][12]
        for page, keywords in extracts[key].items():
            text=read_slide(deck,page)
            assert all(word in text for word in keywords), (key,page)
    lessons=[]
    for case in [799,800,801]:
        items=[]
        for index,row in sorted(rows.items()):
            if row[2]!=case:
                continue
            extension=row[9].split('.')[-1].lower()
            assert extension in ('docx','pptx','rar','mp3','jpg','zip')
            assert row[7] in ('DESIGN','MATERIAL','ARCHIVE','SLIDES')
            items.append(dict(resourceId=index,category=row[7],title=row[4],filename=f'{index}.{extension}',bytes=row[12],previewable=int(bool(row[11]))))
        lessons.append(dict(caseId=case,title=items[0]['title'],origin='RESEARCH_ACTIVITY',resources=items))
    payload = dict(lessons=lessons,keywords=extracts,hashes={key:digest(deck) for key,deck in decks.items()})
    (BASE/'assets/cases.json').write_text(json.dumps(payload,ensure_ascii=False),encoding='utf-8')
    print('verified',[(lesson['caseId'],len(lesson['resources'])) for lesson in lessons],len(decks),'decks')


if __name__=='__main__':
    main()
