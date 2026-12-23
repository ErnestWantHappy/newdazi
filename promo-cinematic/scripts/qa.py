import json
import re
import subprocess

import cv2
import numpy as np
import soundfile as sound

from compose import ROOT, BUILD, OUT, EXTRA, FFMPEG, MASTER, HD, PREVIEW, SAMPLE, SCORE, measure


def check(path, width, count):
    capture = cv2.VideoCapture(str(path))
    assert capture.isOpened() and capture.get(3)==width and capture.get(4)==width*9/16 and capture.get(5)==25 and capture.get(7)==count
    capture.release()
    conversion = subprocess.run([FFMPEG,'-v','error','-xerror','-i',path,'-map','0:v:0','-vf','scale=192:108:flags=area,format=gray','-pix_fmt','gray','-fps_mode','passthrough','-f','rawvideo','-'],capture_output=True,check=True,timeout=120)
    tiles = np.frombuffer(conversion.stdout,dtype=np.uint8).reshape(-1,108,192)
    assert len(tiles)==count
    dark = np.flatnonzero(tiles.max(axis=(1,2))<26)
    motion = np.abs(np.diff(tiles.astype(np.int16),axis=0)).mean(axis=(1,2))
    cuts = np.where(motion>28)[0]+1
    moving = np.r_[0,np.where(motion>.045)[0]+1,count]
    holds = [(round(start/25,2),round((end-start)/25,2)) for start,end in zip(moving,moving[1:]) if end-start>=25]
    flashes = [int(frame) for frame in cuts if int(frame)+1 in cuts]
    assert not len(dark) and not flashes, (dark,flashes)
    audio = subprocess.check_output([FFMPEG,'-v','error','-xerror','-i',path,'-map','0:a:0','-f','f32le','-'],timeout=30)
    pcm = np.frombuffer(audio,dtype='<f4').reshape(-1,2)
    assert abs(len(pcm)/48000-count/25)<.04
    rms = np.sqrt(np.mean(pcm**2))
    mono_loss = 20*np.log10(np.sqrt(np.mean(pcm.mean(axis=1)**2))/rms)
    assert mono_loss> -3.5 and abs(pcm).max()<1
    levels = measure(path)
    loudness, peak = float(levels['input_i']),float(levels['input_tp'])
    assert peak < -.4 and -22 < loudness < -12
    metadata = subprocess.run([FFMPEG,'-hide_banner','-i',path],capture_output=True,encoding='utf-8',errors='replace',timeout=10).stderr
    assert all(item in metadata for item in ['Video: h264','yuv420p','bt709','Audio: aac','48000 Hz','stereo'])
    print(path.name,count,'frames',len(dark),'black',loudness,'LUFS',peak,'dBTP','mono',round(mono_loss,2),'holds',holds)
    return {'片名':path.name,'分辨率':f'{width} × {width*9//16}','帧数':count,'音频秒数':round(len(pcm)/48000,3),'响度':loudness,'真峰值':peak,'单声道差值':round(float(mono_loss),2),'静止段':holds,'黑帧':len(dark),'连续突变':flashes}


def inspect():
    capture = cv2.VideoCapture(str(HD))
    frames = []
    for second in [2.46,4.6,9.45,12.6,17.91,23.6,31.1,37,44,47.7,52.3,58.8,63.6,66,73]:
        capture.set(1,round(second*25))
        ok, image = capture.read()
        assert ok
        frames.append(cv2.resize(image,(544,306),interpolation=cv2.INTER_AREA))
    capture.release()
    sheet = np.vstack([np.hstack(frames[start:start+3]) for start in range(0,15,3)])
    cv2.imencode('.jpg',sheet,[1,96])[1].tofile(str(EXTRA/'全片抽帧.jpg'))


def main():
    inspect()
    results=[check(path,span,1875 if path!=SAMPLE else 300) for path,span in [(MASTER,3840),(HD,1920),(PREVIEW,960),(SAMPLE,1920)]]
    captions=(OUT/'看见成长_旁白.srt').read_text(encoding='utf-8-sig')
    cues=json.loads((ROOT/'assets/ui/cues.json').read_text(encoding='utf-8'))
    assert len(re.findall('-->',captions))==len(cues)==12
    assert all(cue['text'] in captions and cue['start']+cue['duration']<stop for cue,stop in zip(cues,[item['start'] for item in cues[1:]]+[75]))
    for path in [SCORE,EXTRA/'看见成长_独立旁白.wav']:
        audio,rate=sound.read(path)
        assert rate==48000 and audio.shape==(3600000,2) and abs(audio).max()<1
    (BUILD/'qa/result.json').write_text(json.dumps(results,ensure_ascii=False,indent=2),encoding='utf-8')
    print('QA OK')


if __name__ == '__main__':
    main()
