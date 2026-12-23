import hashlib
import json
import cv2
import numpy as np
from redact import root,build,catalog,face_detector,detect_faces,soften


selection=[2,3,4,5,6,7,10,11,13,15,17,18,19,20,21,26,27,28,29,33,35,36,37,38,41,42,43,44,45,47,48,49,50,51,52,53,55,56,57,60,61,62,63,64,65,68,69,72,73,74,75]
heroes=[4,28,49]
target=root/'assets'/'stills'
target.mkdir(exist_ok=True)


def crop(frame,serial):
    high,wide=frame.shape[:2]
    regions={28:(.292,.053,.991,.972),3:(.035,.11,.989,.97),56:(.001,.047,.999,.95),2:(.01,.21,.97,.74)}
    left,top,right,bottom=regions.get(serial,(0,0,1,1))
    frame=frame[round(top*high):round(bottom*high),round(left*wide):round(right*wide)]
    high,wide=frame.shape[:2]
    ratio=1.63
    width=min(wide,round(high*ratio))
    height=min(high,round(wide/ratio))
    start=(high-height)//2
    if serial==28:
        start=round(.29*(high-height))
    return frame[start:start+height,(wide-width)//2:(wide+width)//2]


def keep_drawing(frame,serial):
    assert serial==28 and heroes.index(serial)==1
    source=build/'private'/f'{serial:03}.jpg'
    metadata=json.loads((build/'redacted'/f'{serial:03}.json').read_text())
    assert metadata['hash']==catalog[serial]['hash'] and catalog[serial]['serial']==serial
    assert hashlib.sha256(source.read_bytes()).hexdigest()=='830db62b3983225886bb2e72fd22bb955c9f6df44e212a71f4e5c024ec34772d'
    original=crop(cv2.imread(str(source)),serial)
    height,width=frame.shape[:2]
    original=cv2.resize(original,(width,height),interpolation=cv2.INTER_AREA)
    assert cv2.absdiff(original,frame).mean()<12
    rows=slice(round(height*.19),round(height*.388))
    cols=slice(round(width*.209),round(width*.327))
    frame[rows,cols]=original[rows,cols]


def run():
    assert len(selection)==len(set(selection))==51
    net=face_detector()
    records=[]
    stats=[]
    index_sheet=np.zeros((8*139,7*208,3),dtype=np.uint8)
    hero_sheet=np.zeros((3*400,652,3),dtype=np.uint8)
    for index,serial in enumerate(selection):
        frame=cv2.imread(str(build/'redacted'/f'{serial:03}.jpg'))
        assert frame is not None
        frame=crop(frame,serial)
        width=min(2260,frame.shape[1]) if serial in heroes else 638
        frame=cv2.resize(frame,(width,round(width/1.63)),interpolation=cv2.INTER_AREA)
        faces=detect_faces(frame,net,[224,416,640,768,960,1250,1280]+([width] if serial in heroes else []))
        frame=soften(frame,faces,[])
        candidates=detect_faces(frame,net,[224,416,640,960,1280])
        if index==24:
            candidates.append([49,144,40,47])
        extra={1:[(385,140,40,49),(97,139,16,19)],4:[(485,214,21,31)],18:[(265,315,21,25)],31:[(1591,745,133,161)],44:[(372,312,22,28)],47:[(619,262,30,39)]}
        candidates.extend(extra.get(index,[]))
        frame=soften(frame,[[left,top,int(span*1.15),int(rise*1.15)] for left,top,span,rise in candidates],[])
        if serial==28:
            keep_drawing(frame,serial)
        if serial in heroes:
            spot=heroes.index(serial)*400
            hero_sheet[spot:spot+400]=cv2.resize(frame,(652,400),interpolation=cv2.INTER_AREA)
        compressed=cv2.imencode('.jpg',frame,[cv2.IMWRITE_JPEG_QUALITY,96])[1].tobytes()
        (target/f'p{index:02}.jpg').write_bytes(compressed)
        row,col=index//7*139,index%7*208
        index_sheet[row:row+124,col:col+202]=cv2.resize(frame,(202,124),interpolation=cv2.INTER_AREA)
        cv2.putText(index_sheet,str(serial),(col+4,row+137),cv2.FONT_HERSHEY_SIMPLEX,.43,(235,235,230),1,cv2.LINE_AA)
        item=catalog[serial]
        stats.append([index,serial,width,len(faces),item['topic']])
        records.append(dict(src=f'p{index:02}.jpg',sha256=hashlib.sha256(compressed).hexdigest(),hero=heroes.index(serial) if serial in heroes else -1,month=item['month']))
    (target/'manifest.json').write_text(json.dumps(records,indent=2))
    (build/'chosen.json').write_text(json.dumps(stats))
    cv2.imwrite(str(build/'index.jpg'),index_sheet)
    cv2.imwrite(str(build/'hero.jpg'),hero_sheet)
    print('stills',len(records),len(set(item['sha256'] for item in records)),len(set(row[-1] for row in stats)))


if __name__=='__main__':
    run()
