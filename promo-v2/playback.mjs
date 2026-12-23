import assert from 'node:assert/strict'
import {existsSync, writeFileSync} from 'node:fs'
import {createRequire} from 'node:module'
import {join} from 'node:path'
import {fileURLToPath, pathToFileURL} from 'node:url'

const root = fileURLToPath(new URL('.', import.meta.url))
const local = createRequire(import.meta.url)
const {chromium} = existsSync(join(root, 'node_modules/playwright')) ? local('playwright') : createRequire(join(root, '../RuoYi-Vue3/package.json'))('playwright')
const address = pathToFileURL(join(root, 'delivery', '内部审片与选片索引.html')).href
const player = await chromium.launch({channel:'chrome', args:['--mute-audio', '--disable-background-networking', '--disable-renderer-backgrounding']})
const context = await player.newContext({viewport:{width:1440,height:960}, offline:true})
const page = await context.newPage()
const failures = []
const result = {chapters:[], photos:0, themes:0, previews:[]}
page.setDefaultTimeout(10000)
page.on('pageerror', error=>failures.push(error.message))
page.on('request', request=>{if(/^https?:/.test(request.url())) failures.push('network')})
page.on('console', event=>{if(event.type()==='error')failures.push(event.text().slice(0,150))})
const movie = page.locator('video')
const fullUhd = process.argv.includes('uhd')

async function ready(width){
  await page.waitForFunction(target=>{
    const media = document.querySelector('video')
    return media.videoWidth===target && !media.seeking && media.readyState>=2
  }, width)
  const info = await movie.evaluate(media=>[media.videoWidth,media.videoHeight,media.duration])
  assert.equal(info[1], width * 9 / 16)
  assert(Math.abs(info[2]-117)<.08)
  return info
}

async function playFrom(time){
  await page.locator(`[data-at="${time}"]`).click()
  await page.waitForFunction(value=>{
    const media = document.querySelector('video')
    return !media.seeking && !media.paused && media.currentTime>value+.12 && media.currentTime<value+3
  },time)
}

try {
  await page.goto(address)
  await page.waitForFunction(()=>[...document.querySelectorAll('figure img')].every(image=>image.naturalWidth>0))
  result.photos = await page.locator('figure').count()
  result.themes = await page.locator('option').count()-2
  assert.deepEqual([result.photos,result.themes], [51,8])
  await page.screenshot({path:join(root,'build/screening.jpg')})
  await page.locator('select').selectOption('hero')
  assert.equal(await page.locator('figure:visible').count(),3)
  await page.locator('figure:visible button').first().click()
  await page.locator('dialog[open]').waitFor()
  await page.locator('dialog button').click()
  await page.locator('select').selectOption({index:2})
  assert.equal(await page.locator('figure:visible').count(),5)
  await page.setViewportSize({width:390,height:844})
  assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth))
  await page.setViewportSize({width:1440,height:960})
  await page.reload()
  await page.evaluate(()=>scrollTo(0,0))
  for(const time of [0,20,36,45,61,83,101]){
    await playFrom(time)
    result.chapters.push(time)
  }
  await movie.evaluate(media=>media.pause())
  result.previews.push(await ready(1920))
  const position = await movie.evaluate(media=>media.currentTime)
  await page.locator('[data-format="4K"]').click()
  result.previews.push(await ready(3840))
  assert(Math.abs(await movie.evaluate(media=>media.currentTime)-position)<.12)
  console.log('本机播放、章节、选片、放大、清晰度切换通过',JSON.stringify(result))
  if(!process.argv.includes('short')){
    const width=fullUhd?3840:1920
    if(!fullUhd){
      await playFrom(83)
      await page.waitForFunction(()=>document.querySelector('video').ended,null,{timeout:49000})
      console.log('4K 教研长镜头及片尾播放到结束')
    }
    await page.reload()
    if(fullUhd)await page.locator('[data-format="4K"]').click()
    await ready(width)
    await playFrom(0)
    for(const checkpoint of [30,60,90,116]){
      await page.waitForFunction(second=>document.querySelector('video').currentTime>=second,checkpoint,{timeout:45000})
      console.log(width,'连续播放到',checkpoint)
    }
    await page.waitForFunction(()=>document.querySelector('video').ended)
    result.realtime = await movie.evaluate(media=>{
      const quality=media.getVideoPlaybackQuality()
      return {width:media.videoWidth,ended:media.ended,rate:media.playbackRate,frames:quality.totalVideoFrames,dropped:quality.droppedVideoFrames}
    })
    assert(result.realtime.width===width && result.realtime.rate===1 && result.realtime.ended)
    result.uhdPlayedFrom=fullUhd?0:83
  }
  assert.deepEqual(failures,[])
  assert(await page.locator('#error').isHidden())
  if(result.realtime)writeFileSync(join(root,fullUhd?'build/uhd-playback.json':'build/playback.json'),JSON.stringify(result,null,2))
  console.log('验收通过',JSON.stringify(result))
} finally {
  await player.close()
}
