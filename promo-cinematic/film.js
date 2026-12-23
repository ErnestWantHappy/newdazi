import {createDesk} from './desk.js'

const output=document.querySelector('#output')
const width=Number(new URLSearchParams(location.search).get('width'))
output.width=width
output.height=width*9/16
const pen=output.getContext('2d',{alpha:false})
const load=async path=>(await fetch(path)).json()
const timeline=await load('timeline.json')
const cues=await fetch('assets/ui/cues.json')
if(cues.ok)timeline.narration=await cues.json()
const program=await load('assets/ui/python-result.json')
const images={}
await Promise.all(Object.entries({logo:'brand/logo',books:'ui/ui_books',teacher:'ui/ui_teacher',research:'ui/ui_research'}).map(async ([name,path])=>{
  const image=new Image()
  image.src=`assets/${path}.png`
  await image.decode()
  images[name]=image
}))
await Promise.all(['Film','Air','Body'].map(font=>document.fonts.load(`56px ${font}`)))
const desk=createDesk(width,images)
const clamp=value=>Math.min(1,Math.max(0,value))
const smooth=value=>clamp(value)**2*(3-2*clamp(value))
const fade=(value,start,span)=>smooth((value-start)/span)
const ink='#113741', cream='#fff9e9', jade='#007f77'

