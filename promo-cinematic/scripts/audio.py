import asyncio
import hashlib
import json
import subprocess
from pathlib import Path

import edge_tts
import imageio_ffmpeg
import numpy as np
import soundfile as sound
from scipy import signal


ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / 'build'
FFMPEG = imageio_ffmpeg.get_ffmpeg_exe()
RATE = 48000
TIMELINE = json.loads((ROOT / 'timeline.json').read_text(encoding='utf-8'))
SIZE = RATE * TIMELINE['duration']
RNG = np.random.default_rng(1312)


def clock(duration):
    return np.arange(round(duration * RATE)) / RATE


def gain(track, target):
    return track * (10 ** (target / 20) / max(1e-6, np.sqrt(np.mean(track ** 2))))


def place(bus, sample, start, volume=1, pan=0):
    offset = round(start * RATE)
    count = min(len(sample), SIZE - offset)
    bus[offset:offset + count] += sample[:count, None] * (volume * np.sqrt([1 - pan, 1 + pan]))


def stamp(seconds):
    minutes, millis = divmod(round(seconds * 1000), 60000)
    return f'00:{minutes:02}:{millis // 1000:02},{millis % 1000:03}'


async def narration():
    bus = np.zeros((SIZE, 2), np.float32)
    cues = []
    lines = TIMELINE['narration']
    for index, line in enumerate(lines):
        voice = 'zh-CN-XiaoxiaoNeural'
        pace = '-15%' if index < 10 else '-6%'
        key = hashlib.sha256((voice + pace + line['text'] + '-12Hz').encode()).hexdigest()[:10]
        path = ROOT / 'assets/audio' / f"{line['id']}-{key}.mp3"
        if not path.exists() or path.stat().st_size < 1800:
            for attempt in range(2):
                try:
                    speaker = edge_tts.Communicate(line['text'], voice, rate=pace, pitch='-12Hz')
                    await asyncio.wait_for(speaker.save(str(path)), 18)
                    break
                except Exception:
                    if attempt:
                        raise
                    await asyncio.sleep(1)
        stop = (lines[index + 1]['start'] - .29) if index + 1 < len(lines) else 74.65
        raw = subprocess.check_output([FFMPEG, '-v', 'error', '-i', str(path), '-ar', str(RATE), '-ac', '1', '-f', 'f32le', '-'], timeout=12)
        wave = np.frombuffer(raw, '<f4')
        voiced = np.flatnonzero(abs(wave) > .003)
        wave = wave[max(0, voiced[0] - 2200):voiced[-1] + 6000]
        wave = signal.sosfilt(signal.butter(2, 90, 'high', fs=RATE, output='sos'), wave)
        wave = np.tanh(gain(wave, -17) * 1.14)
        duration = len(wave) / RATE
        assert line['start'] + duration < stop, (line, duration)
        line['duration'] = round(min(stop - line['start'], duration + .39), 3)
        place(bus, gain(wave, -17.5), line['start'])
        cues.append(f"{index+1}\n{stamp(line['start'])} --> {stamp(line['start'] + line['duration'])}\n{line['text']}\n")
        print('voice', line['id'], round(duration, 2), 's', line['text'])
    (BUILD / 'captions.srt').write_text('\n'.join(cues), encoding='utf-8-sig')
    (ROOT / 'assets/ui/cues.json').write_text(json.dumps(lines, ensure_ascii=False), encoding='utf-8')
    return bus


def frequency(note):
    return 440 * 2 ** ((note - 69) / 12)


def piano(note, length):
    time = clock(length)
    phase = 2 * np.pi * frequency(note) * time
    tone = np.zeros_like(time)
    for harmonic, volume in enumerate([1, .44, .21, .125, .065, .044, .022, .012], 1):
        stretch = harmonic * (1 + harmonic ** 2 * .00008)
        angle = phase * stretch
        tone += volume * (np.sin(angle) + .54 * np.sin(angle * 1.0014)) * np.exp(-time * (.62 + harmonic * .38))
    tone += RNG.normal(size=len(time)) * .023 * np.exp(-100 * time)
    return tone * (1 - np.exp(-170 * time)) * np.minimum(1, (length - time) / .5)


def strings(note, length):
    time = clock(length)
    angle = 2 * np.pi * time * frequency(note)
    section = np.zeros_like(time)
    for detune in [-.0034, .0017, .0039]:
        phase = angle * (1 + detune) + .13 * np.sin(time * 32 + detune * 900) + RNG.uniform(0, 6)
        section += np.sin(phase) + .25 * np.sin(2 * phase) + .1 * np.sin(phase * 3) + .045 * np.sin(4 * phase)
    return section * np.sin(np.pi * time / length) ** 1.45


