import * as THREE from 'three'

const vertexShader=`
attribute vec4 slot;
attribute vec4 tunnel;
attribute vec4 seat;
attribute vec4 tileData;
attribute vec2 destination;
attribute vec2 anchor;
uniform float seconds;
varying vec2 photoUV,atlasUV,markUV;
varying float mainImage,fogLevel,assembly,shine,wall;
mat2 spin(float angle){return mat2(cos(angle),sin(angle),-sin(angle),cos(angle));}
void main(){
  float time=seconds;
  float seed=slot.w;
  mainImage=slot.z;
  vec2 cell=(tileData.xy+uv)/vec2(8.,5.);
  photoUV=cell;
  atlasUV=(slot.xy+vec2(.006)+cell*.988)/vec2(8.,7.);
  bool hero=mainImage>-.5;
  float flight=smoothstep(.06+seed*2.6,2.4+seed*3.1,time);
  float exitCue=9.05+mainImage*3.86;
  float peel=hero && mainImage<1.5?smoothstep(exitCue-.36,exitCue+1.24,time):0.;
  wall=smoothstep(16.37+seed*.98,20.12+seed*.82,time);
  float fold=smoothstep(23.34-abs(seat.x)*.035+seed*.37,26.53+seed*.22,time);
  float weave=smoothstep(.56,.977,fold);
  assembly=weave;
  float bend=sin(fold*3.14159265);
  vec3 center=tunnel.xyz;
  float twist=(seed-.5)*2.1*(1.-flight);
  float drift=time*.35+seed*18.;
  float azimuth=tunnel.w;
  if(!hero){
    center.xy=spin(twist+.083*sin(drift))*center.xy;
    center.xy*=1.+(1.-flight)*(1.5+seed);
    center.z+=(1.-flight)*(seed-.5)*36.+1.24*sin(drift);
    center.y+=.45*cos(drift);
  }else{
    center.x+=peel*(mainImage<.5?-8.:8.);
    center.y+=peel*1.35+.085*sin(drift);
    center.z-=peel*2.;
  }
  vec3 wallCenter=seat.xyz;
  float front=(1.-wall);
  vec3 origin=center;
  center=mix(center,wallCenter,wall);
  float clearing=smoothstep(15.7,17.09,time)*(1.-smoothstep(19.2,21.32,time));
  if(!hero || mainImage<1.5){
    vec3 view=(modelViewMatrix*vec4(center,1.)).xyz;
    vec2 lane=normalize(origin.xy+vec2(.04));
    float margin=1.-smoothstep(6.,23.,-view.z);
    center.xy=mix(center.xy,lane*(8.1+seed*1.9),clearing*margin);
  }
  center.y+=sin(wall*3.14159)*(seed-.5)*4.;
  float wide=mix(hero?5.65:3.14+seed*1.55,4.12,wall);
  vec2 dims=vec2(wide,wide/1.63);
  vec2 local=(cell-.5)*dims;
  float yaw=mix(azimuth+twist+.09*sin(drift)+peel*.85,seat.w,wall);
  float bank=front*(hero?.025*sin(drift):.19*sin(drift+1.2)+twist*.67);
  float tilt=front*(hero?.032*cos(drift):.25*sin(drift*.9)+twist*.53);
  vec3 corner=vec3(spin(bank)*local,-.084*wall*pow(abs(cell.x-.5)*2.,2.));
  corner.yz=spin(tilt)*corner.yz;
  corner.xz=spin(yaw)*corner.xz;
  markUV=destination+(uv-.5)/vec2(92.,92.);
  vec3 goal=vec3((markUV-.5)*23.8,-8.);
  vec3 hub=vec3((anchor-.5)*23.8,-8.);
  vec3 here=mix(center,hub,fold)+corner*(1.-.45*fold);
  here.xy=spin(.22*bend)*here.xy;
  here.z+=bend*(3.5+seed*3.8+.46*sin(seed*4.+time));
  here=mix(here,goal,weave);
  vec4 eye=modelViewMatrix*vec4(here,1.);
  fogLevel=mix(smoothstep(11.,48.,-eye.z)*.78,0.,max(wall,fold));
  shine=.15+.83*pow(max(0.,cos(yaw+time*.75+seed*2.)),18.);
  gl_Position=projectionMatrix*eye;
}`

