import * as THREE from 'three';
import {SVGLoader} from './vendor/SVGLoader.js';
import {RoomEnvironment} from './vendor/RoomEnvironment.js';
import {RoundedBoxGeometry} from './vendor/RoundedBoxGeometry.js';
import {OUTER,INNER} from './vendor/paths.js';

const $=s=>document.querySelector(s), $$=s=>[...document.querySelectorAll(s)];
const clamp=(x,a=0,b=1)=>Math.min(b,Math.max(a,x)), lerp=(a,b,t)=>a+(b-a)*t;
const ss=(a,b,x)=>{const t=clamp((x-a)/(b-a));return t*t*(3-2*t)};
const reduce=matchMedia('(prefers-reduced-motion: reduce)').matches;

/* ---------- plain page effects ---------- */
const io=new IntersectionObserver(es=>es.forEach(e=>e.isIntersecting&&e.target.classList.add('in')),{threshold:.2});
$$('.reveal').forEach(e=>io.observe(e));
const words=$$('#stmt .w'), steps=$$('.step'), story=$('.story'), asks=$('#asks'), pars=$$('[data-par]');
let undone=false;
$('#undoBtn').addEventListener('click',()=>{undone=!undone;$('#undoText').textContent=undone?'All 6 files are back in Downloads':'6 files moved into 3 folders';$('#undoBtn').textContent=undone?'Redo':'Undo';});
let storyP=0;
function onScroll(){
  const vh=innerHeight;
  const r=$('#stmt').getBoundingClientRect(); const p=clamp((vh*0.85-r.top)/(vh*0.55));
  words.forEach((w,i)=>w.classList.toggle('on',i/words.length<p));
  const sr=story.getBoundingClientRect(); storyP=clamp(-sr.top/(sr.height-vh));
  const si=storyP<0.36?0:storyP<0.72?1:2; const inStory=sr.top<vh*0.5&&sr.bottom>vh*0.5;
  steps.forEach((s,i)=>s.classList.toggle('on',inStory&&i===si));
  const ar=asks.getBoundingClientRect(); const ap=clamp((vh-ar.top)/(vh+ar.height));
  asks.style.transform=`translateX(${lerp(40,-(asks.scrollWidth-innerWidth+40),ap)}px)`;
  if(!reduce) pars.forEach(el=>{const fr=el.parentElement.getBoundingClientRect();const t=clamp((vh-fr.top)/(vh+fr.height));el.style.transform=`translateY(${(1-t*1.6)*+el.dataset.par}px)`;});
}
addEventListener('scroll',onScroll,{passive:true}); addEventListener('resize',onScroll); onScroll();

