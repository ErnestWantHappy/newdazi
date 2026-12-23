import * as THREE from 'three'

const vertexShader=`varying vec2 coord;
void main(){coord=uv;gl_Position=vec4(position.xy,0.,1.);}`
const noise=`
float hash(vec2 point){vec3 val=fract(vec3(point.xyx)*.1031);val+=dot(val,val.yzx+33.33);return fract((val.x+val.y)*val.z);}
float noise(vec2 point){vec2 base=floor(point),part=fract(point);part=part*part*(3.-2.*part);
return mix(mix(hash(base),hash(base+vec2(1,0)),part.x),mix(hash(base+vec2(0,1)),hash(base+1.),part.x),part.y);}
float fog(vec2 point){float value=0.;float amp=.54;for(int ix=0;ix<5;ix++){value+=amp*noise(point);point=mat2(1.7,1.2,-1.2,1.7)*point+3.14;amp*=.48;}return value;}
`
const background=`varying vec2 coord;uniform float clock,coast,dawn,phase;${noise}
void main(){
  vec2 point=(coord-.5)*vec2(1.77778,1.);
  float time=clock*.15;
  vec3 color;
  if(coast>.01){
    float horizon=.015+.036*cos(phase*2.8);
    float depth=horizon-point.y;
    vec2 sun=vec2(.36-.15*phase,horizon+.058+.058*phase);
    float dist=length(point-sun);
    float glow=exp(-dist*3.5);
    vec3 sky=mix(vec3(.105,.214,.299),vec3(1.,.54,.3),exp(-max(0.,-depth)*5.2));
    float clouds=fog(point*vec2(3.6,11.)-vec2(time*.16,0.));
    color=sky*(.68+.42*clouds)+vec3(1.,.57,.29)*glow*.56;
    color=mix(color,vec3(1.0,.97,.79),1.-smoothstep(.031,.034,dist));
    for(int layer=0;layer<4;layer++){
      float level=float(layer);
      float ridge=fog(vec2(point.x*(4.+level)+level*7.+time*.025,level*4.));
      float elevation=(ridge-.37)*(.23-.024*level)+.018-.012*level-.11*exp(-pow((point.x-sun.x)*3.,2.));
      color=mix(color,mix(vec3(.1,.21,.255),vec3(.99,.61,.4),glow*.89+.32-.11*level),smoothstep(-.001,.001,depth+elevation));
    }
    if(depth>0.){
      vec2 sea=vec2(point.x*5.,4.6)/(depth+.08);
      float scale=clamp(depth*6.,0.,1.);
      float flow=fog(vec2(sea.x*.42,sea.y*1.65+time*2.2)+noise(sea*.32+time));
      float waves=noise(vec2(sea.x*1.6,sea.y*4.+time*3.)+flow*4.);
      float crest=flow*.78+waves*.22;
      float glint=exp(-abs(point.x-sun.x+(.5-flow)*.22)*5.7);
      color=mix(vec3(.026,.116,.168),vec3(.22,.47,.49),crest*crest*1.7);
      color=mix(color,vec3(.99,.65,.41),glint*(.37+.59*(1.-scale))+.1*(1.-scale));
      color+=vec3(1.,.75,.42)*smoothstep(.51,.77,crest+.11*glint)*(.09+glint*1.7);
      color+=vec3(.29,.33,.32)*pow(waves,11.)*scale;
    }
    color*=mix(.62,1.,dawn);
  }else if(coast<-.5){
    float angle=clock*.24;
    vec2 source=vec2(.55*cos(angle),.29+.12*sin(angle));
    float beam=exp(-3.*length((point-source)*vec2(.75,1.5)));
    float height=abs(point.y+.17+.064*cos(point.x*3.));
    float line=pow(.002/(.002+height),.62);
    float veil=fog(point*vec2(1.9,3.7)-vec2(time*.3,0.));
    float fan=noise(vec2(atan(point.y-.65,point.x-source.x)*21.+time*.48,2.));
    color=vec3(.012,.044,.092)+vec3(.071,.24,.33)*veil;
    color+=vec3(.12,.41,.54)*beam*(.72+.64*fan);
    color+=vec3(1.,.63,.34)*pow(line,.79)*(.36+veil)*smoothstep(100.,105.,clock);
    color+=vec3(.9,.62,.36)*exp(-length((point-vec2(.79,-.13))*vec2(1.,1.65))*4.3);
    color=mix(color,vec3(.8,.88,.88),smoothstep(108.2,111.5,clock));
  }else{
    float mist=fog(vec2(point.x*1.7-time*.09,point.y*2.1));
    float ridge=point.x+.56*point.y+.055*cos(time);
    float rays=noise(vec2(ridge*9.+time*.25,time*.15));
    float halo=exp(-length((point-vec2(-.45,.48))*vec2(.88,1.1))*2.1);
    color=vec3(.012,.046,.083)+vec3(.08,.255,.28)*mist+vec3(.16,.45,.44)*halo*(.5+rays);
    color+=vec3(.53,.31,.15)*exp(-length(point-vec2(.82,.27))*3.6)*(.5+mist)*dawn;
    if(clock>=20. && clock<36.)color=color.bgr*vec3(.4,.56,.8)+vec3(.012,.035,.124)+vec3(.19,.095,.042)*mist;
    if(clock>=45. && clock<52. || clock>=75.)color=vec3(.15,.074,.049)+color.bgr*vec3(.88,.75,.61);
    if(clock>=52. && clock<61.)color=color*.55+vec3(.038,.046,.08);
  }
  gl_FragColor=vec4(pow(max(color,vec3(0.)),vec3(2.2)),1.);
}`
const finalPass=`varying vec2 coord;uniform sampler2D image,depthMap;uniform float clock,focus,iris,flash;${noise}
void main(){
  float depth=texture2D(depthMap,coord).r;
  float depthZ=.1*140./(140.-depth*139.9);
  vec2 aspect=vec2(.5625,1.);
  float blur=depth>.99998?0.:clamp(abs(1.-focus/depthZ)*iris,0.,.023);
  vec3 color=texture2D(image,coord).rgb;
  vec3 bloom=vec3(0.);
  vec2 ray=vec2(.93,.36);
  for(int tap=0;tap<14;tap++){
    float frac=(float(tap)+.5)/14.;
    ray=mat2(-.73737,.67549,-.67549,-.73737)*ray;
    vec2 offset=ray*aspect*sqrt(frac);
    if(blur>.00038)color+=texture2D(image,coord+offset*blur).rgb;
    vec3 bright=texture2D(image,coord+offset*(.001+.019*frac)).rgb;
    bloom+=max(vec3(0.),bright-.68);
  }
  if(blur>.00038)color/=15.;
  color+=bloom*.042;
  vec2 point=coord-.5;
  color*=1.05-.94*dot(point,point);
  color=pow(color/(.95+.15*color),vec3(.4545));
  color+=vec3(.006,.016,.028)*(1.-color);
  color+=vec3(.95,.62,.28)*flash*exp(-length((point-vec2(.14,.02))*vec2(1.,2.))*2.8);
  color+=(hash(gl_FragCoord.xy+fract(clock)*791.)-.5)*.022;
  gl_FragColor=vec4(color,1.);
}`

