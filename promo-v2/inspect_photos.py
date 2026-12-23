import hashlib
import json
import cv2
import numpy as np
from redact import build,root,face_detector,detect_faces


def inspect():
    folder=root/'assets'/'stills'
    entries=json.loads((folder/'manifest.json').read_text())
    detector=face_detector()
    qr=cv2.QRCodeDetector()
    results=[]
    for index,entry in enumerate(entries):
        path=folder/entry['src']
        assert hashlib.sha256(path.read_bytes()).hexdigest()==entry['sha256']
        frame=cv2.imread(str(path))
        height,width=frame.shape[:2]
        found=detect_faces(frame,detector,[224,416,640,960,1280]+([width] if width>1280 else []))
        decoded=bool(qr.detectAndDecode(frame)[0])
        results.append(dict(index=index,faces=found,qr=decoded))
        if index%9==0:
            panel=np.zeros((3*415,3*640,3),np.uint8)
        left,top=index%3*640,index%9//3*415
        panel[top:top+391,left:left+638]=cv2.resize(frame,(638,391),interpolation=cv2.INTER_AREA)
        cv2.putText(panel,str(index),(left+4,top+410),cv2.FONT_HERSHEY_SIMPLEX,.64,(238,242,247),1,cv2.LINE_AA)
        if index%9==8 or index==len(entries)-1:
            cv2.imwrite(str(build/f'check{index//9}.jpg'),panel,[cv2.IMWRITE_JPEG_QUALITY,96])
        print(index,width,len(found),decoded)
    (build/'inspected.json').write_text(json.dumps(results))
    assert len(set(entry['sha256'] for entry in entries))==51
    print('flagged',[(item['index'],len(item['faces'])) for item in results if item['faces'] or item['qr']])


if __name__=='__main__':
    inspect()
