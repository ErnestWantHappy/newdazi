import hashlib
import json
from collections import Counter
from pathlib import Path
import sys
import requests
import cv2
import numpy as np
import onnxruntime as ort


root=Path(__file__).resolve().parent
build=root/'build'
models=build/'models'
models.mkdir(exist_ok=True)
cv2.setNumThreads(3)
catalog=json.loads((build/'catalog.json').read_text(encoding='utf-8'))


def model(path,digest):
    target=models/Path(path).name
    if not target.is_file():
        content=requests.get('https://media.githubusercontent.com/media/opencv/opencv_zoo/main/models/'+path,timeout=22).content
        assert hashlib.sha256(content).hexdigest()==digest
        target.write_bytes(content)
    assert hashlib.sha256(target.read_bytes()).hexdigest()==digest
    return str(target)


def face_detector():
    name=model('face_detection_yunet/face_detection_yunet_2023mar.onnx','8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4')
    return cv2.FaceDetectorYN_create(name,'',(640,640),.42,.31,2500)


def detect_faces(frame,detector,sizes):
    height,width=frame.shape[:2]
    found=[]
    for size in sizes:
        ratio=size/max(width,height)
        wide,tall=round(width*ratio),round(height*ratio)
        resized=cv2.resize(frame,(wide,tall))
        detector.setInputSize((wide,tall))
        for flip in [False,True]:
            result=detector.detect(cv2.flip(resized,1) if flip else resized)[1]
            if result is not None:
                for box in result:
                    left,top,span,rise=box[:4]/ratio
                    if flip:
                        left=width-left-span
                    found.append([int(left+span/2),int(top+rise*.45),int(max(span*.97,rise*.76,12)),int(max(rise*.95,span,14))])
    return found


def detect_text(frame,net):
    height,width=frame.shape[:2]
    ratio=1280/max(width,height)
    wide,tall=[max(32,round(extent*ratio/32)*32) for extent in (width,height)]
    resized=cv2.resize(frame,(wide,tall)).astype(np.float32)/255.
    data=(resized-[.485,.456,.406])/[.229,.224,.225]
    heat=net.run(None,{net.get_inputs()[0].name:data.transpose(2,0,1).astype(np.float32)[None]})[0].squeeze()
    assert heat.shape==(tall,wide)
    blobs=cv2.dilate(np.uint8(heat>.21),np.ones((5,7),np.uint8))
    shapes=cv2.findContours(blobs,cv2.RETR_EXTERNAL,cv2.CHAIN_APPROX_SIMPLE)[0]
    regions=[]
    for poly in shapes:
        left,top,span,rise=cv2.boundingRect(poly)
        if max(span,rise)<9:
            continue
        margin=min(16,max(3,int(min(span,rise)*.63)))
        regions.append([round(value*scale) for value,scale in zip((left-margin,top-margin,left+span+margin,top+rise+margin),(width/wide,height/tall)*2)])
    return regions


def soften(frame,faces,words):
    height,width=frame.shape[:2]
    for left,top,right,bottom in words:
        region=frame[max(0,top):max(0,bottom),max(0,left):max(0,right)]
        if not region.size:
            continue
        tall,wide=region.shape[:2]
        reduced=cv2.resize(region,(max(1,wide//max(7,int(tall*.6))),2),interpolation=cv2.INTER_AREA)
        region[:]=cv2.resize(reduced,(wide,tall),interpolation=cv2.INTER_CUBIC)
    for across,down,span,rise in faces:
        left,top=max(0,across-span),max(0,down-rise)
        right,bottom=min(width,across+span),min(height,down+rise)
        if left>=right or top>=bottom:
            continue
        region=frame[top:bottom,left:right]
        tall,wide=region.shape[:2]
        rows,cols=np.ogrid[top:bottom,left:right]
        distance=((cols-across)/span)**2+((rows-down)/rise)**2
        alpha=np.clip(2.6*(1-distance),0,1)[:,:,None]
        reduced=cv2.resize(region,(3,3),interpolation=cv2.INTER_AREA)
        region[:]=region*(1-alpha)+cv2.resize(reduced,(wide,tall),interpolation=cv2.INTER_CUBIC)*alpha
    return frame


def run():
    options=ort.SessionOptions()
    options.intra_op_num_threads=4
    detector=face_detector()
    reader=ort.InferenceSession(model('text_detection_ppocr/text_detection_cn_ppocrv3_2023may.onnx','03f550c6b406fda8bf54bd8327815f6c7e2edd98cea02348c93d879254366587'),options,providers=['CPUExecutionProvider'])
    print('detector',reader.get_inputs()[0].shape)
    folder=build/'redacted'
    folder.mkdir(exist_ok=True)
    report=[]
    grid=np.zeros((13*124,6*195,3),dtype=np.uint8)
    for item in catalog:
        index=item['serial']
        name=f'{index:03}.jpg'
        frame=cv2.imread(str(build/'private'/name))
        height,width=frame.shape[:2]
        meta=folder/f'{index:03}.json'
        if meta.is_file():
            data=json.loads(meta.read_text())
            assert data['hash']==item['hash']
        else:
            data={'hash':item['hash'],'faces':detect_faces(frame,detector,[672,1440,2304]),'words':detect_text(frame,reader)}
            meta.write_text(json.dumps(data))
        frame=soften(frame,data['faces'],data['words'])
        missed=detect_faces(frame,detector,[1280,1840])
        frame=soften(frame,missed,[])
        cv2.imwrite(str(folder/name),frame,[cv2.IMWRITE_JPEG_QUALITY,97])
        ratio=min(190/width,103/height)
        small=cv2.resize(frame,(round(width*ratio),round(height*ratio)),interpolation=cv2.INTER_AREA)
        left,top=(index%6)*195,(index//6)*124
        grid[top:top+small.shape[0],left:left+small.shape[1]]=small
        cv2.putText(grid,str(index),(left,top+118),cv2.FONT_HERSHEY_SIMPLEX,.5,(230,255,255),1,cv2.LINE_AA)
        report.append([index,width,height,len(data['faces']),len(data['words']),len(missed)])
        if index%5==0:
            print('redacted',report[-1]);cv2.imwrite(str(build/'picks.jpg'),grid)
    cv2.imwrite(str(build/'picks.jpg'),grid)
    (build/'privacy.json').write_text(json.dumps(report))
    print('total',len(report),'rescans',sum(row[-1] for row in report))


if __name__=='__main__':
    run()