def score():
    bus = np.zeros((SIZE, 2), np.float32)
    chords = [(38,57,62,66,76),(33,57,61,64,71),(35,54,59,62,69),(31,55,59,62,69),
              (38,54,57,62,69),(40,55,59,64,71),(33,52,57,61,71),(35,54,59,62,73),
              (31,55,59,62,69),(38,54,57,62,76),(33,52,57,61,71),(35,54,59,62,69),
              (31,55,59,62,74),(38,54,57,62,76),(40,55,59,64,71),(33,57,62,64,73),
              (38,57,62,66,76),(31,55,59,62,69),(35,54,59,62,73),(33,52,57,61,71),
              (31,55,59,62,74),(33,57,61,64,71),(38,54,57,62,74),(38,57,62,66,74)]
    melody = [[74,76,81],[76,73],[71,69,66],[67,69],[74,78,81],[79,76],[73,76,81],[83,81,78],
              [79,76,74],[69,74,78],[76,73],[71,73,74],[74,79,81],[78,74],[76,79],[76,73,69],
              [74,76,81],[83,81,79],[78,81,86],[85,81,76],[79,76,74],[73,76],[69,74],[78,76,74]]
    for bar, chord in enumerate(chords):
        onset = .46 + 3 * bar
        print('score', bar + 1)
        place(bus, piano(chord[0], 4.3), onset, .38, -.16)
        for index, note in enumerate(chord[1:]):
            if bar > 0:
                place(bus, strings(note - 12, 4.85), onset - .89, .066 if bar < 15 else .095, -.55 + .35 * index)
            if 3 <= bar <= 21:
                place(bus, piano(note, 2.5), onset + .374 * (index * 2 + 1), .138, .28)
        for index, note in enumerate(melody[bar]):
            place(bus, piano(note, 3.8), onset + [0, 1.14, 1.89][index] + RNG.uniform(0, .027), .36 if index else .46, -.23 + .18 * index)
    return bus


def effects():
    bus = np.zeros((SIZE, 2), np.float32)
    air = signal.sosfilt(signal.butter(2, [110, 1350], fs=RATE, btype='bandpass', output='sos'), RNG.normal(size=SIZE))
    place(bus, gain(air, -55), 0)
    for start in (3.5, 5.65, 11.7, 14.6, 18.65, 25.65, 32.72, 38.6, 45.67, 53.65, 60.62, 66.52):
        time = clock(.74)
        gust = signal.sosfilt(signal.butter(2, [150, 2450 if start == 14.6 else 650], btype='bandpass', fs=RATE, output='sos'), RNG.normal(size=len(time)))
        place(bus, gain(gust * np.sin(time * np.pi / .74) ** 4, -41), start, 1, .27)
    for start in [1.75, 10.09, 21.37, 24.1, 30.34, 36.58, 51.47] + list(np.arange(26.97, 30, .147)) + list(np.arange(39.6, 42.78, .178)):
        time = clock(.089)
        tap = (np.sin(2 * np.pi * time * RNG.uniform(680, 930)) + .6 * RNG.normal(size=len(time))) * np.exp(-time * 85)
        place(bus, gain(tap, -40), start + RNG.uniform(-.02, .02), 1, RNG.uniform(-.34, .34))
    for onset, note in [(30.45, 86),(36.97, 86),(42.95, 81),(51.55, 83),(67.02, 81)]:
        place(bus, gain(piano(note, 2), -39), onset, 1, .28)
    return bus


def main():
    voice = asyncio.run(narration())
    music = score()
    time = clock(2.55)
    for channel in range(2):
        room = signal.sosfilt(signal.butter(1, 4900, fs=RATE, output='sos'), RNG.normal(size=len(time))) * np.exp(-time * 3.25)
        room[:1300] = 0
        room /= np.linalg.norm(room)
        music[:, channel] += signal.oaconvolve(music[:, channel], room)[:SIZE] * .42
        voice[:, channel] += signal.oaconvolve(voice[:, channel], room)[:SIZE] * .048
    seconds = clock(TIMELINE['duration'])
    rise = np.interp(seconds, [0,.8,9,22,39,47,55,61,66,71,74.95], [0,.72,.81,1,1.1,.82,1.28,1.1,.78,.86,0])
    duck = np.ones(SIZE)
    for cue in TIMELINE['narration']:
        duck = np.minimum(duck, np.interp(seconds - cue['start'], [-.42,0,cue['duration']-.32,cue['duration']+.42], [1,.52,.52,1]))
    bed = gain(music, -22) * rise[:, None] + effects()
    bed *= np.minimum(1, np.minimum(seconds * 4, (75 - seconds) * 2))[:, None]
    for name, track in [('music',bed),('voice',voice),('mix',voice + bed * duck[:, None])]:
        track *= min(1, .88 / np.max(abs(track)))
        sound.write(BUILD / f'{name}.wav', track, RATE, subtype='PCM_24')
        print(name, len(track), 'frames', round(20 * np.log10(abs(track).max()), 2), 'peak dB')


if __name__ == '__main__':
    main()
