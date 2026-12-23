import sys
import json
import cv2
import numpy as np
from pathlib import Path

base=Path(__file__).resolve().parent
timeline=json.loads((base/'timeline.json').read_text(encoding='utf-8'))
build=base/'build'


def sheet(frames,name,columns=4,wide=416):
    high=wide*9//16
    output=np.zeros((((len(frames)+columns-1)//columns)*(high+18),columns*wide,3),np.uint8)
    for index,(stamp,frame) in enumerate(frames):
        assert frame is not None,stamp
        top,left=index//columns*(high+18),index%columns*wide
        output[top:top+high,left:left+wide]=cv2.resize(frame,(wide,high),interpolation=cv2.INTER_AREA)
        cv2.putText(output,str(stamp),(left+5,top+high+14),cv2.FONT_HERSHEY_SIMPLEX,.48,(254,245,214),1,cv2.LINE_AA)
    assert cv2.imwrite(str(build/f'{name}.jpg'),output,[cv2.IMWRITE_JPEG_QUALITY,94])


def inspect(folder,step):
    frames=[]
    for shot in timeline['shots']:
        path=build/folder/(shot['id']+'.mp4')
        if not path.exists():
            continue
        media=cv2.VideoCapture(str(path))
        count=(shot['end']-shot['start'])*25
        for index in range(count):
            assert media.grab(),(path,index)
            if index%step==step//2:
                stamp=round(shot['start']+index/25,2)
                frames.append((stamp,cv2.resize(media.retrieve()[1],(416,234),interpolation=cv2.INTER_AREA)))
        assert not media.grab()
        media.release()
        print(shot['id'],count)
    for offset in range(0,len(frames),20):
        sheet(frames[offset:offset+20],folder+str(offset//20))


if __name__=='__main__':
    if len(sys.argv)>1:
        inspect(sys.argv[1],int(sys.argv[2]))
    else:
        for name,times in [('work',[2,6,11,14,19,22,25,27,30,33,35,38,43,46,51,54,59,63,67,69,72,74,76,78,81]),('matrix',[83,85,87,89,91,92,93,94,95,96,97,99,100,101,102,103,104,105,106,107,108,109,110,111,112,113,114,116])]:
            sheet([(time,cv2.imread(str(build/'stills'/f'{time}.jpg'))) for time in times],name)
