import json
from pathlib import Path
import numpy as np
import soundfile as sf
from scipy import signal
from scipy.ndimage import maximum_filter1d, gaussian_filter1d


base=Path(__file__).resolve().parent
build=base/'build'
timeline=json.loads((base/'timeline.json').read_text(encoding='utf8'))
rate=24000
duration=timeline['duration']
length=rate*duration
random=np.random.default_rng(728)
music=np.zeros((length,2),np.float32)
foley=np.zeros_like(music)
tau=2*np.pi


def times(seconds):
    return np.arange(round(seconds*rate),dtype=np.float64)/rate


def balance(track,start,wave,gain,pan=0):
    offset=round(start*rate)
    span=min(len(wave),length-offset)
    if span<=0:
        return
    angle=(pan+1)*np.pi/4
    track[offset:offset+span,0]+=wave[:span]*(gain*np.cos(angle))
    track[offset:offset+span,1]+=wave[:span]*(gain*np.sin(angle))


def shape(time,attack,release):
    return np.sin(np.minimum(1,time/attack)*np.pi/2)**2*np.sin(np.minimum(1,(time[-1]-time)/release)*np.pi/2)**2


def hz(note):
    return 440*2**((note-69)/12)


def air(time,lo,hi):
    filt=signal.butter(2,[lo,hi],'bandpass',fs=rate,output='sos')
    noise=signal.sosfilt(filt,random.normal(size=len(time)))
    return noise/np.std(noise)


def felt(start,note,gain,pan=0,tail=3.5):
    time=times(tail)
    angle=tau*hz(note)*time
    tone=np.zeros_like(time)
    for harmonic,level in enumerate([1,.41,.23,.079,.085,.039,.012],1):
        phase=angle*harmonic*np.sqrt(1+harmonic**2*.00013)
        decay=(1.98+.43*harmonic)*time*3.1/tail
        tone+=level*np.exp(-decay)*(.67*np.sin(phase)+.33*np.sin(phase*1.0017))
    tone+=.085*air(time,510,3780)*np.exp(-time*63)
    balance(music,start,tone*shape(time,.008,.5),gain,pan)


def bow(start,note,seconds,gain,pan,swell):
    time=times(seconds)
    pitch=hz(note)
    breath=random.uniform(0,tau)
    phase=tau*pitch*time+.024*np.sin(tau*4.8*time+breath)
    mist=np.zeros_like(time)
    for harmonic,level in enumerate([1,.36,.23,.12,.085,.051,.028],1):
        mist+=level*np.sin(harmonic*phase+random.uniform(0,tau))
    mist+=.46*np.sin(phase*1.0037+breath)+.49*np.sin(phase*.9968-breath)
    mist*=.82+.14*np.sin(time*2.1+breath)+.04*np.sin(time*5.42)
    balance(music,start,mist*shape(time,swell,1.12),gain,pan)


def surge(peak,seconds,gain,pan=0):
    time=times(seconds)
    swell=(time/seconds)**2.4*shape(time,seconds*.5,.115)
    sound=swell*(.38*air(time,380,2600)+.09*air(time,3200,9800)+.53*air(time,80,410))
    balance(foley,peak-seconds+.072,sound,gain,pan)
    balance(foley,peak+.04,sound[::-1],gain*.37,-pan)


def impact(start,gain,pitch=48):
    time=times(2.6)
    phase=tau*(pitch*time+6.3*(1-np.exp(-time*15)))
    drum=(np.sin(phase)+.21*np.sin(phase*1.49))*np.exp(-time*3.6)
    drum+=air(time,77,245)*.36*np.exp(-time*5.7)+air(time,220,3200)*.11*np.exp(-time*14)
    balance(foley,start,drum*shape(time,.012,.34),gain)


