import hashlib
import io
import json
import re
import sys
from collections import Counter
from html.parser import HTMLParser
from urllib.parse import urlsplit, unquote, parse_qs
from pathlib import PurePosixPath
from PIL import Image, ImageOps
from audit_photos import read, remote130, OUT


class Media(HTMLParser):
    def __init__(self):
        super().__init__()
        self.src=[]

    def handle_starttag(self, tag, attrs):
        if tag=='img':
            url=urlsplit(dict(attrs).get('src',''))
            src=unquote(url.path)
            if src.endswith('/common/resource/view'):
                src=parse_qs(url.query).get('resource',[''])[0]
            self.src.append(src)


def catalog(client,password):
    rows=read(client,password,"SELECT t.topic_id, p.post_id,DATE_FORMAT(p.create_time,'%Y-%m'),hex(p.content_html) FROM biz_research_post p JOIN biz_research_topic t USING(topic_id) WHERE p.del_flag='0' AND t.del_flag='0' AND p.post_type='MOMENT' AND p.content_html LIKE '%<img%' ORDER BY t.topic_id,p.post_id")
    paths={}
    errors=Counter()
    for topic,post,month,body in rows:
        parser=Media()
        parser.feed(bytes.fromhex(body).decode('utf8'))
        for src in parser.src:
            allowed=re.fullmatch(r'(?:/prod-api|/dev-api)?/profile/(upload/research-activity/[\w/-]+\.(?:jpg|jpeg|png|webp))',src,re.I)
            if not allowed:
                errors[(len(PurePosixPath(src).parts),PurePosixPath(src).suffix[:5],bool('/profile/' in src),bool('research-activity/' in src))]+=1
                continue
            paths.setdefault('/data/upload/'+allowed[1],(topic,post,month))
    print('count',len(paths),'rejected',dict(errors))
    return paths


def main(mode):
    jump,client,password=remote130.connect()
    store=OUT/'private'
    store.mkdir(exist_ok=True)
    manifest=[]
    try:
        paths=catalog(client,password)
        with client.open_sftp() as sftp:
            sftp.get_channel().settimeout(12)
            sizes=Counter()
            for path,(topic,post,month) in paths.items():
                try:
                    assert sftp.normalize(path)==path
                    length=sftp.stat(path).st_size
                except OSError as error:
                    sizes[type(error).__name__]+=1
                    continue
                if length<45000 or length>24800000:
                    sizes['excluded']+=1
                    continue
                sizes['eligible']+=1
                sizes['bytes']+=length
                if mode!='fetch':
                    continue
                buffer=io.BytesIO()
                sftp.getfo(path,buffer,max_concurrent_prefetch_requests=12)
                assert buffer.tell()==length
                digest=hashlib.sha256(buffer.getbuffer()).hexdigest()
                if any(item['hash']==digest for item in manifest):
                    continue
                serial=len(manifest)
                with Image.open(buffer) as original:
                    full=ImageOps.exif_transpose(original).convert('RGB')
                    wide,high=full.size
                    full.thumbnail((2400,2000),Image.Resampling.LANCZOS)
                    full.save(store/f'{serial:03}.jpg',quality=97,subsampling=0,exif=b'')
                local_hash=hashlib.sha256((store/f'{serial:03}.jpg').read_bytes()).hexdigest()
                manifest.append(dict(serial=serial,hash=digest,local_hash=local_hash,month=month,topic=int(topic),post=int(post),width=wide,height=high))
                if serial%5==0:
                    print('decoded',serial+1)
            print('originals',dict(sizes))
        if manifest:
            (OUT/'catalog.json').write_text(json.dumps(manifest,indent=2),encoding='utf-8')
            print('unique',len(manifest),'months',dict(Counter(item['month'] for item in manifest)))
    finally:
        client.close()
        jump.close()


if __name__=='__main__':
    try:
        main(sys.argv[1] if len(sys.argv)>1 else 'list')
    except Exception as error:
        print(type(error).__name__,error.__traceback__.tb_next.tb_lineno)
        raise SystemExit(1)