function text(words,left,base,size,color=ink,font='Body',tracking=0,align='left') {
  pen.font=`${size}px ${font}`
  pen.textAlign=align
  pen.letterSpacing=tracking+'px'
  pen.fillStyle=color
  pen.fillText(words,left,base)
}
function fill(color,left=0,top=0,span=1920,height=1080,radius=0) {
  pen.fillStyle=color
  pen.beginPath();pen.roundRect(left,top,span,height,radius);pen.fill()
}
function wash(stops,coords=[0,0,1920,1080]) {
  const paint=pen.createLinearGradient(...coords)
  stops.forEach((color,index)=>paint.addColorStop(index/(stops.length-1),color))
  return paint
}
function layer(opacity,draw) {
  if(opacity<=0)return
  pen.save();pen.globalAlpha*=clamp(opacity);draw();pen.restore()
}
function studio(view,progress,texture) {
  pen.drawImage(desk(view,clamp(progress),texture),0,0,1920,1080)
}
function glints(time,alpha=.45) {
  for(let index=1;index<87;index++) {
    const left=(index*869.2+Math.sin(index+time*.34)*43)%2020
    const top=(index**2*17.37+100-time*(2+index%8))%1140
    const radius=.55+1.7*Math.cos(index*.8)**6
    layer(alpha*(.5+.48*Math.cos(index+time*.8)),()=>{
      pen.fillStyle='#fff1c4';pen.beginPath();pen.arc(left,top,radius,0,Math.PI*2);pen.fill()
    })
  }
}
function backdrop(time,night=false) {
  fill(wash(night?['#0a222d','#0c4047','#0c222c']:['#ffeac7','#f9f8f0','#c3ded9'],[100,0,1620,1160]))
  pen.save();pen.translate(62*Math.sin(time*.3),0);pen.rotate(.5)
  for(const left of [325,893,1390,1950])fill(wash(['#ffffff00',night?'#ffebbd0c':'#ffffff51','#ffffff00'],[left-120,0,left+190,0]),left-120,-1400,310,2900)
  pen.restore()
  for(let index=0;index<11;index++) {
    pen.lineWidth=1.25
    pen.strokeStyle=night?'#abdee52a':'#06667423'
    pen.beginPath();pen.moveTo(-25,948+index*18)
    pen.bezierCurveTo(550,700+30*Math.cos(time*.6)+index*35,1050,1300-index*14,1945,687+index*32)
    pen.stroke()
  }
}
function endcard(local) {
  const hold=Math.min(4.9,local)
  backdrop(hold)
  const arrival=fade(hold,0,1.14)
  layer(arrival,()=>pen.drawImage(images.logo,824,164+28*(1-arrival),272,272))
  layer(fade(hold,.22,.83),()=>text('信息科技学业测评平台',960,594+24*(1-arrival),88,ink,'Body',8,'center'))
  const sign=fade(hold,1.95,1.44)
  layer(sign,()=>{
    fill('#ac8a55',960-52*sign,667,104*sign,2)
    text('让教学更从容，让成长被看见。',960,790+18*(1-sign),47,jade,'Film',6,'center')
  })
}
function subtitles(time) {
  const line=timeline.narration.find((item,index)=>index>0&&index<10&&time>=item.start&&time<item.start+(item.duration??3.75))
  if(!line)return
  const local=time-line.start
  layer(fade(local,0,.18)*fade((line.duration??3.75)-local,0,.23),()=>{
    fill(wash(['#02192100','#051b239a','#031820d9'],[0,875,0,1080]),0,875,1920,205)
    pen.shadowColor='#00131a';pen.shadowBlur=width/400
    text(line.text,960,991,40,'#ffffff','Body',3,'center')
  })
}
function path(points,color,weight=3,closed=false) {
  pen.beginPath()
  points.forEach(([left,top],index)=>index?pen.lineTo(left,top):pen.moveTo(left,top))
  if(closed){pen.closePath();pen.fillStyle=color;pen.fill()}
  else{pen.lineCap='round';pen.lineJoin='round';pen.strokeStyle=color;pen.lineWidth=weight;pen.stroke()}
}
function line(left,top,right,bottom,color,weight=2) {
  path([[left,top],[right,bottom]],color,weight)
}
function circle(left,top,radius,color) {
  pen.fillStyle=color;pen.beginPath();pen.arc(left,top,radius,0,2*Math.PI);pen.fill()
}
function paper(left,top,span,height,draw,radius=22,shade='#0b263a35') {
  pen.save()
  pen.translate(left,top)
  pen.shadowColor=shade;pen.shadowBlur=width*.026;pen.shadowOffsetY=width*.013
  fill('#fffefa',0,0,span,height,radius)
  pen.shadowColor='transparent';pen.shadowOffsetY=0;pen.shadowBlur=0
  pen.clip();draw();pen.restore()
}
function heading(local,category,words,night=false) {
  const amount=fade(local,-.15,.88)
  layer(.34+.66*amount,()=>{
    pen.translate(0,18*(1-amount))
    line(143,130,143+71*amount,130,night?'#dabc83':'#996624',3)
    text(category,241,141,30,night?'#f3d6a6':jade,'Body',5)
    text(words,139,266,81,night?cream:ink,'Film',4)
  })
}
function disclosure(label='动态示意',night=false) {
  text(label,1770,139,27,night?'#bad2d3':'#476669','Body',2,'right')
}
function reader(local,progress,time) {
  if(local<2.8){studio('close',local/2.8,'books');return}
  backdrop(time)
  heading(local-2.8,'电子教材与教学资源','准备，更从容')
  const slide=fade(local,2.8,1.1)
  pen.save();pen.translate(136-136*slide-28*progress,0)
  for(let index=0;index<5;index++) {
    const start=285+index*256
    const height=370
    const rise=fade(local,2.82+.21*index,.87)
    const lift=fade(local,4.63,.68)*(index===2?1:0)
    const left=167+index*327-13*lift
    const top=386+81*(1-rise)-46*lift
    layer(.35+.65*rise,()=>{
      pen.translate(left,top)
      pen.rotate(-.019+.016*index-.072*lift)
      pen.scale(1+.11*lift,1+.11*lift)
      for(let sheet=5;sheet>0;sheet--)fill(sheet%2?'#adbdb9':'#fffff9',sheet*1.7,sheet*1.5,240,height,5)
      paper(0,0,240,height,()=>{
        pen.drawImage(images.books,start,158,206,271,0,0,240,308)
        text(['三上','三下','四上','四下','五上'][index],120,344,25,ink,'Body',6,'center')
        fill(wash(['#062b3430','#fffff875','#0f263500'],[0,0,18,0]),0,0,19,height)
      },6)
    })
  }
  pen.restore()
  layer(fade(local,4.64,.85),()=>text('打开阅读      /      下载教材      /      教学设计汇编',960,880,33,ink,'Air',3,'center'))
}
function activities(local,time) {
  backdrop(time,true)
  heading(local,'多维度测评','让练习走进真实任务',true)
  disclosure('题型示意',true)
  const focus=fade(local,3.18,1.96)
  const labels=['选择','判断','操作','打字']
  for(let index=0;index<4;index++) {
    const left=352+406*index
    const born=fade(local,.22+index*.25,.83)
    const selected=fade(local,1.52+index*.58,.54)*(index===2?1:1-focus*.68)
    const lift=index===2?focus:0
    layer(.12+.88*born,()=>{
      pen.translate(left-(index-1.5)*14*focus,541+80*(1-born)-27*lift)
      pen.scale(.91+.09*born+.14*lift,.91+.09*born+.14*lift)
      const color=selected>.51?'#8ce6d7':'#dae8de'
      circle(0,0,118,'#ecfff80a')
      pen.beginPath();pen.arc(0,0,119,-Math.PI/2,-Math.PI/2+Math.PI*2*born);pen.strokeStyle='#d1f4ed88';pen.lineWidth=2;pen.stroke()
      pen.beginPath();pen.arc(0,0,119,-Math.PI/2,-Math.PI/2+Math.PI*2*selected);pen.strokeStyle='#efc68c';pen.lineWidth=4;pen.stroke()
      if(index===0){
        for(let item=0;item<3;item++) {
          const top=-41+item*41
          circle(-52,top,10,color);if(item!==1)circle(-52,top,7,'#10373c')
          line(-24,top,56,top,color,5)
        }
      }else if(index===1)path([[-53,-1],[-14,39],[56,-40]],color,9)
      else if(index===2) {
        path([[-38,-61],[-29,38],[-4,14],[25,60],[44,48],[15,3],[52,-6],[-38,-61]],color,6)
        for(let mark=0;mark<3;mark++) {
          const angle=3.3+.68*mark
          line(-38+21*Math.cos(angle),-61+21*Math.sin(angle),-38+(21+20*lift)*Math.cos(angle),-61+(21+20*lift)*Math.sin(angle),color,4)
        }
      }else {
        for(let slot=0;slot<15;slot++)fill(color,-63+slot%5*27,-43+Math.floor(slot/5)*25,18,14,3)
        fill(color,-49,34,98,12,3)
      }
      text(labels[index],0,224,53,cream,'Film',7,'center')
    })
  }
  if(local>6.34){
    const grow=fade(local,6.34,.76)
    circle(1148,516,1530*grow,'#102733')
  }
}
function python(local,time) {
  fill(wash(['#102733','#102c38','#0b202a']))
  glints(time,.18)
  heading(local,'Python 编程实践','在尝试中学习',true)
  disclosure('代码演示  ·  本机运行结果',true)
  const position=fade(local,.06,3.95)*program.code.length
  const done=fade(local,4.31,.55)
  const lines=program.code.slice(0,Math.ceil(position)).split('\n')
  const scale=1+.034*local/7
  pen.save();pen.translate(138,366);pen.scale(scale,scale)
  line(3,0,1560,0,'#e8ecde50')
  lines.forEach((sentence,index)=>{
    const baseline=114+index*110
    text('0'+(index+1),0,baseline,32,'#88a4a3','Arial')
    let left=101
    for(const token of sentence.split(/(\d+|print|sum|f'|课堂|分钟|合计|\[|\]|\(|\)|\{|\}|')/)) {
      const color=/^\d|[\[\](){}]/.test(token)?'#fac783':/sum|print/.test(token)?'#82e0d0':index===2?'#c7ddb5':'#fff9ec'
      text(token,left,baseline,56,color,'Consolas, Body')
      left+=pen.measureText(token).width
    }
    if(index===lines.length-1 && done<1)fill('#e1bc79',left+4,baseline-51,4,61)
  })
  line(3,404,1560,404,'#e8ecde50')
  layer(done,()=>{
    path([[10,454],[10,490],[38,472]],'#91ebc9',2,true)
    text('运行结果',99,487,35,'#a3c7cc')
    text(program.output,397,492+18*(1-done),55,'#8fefd8','Body',3)
  })
  pen.restore()
}
function flow(local,time) {
  backdrop(time)
  heading(local,'流程图实践','让思考，有迹可循')
  disclosure('流程示意')
  const names=['开始','输入三段时间','计算总和','输出总时间','结束']
  const centers=[239,596,968,1341,1698]
  const spans=[189,309,259,294,169]
  for(let index=0;index<5;index++) {
    const progress=fade(local,.08+index*.78,.68)
    const left=centers[index]-spans[index]/2
    const span=spans[index]
    if(index>0) {
      const begin=centers[index-1]+spans[index-1]/2+9
      const end=begin+(left-begin-14)*fade(local,(index-1)*.78+.43,.53)
      if(end>begin){line(begin,541,end,541,jade,4);path([[end-11,531],[end+2,541],[end-11,551]],jade,4)}
    }
    layer(.12+.88*progress,()=>{
      pen.translate(0,30*(1-progress))
      const color=index===2?'#046e68':'#fffefa'
      pen.shadowBlur=width*.019;pen.shadowColor='#16434928';pen.shadowOffsetY=width*.007
      if(index===1||index===3)path([[left+29,471],[left+span+12,471],[left+span-29,611],[left-12,611]],color,2,true)
      else fill(color,left,471,span,140,index===2?6:75)
      pen.shadowColor='transparent'
      text(names[index],centers[index],554,36,index===2?cream:ink,'Body',1,'center')
    })
  }
  layer(fade(local,3.5,.89),()=>{
    text('12    +    18    +    24    =    54  分钟',960,802,55,jade,'Air',3,'center')
  })
}
function typing(local,time) {
  if(local<1.67){studio('keys',.93-local*.42);return}
  backdrop(time)
  heading(local-1.67,'打字练习与历史记录','记录今天的自己')
  disclosure('演示数据  ·  动态示意')
  const phrase='每一次专注，都值得被看见。'
  const entered=Math.floor(clamp((local-1.66)/2.22)*phrase.length)
  for(let index=0;index<phrase.length;index++) {
    const left=219+index*116
    text(phrase[index],left,485,74,index<entered?ink:'#9aafa9','Film',0,'center')
    if(index===entered)fill(jade,left-45,411,4,86)
    line(left-47,530,left+47,530,index<entered?jade:'#98c1b6',3)
  }
  const reveal=fade(local,3.85,.84)
  layer(reveal,()=>{
    pen.translate(0,(1-reveal)*30)
    for(const [left,label,num] of [[197,'历史最高','32'],[795,'本次','38'],[1350,'更快','+6']]) {
      text(label,left,676,33,ink,'Body',4)
      text(num,left,822,126,jade,'Arial')
      text('字/分',left+184,811,37,ink)
    }
    for(const left of [638,1201])line(left,637,left,817,'#28635a55')
  })
}
function feedback(local,time) {
  if(local<2.3){studio('feedback',local/2.3);return}
  backdrop(time,true)
  heading(local-2.3,'作品预览与教师批改','每一份作品，认真回应',true)
  disclosure('演示作品  ·  评分示意',true)
  const entry=fade(local,2.32,1.1)
  paper(146,349+48*(1-entry),892,509,()=>{
    const scale=1.04+.06*entry
    pen.translate(446,254);pen.scale(scale,scale)
    fill(wash(['#82bab9','#f6dfad','#fffded'],[-380,-250,-25,170]),-470,-272,940,556)
    circle(110,-49,116,'#fff2c8')
    path([[-460,55],[-290,-18],[-149,31],[41,-13],[257,35],[460,-32],[460,172],[-460,172]],'#5b938e',3,true)
    fill('#1e7479',-460,71,920,200)
    for(let edge=0;edge<7;edge++) {
      const top=83+edge*26
      const drift=Math.sin(edge*7.3)*43
      line(82+drift,top,183+drift,top,'#ffecac88',6)
    }
    path([[-184,58],[78,58],[20,117],[-142,117]],'#11364e',2,true)
    path([[-61,42],[-61,-156],[46,42]],'#fff5df',2,true)
    path([[-74,42],[-74,-109],[-171,42]],'#e3a44f',2,true)
    text('风 起 时',-366,-132,41,ink,'Film',7)
  },11)
  text('操作题作品',1170,421,39,'#a4d2cf','Air',5)
  text('《风起时》',1147,553,71,cream,'Film',5)
  line(1170,624,1738,624,'#c5d8d799')
  const done=fade(local,5.46,.53)
  text('教师评分',1170,713,36,'#cce0db')
  for(let star=0;star<3;star++) {
    const points=Array.from({length:10},(_,point)=>{
      const angle=point*Math.PI/5-Math.PI/2
      const radius=point%2?18:41
      return [1220+star*137+Math.cos(angle)*radius,807+Math.sin(angle)*radius]
    })
    path(points,'#537579',2,true)
    layer(fade(local,4.12+star*.56,.44),()=>path(points,'#ffda92',2,true))
  }
  layer(done,()=>path([[1634,807],[1648,821],[1681,783]],'#a6f2ce',7))
}
function insights(local,time) {
  backdrop(time)
  heading(local,'学情分析','教学的下一步')
  disclosure('演示数据  ·  动态示意')
  const ratio=fade(local,.5,2.55)
  const count=Math.round(24*ratio)
  const details=fade(local,2.65,1.13)
  for(let row=0;row<5;row++)for(let col=0;col<6;col++) {
    const index=row*6+col
    const left=202+col*105,top=403+row*103
    const arrival=fade(local,.055*index,.67)
    circle(left,top,28*arrival,index<count?'#00796f':'#cda568')
    if(index<count)path([[left-11,top],[left-3,top+8],[left+13,top-8]],'#edf8ec',4)
  }
  text('第 1 题     /     正确率',994,407,41,ink,'Body',4)
  text(Math.round(100*count/30)+'%',980,641,215,jade,'Arial',-6)
  layer(details,()=>{
    text('30 份作答',993,746,44,ink)
    circle(1008,825,11,jade);text('答对 24 份',1040,836,37,ink)
    circle(1375,825,11,'#ae7b39');text('答错 6 份',1407,836,37,ink)
  })
}
function research(local,time) {
  if(local>=3.64){
    studio('return',(local-3.64)/2.36,'research')
    layer(fade(local,5.34,.68),()=>backdrop(0))
    return
  }
  backdrop(time)
  heading(local,'教研与资源共享','经验，共同生长')
  const settle=fade(local,0,1.04)
  paper(141,377+52*(1-settle),1638,416,()=>{
    const magnification=1.47+.1*local
    pen.drawImage(images.research,0,0,1060/magnification,191,65,45,1516,273)
    line(98,347,98+196*fade(local,1.16,.54),347,jade,4)
  },17)
}
function story(shot,local,progress,time) {
  if(shot.id==='01') {
    if(local<3.84)studio('keys',local/3.84)
    else studio('paper',(local-3.84)/2.16)
    fill(wash(['#031c26a1','#041e263a','#112c3000'],[0,0,0,662]))
    glints(time)
    const appear=fade(local,.38,1.01)
    layer(appear*fade(5.7-local,0,.75),()=>{
      pen.shadowColor='#042330b0';pen.shadowBlur=width/185
      text('每一次专注，都值得被看见。',960,242-14*appear,61,cream,'Film',7,'center')
    })
    layer(.8*(1-fade(local,0,.8)),()=>fill('#04141c'))
  }else if(shot.id==='02') {
    studio('whole',progress,local<4.1?'brand':'books')
    layer(.12*clamp(1-Math.abs(local-4.1)/.34),()=>fill(cream))
    glints(time,.24)
  }else if(shot.id==='03')reader(local,progress,time)
  else if(shot.id==='04')activities(local,time)
  else if(shot.id==='05')python(local,time)
  else if(shot.id==='06')flow(local,time)
  else if(shot.id==='07')typing(local,time)
  else if(shot.id==='08')feedback(local,time)
  else if(shot.id==='09')insights(local,time)
  else if(shot.id==='10')research(local,time)
  else if(shot.id==='11')endcard(local)
  else throw Error('尚未编排的镜头 '+shot.id)
}

window.frame=time=>{
  const shot=timeline.shots.find(item=>time>=item.start&&time<item.end)
  const local=time-shot.start
  pen.save()
  pen.scale(width/1920,width/1920)
  story(shot,local,local/(shot.end-shot.start),time)
  subtitles(time)
  pen.restore()
}