export function optics(width,height){
  const renderer=new THREE.WebGLRenderer({alpha:false,antialias:false,preserveDrawingBuffer:true,powerPreference:'high-performance'})
  renderer.setSize(width,height,false)
  renderer.autoClear=false
  const gl=renderer.getContext(),debug=gl.getExtension('WEBGL_debug_renderer_info')
  if(debug)console.log(gl.getParameter(debug.UNMASKED_RENDERER_WEBGL))
  const target=new THREE.WebGLRenderTarget(width,height,{samples:width>2000?2:4})
  target.depthTexture=new THREE.DepthTexture(width,height,THREE.UnsignedIntType)
  const uniforms={image:{value:target.texture},depthMap:{value:target.depthTexture}}
  for(const key of ['clock','coast','dawn','focus','iris','flash','phase'])uniforms[key]={value:0}
  const pass=fragmentShader=>new THREE.Mesh(new THREE.PlaneGeometry(2,2),new THREE.ShaderMaterial({uniforms,vertexShader,fragmentShader,depthTest:false,depthWrite:false}))
  const back=pass(background),front=pass(finalPass),orthographic=new THREE.OrthographicCamera(-1,1,1,-1,0,1)
  return (scene,camera,settings)=>{
    for(const [key,value] of Object.entries(settings))uniforms[key].value=value
    renderer.setRenderTarget(target);renderer.clear();renderer.render(back,orthographic);renderer.render(scene,camera)
    renderer.setRenderTarget(null);renderer.clear();renderer.render(front,orthographic)
    return renderer.domElement
  }
}
