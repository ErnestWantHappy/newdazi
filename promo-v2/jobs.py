import datetime
import os
from pathlib import Path
import subprocess
import sys


def launch(job,limit,options):
    root=Path(__file__).resolve().parent
    logs=root/'build'/'logs'
    logs.mkdir(parents=True,exist_ok=True)
    name=datetime.datetime.now().strftime('%m%d-%H%M%S')
    logfile=logs/f'{job}-{name}.log'
    command=['node',job+'.mjs'] if job in ['render','capture'] else [sys.executable,'-u','-X','utf8',job+'.py']
    assert job.isidentifier() and (root/command[-1]).is_file()
    with logfile.open('w',encoding='utf-8') as stream:
        proc=subprocess.Popen(command+options,cwd=root,stdout=stream,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW if os.name=='nt' else 0)
        print('log',logfile,'pid',proc.pid,'limit',limit,flush=True)
        try:
            status=proc.wait(timeout=limit)
        except subprocess.TimeoutExpired:
            if os.name=='nt':
                subprocess.run(['taskkill','/PID',str(proc.pid),'/T','/F'],timeout=15)
            else:
                proc.kill()
            status=124
    print('\n'.join(logfile.read_text(encoding='utf-8',errors='replace').splitlines()[-11:]))
    raise SystemExit(status)


if __name__=='__main__':
    launch(sys.argv[1],int(sys.argv[2]),sys.argv[3:])
