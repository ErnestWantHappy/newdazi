import * as THREE from 'three'
import {optics} from './optics.js'
import {photoMatrix} from './matrix.js'

const width=Number(new URL(location.href).searchParams.get('width')),height=width*9/16
const output=document.querySelector('#output'),ctx=output.getContext('2d',{alpha:false})
output.width=width;output.height=height
const getJson=path=>fetch(path).then(response=>response.json())
const [timeline,facts,graphs,action,archive]=await Promise.all(['timeline','assets/facts','assets/flow','assets/action','assets/cases'].map(name=>getJson(`${name}.json`)))
await Promise.all(['Film','Air','Body'].map(name=>document.fonts.load(`36px ${name}`,'看见成长')))
const logo=new Image();logo.src='assets/brand/logo.png';await logo.decode()
const take=optics(width,height),pi=Math.PI,vector=(...args)=>new THREE.Vector3(...args)
const clamp=value=>Math.max(0,Math.min(1,value)),mix=(first,last,amount)=>first+(last-first)*amount
const ease=value=>clamp(value)**2*(3-2*clamp(value)),gate=(time,start,end)=>ease((time-start)/(end-start))
let state=91
const random=()=>((state=Math.imul(1664525,state)+1013904223>>>0)/4294967296)
const scene=new THREE.Scene(),camera=new THREE.PerspectiveCamera(36,16/9,.1,140)
const hemi=new THREE.HemisphereLight(0xfff8e7,0x5799b5,1.55)
const key=new THREE.DirectionalLight(0xffdb9e,2.35),rim=new THREE.DirectionalLight(0xa8efff,3.8)
key.position.set(-3,7,6);rim.position.set(4,2,-4);scene.add(hemi,key,rim)
const glow=new THREE.PointLight(0xffb34d,4,7,1.8);scene.add(glow)
const group=(parent=scene)=>{const result=new THREE.Group();parent.add(result);return result}
const physical=(color,metalness=0,roughness=.42)=>new THREE.MeshStandardMaterial({color,metalness,roughness,side:THREE.DoubleSide})
const flat=color=>new THREE.MeshBasicMaterial({color,side:THREE.DoubleSide})
const gold=physical(0xffbe65,.59,.23),brass=physical(0xaf6329,.44,.35),paper=physical(0xe8e2ce,.03,.78),teal=physical(0x23797a,.39,.27)
const ice=physical(0x77d6cb,.24,.23),bright=flat(0xffefb2),cyan=flat(0x9cf9eb),deep=physical(0x102d3a,.25,.48)
const mesh=(parent,geometry,material,position=[0,0,0])=>{const item=new THREE.Mesh(geometry,material);item.position.set(...position);parent.add(item);return item}
const cube=new THREE.BoxGeometry(),orb=new THREE.SphereGeometry(1,28,20)
function box(parent,dims,pos,material){const item=mesh(parent,cube,material,pos);item.scale.set(...dims);return item}
function ball(parent,radius,pos,material){const item=mesh(parent,orb,material,pos);item.scale.setScalar(radius);return item}
function tube(parent,points,size,material,segments=36){
  const curve=points.length===2?new THREE.LineCurve3(...points):new THREE.CatmullRomCurve3(points)
  const item=mesh(parent,new THREE.TubeGeometry(curve,segments,size,8,false),material)
  item.userData.curve=curve
  return item
}
const draw=(item,amount)=>item.geometry.setDrawRange(0,48*Math.floor(clamp(amount)*item.geometry.index.count/48))
function texture(horizontal,vertical,paint){
  const sheet=document.createElement('canvas');sheet.width=horizontal;sheet.height=vertical
  paint(sheet.getContext('2d'),horizontal,vertical)
  const map=new THREE.CanvasTexture(sheet);map.colorSpace=THREE.SRGBColorSpace;map.anisotropy=8;return map
}
function printed(parent,map,wide,tall,pos,lit=false){
  const material=lit?physical(0xffffff,0,.69):flat(0xffffff)
  material.map=map;material.transparent=!lit;material.depthWrite=lit;material.alphaTest=.01
  return mesh(parent,new THREE.PlaneGeometry(wide,tall),material,pos)
}
function type(parent,words,size,pos,color='#fff3cf',font='Body'){
  const horizontal=Math.ceil([...words].reduce((sum,letter)=>sum+(letter.charCodeAt(0)>255?1:.63),1.1)*120)
  return printed(parent,texture(horizontal,178,(brush,wide)=>{
    brush.fillStyle=color;brush.textAlign='center';brush.textBaseline='middle';brush.font=`112px ${font}`;brush.fillText(words,wide/2,92)
  }),horizontal*size/112,178*size/112,pos)
}
const dust=group(),particles=[]
for(let index=0;index<1300;index++)particles.push((random()-.5)*33,(random()-.5)*21,-13+random()*16)
const cloud=new THREE.BufferGeometry();cloud.setAttribute('position',new THREE.Float32BufferAttribute(particles,3))
const soft=texture(128,128,brush=>{const radial=brush.createRadialGradient(64,64,0,64,64,64);radial.addColorStop(0,'white');radial.addColorStop(.21,'#ffedba99');radial.addColorStop(1,'#efce7900');brush.fillStyle=radial;brush.fillRect(0,0,128,128)})
dust.add(new THREE.Points(cloud,new THREE.PointsMaterial({map:soft,color:0xffdda1,size:.075,transparent:true,opacity:.72,blending:THREE.AdditiveBlending,depthWrite:false})))
function star(parent,radius){
  const flare=new THREE.Sprite(new THREE.SpriteMaterial({map:soft,transparent:true,blending:THREE.AdditiveBlending,depthWrite:false}))
  parent.add(flare);flare.scale.set(radius,radius,1);return flare
}
const setups={},arrange=(id,setup)=>{const world=group();world.visible=false;setups[id]={world,shoot:setup(world)}}
let focus,iris,coast,dawn,flash
function dolly(from,to,aperture=.024,roll=0){
  camera.position.set(...from);camera.lookAt(...to);camera.rotateZ(roll)
  focus=camera.position.distanceTo(vector(...to));iris=aperture
}
function boat(parent){
  const sail=group(parent)
  const fold=(verts,material)=>{
    const geo=new THREE.BufferGeometry();geo.setAttribute('position',new THREE.Float32BufferAttribute(verts.flat(),3));geo.computeVertexNormals();mesh(sail,geo,material)
  }
  for(const side of [-1,1]){
    const bow=[side*1.6,.47,0],base=[side*.84,0,.24],middle=[0,.25,.46]
    fold([bow,base,middle],side===1?gold:paper);fold([[0,0,.3],base,middle],paper)
    fold([bow,[side*.84,0,-.24],middle],brass)
    fold([[0,1.48,0],middle,[side*.94,.15,.03]],side===1?paper:ice)
    fold([[0,1.48,0],[side*.94,.15,.03],[0,.25,-.31]],paper)
  }
  return sail
}
for(const id of ['tide','harbour'])arrange(id,world=>{
  const vessel=boat(world),wake=[]
  for(let index=0;index<34;index++){
    const sign=index%2?1:-1,spread=random()
    const line=tube(world,Array.from({length:12},(_,slot)=>vector(-slot*.069,.006*Math.sin(slot*.89+index),sign*(.08+.08*spread+.02*slot))),.006,flat(index%4?0x9cc8bb:0xffce94),12)
    line.material.transparent=true;wake.push({line,sign,spread})
  }
  return (progress,time)=>{
    coast=1;dawn=.82;const intro=id==='tide'
    const horizontal=intro?mix(-1.55,-.36,progress):mix(-1.95,-2.55,progress)
    const vertical=intro?-1.1:-1.42
    vessel.position.set(horizontal,vertical+.037*Math.sin(time*2.37),0)
    vessel.scale.setScalar(intro?.43+progress*.36:.59-.19*progress)
    vessel.rotation.set(.12,-.47+.22*progress,.045*Math.sin(time*1.84))
    wake.forEach(({line,sign,spread},index)=>{const age=(time*.29+spread)%1;line.position.set(horizontal-.25-age*1.45,vertical+.015*Math.sin(index+time),age*sign*.29);line.scale.x=.12+spread*.65;line.material.opacity=.69*Math.sin(pi*age)})
    dolly([0,1.5,intro?9-2*progress:8.5+progress],[0,0,0],.015)
  }
})
const path=[vector(0,0,0)]
for(let index=0;index<facts.art.count;index++){
  const angle=-index*facts.art.angle*pi/180
  path.push(path.at(-1).clone().add(vector(Math.cos(angle)*facts.art.length,Math.sin(angle)*facts.art.length,0)))
}
const bounds=new THREE.Box3().setFromPoints(path),origin=bounds.getCenter(vector())
path.forEach(point=>point.sub(origin).multiplyScalar(4.26/bounds.getSize(vector()).x))
function flower(parent){
  const center=group(parent),stroke=[]
  for(let index=0;index<path.length-1;index++){
    const begin=path[index].clone(),end=path[index+1].clone()
    begin.z=index*.003;end.z=(index+1)*.003
    stroke.push(tube(center,[begin,end],.014,index%9===0?bright:gold,22))
    ball(center,.02,begin.toArray(),bright)
  }
  const tip=star(center,.51);ball(tip,.034,[0,0,0],bright)
  return amount=>{
    const limit=clamp(amount)*stroke.length
    stroke.forEach((item,index)=>{item.visible=index<limit;center.children[index*2+1].visible=index<limit;if(item.visible)draw(item,limit-index)})
    tip.position.copy(stroke[Math.min(99,Math.floor(limit))].userData.curve.getPoint(limit%1));tip.visible=amount<1
    glow.position.copy(center.localToWorld(tip.position.clone())).add(vector(0,0,.4))
  }
}
arrange('ink',world=>{
  const print=group(world)
  facts.art.code.split('\n').forEach((line,index)=>{
    if(!line)return
    const map=texture(2048,160,brush=>{brush.font='100px Consolas,monospace';brush.fillStyle=index===2||index===3?'#ffce89':'#b1f6eb';brush.fillText(line,12,114)})
    printed(print,map,6.4,.5,[-.04,1.8-.47*index,.012])
  })
  for(let index=0;index<42;index++)box(print,[.18,.008,.015],[-3.58,2.15-.111*index,0],index%4?teal:gold)
  const trace=group(world);trace.position.set(3.15,-.32,-.7);trace.scale.setScalar(1.18);const animate=flower(trace)
  const cursor=box(print,[.032,.28,.03],[0,0,.05],bright)
  return progress=>{
    const move=ease(progress);cursor.position.set(-1.73,.86-gate(progress,.21,.52)*.47,.05);cursor.visible=progress<.75
    animate(.004+progress*.16);glow.intensity=1.9
    dolly([-3+4.3*move,1.73-2*move,3.7+4.55*move],[-1.98+2.23*move,.86-.98*move,0],.046,-.085+.122*move)
  }
})
arrange('rose',world=>{
  const bloom=group(world),animate=flower(bloom)
  const circles=[]
  for(let index=0;index<4;index++){
    const circle=mesh(world,new THREE.TorusGeometry(3.87+index*.39,.004,5,160),teal,[0,0,-1.55-.25*index]);circles.push(circle)
  }
  return progress=>{
    const turn=gate(progress,0,.66),rush=gate(progress,.916,1)
    bloom.rotation.set(-.21+.24*turn,.4-.44*turn,.25-.3*turn)
    animate(.164+.836*gate(progress,-.03,.72));glow.intensity=1.05
    circles.forEach((circle,index)=>{circle.rotation.x=.36*Math.sin(progress*2+index*.13);circle.rotation.y=.47*Math.cos(progress+index*.21)})
    dolly([3.4*(1-turn),-2.8*(1-turn),4.95+4.43*turn-6.8*rush],[.4*(1-turn),-.32,.1],.025,-.21*(1-turn)+rush*.26)
  }
})
const amber=physical(0xffbd72,.08,.83)
function diagram(parent,graph,labels){
  const positions=graph.nodes.map(node=>vector((node.x-812)/107,(352-node.y)/107,0))
  const centers=Object.fromEntries(graph.nodes.map((node,index)=>[node.id,positions[index]]))
  const links=[]
  graph.nodes.forEach((node,index)=>{
    const center=positions[index],diamond=node.type==='decision',wide=diamond?2.15:node.type==='terminal'?1.15:2.18
    const form=new THREE.Shape()
    if(diamond){form.moveTo(0,.53);form.lineTo(wide/2,0);form.lineTo(0,-.53);form.lineTo(-wide/2,0)}
    else {form.moveTo(-wide/2,-.235);form.lineTo(wide/2,-.235);form.lineTo(wide/2,.235);form.lineTo(-wide/2,.235)}
    form.closePath()
    const object=mesh(parent,new THREE.ExtrudeGeometry(form,{depth:.079,bevelThickness:.031,bevelSize:.035,bevelSegments:3}),diamond?amber:deep,center.toArray())
    const edges=new THREE.LineSegments(new THREE.EdgesGeometry(object.geometry,46),new THREE.LineBasicMaterial({color:diamond?0xffdd98:0x9beede}));object.add(edges)
    if(labels&&diamond){
      const middle=Math.ceil(node.text.length/2),size=Math.min(.175,1.05/middle)
      type(parent,node.text.slice(0,middle),size,[center.x,center.y+.105,.14],'#06162a')
      type(parent,node.text.slice(middle),size,[center.x,center.y-.105,.14],'#06162a')
    }else if(labels)type(parent,node.text,.184,[center.x,center.y,.13],'#ffffed')
  })
  graph.edges.forEach(edge=>{
    const from=centers[edge.sourceNodeId],to=centers[edge.targetNodeId]
    const mid=from.clone().lerp(to,.5);mid.z=-.06
    links.push(tube(parent,[from,mid,to],.022,edge.text?bright:ice,32))
    if(labels&&edge.text){const across=Math.abs(from.x-to.x)>Math.abs(from.y-to.y);type(parent,edge.text,.18,[mid.x+(across?0:.16),mid.y+(across?.18:-.12),.18])}
  })
  return links
}
arrange('turn',world=>{
  const links=diagram(world,graphs[0],true),tracer=star(world,.29)
  return progress=>{
    const move=ease(progress);const link=links[4]||links[0]
    tracer.position.copy(link.userData.curve.getPoint(.452+.105*move));tracer.position.z=.04
    tracer.material.opacity=Math.sin(pi*move);glow.intensity=.08
    dolly([-3.05+3.66*move,1.03-.85*move,2.7+5.4*move],[-2.43+2.39*move,-.23,0],.009,.033-.046*move)
  }
})
const loader=new THREE.TextureLoader()
const shots=await Promise.all([0,1,2].map(index=>loader.loadAsync(`assets/editor${index}.png`)))
shots.forEach(map=>{map.colorSpace=THREE.SRGBColorSpace;map.anisotropy=8})
arrange('glass',world=>{
  const plate=group(world);box(plate,[7.86,5.67,.09],[0,0,-.07],teal)
  const display=printed(plate,shots[0],7.8,5.616,[0,0,0]);display.material.transparent=false;display.material.depthWrite=true;display.material.color.setHex(0xc7e2ec)
  const cursor=mesh(plate,new THREE.TorusGeometry(.105,.018,8,40),flat(0xdc8534))
  return progress=>{
    const move=ease(progress);plate.rotation.y=.26-.38*move
    const step=Number(progress>.36&&progress<.64)
    display.material.map=shots[step];const point=action.positions[1]
    const button=mix(point[0],action.positions[0][0],gate(progress,.44,.619))
    cursor.position.set(mix(-1.35,7.8*(button/1100-.5),gate(progress,.05,.35)),mix(.6,5.616*(.5-point[1]/792),gate(progress,.05,.35)),.033)
    cursor.visible=progress<.715
    cursor.scale.setScalar(.84+.58*Math.exp(-(((progress-.36)*42)**2))+.58*Math.exp(-(((progress-.64)*42)**2)))
    const push=gate(progress,.38,.98)
    dolly([-1.38+1.69*move,1.13-1.64*move,10.35-2.24*push],[-.37+.47*push,-.09-.2*push,0],.003,-.028+.039*move)
  }
})
arrange('gallery',world=>{
  const layers=graphs.map((graph,index)=>{
    const frame=group(world);diagram(frame,graph,true)
    const edge=mesh(frame,new THREE.PlaneGeometry(8.05,6.08),physical(index%2?0x093548:0x184252,.19,.5),[0,0,-.31])
    edge.add(new THREE.LineSegments(new THREE.EdgesGeometry(edge.geometry),new THREE.LineBasicMaterial({color:0x60ada4})))
    return frame
  })
  return progress=>{
    const pull=gate(progress,.31,.858),slide=gate(progress,-.15,.69)
    layers.forEach((frame,index)=>{
      const angle=(index-2)*.24,close=index===1||index===2
      const offset=close?(index-1.5)*8.24+2.06:(index-2)*9
      frame.position.set(mix(offset,35.4*Math.sin(angle),pull),mix(.16,-.47*Math.abs(index-2),pull),mix(close?0:-5,35.4*(Math.cos(angle)-1),pull))
      frame.rotation.set(.04,mix(close?(1.5-index)*.23:0,angle,pull),-.026*Math.sin(angle))
    })
    glow.intensity=.3
    dolly([-.62+3.1*slide+1.45*progress,.58+1.16*pull,10.91+.78*slide+23.54*pull],[1.56+.84*slide-2.6*pull,-.31-.51*pull,0],.007,.018-.04*slide)
  }
})
arrange('again',world=>{
  const strands=[]
  const tries=Object.entries(facts.attempts).flatMap(([number,total])=>Array(total).fill(Number(number)))
  if(tries.length!==facts.retried)throw Error('重试分布人数与汇总不符')
  for(let index=0;index<facts.retried;index++){
    const angle=index/facts.retried*2*pi,points=[]
    for(let step=0;step<=64;step++){
      const ratio=step/64,spin=angle+ratio*5.5,radius=.39+1.28*Math.sin(pi*ratio)**2
      points.push(vector((ratio-.5)*10.2,Math.cos(spin)*radius+Math.sin(6*ratio)*.46,Math.sin(spin)*radius))
    }
    const cord=tube(world,points,.011,tries[index]===2?gold:ice,230)
    const head=ball(world,.035,[0,0,0],tries[index]===2?bright:cyan)
    star(head,3.6)
    strands.push([cord,head])
  }
  return progress=>{
    strands.forEach(([cord,head],index)=>{
      const amount=index===0?.27*gate(progress,-.09,.16)-.088*gate(progress,.174,.255)+.818*gate(progress,.275,.798):gate(progress,.217+index*.0033,.787+.023*(tries[index]-2)+.001*index)
      head.visible=amount>0;draw(cord,amount);head.position.copy(cord.userData.curve.getPointAt(amount))
    })
    const drift=gate(progress,.08,.94)
    glow.position.copy(strands[0][1].position).add(vector(0,.19,.35));glow.intensity=.74
    dolly([-6.1+6.67*drift,1.42*Math.cos(pi*progress),3.4+7.65*drift],[-3.5+3.55*drift,.58-.66*drift,0],.026,.16*Math.sin(pi*progress))
  }
})
function lined(title,number,topic){
  return texture(1024,1320,(brush,wide,high)=>{
    brush.fillStyle='#f4ebd5';brush.fillRect(0,0,wide,high)
    for(let index=0;index<34000;index++){brush.fillStyle=random()>.5?'#bca88219':'#ffffff66';brush.fillRect(random()*wide,random()*high,random()*5,1)}
    brush.fillStyle='#684625';brush.font='36px Body';brush.fillText(number,90,140)
    brush.fillStyle='#102c38';brush.font='86px Film';brush.fillText(title,85,333)
    brush.fillStyle='#cda965';brush.fillRect(90,400,825,5)
    if(typeof topic==='number'){
      brush.font='45px Body';brush.fillStyle='#154354';brush.fillText('分项批改记录',90,535)
      brush.textAlign='right';brush.fillText(`${facts.graded[topic]} 份`,907,535)
      for(let index=0;index<facts.graded[topic];index++){
        const left=121+index%9*94,top=655+Math.floor(index/9)*92
        brush.strokeStyle='#836339';brush.lineWidth=4;brush.beginPath();brush.arc(left,top,26,0,2*pi);brush.stroke()
        brush.fillStyle='#24544c';brush.fillRect(left-11,top-7,22,5);brush.fillRect(left-11,top+3,15,5)
      }
      brush.textAlign='left';brush.font='32px Body';brush.fillText('每个标记代表一条批改记录',90,1195)
    }else{
      brush.fillStyle='#0c615d';brush.font='39px Body';brush.fillText('课件摘词',90,536)
      Object.entries(archive.keywords[topic]).forEach(([page,terms],index)=>{
        const top=701+index*179
        brush.font='34px Body';brush.fillStyle='#86623a';brush.fillText(`第 ${page} 页`,90,top)
        brush.font='55px Body';brush.fillStyle='#203d43';brush.fillText(terms.join('   ·   '),321,top)
        brush.fillStyle='#90795666';brush.fillRect(90,top+65,820,2)
      })
    }
  })
}
arrange('mark',world=>{
  const leaves=[]
  for(let index=0;index<2;index++){
    const stack=group(world);leaves.push(stack)
    for(let layer=1;layer<15;layer++){const sheet=box(stack,[3.28,4.22,.015],[random()*.04,0,-layer*.025],layer%3?paper:brass);sheet.rotation.z=random()*.036}
    printed(stack,lined(facts.rubric[index],'2026 年 3 月     /     实践课',index),3.28,4.22,[0,0,0],true)
    stack.position.set((index-.5)*3.64,-.29,0);stack.rotation.z=index?-.09:.095
  }
  const nib=group(world)
  const tip=mesh(nib,new THREE.ConeGeometry(.112,.62,36),gold,[0,.31,0]);tip.rotation.x=pi
  mesh(nib,new THREE.CylinderGeometry(.114,.114,2.8,36),deep,[0,2.02,0])
  for(let index=0;index<5;index++)mesh(nib,new THREE.CylinderGeometry(.121,.121,.036,36),gold,[0,.65+index*.081,0])
  nib.rotation.set(.81,.25,-.83)
  const lines=leaves.map(leaf=>tube(leaf,[vector(-1.36,.91,.035),vector(-.73,.96,.035),vector(-.27,.98,.035)],.019,flat(0x9b4528)))
  return progress=>{
    const amount=gate(progress,.17,.78),first=gate(progress,.06,.37),second=gate(progress,.58,.89)
    draw(lines[0],first);draw(lines[1],second)
    const depart=leaves[0].localToWorld(lines[0].userData.curve.getPoint(first)),arrive=leaves[1].localToWorld(lines[1].userData.curve.getPoint(second))
    nib.position.copy(depart.lerp(arrive,gate(progress,.37,.58)));nib.position.z+=Math.sin(pi*gate(progress,.37,.58))*.62+gate(progress,.87,1)
    glow.position.copy(nib.position).add(vector(0,0,.38));glow.intensity=.21
    dolly([-2.95+4.6*amount,-2.11+1.32*amount,3.23+5.28*progress],[-2.49+2.82*amount,.99-1.45*progress,0],.024,.02-.09*progress)
  }
})
arrange('class',world=>{
  const beads=[]
  facts.bins.forEach((count,index)=>{
    const horizontal=(index-4)*.91
    mesh(world,new THREE.CylinderGeometry(.32,.36,.09,40),teal,[horizontal,-1.94,0])
    type(world,`${count} 份`,.21,[horizontal,-2.16,.22])
    type(world,`${index+1} 分`,.171,[horizontal,-2.47,.22],'#b1edeb')
    for(let slot=0;slot<count;slot++){
      const jewel=ball(world,.135,[horizontal,0,0],index===5||index===6?gold:ice)
      beads.push({jewel,horizontal,top:slot*.315-1.7,index,slot})
    }
  })
  return progress=>{
    beads.forEach(({jewel,horizontal,top,index,slot},order)=>{
      const amount=gate(progress,-.22+order*.014,.23+order*.014)
      jewel.position.set(horizontal+Math.cos(index+slot)*3*(1-amount),mix(4.3+slot*.31,top,amount),Math.sin(slot*2.3+index)*4*(1-amount))
    })
    const move=gate(progress,0,.74)
    dolly([-5.2+5.45*move,2.75-1.7*move,4.2+7.55*move],[-2.12+2.12*move,-.26-.33*move,0],.019,-.12+.12*move)
  }
})
arrange('sound',world=>{
  const bars=[]
  for(let index=0;index<210;index++){
    const bar=mesh(world,new THREE.CylinderGeometry(.019,.019,1,10),index%6===0?bright:index%3?gold:ice)
    bars.push(bar)
  }
  const turning=group(world)
  printed(turning,lined('语音合成','八年级下册    ·    第 2 课','2301'),3.7,4.77,[0,0,0],true)
  return progress=>{
    const move=ease(progress)
    turning.position.set(8.5-5.92*gate(progress,.2,.77),-.02,-.11)
    turning.rotation.set(.042,.12-.58*move,-.044)
    bars.forEach((bar,index)=>{
      const across=(index-105)*.074,offset=across*.7-progress*6.2
      const level=(.09+Math.abs(Math.sin(offset)*Math.cos(offset*1.57)*Math.sin(offset*.9)))*(1.1+.9*Math.sin(3*offset+.78*index))
      bar.scale.y=.074+level*1.23;bar.position.set(across-6.9*move,-.12+.3*Math.sin(offset),.84*Math.cos(offset))
    })
    dolly([-6.3+6.32*move,.37+.53*move,2+7.28*move],[-1.55+1.55*move,-.24,0],.019,-.17+.22*move)
  }
})
const panels=await Promise.all([0,1,2].map(index=>loader.loadAsync(`assets/panel${index}.png`)))
panels.forEach(map=>{map.colorSpace=THREE.SRGBColorSpace;map.anisotropy=8})
arrange('cases',world=>{
  const leaf=group(world),face=printed(leaf,panels[0],3.68,6.02,[0,0,0])
  face.material.color.setHex(0xe1ece9);face.material.transparent=false;face.material.depthWrite=true
  const dissolve=printed(leaf,panels[1],3.68,6.02,[0,0,.002])
  dissolve.material.color.copy(face.material.color)
  box(leaf,[3.74,6.1,.059],[0,0,-.04],gold)
  const selector=mesh(leaf,new THREE.TorusGeometry(.072,.009,8,40),flat(0xa86227))
  const reel=group(world)
  for(let idx=0;idx<55;idx++){
    const arc=idx*.116
    const line=box(reel,[.004,3.44,.07],[Math.cos(arc)*2.87,.25,Math.sin(arc)*2.87],idx%6?teal:gold)
    line.rotation.y=-arc
  }
  reel.position.set(.3,1,-3.35)
  return progress=>{
    const swing=gate(progress,.41,.52),pan=gate(progress,.47,.91)
    const choice=progress<.5?0:progress<.765?1:2
    face.material.map=panels[choice]
    dissolve.material.map=panels[Math.min(2,choice+1)]
    dissolve.material.opacity=choice===0?gate(progress,.433,.5):gate(progress,.724,.765)
    dissolve.visible=choice<2&&dissolve.material.opacity>0
    reel.rotation.y=progress*1.8
    leaf.rotation.y=.21-.31*progress+.045*Math.sin(pi*swing)
    leaf.position.x=.18*Math.sin(2*pi*swing)
    selector.visible=progress>.54&&progress<.81
    selector.position.set(mix(.7,1.603,gate(progress,.53,.725)),mix(2.23,.16,gate(progress,.56,.74)),.026)
    selector.scale.setScalar(1+.63*Math.exp(-(((progress-.739)*66)**2)))
    dolly([-.56+1.14*progress,1.51+.42*progress,4.08+.46*Math.sin(pi*progress)-.32*pan],[-.38+.44*progress,2.02-.8*pan,0],.003,-.024+.04*progress)
  }
})
const negatives=await Promise.all([18,24,1,22,47,44].map(async index=>{
  const photo=new Image();photo.src=`assets/stills/p${String(index).padStart(2,'0')}.jpg`;await photo.decode();return photo
}))
arrange('book',world=>{
  const strip=group(world),length=5.56
  const phrases=['2310','2313'].flatMap(key=>Object.entries(archive.keywords[key]))
  const celluloid=texture(7680,820,(brush,wide,high)=>{
    negatives.forEach((image,index)=>{
      const left=index*1280,[page,terms]=phrases[index]
      brush.save();brush.translate(left,0)
      brush.fillStyle='#0d181b';brush.fillRect(0,0,1280,high)
      brush.filter='saturate(.91)';brush.drawImage(image,13,25,1254,770);brush.filter='none'
      const dark=brush.createLinearGradient(0,387,0,795)
      dark.addColorStop(0,'#00141e00');dark.addColorStop(.74,'#031420bd');dark.addColorStop(1,'#02101bf2')
      brush.fillStyle=dark;brush.fillRect(13,387,1254,408)
      brush.fillStyle='#fff6e6';brush.font='59px Film';brush.fillText(terms.join('   ·   '),80,665)
      brush.fillStyle='#ffcf92';brush.font='29px Body';brush.fillText(`课件${index<3?'一':'二'}    第 ${page} 页`,82,722)
      brush.restore()
    })
  })
  celluloid.wrapS=THREE.RepeatWrapping
  const ribbon=mesh(strip,new THREE.PlaneGeometry(length*6,3.56,270,1),flat(0xffffff))
  ribbon.material.map=celluloid;ribbon.material.alphaTest=.45
  const pos=ribbon.geometry.attributes.position
  for(let slot=0;slot<pos.count;slot++){
    const across=pos.getX(slot)
    pos.setZ(slot,-.052*across*across+.09*Math.sin(across))
  }
  const projection=star(world,7);projection.position.set(1.6,1.97,-1.2)
  return progress=>{
    const advance=.15*progress+gate(progress,.045,.16)+gate(progress,.25,.369)+gate(progress,.446,.57)+gate(progress,.599,.71)+gate(progress,.851,.985)
    celluloid.offset.x=(advance-2.575)/6
    strip.rotation.z=.052-.116*progress
    const move=gate(progress,.02,.87),out=gate(progress,.84,1)
    dolly([-1.52+2.93*move,.92-.94*move+out*1.6,5.74+.44*Math.sin(pi*move)+3.9*out],[-.36+.65*move,-.28,0],.007,.023-.047*move)
    glow.position.set(-4.8+8.9*progress,1.87,1.22);glow.intensity=6
    projection.material.opacity=.5+.49*Math.sin(7.4*progress)**2
  }
})
arrange('flight',world=>{
  const pages=[]
  const catalog=archive.lessons.flatMap(lesson=>lesson.resources)
  if(catalog.length!==facts.resources)throw Error('资源数量不符')
  const kinds={DESIGN:'教学设计',SLIDES:'课件',MATERIAL:'配套素材',ARCHIVE:'材料包'}
  for(const resource of catalog){
    const stock=physical(0xffffff,.09,.61)
    stock.map=texture(512,690,(brush,wide,high)=>{
      brush.fillStyle='#ffedc6';brush.fillRect(0,0,wide,high)
      brush.fillStyle='#246064';brush.fillRect(0,0,wide,228)
      brush.fillStyle='#fffbea';brush.font='51px Film';brush.fillText(resource.title,33,135)
      brush.fillStyle='#714527';brush.font='32px Body';brush.fillText(kinds[resource.category],38,313)
      brush.font='88px Air';brush.fillText(resource.filename.split('.')[1].toUpperCase(),36,491)
      brush.font='25px Body';brush.fillText(`${(resource.bytes/1024).toFixed(1)} KiB`,41,621)
    })
    const leaf=mesh(world,new THREE.PlaneGeometry(1.3,1.75,15,12),stock)
    const pos=leaf.geometry.attributes.position
    for(let slot=0;slot<pos.count;slot++)pos.setZ(slot,.25*Math.cos(pos.getX(slot)*3.15)+.09*Math.sin(pos.getY(slot)*3.1))
    leaf.geometry.computeVertexNormals();pages.push(leaf)
  }
  const vessel=boat(world)
  return (progress,time)=>{
    const move=ease(progress)
    pages.forEach((leaf,index)=>{
      const angle=index*.65-3.9*move,span=2.48+1.9*progress
      leaf.position.set(span*Math.cos(angle),span*.72*Math.sin(angle),-index*1.15)
      leaf.rotation.set(.45*Math.sin(time+index),.48*Math.cos(angle),.43*Math.sin(angle)+move*.6)
    })
    vessel.position.set(0,-1,-20);vessel.rotation.y=.88-.94*progress;vessel.scale.setScalar(.88-.4*move)
    dolly([.43*Math.sin(7*progress),.95-1.7*progress,5.3-19*move],[0,-.34,-19],.012,.22*Math.sin(progress*6.28))
    focus=6+1.34*progress
  }
})
const createMatrix=await photoMatrix(logo)
const resourceRows=archive.lessons.map(({title,resources},index)=>{
  const categories={DESIGN:'教学设计',SLIDES:'课件',MATERIAL:'素材',ARCHIVE:'材料包'}
  const totals=Object.entries(categories).map(([kind,label])=>{
    const count=resources.filter(resource=>resource.category===kind).length
    return count?`${label} ${count}`:''
  }).filter(Boolean)
  return [title+(index>0?` · 课例${index===1?'一':'二'}`:''),totals.join('    ')]
})
function catalogue(time){
  const opacity=gate(time,83.18,83.92)*(1-gate(time,87.65,88.61))
  ctx.save();ctx.globalAlpha=opacity
  const shade=ctx.createLinearGradient(0,0,1090,0)
  shade.addColorStop(0,'#03121ef7');shade.addColorStop(.46,'#051828cd');shade.addColorStop(1,'#04132100')
  ctx.fillStyle=shade;ctx.fillRect(0,0,1090,1080)
  resourceRows.forEach(([title,detail],index)=>{
    const reveal=gate(time,83.22+index*.34,84.01+index*.34)
    ctx.globalAlpha=opacity*reveal
    const top=389+index*158+(1-reveal)*24-6*(time-83)
    ctx.fillStyle='#fff7ed';ctx.font='47px Film';ctx.fillText(title,100,top)
    ctx.fillStyle='#ffda9e';ctx.font='29px Body';ctx.fillText(detail,102,top+51)
  })
  ctx.restore()
}
arrange('matrix',world=>{
  const animate=createMatrix(world,dolly)
  return (progress,time)=>{coast=-1;dawn=.5;animate(time)}
})
function caption(time){
  const source=timeline.sources.find(([start,end])=>time>=start&&time<end)
  if(source){
    ctx.save();ctx.globalAlpha=gate(time,source[0],source[0]+.31)*(1-gate(time,source[1]-.26,source[1]))
    const long=source[2].length>34
    const shade=ctx.createRadialGradient(205,0,22,205,0,long?920:630)
    shade.addColorStop(0,'#021424be');shade.addColorStop(1,'#02142400');ctx.fillStyle=shade;ctx.fillRect(0,0,long?1140:890,long?940:615)
    ctx.fillStyle='#ffc686';ctx.fillRect(91,81,36,3)
    ctx.shadowColor='#001018';ctx.shadowBlur=4*width/1920;ctx.font='25px Body';ctx.fillStyle='#fffffa'
    ctx.fillText(source[2],145,92);ctx.restore()
  }
  const cue=timeline.cues.find(([start,end])=>time>=start&&time<=end)
  if(!cue||time>=112)return
  ctx.save();ctx.globalAlpha=gate(time,cue[0],cue[0]+.18)*(1-gate(time,cue[1]-.14,cue[1]))
  const photos=time>75&&time<101
  const wash=ctx.createLinearGradient(0,772,0,1080);wash.addColorStop(0,'#04121c00');wash.addColorStop(.62,photos?'#03121ddb':'#04121c9e');wash.addColorStop(1,'#021220eb')
  ctx.fillStyle=wash;ctx.fillRect(0,772,1920,308);ctx.font=photos?'49px Body':'46px Body';ctx.textAlign='center';ctx.fillStyle='#fffaf2';ctx.shadowColor='#02111d';ctx.shadowBlur=8*width/1920
  const text=cue[2].replace('{retry}',facts.retried)
  ctx.strokeStyle=photos?'#02111dce':'#02111d80';ctx.lineWidth=photos?5:3.5;ctx.lineJoin='round';ctx.strokeText(text,960,989)
  ctx.fillText(text,960,989);ctx.restore()
}
function finish(time){
  const reveal=gate(time,109.81,111.19),settle=gate(time,111.19,113.48)
  ctx.save();ctx.globalAlpha=reveal
  const paper=ctx.createRadialGradient(1050,412,20,900,495,1320)
  paper.addColorStop(0,'#fffef6');paper.addColorStop(.68,'#dee9ea');paper.addColorStop(1,'#a9c7d1')
  ctx.fillStyle=paper;ctx.fillRect(0,0,1920,1080)
  const size=mix(989,318,settle)
  ctx.drawImage(logo,960-size/2,540-210*settle-size/2,size,size)
  ctx.textAlign='center';ctx.globalAlpha=gate(time,113.12,113.91);ctx.fillStyle='#122f40';ctx.font='108px Film';ctx.fillText('看 见 成 长',960,648+(1-settle)*27)
  ctx.globalAlpha=gate(time,113.04,114.05);ctx.font='42px Body';ctx.fillStyle='#214f60';ctx.fillText('信息科技学业测评平台',960,766);ctx.restore()
}
window.frame=time=>{
  const shot=timeline.shots.find(shot=>time>=shot.start&&time<shot.end)||timeline.shots.at(-1)
  const progress=clamp((time-shot.start)/(shot.end-shot.start))
  for(const [id,setup] of Object.entries(setups))setup.world.visible=id===shot.id
  coast=0;dawn=.86;glow.position.set(-1,2,3);glow.intensity=2.6
  flash=[5,20,45,83].reduce((sum,cut)=>sum+.32*Math.exp(-(((time-cut)*5.6)**2)),0)
  dust.rotation.set(0,time*.012,time*.026);key.position.x=-3+2.8*Math.sin(time*.71)
  setups[shot.id].shoot(progress,time);dust.visible=!coast
  ctx.setTransform(width/1920,0,0,width/1920,0,0)
  const fast=[[83.02,87.6],[91.4,93.45],[95.43,97.68],[100.4,104.4],[105.58,110.9]].some(([start,end])=>time>=start&&time<=end)
  const samples=fast?5:1
  for(let index=0;index<samples;index++){
    if(fast)setups.matrix.shoot(progress,time+(index-2)*.0026)
    ctx.globalAlpha=1/(index+1);ctx.drawImage(take(scene,camera,{clock:time,phase:progress,coast,dawn,focus,iris,flash}),0,0,1920,1080)
  }
  ctx.globalAlpha=1
  if(time>=83.18&&time<88.61)catalogue(time)
  if(time>=109.81)finish(time)
  caption(time)
}
