import { createServer } from 'node:http'
import { readFileSync, writeFileSync, createReadStream, existsSync, mkdirSync } from 'node:fs'
import { createRequire } from 'node:module'
import { join, extname } from 'node:path'
import { fileURLToPath } from 'node:url'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { parseArgs } from 'node:util'

const root=fileURLToPath(new URL('../',import.meta.url))
const {chromium}=createRequire(join(root,'../RuoYi-Vue3/package.json'))('playwright')
const {ffmpeg}=JSON.parse(readFileSync(join(root,'build/environment.json')))
const timeline=JSON.parse(readFileSync(join(root,'timeline.json')))
const {values}=parseArgs({options:{mode:{type:'string'},width:{type:'string'},shots:{type:'string'},workers:{type:'string'}}})
const mode=values.mode || 'stills'
const width=Number(values.width || (mode==='full' ? 3840 : 1280))
const folder=join(root,'build',mode)
mkdirSync(folder,{recursive:true})
const types={'.js':'text/javascript','.html':'text/html','.png':'image/png','.otf':'font/otf','.json':'application/json'}
let pipe=null
const server=createServer(async (request,response)=>{
  try {
    if(request.headers.host!==server.address().address+':'+server.address().port) throw Error('host')
    if(request.url==='/frame' && request.method==='POST' && pipe) {
      const parts=[]
      for await (const chunk of request) parts.push(chunk)
      if(!pipe.write(Buffer.concat(parts))) await once(pipe,'drain')
      response.end('ok')
      return
    }
    const name=request.url.split('?')[0].slice(1)
    if(!/^(?:[\w-]+\.(js|json|html)|(?:assets\/(fonts|brand|ui)|node_modules\/three)\/[\w\-./]+)$/.test(name)||name.includes('..')) throw Error('path')
    const path=join(root,name)
    if(!existsSync(path)) throw Error('missing')
    response.setHeader('Content-Type',types[extname(name)])
    createReadStream(path).pipe(response)
  }catch(error){response.writeHead(404);response.end(error.message)}
})
server.listen(0,'127.0.0.1')
await once(server,'listening')
let browser
const start=Date.now()
try {
  browser=await chromium.launch({args:['--enable-gpu','--ignore-gpu-blocklist','--use-angle=d3d11','--disable-background-timer-throttling','--disable-renderer-backgrounding']})
  const page=await browser.newPage({viewport:{width:1280,height:720}})
  const errors=[]
  page.on('pageerror',error=>{console.error(error.stack);errors.push(error.message)})
  page.on('console',message=>{if(message.type()==='error'){console.error(message.text());errors.push(message.text())}else if(message.type()==='log')console.log(message.text())})
  await page.goto(`http://127.0.0.1:${server.address().port}/stage.html?width=${width}`)
  await page.waitForFunction(()=>typeof window.frame==='function',null,{timeout:30000})
  const picks=values.shots?.split(',')
  if(mode==='stills') {
    for (const instant of (picks || ['2.8','5.1','9','13','73']).map(Number)) {
      const result=await page.evaluate(time=>{window.frame(time);return document.querySelector('canvas').toDataURL('image/jpeg',.985).split(',')[1]},instant)
      writeFileSync(join(folder,`${instant}.jpg`),Buffer.from(result,'base64'))
      console.log(`${instant}s  ${width}px  ${(Date.now()-start)/1000}s`)
    }
  } else {
    const shots=timeline.shots.filter(shot=>picks?picks.includes(shot.id):mode!=='sample'||shot.end<=12)
    if(!shots.length)throw Error('没有匹配的镜号')
    for(const shot of shots) {
      const movie=join(folder,`${shot.id}.mp4`)
      const count=(shot.end-shot.start)*timeline.fps
      const ff=spawn(ffmpeg,['-y','-loglevel','error','-f','image2pipe','-framerate','25','-c:v','mjpeg','-i','-','-an','-vf','scale=in_range=pc:out_range=tv:in_color_matrix=bt601:out_color_matrix=bt709:flags=accurate_rnd+full_chroma_int,format=yuv420p','-c:v','libx264','-threads','8','-preset',width>=3000?'veryfast':'ultrafast','-crf',width>=3000?'14':'15','-g','50','-colorspace','bt709','-color_primaries','bt709','-color_trc','bt709','-movflags','+faststart',movie],{windowsHide:true,stdio:['pipe','ignore','inherit']})
      const done=once(ff,'close')
      pipe=ff.stdin
      const begin=Date.now()
      for(let index=0;index<count;index+=25) {
        await page.evaluate(async pos=>{
          const output=document.querySelector('canvas')
          let last=Promise.resolve()
          for(let offset=0;offset<25;offset++) {
            window.frame((pos+offset)/25)
            const jpeg=await new Promise(resolve=>output.toBlob(resolve,'image/jpeg',.978))
            if(!jpeg)throw Error('空帧')
            await last
            last=fetch('/frame',{method:'POST',body:jpeg}).then(response=>{if(!response.ok)throw Error('写入失败')})
          }
          await last
        },shot.start*25+index)
        console.log(`${mode} ${shot.id}  ${index+25}/${count}  ${((index+25)*1000/(Date.now()-begin)).toFixed(1)}fps  ${(Date.now()-start)/1000}s`)
        if(errors.length)throw Error(errors[0])
      }
      pipe.end();pipe=null
      if((await done)[0]!==0) throw Error('FFmpeg 合成失败')
    }
  }
  if(errors.length)throw Error(errors[0])
  console.log(`OK ${mode} ${width}px ${(Date.now()-start)/1000}s`)
} finally {
  pipe?.end()
  await browser?.close()
  server.close()
}
