from pathlib import Path
import hashlib
import subprocess
import sys
import json
from concurrent.futures import ThreadPoolExecutor
import requests

folder = Path(__file__).resolve().parent/'build/voice'
folder.mkdir(exist_ok=True,parents=True)
repo = 'https://huggingface.co/onnx-community/Kokoro-82M-v1.1-zh-ONNX/resolve/6cc0f0d2ebe369a68b0df87c2b65c1af8c0ac3e3/'


def get(url, name):
    target = folder/name
    if not target.is_file():
        temporary = target.with_suffix('.part')
        subprocess.run(['curl.exe','-fsSL','--max-time','130','--retry','1',url,'-o',str(temporary)],check=True,timeout=156)
        temporary.replace(target)
    print(name,target.stat().st_size,hashlib.sha256(target.read_bytes()).hexdigest())


def weights():
    size=339369442
    block=2097152
    digest='94b973941b1852754f979be5d5e20be666d5c81d9bb886b88ae1dc85c9b895ca'
    dest=folder/'model.onnx'
    if dest.is_file() and hashlib.sha256(dest.read_bytes()).hexdigest()==digest:
        return
    def piece(offset):
        part=folder/f'full-{offset}.part'
        last=min(offset+block,size)-1
        if part.exists() and part.stat().st_size==last+1-offset:
            return part
        for attempt in range(2):
            try:
                response=requests.get(repo+'onnx/model.onnx',headers={'Range':f'bytes={offset}-{last}'},timeout=(12,42))
                assert response.status_code==206 and response.headers['Content-Range']==f'bytes {offset}-{last}/{size}'
                assert len(response.content)==last-offset+1
                part.write_bytes(response.content)
                print('chunk',offset//block)
                return part
            except Exception as error:
                print(type(error).__name__,offset,attempt)
        raise ValueError('chunk failure')
    with ThreadPoolExecutor(max_workers=12) as pool:
        parts=list(pool.map(piece,range(0,size,block)))
    data=b''.join(part.read_bytes() for part in parts)
    assert hashlib.sha256(data).hexdigest()==digest
    dest.write_bytes(data)
    print('verified',len(data))


if __name__=='__main__':
    if not (folder/'deps/misaki/zh.py').exists():
        subprocess.run([sys.executable,'-m','pip','install','--disable-pip-version-check','--no-deps','--target',str(folder/'deps'),'misaki==0.9.4','cn2an','ordered-set','pypinyin-dict','proces','regex','num2words','docopt'],check=True,timeout=95)
    if not (folder/'deps/addict').exists():
        subprocess.run([sys.executable,'-m','pip','install','--disable-pip-version-check','--no-deps','--target',str(folder/'deps'),'addict==2.4.0'],check=True,timeout=60)
    for item in ['tokenizer.json','voices/zf_001.bin','voices/zm_010.bin']:
        get(repo+item,item.split('/')[-1])
    weights()
    print(len(json.loads((folder/'tokenizer.json').read_text(encoding='utf-8'))['model']['vocab']))
