from pathlib import Path
import cv2
from review import sheet, build


def main():
    frames=[]
    for stamp in [29,31,40,44,70,73,77,81,84,87,89,91,93,95,98,101,102,103,104,105,106,107,108,109,110,111,112,115]:
        frame=cv2.imread(str(build/'stills'/f'{stamp}.jpg'))
        frames.append((stamp,cv2.resize(frame,(432,243),interpolation=cv2.INTER_AREA)))
    sheet(frames,'dailies',4,432)
    folder=Path(__file__).parent/'assets/stills'
    sheet([(index,cv2.imread(str(folder/f'p{index:02}.jpg'))) for index in [1,4,18,22,24,31,40,44,47]],'caution',3,608)


if __name__=='__main__':
    main()
