import * as THREE from 'three'
import { RoundedBoxGeometry } from 'three/addons/geometries/RoundedBoxGeometry.js'
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js'

const vec = (...values) => new THREE.Vector3(...values)
const blend = (from, to, amount) => vec(...from).lerp(vec(...to), amount)
const ease = value => value * value * (3 - 2 * value)

function painted(width, height, draw) {
  const canvas = document.createElement('canvas')
  canvas.width = width
  canvas.height = height
  draw(canvas.getContext('2d'))
  const texture = new THREE.CanvasTexture(canvas)
  texture.colorSpace = THREE.SRGBColorSpace
  texture.anisotropy = 8
  return texture
}

function grain() {
  return painted(2048, 1024, pen => {
    let state = 19219
    const random = () => ((state = Math.imul(state, 16807) >>> 0) / 4294967296)
    const pixels = pen.createImageData(2048, 1024)
    const fibers = Array.from({length: 2300}, () => random() * 18 - 9)
    for (let row = 0; row < 1024; row++) {
      let tone = 0
      for (let col = 0; col < 2048; col++) {
        const phase = row + 12 * Math.sin(col * .002 + row * .013) + 4 * Math.cos(.009 * col + row * .027) + 90
        const index = 4 * (row * 2048 + col)
        tone = .96 * tone + (random() - .5) * 2
        const band = 1.8 * Math.sin(phase * .18) + 4.6 * Math.sin(phase * .072) + 3.4 * Math.sin(phase * .025)
        const shade = tone + band + fibers[Math.floor(phase * 1.4)] + (random() - .5) * 10
        pixels.data.set([190 + shade, 140 + shade, 94 + shade, 255], index)
      }
    }
    pen.putImageData(pixels, 0, 0)
  })
}

function optics(renderer, width) {
  const target = new THREE.WebGLRenderTarget(width, width * 9 / 16, {samples: 4, type: THREE.HalfFloatType})
  target.depthTexture = new THREE.DepthTexture(target.width, target.height)
  const compositing = new THREE.Scene()
  const planeCamera = new THREE.OrthographicCamera(-1, 1, 1, -1, 0, 1)
  const uniforms = {image: {value: target.texture}, depths: {value: target.depthTexture}, focus: {value: 1}, aperture: {value: 1}}
  const lens = new THREE.ShaderMaterial({
    uniforms,
    vertexShader: `varying vec2 coord;
    void main(){ coord=uv; gl_Position=vec4(position.xy,0.,1.); }`,
    fragmentShader: `varying vec2 coord;
    uniform sampler2D image, depths;
    uniform float focus, aperture;
    float circle(vec2 point){
      float invZ = 1.0 - texture2D(depths,point).r * (1.0-1.0/800.0);
      return clamp((1.0 - focus * invZ) * aperture,-.026,.024);
    }
    void main(){
      float blur = circle(coord);
      vec3 light = texture2D(image,coord).rgb;
      float count=1.;
      if(abs(blur)>.00027){
        vec2 offset=vec2(0.,1.);
        mat2 turn=mat2(-.7373689,.6754903,-.6754903,-.7373689);
        for(int sampleId=1;sampleId<=42;sampleId++){
          offset = turn*offset;
          vec2 point=coord+offset*sqrt(float(sampleId)/42.)*abs(blur)*vec2(.5625,1.);
          float weight = blur<0.?1.:smoothstep(.05,.7,circle(point)/blur);
          vec3 tap=texture2D(image,point).rgb;
          weight *= 1.+min(2.,dot(tap,vec3(.15)));
          light+=tap*weight;
          count+=weight;
        }
      }
      light/=count;
      float edge = length(coord-vec2(.48,.51));
      light *= 1.07-1.11*edge*edge;
      light += vec3(.003,.009,.012)+vec3(.41,.174,.043)*pow(max(0.,1.-distance(coord,vec2(-.04,1.03))),3.);
      light=clamp((light*(2.51*light+.03))/(light*(2.43*light+.59)+.14),0.,1.);
      float noise=fract(52.982*fract(dot(gl_FragCoord.xy,vec2(.06711,.005837))))-.5;
      gl_FragColor=vec4(pow(light,vec3(.4545)) + noise*.012,1.);
    }`
  })
  compositing.add(new THREE.Mesh(new THREE.PlaneGeometry(2,2),lens))
  return (scene, camera, focus, aperture) => {
    uniforms.focus.value = focus
    uniforms.aperture.value = aperture
    renderer.setRenderTarget(target)
    renderer.render(scene,camera)
    renderer.setRenderTarget(null)
    renderer.render(compositing,planeCamera)
  }
}