def compose():
    chords={
        'D':(38,50,57,61,64,66),'G':(31,50,55,59,62,69),
        'B':(35,47,54,57,62,66),'A':(33,49,52,57,59,64),
        'E':(40,52,55,59,62,66),'F':(30,50,54,57,62,64),
        'S':(33,50,52,57,62,64),'R':(38,50,54,57,62,69)}
    phrases=[(0,12,'DG',.41),(12,20,'BA',.61),(20,36,'GFES',.43),
             (36,45,'BGA',.66),(45,61,'DFGE',.48),(61,75,'BGDS',.63),
             (75,83,'GA',.79),(83,111,'BGDFGEBGSA',1.0),(111,117,'R',.62)]
    for start,stop,changes,force in phrases:
        measure=(stop-start)/len(changes)
        for bar,name in enumerate(changes):
            beat=start+bar*measure
            root,*chord=chords[name]
            weight=force*(1+.16*np.sin(bar*1.1))
            if 100<=beat<111:
                weight*=1.27
            for index,note in enumerate(chord):
                bow(beat+.04*index,note,measure+1.06,weight*(.042-index*.003),[-.26,.48,-.68,.29,-.38][index],.84)
            bow(beat,root,measure+.51,.095*weight,0,.28)
            felt(beat+.07,root+12,.097*weight,-.18,3.3)
            if 35<beat<45 or 60<beat<110:
                for step,index in enumerate([0,2,3,2,1,3,4,2]):
                    onset=beat+step*measure/8+random.uniform(.004,.019)
                    felt(onset,chord[index]+12,(.04+.013*(step%4==0))*weight,(-1)**step*.47,1.45)
                if beat>75:
                    impact(beat,.16*weight,hz(root))
                    impact(beat+.625*measure,.079*weight,hz(root))
                    for step in [0,2,3]:
                        bow(beat+.25*step*measure,chord[1],.79,.043*weight,.12,.071)
            if 82<=beat<111:
                for index in [1,3,4]:
                    bow(beat+.25,chord[index]+12,measure+.65,.024*weight,(-.6 if index==3 else .59),1.19)
    for start,note,gain in [(0.42,69,.15),(1.12,76,.073),(3.66,74,.13),(5.08,66,.11),(7.77,69,.095),
          (11.95,71,.13),(12.68,78,.096),(15.53,76,.111),(16.27,73,.07),(19.57,69,.096),(20.32,71,.1),
          (24.18,66,.11),(25.16,69,.073),(28.2,67,.088),(31.76,64,.078),(32.2,69,.12),(35.4,76,.11),
          (36.33,74,.13),(40.95,71,.095),(44.8,69,.11),(45.77,66,.086),(49.42,62,.091),(52.21,69,.13),
          (55.11,71,.074),(56.72,67,.09),(59.14,64,.068),(61.14,66,.083),(63.73,69,.091),(65.17,71,.077),
          (68.22,74,.11),(71.6,76,.09),(74.87,74,.097),(78.91,71,.11),(82.9,78,.12),(85.78,76,.075),
          (88.53,74,.12),(91.3,69,.11),(94.13,71,.129),(97.05,76,.093),(99.86,78,.108),
          (102.59,79,.14),(103.28,81,.094),(105.37,76,.139),(108.15,73,.108),(110.97,74,.21),(111.7,69,.098),(113.82,62,.14),(114.58,76,.054)]:
        felt(start,note,gain,random.uniform(-.39,.39),4.25)
    for peak,seconds,gain in [(5,1.8,.039),(12,.61,.034),(20,1.33,.055),(26,.64,.025),(32,1.14,.028),(36,.65,.03),(45,1.49,.051),(52,.81,.028),(61,1.46,.033),(68,.56,.024),(75,.69,.035),(83,2.51,.081),(88.4,1.5,.036),(93,1.08,.052),(96.96,1.14,.05),(101.13,1.55,.049),(104.51,2.91,.072),(110.86,3.52,.105)]:
        surge(peak,seconds,gain,random.uniform(-.63,.63))
    for stamp in [5,12,20,36,45,52,61,83,104.52,110.99]:
        impact(stamp,.21 if stamp<83 else .37)
    for stamp in [28.16,29.84,73.2]:
        time=times(.115)
        sound=(.25*air(time,570,3950)+np.sin(tau*920*time))*np.exp(-150*time)
        balance(foley,stamp,sound*shape(time,.002,.04),.084)
    for stamp in [45.52,49.1]:
        time=times(1.73)
        scratch=air(time,2650,6900)*(.36+.19*np.sin(36*time)+.21*np.sin(17*time))
        balance(foley,stamp,scratch*shape(time,.21,.51),.016,(-.38 if stamp<47 else .38))
    for pan in [-.58,.58]:
        time=times(6.7)
        sea=air(time,78,322)+.28*air(time,350,4200)
        balance(foley,0,sea*shape(time,.62,2.29)*(.63+.27*np.sin(time*2.5+pan)),.044,pan)


def space(wave,seconds):
    time=times(seconds)
    impulse=air(time,210,5900)*np.exp(-6.1*time/seconds)*shape(time,.021,.1)
    impulse/=np.linalg.norm(impulse)
    return signal.oaconvolve(wave,impulse.astype(np.float32))[:length]


def master():
    voice,sampling=sf.read(build/'narrator.wav',dtype='float32')
    assert len(voice)==length and sampling==rate
    room=music+foley
    for lane in [0,1]:
        room[:,lane]+=.29*space(music[:,lane],3.8)+.15*space(foley[:,lane],2.75)
        room[:,lane]+=.043*space(voice,.78)
    levels=np.sqrt(np.mean(voice.reshape(-1,240)**2,axis=1))
    activity=gaussian_filter1d(np.clip(maximum_filter1d(levels,32)/.066,0,1),10)
    time=times(duration)
    depth=np.interp(time,[0,103.8,104.86,107.91,108.52],[.48,.48,.705,.705,.48])
    duck=1-depth*np.repeat(activity,240)
    envelope=np.interp(time,[0,22,45,62,81,84,97,100.6,104.5,109,111,113,116.9],[.88,.88,.85,.84,.99,1,1,1.16,1.1,1.25,1.12,.83,.8])
    bed=room*(duck*envelope)[:,None]
    bed=signal.sosfilt(signal.butter(2,34,'highpass',fs=rate,output='sos'),bed,axis=0)
    bed*=.045/np.sqrt(np.mean(bed**2))
    bed*=shape(time,.17,2.37)[:,None]
    stem=voice*.96
    ratios=[]
    timings=json.loads((build/'voice-timing.json').read_text())
    for start,stop,speed in timings:
        region=slice(round(start*rate),round(stop*rate))
        ratios.append(round(float(10*np.log10(np.mean(stem[region]**2)/np.mean(bed[region]**2))),1))
    stereo=.85*np.tanh((bed+stem[:,None])/.85)
    sf.write(build/'score.wav',bed,rate,subtype='PCM_24')
    sf.write(build/'mix.wav',signal.resample_poly(stereo,2,1,axis=0),48000,subtype='PCM_24')
    print('voice over bed (dB)',ratios)
    print('peak',np.max(abs(stereo)),'average',np.sqrt(np.mean(stereo**2)))
    (build/'balance.json').write_text(json.dumps(ratios))


if __name__=='__main__':
    compose()
    master()