/* ---------- 3D ---------- */
let renderer;
try{renderer=new THREE.WebGLRenderer({canvas:$('#gl'),antialias:true,alpha:true});}catch(e){console.warn('No WebGL');}
if(renderer){
const small=innerWidth<800;
renderer.setPixelRatio(Math.min(devicePixelRatio,small?1.5:2));
renderer.toneMapping=THREE.ACESFilmicToneMapping;renderer.toneMappingExposure=.95;
const scene=new THREE.Scene();
scene.environment=new THREE.PMREMGenerator(renderer).fromScene(new RoomEnvironment(),.04).texture;scene.environmentIntensity=.45;
const cam=new THREE.PerspectiveCamera(30,1,10,20000);
function resize(){const w=innerWidth,h=innerHeight;renderer.setSize(w,h,false);cam.aspect=w/h;cam.position.set(0,0,(h/2)/Math.tan(THREE.MathUtils.degToRad(15)));cam.updateProjectionMatrix();}
resize();addEventListener('resize',resize);
const shapes=d=>new SVGLoader().parse(`<svg xmlns="http://www.w3.org/2000/svg"><path d="${d}"/></svg>`).paths.flatMap(p=>SVGLoader.createShapes(p));
const outer=shapes(OUTER),inner=shapes(INNER);
outer[0].holes.push(...inner.map(s=>new THREE.Path(s.getPoints(64))));
const fg=new THREE.ExtrudeGeometry(outer[0],{depth:70,bevelEnabled:true,bevelThickness:18,bevelSize:14,bevelSegments:8,curveSegments:36});
fg.translate(-512,-510,-35);fg.rotateX(Math.PI);
const folder=new THREE.Mesh(fg,new THREE.MeshPhysicalMaterial({color:0xff5f0f,roughness:.3,clearcoat:1,clearcoatRoughness:.08,sheen:.4,sheenColor:new THREE.Color(0xffb184)}));
const sg=new THREE.ExtrudeGeometry(inner[0],{depth:40,bevelEnabled:true,bevelThickness:10,bevelSize:6,bevelSegments:6,curveSegments:36});
sg.translate(-512,-510,-20);sg.rotateX(Math.PI);
const sparkMat=new THREE.MeshPhysicalMaterial({color:0xfff1e4,emissive:0xffc59a,emissiveIntensity:.35,roughness:.15,clearcoat:1});
const spark=new THREE.Mesh(sg,sparkMat);spark.position.z=34;
const logo=new THREE.Group();logo.add(folder,spark);
const rig=new THREE.Group();rig.add(logo);scene.add(rig);   // rig: position + scale (units of 560 = folder width)
const key=new THREE.DirectionalLight(0xffffff,2.2);key.position.set(-500,700,900);scene.add(key);
const rim=new THREE.DirectionalLight(0xff9a5c,3);rim.position.set(700,-200,-600);scene.add(rim);
scene.add(new THREE.AmbientLight(0xffffff,.5));
// file cards
const cols=[0xf2f2f2,0x2a2a2a,0xffe3cf,0x3a3a3a,0xffffff,0xff9a5c];
let seed=7;const R=()=>(seed=(seed*16807)%2147483647)/2147483647;
const N=innerWidth<800?12:20, cards=[];
const cg=new RoundedBoxGeometry(120,150,6,3,10);
for(let i=0;i<N;i++){
  const c=cols[i%cols.length], dark=c===0x2a2a2a||c===0x3a3a3a;
  const m=new THREE.Mesh(cg,new THREE.MeshPhysicalMaterial({color:c,roughness:.35,clearcoat:.6}));
  const lm=new THREE.MeshBasicMaterial({color:dark?0x5c5c5c:0xc9c9c9});
  for(let k=0;k<3;k++){const l=new THREE.Mesh(new THREE.PlaneGeometry(k?84:70,8),lm);l.position.set(k?0:-7,30-k*20,3.2);m.add(l);}
  const tab=new THREE.Mesh(new THREE.PlaneGeometry(36,36),new THREE.MeshBasicMaterial({color:[0xff8a4c,0x8a8a8a,0xd9570a][i%3]}));tab.position.set(-30,-42,3.2);m.add(tab);
  m.userData={a:i/N*Math.PI*2+R()*.5,rad:430+R()*250,z:-150+R()*420,sp:.12+R()*.18,rx:R()*6,ry:R()*6,rz:R()*6,s:.7+R()*.5,wob:R()*6};
  rig.add(m);cards.push(m);
}
const mouse={x:0,y:0,tx:0,ty:0};
addEventListener('pointermove',e=>{mouse.tx=e.clientX/innerWidth*2-1;mouse.ty=e.clientY/innerHeight*2-1;});
const storyEl=document.querySelector('.story');
const anchors=[$('#slot1'),$('#stage'),$('#slot2')];
const cur={x:0,y:0,s:.1,init:false};
function target(){
  // each anchor: screen centre + width; blend by which is nearest the viewport centre
  const vh=innerHeight, mid=vh/2;
  const info=anchors.map(el=>{const r=el.getBoundingClientRect();return{cx:r.left+r.width/2,cy:r.top+r.height/2,w:Math.min(r.width,r.height*1.15)};});
  let i=0;while(i<info.length-2&&info[i+1].cy<mid)i++;
  const A=info[i],B=info[i+1];
  if(i===1){
    // After the story the folder would fly over the text below, so it tucks away
    // and pops back in when the last section arrives.
    const sr=storyEl.getBoundingClientRect();
    if(sr.bottom>vh*.35)return{x:A.cx,y:A.cy,w:A.w*.6,k:ss(vh*.35,vh*.75,sr.bottom)};
    return{x:B.cx,y:B.cy,w:B.w*.85,k:ss(vh*1.05,vh*.6,B.cy)};
  }
  const t=ss(.55,.97,clamp((mid-A.cy)/Math.max(1,(B.cy-A.cy))));
  return{x:lerp(A.cx,B.cx,t),y:lerp(A.cy,B.cy,t),w:lerp(A.w,B.w*.6,t),k:1};
}
const clock=new THREE.Clock();
let wasVis=true;
function frame(){
  const t=clock.getElapsedTime(), tg=target();
  const wx=tg.x-innerWidth/2, wy=innerHeight/2-tg.y, sc=tg.w/560*tg.k;
  const e=cur.init&&!reduce?.14:1; cur.x=lerp(cur.x,wx,e);cur.y=lerp(cur.y,wy,e);cur.s=lerp(cur.s,sc,e);cur.init=true;
  rig.position.set(cur.x,cur.y+(reduce?0:Math.sin(t*1.4)*6*cur.s*3),0);rig.scale.setScalar(Math.max(cur.s,.0001));
  mouse.x=lerp(mouse.x,mouse.tx,.06);mouse.y=lerp(mouse.y,mouse.ty,.06);
  // story phases
  const appear=ss(.02,.3,storyP), suck=ss(.4,.74,storyP), done=ss(.74,.84,storyP);
  const sr=document.querySelector('.story').getBoundingClientRect(); const live=sr.top<innerHeight*.6&&sr.bottom>innerHeight*.4?1:0;
  logo.rotation.y=-.25+mouse.x*.45+done*Math.PI*2+(1-live)*Math.sin(t*.6)*.12;
  logo.rotation.x=-.12+mouse.y*.25;
  const pop=1+Math.sin(clamp(done)*Math.PI)*.12; logo.scale.setScalar(pop);
  sparkMat.emissiveIntensity=.35+Math.sin(suck*Math.PI)*1.6;
  spark.position.z=34+Math.sin(suck*Math.PI)*30;
  cards.forEach((c,i)=>{
    const u=c.userData, a=u.a+t*u.sp;
    const ox=Math.cos(a)*u.rad*1.2, oy=Math.sin(a)*u.rad*.8+Math.sin(t+u.wob)*20, oz=u.z;
    const ti=ss(0,1,clamp(suck*1.7-i/N*.7));
    const ap=ss(0,1,clamp(appear*1.6-i/N*.6))*live;
    c.position.set(lerp(ox,0,ti),lerp(oy,30,ti)+Math.sin(ti*Math.PI)*260,lerp(oz,-10,ti));
    c.rotation.set(lerp(u.rx+t*.3,0,ti),lerp(u.ry+t*.25,0,ti),lerp(u.rz,0,ti));
    const s=u.s*ap*(1-ss(.75,1,ti)); c.scale.setScalar(Math.max(s,.0001)); c.visible=s>.01;
  });
  // Draw only while the folder is on screen and not tucked away (saves battery on phones).
  const vis=cur.s>.004&&Math.abs(cur.y)<innerHeight/2+600*cur.s;
  if(vis)renderer.render(scene,cam);else if(wasVis)renderer.clear();
  wasVis=vis;
  requestAnimationFrame(frame);
}
frame();
window.__ready=true;
}