export function createDesk(width, images) {
  const renderer = new THREE.WebGLRenderer({powerPreference: 'high-performance', preserveDrawingBuffer: true})
  renderer.setSize(width, width * 9 / 16, false)
  renderer.shadowMap.enabled = true
  renderer.shadowMap.type = THREE.PCFSoftShadowMap
  renderer.shadowMap.autoUpdate = false
  renderer.shadowMap.needsUpdate = true
  const scene = new THREE.Scene()
  scene.background = new THREE.Color('#9cb2b1')
  const generator = new THREE.PMREMGenerator(renderer)
  scene.environment = generator.fromScene(new RoomEnvironment(),.06).texture
  scene.environmentIntensity = .14
  generator.dispose()
  const camera = new THREE.PerspectiveCamera(32, 16/9, 1, 800)
  const capture = optics(renderer, width)
  const surface = (color, roughness=.68, metalness=0, map=null) => new THREE.MeshStandardMaterial({color,roughness,metalness,map})
  const solid = (geometry, material, position, parent=scene) => {
    const mesh = new THREE.Mesh(geometry, material)
    mesh.position.set(...position)
    mesh.castShadow = mesh.receiveShadow = true
    parent.add(mesh)
    return mesh
  }
  const box = (position, size, material, radius=0, parent) => solid(radius ? new RoundedBoxGeometry(...size,3,radius) : new THREE.BoxGeometry(...size),material,position,parent)
  const set = (position, angle=0) => {
    const group = new THREE.Group()
    scene.add(group)
    group.position.set(...position)
    group.rotation.y = angle
    return group
  }
  const contact = painted(512,512,pen=>{
    pen.filter='blur(21px)'
    pen.fillRect(51,51,410,410)
  })
  function shade(parent, centerX, centerZ, span, depth, opacity=.65, level=.018) {
    const patch = solid(new THREE.PlaneGeometry(span*1.24,depth*1.24),new THREE.MeshBasicMaterial({map:contact,opacity,transparent:true,depthWrite:false}),[centerX,level,centerZ],parent)
    patch.castShadow = false
    patch.rotation.x = -Math.PI/2
  }
  const sunlight = new THREE.DirectionalLight('#ffda9d',3.24)
  sunlight.position.set(-78,65,-43)
  sunlight.target.position.set(0,0,14)
  sunlight.castShadow = true
  Object.assign(sunlight.shadow.camera,{left:-69,right:69,top:65,bottom:-65,near:1,far:275})
  sunlight.shadow.mapSize.set(4096,4096)
  sunlight.shadow.bias = -.000075
  sunlight.shadow.normalBias = .025
  scene.add(sunlight,sunlight.target,new THREE.HemisphereLight('#c9e2ff','#d59c71',.32))
  const frost = new THREE.PointLight('#c8f4ff',85,65)
  frost.position.set(3,17,9)
  scene.add(frost)
  const wood = grain()
  const tabletop = solid(new THREE.PlaneGeometry(158,92),surface('#ffffff',.48,0,wood),[0,0,10])
  tabletop.rotation.x=-Math.PI/2
  const ivory = surface('#e6e5d9',.47)
  const aluminum = surface('#c5c8c9',.31,.75)
  const basalt = surface('#222b30',.32,.42)
  const teal = surface('#036366',.55)
  const window = new THREE.MeshBasicMaterial({color: new THREE.Color(2.8,2.55,1.96)})
  box([0,34,-122],[370,245,4],surface('#71968e'))
  box([46,48,-116],[134,79,4],surface('#164d4b'),1)
  box([44,8,-112],[135,1.4,5],ivory)
  for (const edge of [-145,-103,-61]) {
    box([edge,53,-115],[39,123,2],window).castShadow=false
    for(const height of [21,72]) box([edge,height,-112],[43,1.6,2],ivory)
  }
  for (const rail of [-44,-11,10,48]) {
    const shutter = box([-74,58,rail-45],[1,130,5.5],ivory)
    shutter.material = new THREE.ShadowMaterial({opacity:0})
  }
  for (const col of [-72,-15,42,99]) {
    box([col,-5,-70],[53,2.8,35],surface('#b18c65'),.62)
    box([col,3,-56],[23,11,2],surface('#3f675d'),1)
    for (const foot of [-9,9]) box([col+foot,-10,-56],[1,28,1],aluminum)
  }
  const workstation = set([0,0,0])
  box([0,.57,-2],[21,1.13,14],aluminum,.53,workstation)
  shade(workstation,0,-2,22,14.8)
  box([0,9,-5],[5,18,2.3],aluminum,.53,workstation)
  box([0,23,-1.1],[55.6,32.7,2.45],aluminum,.84,workstation)
  box([0,23,.145],[55.37,32.49,.25],basalt,.12,workstation)
  box([0,7.12,.30],[53,.5,.10],aluminum,.04,workstation)
  const screenMaterial = new THREE.MeshBasicMaterial()
  const display = solid(new THREE.PlaneGeometry(54,30.375),screenMaterial,[0,23.25,.295],workstation)
  display.castShadow = false
  const faces = {}
  for (const option of ['brand','books','research']) {
    faces[option] = painted(3072,1728,pen=>{
      pen.scale(1.6,1.6)
      const wash=pen.createLinearGradient(0,0,1920,1080)
      wash.addColorStop(0,'#cedfda'); wash.addColorStop(.5,'#fffbef'); wash.addColorStop(1,'#9bcac9')
      pen.fillStyle=wash; pen.fillRect(0,0,1920,1080)
      if(option==='brand') {
        pen.drawImage(images.logo,781,194,358,358)
        pen.fillStyle='#082b34';pen.textAlign='center'; pen.font='92px Body'; pen.letterSpacing='7px'
        pen.fillText('信息科技学业测评平台',960,708)
      } else {
        pen.fillStyle='#ffffff';pen.fillRect(0,0,1920,1080)
        pen.drawImage(images.logo,99,68,98,98);pen.fillStyle='#153b43';pen.font='43px Body'
        pen.fillText('信息科技学业测评平台',224,133)
        if(option==='books')pen.drawImage(images.books,51,229,1823,681)
        if(option==='research'){
          pen.drawImage(images.research,90,216,1728,315)
          pen.drawImage(images.books,281,154,1505,277,139,582,1620,302)
        }
      }
      const reflection=pen.createLinearGradient(0,0,1580,640)
      reflection.addColorStop(0,'#fcf4dd50');reflection.addColorStop(.44,'#f0faff08');reflection.addColorStop(.445,'#16232608');reflection.addColorStop(1,'#102b3409')
      pen.fillStyle=reflection;pen.fillRect(0,0,1920,1080)
    })
  }
  const board = set([0,0,24],-.06)
  shade(board,0,.12,31.3,11.1,.9)
  box([0,.67,0],[30.5,1.24,10.58],ivory,.46,board)
  box([0,1.24,0],[29.55,.26,9.72],basalt,.12,board)
  const rows = ['esc 1 2 3 4 5 6 7 8 9 0 − + delete','tab Q W E R T Y U I O P [ ] |','caps A S D F G H J K L ; : enter','shift Z X C V B N M , . / shift','ctrl alt cmd space cmd alt ← ↑ →']
  const widths={delete:2,tab:1.5,caps:1.78,enter:2.22,shift:2,ctrl:1.4,cmd:1.35,alt:1.2,space:6.5}
  const keyGeo = new RoundedBoxGeometry(1.79,1.07,1.79,4,.17)
  const vertices = keyGeo.attributes.position
  for(let index=0;index<vertices.count;index++) {
    const height=vertices.getY(index)
    const scale=1-(height+.54)*.098
    const right=vertices.getX(index)*scale, back=vertices.getZ(index)*scale
    vertices.setXYZ(index,right,height-.055*Math.max(0,height*2)*(1-right*right)*(1-back*back),back)
  }
  keyGeo.computeVertexNormals()
  rows.forEach((line,row)=>{
    const keys = line.split(' ')
    const total = keys.reduce((sum,label)=>sum+(widths[label]??1),0)
    let left = -14.35
    keys.forEach(label=>{
      const span = (widths[label]??1)*28.7/total
      const accent=label==='enter'||label==='esc'
      const dark=label.length>1 && label!=='space'
      const cap=solid(keyGeo,accent?teal:dark?surface('#98ada9'):ivory,[left+span/2,1.85,(row-2)*1.92],board)
      cap.scale.x=(span-.1)/1.79
      if(label!=='space') {
        const tex=painted(256,128,pen=>{
          pen.fillStyle=accent?'#ffffff':'#253e40';pen.font=`${label.length>1?48:66}px Arial`;pen.textAlign='center';pen.textBaseline='middle';pen.fillText(label,128,66)
        })
        const ink=solid(new THREE.PlaneGeometry(1.72,.86),new THREE.MeshBasicMaterial({map:tex,transparent:true,depthWrite:false}),[left+span/2,2.386,cap.position.z],board)
        ink.rotation.x=-Math.PI/2;ink.castShadow=false
      }
      left+=span
    })
  })
  const notebook=set([-28,0,22],-.24)
  shade(notebook,.25,.25,16.6,21.6)
  box([0,.68,0],[15.8,1.22,21],teal,.32,notebook)
  box([.21,.74,.04],[15.53,.78,20.59],ivory,.15,notebook)
  box([0,1.25,0],[15.8,.24,21],teal,.09,notebook)
  box([5.65,1.4,0],[.6,.07,21.02],surface('#213b42'),.03,notebook)
  const pencil=solid(new THREE.CylinderGeometry(.38,.38,17,6),surface('#d38b34'),[-2,1.78,0],notebook)
  pencil.rotation.x=Math.PI/2;pencil.rotation.z=.24
  const mouse = solid(new THREE.SphereGeometry(1,48,36),ivory,[23,.14,25])
  mouse.scale.set(3.35,3.2,5.2);mouse.rotation.y=-.23
  shade(scene,23,25,6.76,10.44)
  box([23.29,3.18,23.81],[.41,.33,1.7],basalt,.15).rotation.y=-.23
  const vessel = set([-20,0,10],-.44)
  shade(vessel,0,0,9.5,3.5,.7)
  const triangle = (coords,color) => {
    const geometry = new THREE.BufferGeometry()
    geometry.setAttribute('position',new THREE.Float32BufferAttribute(coords.flat(),3))
    geometry.computeVertexNormals()
    const paper = surface(color,.79);paper.side=THREE.DoubleSide
    solid(geometry,paper,[0,.05,0],vessel)
  }
  for(const side of [-1,1]) {
    const peak=[.13,5.52,0],middle=[0,1.76,side*2]
    for(const end of [-1,1]) {
      const tip=[end*7.4,3.3,0],heel=[end*4,0,side*.77]
      triangle([[0,0,side*.77],middle,heel],end===1?'#038977':'#045778')
      triangle([tip,middle,heel],end===1?'#0a9e93':'#157690')
      triangle([middle,peak,[end*3.9,.76,0]],end===1?'#9ad9c9':'#4cbab6')
      triangle([tip,heel,[end*4,0,-side*.77]],'#027777')
    }
  }
  const jar = set([32,0,6])
  shade(jar,0,0,7.2,7.2)
  solid(new THREE.CylinderGeometry(4.2,3.5,8.7,60),ivory,[0,4.35,0],jar)
  solid(new THREE.CylinderGeometry(3.9,3.9,.1,60),basalt,[0,8.72,0],jar)
  for(let index=0;index<11;index++) {
    const angle=index*2.4
    const stem=solid(new THREE.CylinderGeometry(.32,.32,14.6+Math.sin(index*6.8)*2,8),[teal,aluminum,ivory,surface('#d68c35')][index%4],[Math.sin(angle)*2.36,8.8,Math.cos(angle)*2.36],jar)
    stem.rotation.z=-Math.sin(angle)*.22
    stem.rotation.x=Math.cos(angle)*.22
  }
  return (view, progress, texture='brand') => {
    const path = {
      keys: [[19,8.1,38],[12.8,7.6,35],[7.1,2.1,23],[5.8,2.1,22],25,23,.058],
      paper: [[-34,8,34],[-27,9,29],[-18.5,3,10],[-19.5,3,10],27,24,.09],
      whole: [[-37,16.5,91],[-10,23,79],[1,16.6,5],[0,19.9,3],32,32,.031],
      close: [[-24,21,53],[-8,24,49],[-3,23,0],[0,23,0],34,31,.003],
      return: [[15,26,54],[29,21,84],[0,23,0],[0,18,6],30,32,.019],
      feedback: [[-34,13,41],[-28,11,36],[-12,4,10],[-14,4,10],30,29,.055]
    }[view]
    const amount=progress*.6+ease(progress)*.4
    camera.fov=path[4]+(path[5]-path[4])*amount
    camera.updateProjectionMatrix()
    camera.position.copy(blend(path[0],path[1],amount))
    const aim=blend(path[2],path[3],amount)
    camera.lookAt(aim)
    const focus = camera.position.distanceTo(aim) + (view==='keys'?1.65-amount*2.7:0)
    screenMaterial.map=faces[texture]
    capture(scene,camera,focus,path[6])
    if(renderer.getContext().isContextLost()) throw Error('WebGL 设备断开')
    return renderer.domElement
  }
}
