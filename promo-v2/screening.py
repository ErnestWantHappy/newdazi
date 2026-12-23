import base64
import json
from collections import Counter

from master import base, build, delivery, read_json, require, sources


def screening():
    sources()
    photos = read_json(base / 'assets/stills/manifest.json')
    topics = read_json(build / 'topics.json')
    require(set(topics) == {photo['src'] for photo in photos}, '主题与照片不匹配')
    require(len(Counter(topics.values())) == 8, '主题数不符')
    for photo in photos:
        name = photo['src']
        photo['topic'] = int(topics[name])
        photo['jpeg'] = base64.b64encode((base / 'assets/stills' / name).read_bytes()).decode('ascii')
    template = (base / 'screening.html').read_text(encoding='utf-8')
    require(template.count('"__STILLS__"') == 1, '模板缺少选片位置')
    page = template.replace('"__STILLS__"', json.dumps(photos, separators=(',', ':')))
    delivery.mkdir(exist_ok=True)
    output = delivery / '内部审片与选片索引.html'
    output.write_text(page, encoding='utf-8')
    print('生成审片索引', len(photos), '张照片', len(set(topics.values())), '个主题')
    return output


if __name__ == '__main__':
    screening()
