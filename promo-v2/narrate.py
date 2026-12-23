import hashlib
import json
import sys
from pathlib import Path
import numpy as np
import onnxruntime as ort
import soundfile as sf
from scipy import signal

base = Path(__file__).resolve().parent
folder = base/'build/voice'
sys.path.insert(0, str(folder/'deps'))
from misaki.zh import ZHG2P

timeline = json.loads((base/'timeline.json').read_text(encoding='utf-8'))
facts = json.loads((base/'assets/facts.json').read_text(encoding='utf-8'))
vocab = json.loads((folder/'tokenizer.json').read_text(encoding='utf-8'))['model']['vocab']
profile = np.fromfile(folder/'zf_001.bin', dtype='float32').reshape(-1,256)
assert hashlib.sha256((folder/'model.onnx').read_bytes()).hexdigest()=='94b973941b1852754f979be5d5e20be666d5c81d9bb886b88ae1dc85c9b895ca'
ort.set_default_logger_severity(3)
options = ort.SessionOptions()
options.intra_op_num_threads = 6
options.inter_op_num_threads = 1
model = ort.InferenceSession(str(folder/'model.onnx'),options,providers=['CPUExecutionProvider'])
transcribe = ZHG2P(version='1.1')
rate = 24000


def phrase(words):
    words=words.replace(' ','').replace('《','').replace('》','').replace('“','').replace('”','')
    for number, spoken in [('401','四百零一'),('100','一百'),('25','二十五'),('45','四十五'),('14','十四'),('59','五十九'),('32','三十二'),('17','十七'),('3','三')]:
        words=words.replace(number,spoken)
    sounds=transcribe(words)[0].replace('ㄐㄧ3ㄒ应2','ㄐㄧ3ㄏㄤ2')
    assert set(sounds)<=set(vocab), set(sounds)-set(vocab)
    return sounds


def say(sounds,speed):
    tokens=[0]+[vocab[char] for char in sounds]+[0]
    digest=hashlib.sha256(f'zf_001:{sounds}:{speed}'.encode()).hexdigest()
    path=folder/f'{digest}.npy'
    if path.exists():
        return np.load(path)
    waveform=model.run(['waveform'],{'input_ids':np.asarray([tokens],np.int64),'style':profile[len(sounds)-1:len(sounds)],'speed':np.array([speed],np.float32)})[0].ravel()
    assert np.isfinite(waveform).all()
    valid=np.flatnonzero(abs(waveform)>.003)
    wave=waveform[max(0,valid[0]-1850):valid[-1]+3600].copy()
    wave[:400]*=np.linspace(0,1,400)
    wave[-1400:]*=np.linspace(1,0,1400)
    np.save(path,wave)
    return wave


def record():
    result=np.zeros(rate*timeline['duration'],np.float32)
    timings=[]
    for index,(start,end,words) in enumerate(timeline['cues']):
        sounds=phrase(words.replace('{retry}',str(facts['retried'])))
        speed=.90 if index<5 or index>=21 else .96
        limit=end-start-.1
        for attempt in range(3):
            wave=say(sounds,speed)
            length=len(wave)/rate
            if length<=limit+.04:
                break
            speed=round(speed*(length/limit)**.98+.022,3)
        assert length<limit+.14 and speed<1.49,(index,length,speed,limit)
        offset=start+max(0,min(.46,(end-start-length)*.42))
        voice=signal.sosfilt(signal.butter(3,84,'highpass',fs=rate,output='sos'),wave)
        active=voice[:len(voice)//480*480].reshape(-1,480)
        levels=np.mean(active**2,axis=1)**.5
        voice/=np.percentile(levels,78)
        voice+=.17*signal.sosfilt(signal.butter(2,[2200,4900],'bandpass',fs=rate,output='sos'),voice)
        voice=np.tanh(.26*voice)*.73
        sample=round(offset*rate)
        result[sample:sample+len(voice)]=voice
        timings.append([round(offset,3),round(offset+length,3),speed])
        print(index, timings[-1],sounds)
    sf.write(base/'build/narrator.wav',result,rate,subtype='PCM_24')
    (base/'build/voice-timing.json').write_text(json.dumps(timings))


if __name__=='__main__':
    record()
