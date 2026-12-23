import {createServer} from 'node:http'
import {readFileSync,writeFileSync,mkdirSync,createReadStream,existsSync,renameSync} from 'node:fs'
import {join,extname} from 'node:path'
import {once} from 'node:events'
import {spawn,execFileSync} from 'node:child_process'
import {createRequire} from 'node:module'
import {fileURLToPath} from 'node:url'

const root=fileURLToPath(new URL('.',import.meta.url))
const local=createRequire(import.meta.url)
const {chromium}=existsSync(join(root,'node_modules/playwright'))?local('playwright'):createRequire(join(root,'../RuoYi-Vue3/package.json'))('playwright')
const threeRoot=existsSync(join(root,'node_modules/three'))?root:join(root,'../promo-cinematic')
const ffmpeg=execFileSync('python',['-c','import imageio_ffmpeg;print(imageio_ffmpeg.get_ffmpeg_exe())'],{encoding:'utf8',windowsHide:true}).trim()
const timeline=JSON.parse(readFileSync(join(root,'timeline.json')))
const [mode='stills',size='1280',selection]=process.argv.slice(2)
const width=Number(size), folder=join(root,'build',mode)
mkdirSync(folder,{recursive:true})
const types={'.html':'text/html','.js':'text/javascript','.json':'application/json','.png':'image/png','.otf':'font/otf','.jpg':'image/jpeg'}
let pipe=null
const server=createServer(async(request,response)=>{
  try{
    if(request.headers.host!==`127.0.0.1:${server.address().port}`)throw Error('host')
    if(request.url==='/frame' && request.method==='POST' && pipe){
      const chunks=[]
      for await(const chunk of request) chunks.push(chunk)
      if(!pipe.write(Buffer.concat(chunks)))await once(pipe,'drain')
      response.end('ok');return
    }
    const name=request.url.slice(1).split('?')[0]
    if(!/^(?:stage\.html|[a-z]+\.js|timeline\.json|assets\/[\w/-]+\.(?:png|otf|json|jpg)|node_modules\/three\/build\/three\.module\.js)$/.test(name))throw Error('path')
    const path=join(name.startsWith('node_modules')?threeRoot:root,name)
    if(!existsSync(path))throw Error(name)
    response.setHeader('Content-Type',types[extname(path)])
    createReadStream(path).pipe(response)
  }catch(error){response.writeHead(404);response.end(error.message)}
})
server.listen(0,'127.0.0.1');await once(server,'listening')
let browser
try{
  browser=await chromium.launch({args:['--enable-gpu','--ignore-gpu-blocklist','--use-angle=d3d11','--disable-background-timer-throttling','--disable-renderer-backgrounding']})
  const page=await browser.newPage()
  const errors=[]
  page.on('pageerror',err=>{errors.push(err.message);console.error(err.stack)})
  page.on('console',event=>{if(event.type()==='error'){console.error(event.text());errors.push(event.text())}else if(event.type()==='log')console.log(event.text())})
  await page.goto(`http://127.0.0.1:${server.address().port}/stage.html?width=${width}`)
  await page.waitForFunction(()=>!!window.frame,null,{timeout:16000})
  if(mode==='stills'){
    for(const time of (selection?selection.split(',').map(Number):timeline.shots.flatMap(shot=>[shot.start+1.25,shot.end-1.25]))){
      const base64=await page.evaluate(time=>{window.frame(time);return document.querySelector('canvas').toDataURL('image/jpeg',.97).split(',')[1]},time)
      writeFileSync(join(folder,`${time}.jpg`),Buffer.from(base64,'base64'))
      if(errors.length)throw Error(errors[0])
    }
  }else{
    for(const shot of timeline.shots.filter(shot=>!selection||selection.split(',').includes(shot.id))){
      const start=Date.now(), count=(shot.end-shot.start)*25
      const partial=join(folder,shot.id+'.part.mp4')
      const ff=spawn(ffmpeg,['-y','-hide_banner','-loglevel','error','-f','image2pipe','-c:v','mjpeg','-framerate','25','-i','-','-an','-vf','scale=in_range=pc:out_range=tv:in_color_matrix=bt601:out_color_matrix=bt709:flags=accurate_rnd+full_chroma_int,format=yuv420p','-c:v','libx264','-preset',width>=3000?'veryfast':'ultrafast','-threads','8','-crf',width>=3000?'14':'15','-g','50','-colorspace','bt709','-color_trc','bt709','-color_primaries','bt709',partial],{windowsHide:true,stdio:['pipe','ignore','inherit']})
      pipe=ff.stdin
      const done=once(ff,'close')
      for(let frame=0;frame<count;frame+=25){
        await page.evaluate(async first=>{
          const canvas=document.querySelector('canvas')
          for(let index=0;index<25;index++){
            window.frame((first+index)/25)
            const encoded=canvas.toDataURL('image/jpeg',.977)
            if(!encoded.startsWith('data:image/jpeg;base64,'))throw Error('empty frame')
            const jpeg=Uint8Array.fromBase64(encoded.slice(23))
            const response=await fetch('/frame',{method:'POST',body:jpeg})
            if(!response.ok||await response.text()!=='ok')throw Error('stream')
          }
        },shot.start*25+frame)
        if(errors.length)throw Error(errors[0])
        console.log(shot.id,frame+25,count,((frame+25)*1000/(Date.now()-start)).toFixed(1),'fps')
      }
      pipe.end();pipe=null
      if((await done)[0]!==0)throw Error('encode')
      renameSync(partial,join(folder,shot.id+'.mp4'))
    }
  }
  console.log('DONE',mode,width)
}finally{pipe?.end();await browser?.close();server.close()}