const fragmentShader=`
uniform sampler2D atlas,front,story,back,emblem;
uniform float seconds,resolveOpacity;
varying vec2 photoUV,atlasUV,markUV;
varying float mainImage,fogLevel,assembly,shine,wall;
void main(){
  vec3 color;
  if(mainImage<-.5)color=texture2D(atlas,atlasUV).rgb;
  else if(mainImage<.5)color=texture2D(front,photoUV).rgb;
  else if(mainImage<1.5)color=texture2D(story,photoUV).rgb;
  else color=texture2D(back,photoUV).rgb;
  float luma=dot(color,vec3(.2126,.7152,.0722));
  color=mix(vec3(luma),color,.91)*vec3(1.05,1.01,.965);
  color+=vec3(.002,.011,.024)*(1.-luma);
  vec2 offset=abs(photoUV-.5)*vec2(1.63,1.);
  float inset=min(.815-offset.x,.5-offset.y);
  float edge=1.-smoothstep(.002,.0048,inset);
  color*=1.-.10*dot(offset,offset);
  color+=vec3(.045,.075,.10)*shine*pow(photoUV.y,4.);
  color=mix(color,vec3(.5,.74,.87)+vec3(.51,.35,.2)*shine,edge*.88);
  color=mix(color,vec3(.015,.05,.083),fogLevel);
  color*=1.-wall*.06;
  vec4 logo=texture2D(emblem,markUV);
  float resolve=smoothstep(.41,1.,assembly);
  color=mix(color,vec3(.034,.36,.45)+.24*color,smoothstep(.14,.80,assembly)*.56);
  color=mix(color,logo.rgb,resolve*.92);
  gl_FragColor=vec4(color,resolveOpacity);
}`

function makeTexture(source){
  const texture=new THREE.Texture(source)
  texture.colorSpace=THREE.SRGBColorSpace
  texture.anisotropy=8
  texture.needsUpdate=true
  return texture
}

function coordinates(logo,count){
  const mask=document.createElement('canvas')
  mask.width=mask.height=92
  const brush=mask.getContext('2d')
  brush.drawImage(logo,0,0,92,92)
  const pixels=brush.getImageData(0,0,92,92).data
  const points=Array.from({length:92*92},(_,index)=>({index,alpha:pixels[index*4+3]}))
  const samples=points.sort((left,right)=>right.alpha-left.alpha).slice(0,count).map(({index})=>[(index%92+.5)/92,1-(Math.floor(index/92)+.5)/92])
  function cluster(items,axis){
    items.sort((left,right)=>left[axis]-right[axis])
    if(items.length===40){
      items.sort((left,right)=>left[1]-right[1])
      return Array.from({length:5},(_,row)=>items.slice(row*8,row*8+8).sort((left,right)=>left[0]-right[0])).flat()
    }
    const split=40*Math.floor(items.length/80)
    return [...cluster(items.slice(0,split),1-axis),...cluster(items.slice(split),1-axis)]
  }
  return cluster(samples,0)
}

function cameraPath(time){
  const keys=[
    [0,1.65,-1.75,31.3,-1.3,1.4,15,.19],
    [3.7,-1.36,1.23,21.4,-.36,.32,9,-.1],
    [5.6,-3.22,.25,15.63,-1.72,.31,8,-.043],
    [7.8,-1.73,.4,13.62,-1.93,.32,8,.013],
    [8.6,-1.16,.43,13.36,-1.83,.33,8,.027],
    [10.05,1.22,.30,7.2,1.43,-.24,0,.046],
    [11.57,2.32,-.32,5.19,1.64,-.35,0,.007],
    [12.53,2.83,-.27,4.86,1.72,-.3,0,-.012],
    [14.06,.58,-.56,-1.27,-.24,.23,-8,-.051],
    [16.07,-.42,.28,-2.69,-.31,.42,-8,-.009],
    [16.81,-.63,.39,-2.13,-.35,.40,-8,.013],
    [18.06,-1.18,.77,3.9,-.46,.33,-7.6,.031],
    [19.48,-2.28,1.51,18.47,-.58,.04,-7.4,.052],
    [21.49,-4.19,2.15,41.43,-.85,-.79,-7.93,.024],
    [23.46,1.82,1.21,43.81,.42,-.88,-8,-.009],
    [25.45,1.13,-.34,34.13,.04,-.17,-8,-.013],
    [26.81,0,0,32,0,0,-8,0],
    [34,0,0,32,0,0,-8,0]
  ]
  const index=Math.max(0,Math.min(keys.length-2,keys.findLastIndex(key=>key[0]<=time)))
  const before=keys[Math.max(0,index-1)],from=keys[index],to=keys[index+1],after=keys[Math.min(keys.length-1,index+2)]
  const duration=to[0]-from[0],amount=(time-from[0])/duration
  const result=from.map((value,axis)=>{
    const enter=from[0]>=26.81?0:(to[axis]-before[axis])/(to[0]-before[0])*duration*(from[0]>=16.81&&from[0]<21?.97:.76)
    const leave=to[0]>=26.81?0:(after[axis]-value)/(after[0]-from[0])*duration*(to[0]>=16.81&&to[0]<21?.97:.76)
    return value+(to[axis]-value)*amount**2*(3-2*amount)+amount*(1-amount)*((1-amount)*enter-amount*leave)
  })
  return [result.slice(1,4),result.slice(4,7),result[7]]
}

