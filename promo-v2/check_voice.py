import json
import os
import sys
from pathlib import Path

import soundfile as sf
from scipy.signal import resample_poly

base = Path(__file__).resolve().parent
build = base / 'build'
sys.path.insert(0, str(build / 'checkvoice'))
os.environ['HF_HUB_OFFLINE'] = '1'
os.environ['MODELSCOPE_OFFLINE'] = '1'
os.environ['HF_HUB_DISABLE_TELEMETRY'] = '1'
models = Path.home() / '.cache/modelscope/models/iic--speech_paraformer-large_asr_nat-zh-cn-16k-common-vocab8404-pytorch/snapshots'
location = next(models.glob('*/model.pt')).parent


def guard(event, args):
    if event == 'socket.connect':
        raise RuntimeError('识别只使用本地缓存')


sys.addaudithook(guard)
from funasr import AutoModel


def main():
    model = AutoModel(model=str(location), device='cpu', ncpu=5, disable_pbar=True,
                      disable_update=True, trust_remote_code=False)
    timing = json.loads((build / 'voice-timing.json').read_text())
    lines = json.loads((base / 'timeline.json').read_text(encoding='utf-8'))['cues']
    results = []
    for name in ['decoded', 'narrator']:
        source, rate = sf.read(build / f'{name}.wav', dtype='float32', always_2d=True)
        audio = resample_poly(source.mean(axis=1), 16000, rate)
        for index, (start, end, speed) in enumerate(timing):
            clip = audio[round(16000 * (start - .09)):round(16000 * (end + .09))].copy()
            text = model.generate(input=clip, batch_size=1, disable_pbar=True)[0]['text']
            results.append([name, index, lines[index][2], text])
            print(name, index, text)
    assert len(results) == 54
    (build / 'voice-review.json').write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding='utf-8')


if __name__ == '__main__':
    main()
