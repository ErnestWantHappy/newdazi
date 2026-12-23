import { createRequire } from 'node:module'
import { fileURLToPath, pathToFileURL } from 'node:url'
import { join } from 'node:path'
import { readFileSync, writeFileSync } from 'node:fs'

const root = fileURLToPath(new URL('.', import.meta.url))
const web = join(root, '../RuoYi-Vue3')
const require = createRequire(join(web,'package.json'))
const {chromium} = require('playwright')
const {build} = await import(pathToFileURL(join(web,'node_modules/vite/dist/node/index.js')))
const vuePlugin = require('@vitejs/plugin-vue')
const input = join(web,'src/isolated-film.js').replaceAll('\\','/')
const figures = JSON.parse(readFileSync(join(root,'assets/flow.json')))
const cases = JSON.parse(readFileSync(join(root,'assets/cases.json'))).lessons
if(!figures.length) throw Error('没有符合条件的图')
const entry = `import { createApp,h } from 'vue'
import { ElButton,ElTag,ElCollapse,ElCollapseItem,ElDialog,ElEmpty,ElSelect,ElOption } from 'element-plus'
import 'element-plus/dist/index.css'
import Editor from './components/FlowchartEditor/FlowchartEditor.vue'
import Panel from './views/business/textbook/components/CasePanel.vue'
const app=createApp({render(){return window.lessons?h(Panel,{sectionKey:window.section}):h(Editor,{modelValue:JSON.stringify(window.fragment),mode:'READONLY',height:680})}})
for(const component of [ElButton,ElTag,ElCollapse,ElCollapseItem,ElDialog,ElEmpty,ElSelect,ElOption]) app.component(component.name,component)
app.mount('#film')`
const modules = {
  '@/api/business/textbookCase':`export const getSectionCases=async()=>({data:window.lessons});export const caseDownloadUrl=null,caseExtraDownloadUrl=null,caseMediaUrl=null,caseHtmlUrl=null,saveCaseFeedback=null,requestCaseInvitation=null,getCaseComments=null`,
  '@/store/modules/user':`export default ()=>({roles:[]})`,
  './CasePreview.vue':'export default {}'
}
const {output} = await build({root:web,configFile:false,publicDir:false,logLevel:'error',cacheDir:join(root,'build/cache'),
  plugins:[{name:'mount-film',enforce:'pre',resolveId(source){if(source===input)return input;if(Object.hasOwn(modules,source))return '\0'+source+'.js'},load(file){if(file===input)return entry;if(file.startsWith('\0'))return modules[file.slice(1,-3)]}},vuePlugin()],
  build:{write:false,minify:false,cssCodeSplit:false,rollupOptions:{input,output:{format:'iife',inlineDynamicImports:true}}}})
const browser = await chromium.launch()
try {
  const page=await browser.newPage({viewport:{width:1100,height:792},deviceScaleFactor:2,offline:true})
  const errors=[]
  page.on('pageerror',err=>errors.push(err.message))
  await page.setContent('<style>body{margin:0;font:16px Microsoft YaHei,sans-serif}</style><div id="film"></div>')
  await page.evaluate(figure=>{window.fragment=figure},figures[0])
  for(const asset of output.filter(item=>item.fileName.endsWith('.css')))await page.addStyleTag({content:String(asset.source)})
  await page.addScriptTag({content:output.find(item=>item.type==='chunk').code})
  const clicked=[]
  const positions=[]
  const snapshot=async(id,button)=>{
    if(button){
      const control=page.getByRole('button',{name:button,exact:true})
      const box=await control.boundingBox({timeout:4000})
      positions.push([box.x+box.width/2,box.y+box.height/2])
      await control.click({timeout:4000})
      clicked.push(button)
    }
    await page.waitForTimeout(350)
    const elements=await page.locator('.lf-node').count()
    console.log(id,elements,errors)
    if(!elements || errors.length)throw Error('画程组件渲染未通过')
    await page.screenshot({path:join(root,`assets/${id}.png`)})
  }
  await snapshot('editor0','适应画布')
  await snapshot('editor1','放大')
  await snapshot('editor2','放大')
  console.log(clicked,positions)
  writeFileSync(join(root,'assets/action.json'),JSON.stringify({clicked,positions}))
  for(const [index,lessons] of [[0,cases.slice(0,1)],[1,cases.slice(1)]]){
    const panel=await browser.newPage({viewport:{width:1280,height:780},deviceScaleFactor:3,offline:true})
    panel.on('pageerror',error=>errors.push(error.message))
    await panel.setContent('<style>body{margin:0;font:16px Microsoft YaHei,sans-serif}#film{--case-panel-width:440px;display:flex;height:720px}</style><div id="film"></div>')
    await panel.evaluate(list=>{window.lessons=list;window.section=list.length===1?'lesson-2':'lesson-17'},lessons)
    for(const asset of output.filter(item=>item.fileName.endsWith('.css')))await panel.addStyleTag({content:String(asset.source)})
    await panel.addScriptTag({content:output.find(item=>item.type==='chunk').code})
    const block=panel.locator('.case-panel')
    const save=async number=>{
      await panel.waitForTimeout(540)
      const count=await block.locator('.resource:visible').count()
      if(!count||errors.length)throw Error(JSON.stringify(errors))
      await block.screenshot({path:join(root,`assets/panel${number}.png`)})
      console.log(number,count,'resources',errors.length,'errors')
    }
    await save(index)
    if(index===1){
      await panel.locator('.el-collapse-item__header').last().click({timeout:5000})
      await panel.locator('.el-collapse-item__header').first().click({timeout:5000})
      await save(2)
    }
  }
}finally{await browser.close()}