export async function photoMatrix(logo){
  const list=await fetch('assets/stills/manifest.json').then(response=>response.json())
  if(list.length!==51||new Set(list.map(item=>item.sha256)).size!==51)throw Error('纪实影像去重校验失败')
  const images=await Promise.all(list.map(async item=>{
    const photo=new Image();photo.src=`assets/stills/${item.src}`;await photo.decode();return photo
  }))
  const atlas=document.createElement('canvas');atlas.width=5120;atlas.height=2744
  const brush=atlas.getContext('2d')
  images.forEach((photo,index)=>brush.drawImage(photo,(index%8)*640,(6-Math.floor(index/8))*392,640,392))
  const uniforms={atlas:{value:makeTexture(atlas)},emblem:{value:makeTexture(logo)},seconds:{value:0},resolveOpacity:{value:1}}
  const heroes=[[-1.82,.32,8,.085],[1.74,-.4,0,-.072],[-.34,.32,-8,.05]]
  for(const [key,name] of ['front','story','back'].entries())uniforms[name]={value:makeTexture(images[list.findIndex(item=>item.hero===key)])}
  const positions=[]
  for(const [row,length] of [9,11,11,11,9].entries()){
    for(let col=0;col<length;col++){
      const angle=(col-(length-1)*.5)*.1797
      positions.push([24*Math.sin(angle),(2-row)*2.669,-8+24*(1-Math.cos(angle)),angle])
    }
  }
  let state=7149
  const random=()=>((state=Math.imul(state,1664525)+1013904223>>>0)/4294967296)
  const count=list.length*40,targets=coordinates(logo,count)
  const attributes={slot:[],tunnel:[],seat:[],tileData:[],destination:[],anchor:[]}
  const clusters=list.map((item,index)=>{
    const cells=targets.slice(index*40,index*40+40)
    const center=[0,1].map(axis=>cells.reduce((sum,point)=>sum+point[axis],0)/40)
    return {cells,center}
  })
  const available=new Set(clusters)
  const assigned=[]
  for(const position of positions){
    const distance=patch=>Math.hypot(position[0]/41+.5-patch.center[0],position[1]/16+.5-patch.center[1])
    const match=Array.from(available).sort((first,second)=>distance(first)-distance(second))[0]
    assigned.push(match)
    available.delete(match)
  }
  let serial=0
  list.forEach(({hero},index)=>{
    const seed=random(),angle=serial*2.39996+.35*random(),radius=5.37+random()*3.05
    const arch=hero>=0?heroes[hero]:[radius*Math.cos(angle),radius*.72*Math.sin(angle),23.3-serial*.865,.68*Math.cos(angle)]
    if(hero<0)serial++
    for(let tile=0;tile<40;tile++){
      attributes.slot.push(index%8,Math.floor(index/8),hero,seed)
      attributes.tunnel.push(...arch)
      attributes.seat.push(...positions[(index*13+19)%51])
      attributes.tileData.push(tile%8,Math.floor(tile/8),random(),random())
      const patch=assigned[(index*13+19)%51]
      attributes.destination.push(...patch.cells[tile])
      attributes.anchor.push(...patch.center)
    }
  })
  const geometry=new THREE.InstancedBufferGeometry()
  const plane=new THREE.PlaneGeometry(1,1)
  geometry.index=plane.index
  geometry.setAttribute('position',plane.attributes.position);geometry.setAttribute('uv',plane.attributes.uv)
  for(const [name,items] of Object.entries(attributes))geometry.setAttribute(name,new THREE.InstancedBufferAttribute(new Float32Array(items),items.length/count))
  geometry.instanceCount=count
  const object=new THREE.Mesh(geometry,new THREE.ShaderMaterial({uniforms,vertexShader,fragmentShader,side:THREE.DoubleSide,transparent:true}))
  const sail=new THREE.Mesh(new THREE.PlaneGeometry(23.8,23.8),new THREE.MeshBasicMaterial({map:uniforms.emblem.value,transparent:true,depthWrite:false,depthTest:false}))
  sail.position.z=-8;sail.renderOrder=3
  object.frustumCulled=false
  return (world,dolly)=>{
    world.add(object,sail)
    return time=>{
      const seconds=time-83
      uniforms.seconds.value=seconds
      const [from,to,roll]=cameraPath(seconds)
      dolly(from,to,seconds<4.9?.015:seconds<18?.009:.003,roll)
      const fade=THREE.MathUtils.smoothstep(seconds,25.78,26.62)
      object.visible=fade<1
      object.material.uniforms.resolveOpacity.value=1-fade
      sail.visible=fade>0&&seconds<28.2
      sail.material.opacity=fade
    }
  }
}
