// Live, draggable 3D car for the LynkKey H5 mockup. Sits on top of the cockpit demo scene
// (cockpit-vehicle.js, loaded after this file) and exposes window.Car.
(function(){
 const host=document.querySelector('#viewport'), Q=new URLSearchParams(location.search);
 const TG=(Q.get('t')||'0,0,0').split(',').map(Number);   // debug: look-at offset
 const ZOOM=+(Q.get('zoom')||.9);   // <1 = car larger in the stage
 const FOV=24, WIN_POS=[0,.16,1], AMBER=[1,.52,.04], WHITE=[.91,.96,1], RED=[1,.05,.03], HOT=(Q.get('hc')||'1,.42,.1').split(',').map(Number);
 const st={locked:true,win:0,trunk:0,dark:true,engine:false,charge:false,warn:false,open:null};   // open: {d:[4 doors],w:[4 windows 0..1],t,h,r} from the cloud, LF RF LB RB   // warn: low fuel / low battery -> the ground glow breathes red   // win 2 = fully open, sunroof included
 const view={a:+(Q.get('a')||38),e:+(Q.get('e')||9),ta:0,te:0,z:1,tz:1}; view.ta=view.a; view.te=view.e;
 const tracks={};                       // key -> {pos,to,speed,apply}
 const light={head:0,headTo:0,blink:0,blinkTo:0,brake:0};
 let S,pc,app,cam,car,seq=0,ready=false,pendingPaint=Q.get('paint');
 let pendingPlate=Q.get('plate')||'',pendingPlateColor=Q.get('plc')||'',plateGroups=null,plateShown=null;
 let openFx=()=>false;
 let intro=false,idle=0,clock=0,base,baseR,drive=null,driveIn=()=>{},cine=null,cinema=()=>{};
 const sleep=ms=>new Promise(r=>setTimeout(r,ms));
 // per-window drop (0..1) from the cloud, used only while it agrees with st.win (a tap on 车窗 changes st.win first)
 const perWin=()=>{const w=st.open&&st.open.w;return w&&w.length===4&&(st.win>0)===w.some(x=>x>0)&&st.win>0?w:null;};
 const wake=()=>{if(app)app.renderNextFrame=true;};
 const meshesOf=e=>[...e.findComponents('render'),...e.findComponents('model')].flatMap(c=>c.meshInstances);
 function track(key,to,speed,apply){const t=tracks[key]||(tracks[key]={pos:to,apply});t.to=to;t.speed=speed;if(apply)t.apply=apply;wake();}
 function jump(){for(const t of Object.values(tracks)){t.pos=t.to;t.apply(t.pos);}light.head=light.headTo;light.blink=light.blinkTo=0;wake();}

 // ---- user license plate: drawn into the model's own License material, one plate per UV region ----
 function plateUvRect(m){
  try{
   const uv=[],sem=pc.SEMANTIC_TEXCOORD0||'TEXCOORD0';
   if(m.mesh&&m.mesh.getVertexStream){m.mesh.getVertexStream(sem,uv);if(!uv.length&&sem!=='TEXCOORD0')m.mesh.getVertexStream('TEXCOORD0',uv);}
   if(uv.length>=6){
    let u0=Infinity,u1=-Infinity,v0=Infinity,v1=-Infinity;
    for(let i=0;i+1<uv.length;i+=2){const u=uv[i],v=uv[i+1];if(!isFinite(u)||!isFinite(v))continue;if(u<u0)u0=u;if(u>u1)u1=u;if(v<v0)v0=v;if(v>v1)v1=v;}
    if(isFinite(u0)&&isFinite(v0)&&u1>u0&&v1>v0){const c=x=>Math.max(0,Math.min(1,x));return[c(u0),c(v0),c(u1),c(v1)];}
   }
  }catch(_){}
  return[0,0,1,1];
 }
 function drawPlate(g,x,y,w,h,text,sx,green){
  if(green && w>0 && h>0 && paintVectorGreen(g,x,y,w,h,text))return;
  if(w<=0||h<=0)return;
  // green = 小型新能源号牌 (渐变绿底黑字), otherwise the blue plate
  const bg=g.createLinearGradient(x,y,x+w,y);
  if(green){bg.addColorStop(0,'#0e8f4a');bg.addColorStop(1,'#33c274');}
  else{bg.addColorStop(0,'#123d92');bg.addColorStop(1,'#1b55b8');}
  g.fillStyle=bg;g.fillRect(x,y,w,h);
  const b=Math.max(1,Math.min(w,h)*.055);g.strokeStyle=green?'#e9fff2':'#eef4ff';g.lineWidth=b;g.strokeRect(x+b*1.1,y+b*1.1,Math.max(0,w-b*2.2),Math.max(0,h-b*2.2));
  const font=px=>(green?'700 ':'400 ')+px+'px "PingFang SC","Noto Sans CJK SC","Microsoft YaHei","Heiti SC",sans-serif';
  const s0=sx||1,avail=w-b*4;
  g.textAlign='center';g.textBaseline='middle';
  g.font=font(100);const w100=g.measureText(text).width||1;
  const fitFs=avail/s0/((w100/100)||1);
  const fs=Math.max(h*.35,Math.min(h*.58,fitFs));
  g.font=font(fs);const mw=g.measureText(text).width;
  let sx2=s0;if(mw*s0>avail)sx2=Math.min(s0,avail/mw);
  g.save();g.beginPath();g.rect(x,y,w,h);g.clip();g.translate(x+w/2,y+h/2);g.scale(sx2,1);g.fillStyle=green?'#07210f':'#fff';g.fillText(text,0,fs*.03);g.restore();
 }
 function plateTextScale(m,r){
  try{
   const he=m.aabb&&m.aabb.halfExtents;
   if(he){
    const d=[Math.abs(he.x),Math.abs(he.y),Math.abs(he.z)].map(v=>v*2).sort((a,b)=>a-b);
    if(d[0]>0&&d[1]>0){
     const phys=d[2]/d[1],rect=(r[2]-r[0])/Math.max(1e-6,r[3]-r[1]);
     if(phys>.2&&phys<10&&rect>.05)return Math.max(.33,Math.min(1.5,rect/phys));
    }
   }
  }catch(_){}
  return 1;
 }
 function plateHidden(m){
  try{
   if(m.visible===false||m.enabled===false)return true;
   const rn=m.render;if(rn&&(rn.visible===false||rn.enabled===false))return true;
   for(let n=m.parent||m.node;n;n=n.parent){if(n.visible===false||n.enabled===false)return true;const nr=n.render;if(nr&&(nr.visible===false||nr.enabled===false))return true;}
  }catch(_){}
  return false;
 }
 // 12-19: old UV-repaint path, kept only as the last fallback when no anchors can be resolved
 function applyPlateUv(text){
  if(!ready||!car)return;
  if(plateGroups===null){
   const gs={};
   for(const m of meshesOf(car)){
    const mt=m.material,n=(mt&&mt.name)||'';
    if(!/licen[cs]e|plate/i.test(n)||plateHidden(m))continue;
    const r=plateUvRect(m),k=r.map(v=>v.toFixed(3)).join(',');
    const gr=gs[k]||(gs[k]={r,sx:plateTextScale(m,r),orig:mt,items:[]});
    gr.items.push({m,orig:mt});
   }
   plateGroups=Object.keys(gs).map(k=>gs[k]);
  }
  if(!plateGroups.length)return;
  text=(text==null?'':String(text)).trim();
  const key=text+'|'+(pendingPlateColor||'');
  if(key===plateShown)return;
  plateShown=key;
  if(!text){for(const gr of plateGroups){for(const it of gr.items)it.m.material=it.orig;if(gr.tex&&gr.tex.destroy)gr.tex.destroy();gr.tex=null;}app.renderNextFrame=true;return;}
  const W=512,H=512;
  for(const gr of plateGroups){
   if(!gr.canvas){gr.canvas=document.createElement('canvas');gr.canvas.width=W;gr.canvas.height=H;}
   const g=gr.canvas.getContext('2d'),orig=gr.orig,flip=!!(orig&&orig.diffuseMap&&orig.diffuseMap.flipY);
   g.clearRect(0,0,W,H);g.fillStyle='#000';g.fillRect(0,0,W,H);
   const r=gr.r,x=r[0]*W,w=(r[2]-r[0])*W,y0=flip?(1-r[3])*H:r[1]*H,y1=flip?(1-r[1])*H:r[3]*H;
   drawPlate(g,x,y0,w,y1-y0,text,gr.sx,pendingPlateColor==='green');
   if(gr.tex&&gr.tex.destroy)gr.tex.destroy();
   gr.tex=new pc.Texture(app.graphicsDevice,{mipmaps:false,flipY:flip,minFilter:pc.FILTER_LINEAR,magFilter:pc.FILTER_LINEAR,addressU:pc.ADDRESS_CLAMP_TO_EDGE,addressV:pc.ADDRESS_CLAMP_TO_EDGE});
   gr.tex.setSource(gr.canvas);
   if(!gr.mat){gr.mat=orig.clone();gr.mat.name=orig.name;}
   gr.mat.diffuseMap=gr.tex;gr.mat.diffuse=new pc.Color(1,1,1);gr.mat.update();
   for(const it of gr.items)it.m.material=gr.mat;
  }
  app.renderNextFrame=true;
 }

 // ---- 12-19: independent 3D plate planes (anchors from plate_anchors.json; see research/license_plates) ----
 // Painting the model's own License material stretched on some models and was covered by hidden License
 // variants (4X2NV2 / 2SJ8WG / PV9PPA / VDRY7Q). Now: hide every original plate mesh, mount one thin
 // plane under the EXT or Trunk part per side, and draw the Chinese blue / green plate ourselves.
 const PLATE_MODEL=(Q.get('model')||'relive').replace(/[^\w-]/g,'');
 let anchorsDoc=null, anchorsWait=null, anchorTried=false, anchorsPending=false, anchorInfo=null;
 let newPlates=null, newPlateMat=null, newPlateTex=null, newPlateCanvas=null, newPlateLook='', newPlateArtH=0;
 function anchorsLoad(){
  if(anchorsWait)return anchorsWait;
  anchorsWait=fetch('./plate_anchors.json').then(r=>r.ok?r.json():null).then(j=>{anchorsDoc=j&&j.models?j.models:null;}).catch(()=>{anchorsDoc=null;});
  return anchorsWait;
 }
 function isPlateMatName(n){
  n=(n||'').toLowerCase();
  return /licen[cs]e/.test(n)||/(^|[^a-z])pai([^a-z]|$)/.test(n)||n.indexOf('z10_cp')>=0;
 }
 function findPartEntity(code){
  if(!code||!car)return null;
  const rx=new RegExp('(^|[^a-z0-9])'+String(code).replace(/[.*+?^${}()|[\]\\]/g,'\\$&')+'\\.glb$','i');
  for(const c of car.children||[]){
   if(rx.test(c.name||''))return c;
   for(const cc of c.children||[])if(rx.test(cc.name||''))return cc;   // Trunk lives under the tailgate hinge now
  }
  return null;
 }
 // model id not in plate_anchors.json: measure the original plate meshes at runtime (world -> car local);
 // one mesh can carry both plates (e.g. the built-in relive EXT_40), so vertices are split at z = 0
 function runtimeAnchors(){
  try{
   const cp=car.getPosition(),out={};
   for(const m of meshesOf(car)){
    const nm=(m.material&&m.material.name)||'';
    if(!isPlateMatName(nm))continue;
    const P=[];try{m.mesh.getPositions(P);}catch(_){continue;}
    if(!P.length)continue;
    const w=m.node.getWorldTransform(),v=new pc.Vec3(),bx={};
    for(let i=0;i+2<P.length;i+=3){
     v.set(P[i],P[i+1],P[i+2]);w.transformPoint(v,v);
     const lx=v.x-cp.x,ly=v.y-cp.y,lz=v.z-cp.z,k=lz>=0?'front':'rear';
     const b=bx[k]||(bx[k]={mn:[1e9,1e9,1e9],mx:[-1e9,-1e9,-1e9]});
     if(lx<b.mn[0])b.mn[0]=lx;if(ly<b.mn[1])b.mn[1]=ly;if(lz<b.mn[2])b.mn[2]=lz;
     if(lx>b.mx[0])b.mx[0]=lx;if(ly>b.mx[1])b.mx[1]=ly;if(lz>b.mx[2])b.mx[2]=lz;
    }
    let part='EXT';
    for(let n=m.node;n&&n.parent;n=n.parent){const mm=/([A-Za-z0-9]+)\.glb$/i.exec(n.name||'');if(mm&&n.parent===car){part=mm[1].toUpperCase();break;}}
    for(const k in bx){
     const b=bx[k],wd=b.mx[0]-b.mn[0],ht=b.mx[1]-b.mn[1];
     if(wd<0.02||ht<0.02)continue;
     const cur=out[k];if(cur&&cur.width*cur.height>=wd*ht)continue;
     out[k]={part:part,materials:[nm],nodes:[(m.node&&m.node.name)||''].filter(Boolean),
       center:[(b.mn[0]+b.mx[0])/2,(b.mn[1]+b.mx[1])/2,(b.mn[2]+b.mx[2])/2],width:wd,height:ht,
       normal:[0,0,k==='front'?1:-1],tiltDeg:0};
    }
   }
   return(out.front||out.rear)?out:null;
  }catch(_){return null;}
 }

 function hideOrigPlateMeshes(A){
  const mats=[],nodes=[];
  for(const s of['front','rear']){const a=A&&A[s];if(!a)continue;(a.materials||[]).forEach(x=>mats.push(String(x).toLowerCase()));(a.nodes||[]).forEach(x=>nodes.push(String(x)));}
  for(const m of meshesOf(car)){
   const nm=((m.material&&m.material.name)||'').toLowerCase(),nn=(m.node&&m.node.name)||'';
   // all variants, including the ones that were already hidden (other-country plates / trim toggles)
   if(isPlateMatName(nm)||mats.indexOf(nm)>=0||(nodes.length&&nodes.indexOf(nn)>=0)){try{m.visible=false;}catch(_){}}
  }
 }
 function vcross(a,b){return new pc.Vec3(a.y*b.z-a.z*b.y,a.z*b.x-a.x*b.z,a.x*b.y-a.y*b.x);}
 // rotation taking local +X->x, +Y->y, +Z->z (orthonormal, right-handed)
 function quatFromBasis(x,y,z){
  const Y=new pc.Vec3(0,1,0),dot=Math.max(-1,Math.min(1,y.dot(Y)));let q1;
  if(dot>0.999999)q1=new pc.Quat();
  else if(dot<-0.999999)q1=new pc.Quat().setFromAxisAngle(new pc.Vec3(1,0,0),180);
  else q1=new pc.Quat().setFromAxisAngle(vcross(Y,y).normalize(),Math.acos(dot)*180/Math.PI);
  const a=q1.transformVector(new pc.Vec3(1,0,0),new pc.Vec3()),t=q1.transformVector(new pc.Vec3(0,0,1),new pc.Vec3());
  const th=Math.atan2(z.dot(a),z.dot(t))*180/Math.PI;
  return q1.mul(new pc.Quat().setFromAxisAngle(new pc.Vec3(0,1,0),th));
 }
 // Green plate artwork from research/license_plates/plate_preview.html.
const paintVectorGreen = (() => {
function drawGA36EVChar(c, ch, cx, cy, w, h, color) {
  ch = (ch || '').toUpperCase();
  if (!ch || ch === ' ') return;
  const sw = h * 0.088; // ~7.9mm on 90mm height — exact GA 36-2018 EV stroke thickness
  const hw = (w - sw) / 2;
  const hh = (h - sw) / 2;
  const r = hw * 0.72;

  const trace = () => {
    c.beginPath();
    switch (ch) {
      case '0':
        c.moveTo(-hw, -hh + r);
        c.arcTo(-hw, -hh, 0, -hh, r);
        c.arcTo(hw, -hh, hw, -hh + r, r);
        c.lineTo(hw, hh - r);
        c.arcTo(hw, hh, 0, hh, r);
        c.arcTo(-hw, hh, -hw, hh - r, r);
        c.closePath();
        break;
      case '1':
        c.moveTo(-hw * 0.55, -hh + h * 0.14);
        c.lineTo(0, -hh);
        c.lineTo(0, hh);
        c.moveTo(-hw * 0.62, hh);
        c.lineTo(hw * 0.62, hh);
        break;
      case '2':
        c.moveTo(-hw, -hh + r * 1.05);
        c.arcTo(-hw, -hh, 0, -hh, r);
        c.arcTo(hw, -hh, hw, -hh + r, r);
        c.lineTo(hw, -hh * 0.18);
        c.quadraticCurveTo(hw, hh * 0.12, -hw, hh);
        c.lineTo(hw, hh);
        break;
      case '3':
        c.moveTo(-hw, -hh);
        c.lineTo(hw * 0.92, -hh);
        c.lineTo(0, -hh * 0.14);
        c.lineTo(hw * 0.15, -hh * 0.14);
        c.arcTo(hw, -hh * 0.14, hw, hh * 0.35, r * 0.95);
        c.lineTo(hw, hh - r);
        c.arcTo(hw, hh, 0, hh, r);
        c.arcTo(-hw, hh, -hw, hh - r * 0.8, r * 0.95);
        break;
      case '4':
        c.moveTo(hw * 0.45, hh);
        c.lineTo(hw * 0.45, -hh);
        c.lineTo(-hw, hh * 0.32);
        c.lineTo(hw, hh * 0.32);
        break;
      case '5':
        c.moveTo(hw * 0.92, -hh);
        c.lineTo(-hw * 0.92, -hh);
        c.lineTo(-hw * 0.92, -hh * 0.12);
        c.lineTo(hw * 0.15, -hh * 0.12);
        c.arcTo(hw, -hh * 0.12, hw, hh * 0.35, r * 0.95);
        c.lineTo(hw, hh - r);
        c.arcTo(hw, hh, 0, hh, r);
        c.arcTo(-hw, hh, -hw, hh - r * 0.8, r * 0.95);
        break;
      case '6':
        c.moveTo(hw * 0.65, -hh);
        c.quadraticCurveTo(-hw, -hh * 0.72, -hw, hh * 0.12);
        c.lineTo(-hw, hh - r);
        c.arcTo(-hw, hh, 0, hh, r);
        c.arcTo(hw, hh, hw, hh - r, r);
        c.lineTo(hw, hh * 0.05);
        c.arcTo(hw, -hh * 0.18, 0, -hh * 0.18, r * 0.9);
        c.arcTo(-hw, -hh * 0.18, -hw, hh * 0.08, r * 0.9);
        break;
      case '7':
        c.moveTo(-hw, -hh);
        c.lineTo(hw, -hh);
        c.lineTo(-hw * 0.28, hh);
        break;
      case '8': {
        // Exact GA 36-2018 EV 8: crisp rounded-rect upper & lower loops, slightly narrower top
        const rwTop = hw * 0.92, rTop = rwTop * 0.72;
        const midY = -hh * 0.06;
        // Top loop
        c.moveTo(-rwTop, midY - rTop * 0.55);
        c.lineTo(-rwTop, -hh + rTop);
        c.arcTo(-rwTop, -hh, 0, -hh, rTop);
        c.arcTo(rwTop, -hh, rwTop, -hh + rTop, rTop);
        c.lineTo(rwTop, midY - rTop * 0.55);
        c.arcTo(rwTop, midY, 0, midY, rTop * 0.85);
        c.arcTo(-rwTop, midY, -rwTop, midY - rTop * 0.55, rTop * 0.85);
        // Bottom loop
        c.moveTo(-hw, midY + r * 0.65);
        c.lineTo(-hw, hh - r);
        c.arcTo(-hw, hh, 0, hh, r);
        c.arcTo(hw, hh, hw, hh - r, r);
        c.lineTo(hw, midY + r * 0.65);
        c.arcTo(hw, midY, 0, midY, r * 0.85);
        c.arcTo(-hw, midY, -hw, midY + r * 0.65, r * 0.85);
        break;
      }
      case '9':
        c.moveTo(-hw * 0.65, hh);
        c.quadraticCurveTo(hw, hh * 0.72, hw, -hh * 0.12);
        c.lineTo(hw, -hh + r);
        c.arcTo(hw, -hh, 0, -hh, r);
        c.arcTo(-hw, -hh, -hw, -hh + r, r);
        c.lineTo(-hw, -hh * 0.05);
        c.arcTo(-hw, hh * 0.18, 0, hh * 0.18, r * 0.9);
        c.arcTo(hw, hh * 0.18, hw, -hh * 0.08, r * 0.9);
        break;
      case 'A':
        c.moveTo(-hw, hh);
        c.lineTo(0, -hh);
        c.lineTo(hw, hh);
        c.moveTo(-hw * 0.66, hh * 0.34);
        c.lineTo(hw * 0.66, hh * 0.34);
        break;
      case 'B':
        c.moveTo(-hw, hh);
        c.lineTo(-hw, -hh);
        c.lineTo(hw * 0.15, -hh);
        c.arcTo(hw * 0.92, -hh, hw * 0.92, -hh * 0.5, r * 0.78);
        c.arcTo(hw * 0.92, -hh * 0.06, hw * 0.15, -hh * 0.06, r * 0.78);
        c.lineTo(-hw, -hh * 0.06);
        c.moveTo(hw * 0.15, -hh * 0.06);
        c.arcTo(hw, -hh * 0.06, hw, hh * 0.45, r * 0.85);
        c.arcTo(hw, hh, hw * 0.15, hh, r * 0.85);
        c.lineTo(-hw, hh);
        break;
      case 'C':
        c.moveTo(hw, -hh * 0.56);
        c.arcTo(hw, -hh, 0, -hh, r);
        c.arcTo(-hw, -hh, -hw, -hh + r, r);
        c.lineTo(-hw, hh - r);
        c.arcTo(-hw, hh, 0, hh, r);
        c.arcTo(hw, hh, hw, hh * 0.56, r);
        break;
      case 'D':
        // Exact GA 36-2018 EV D: straight stem with subtle left top/bottom overhang, straight right flank!
        c.moveTo(-hw, -hh);
        c.lineTo(hw - r, -hh);
        c.arcTo(hw, -hh, hw, -hh + r, r);
        c.lineTo(hw, hh - r);
        c.arcTo(hw, hh, hw - r, hh, r);
        c.lineTo(-hw, hh);
        c.moveTo(-hw * 0.72, -hh);
        c.lineTo(-hw * 0.72, hh);
        break;
      case 'E':
        c.moveTo(hw, -hh); c.lineTo(-hw, -hh); c.lineTo(-hw, hh); c.lineTo(hw, hh);
        c.moveTo(-hw, -hh * 0.04); c.lineTo(hw * 0.72, -hh * 0.04);
        break;
      case 'F':
        c.moveTo(hw, -hh); c.lineTo(-hw, -hh); c.lineTo(-hw, hh);
        c.moveTo(-hw, -hh * 0.04); c.lineTo(hw * 0.72, -hh * 0.04);
        break;
      case 'G':
        c.moveTo(hw, -hh * 0.56);
        c.arcTo(hw, -hh, 0, -hh, r);
        c.arcTo(-hw, -hh, -hw, -hh + r, r);
        c.lineTo(-hw, hh - r);
        c.arcTo(-hw, hh, 0, hh, r);
        c.arcTo(hw, hh, hw, hh - r, r);
        c.lineTo(hw, hh * 0.04);
        c.lineTo(0, hh * 0.04);
        break;
      case 'H':
        c.moveTo(-hw, -hh); c.lineTo(-hw, hh);
        c.moveTo(hw, -hh); c.lineTo(hw, hh);
        c.moveTo(-hw, -hh * 0.04); c.lineTo(hw, -hh * 0.04);
        break;
      case 'J':
        c.moveTo(hw * 0.85, -hh);
        c.lineTo(hw * 0.85, hh - r);
        c.arcTo(hw * 0.85, hh, 0, hh, r);
        c.arcTo(-hw * 0.9, hh, -hw * 0.9, hh - r, r);
        break;
      case 'K':
        c.moveTo(-hw, -hh); c.lineTo(-hw, hh);
        c.moveTo(hw, -hh); c.lineTo(-hw, hh * 0.08);
        c.moveTo(-hw * 0.25, -hh * 0.25); c.lineTo(hw, hh);
        break;
      case 'L':
        c.moveTo(-hw, -hh); c.lineTo(-hw, hh); c.lineTo(hw, hh);
        break;
      case 'M':
        c.moveTo(-hw, hh); c.lineTo(-hw, -hh); c.lineTo(0, hh * 0.25); c.lineTo(hw, -hh); c.lineTo(hw, hh);
        break;
      case 'N':
        c.moveTo(-hw, hh); c.lineTo(-hw, -hh); c.lineTo(hw, hh); c.lineTo(hw, -hh);
        break;
      case 'P':
        c.moveTo(-hw, hh); c.lineTo(-hw, -hh);
        c.lineTo(hw - r, -hh);
        c.arcTo(hw, -hh, hw, -hh * 0.5, r * 0.85);
        c.arcTo(hw, hh * 0.06, hw - r, hh * 0.06, r * 0.85);
        c.lineTo(-hw, hh * 0.06);
        break;
      case 'Q':
        c.moveTo(-hw, -hh + r);
        c.arcTo(-hw, -hh, 0, -hh, r);
        c.arcTo(hw, -hh, hw, -hh + r, r);
        c.lineTo(hw, hh - r);
        c.arcTo(hw, hh, 0, hh, r);
        c.arcTo(-hw, hh, -hw, hh - r, r);
        c.closePath();
        c.moveTo(hw * 0.15, hh * 0.45); c.lineTo(hw * 1.05, hh * 1.06);
        break;
      case 'R':
        c.moveTo(-hw, hh); c.lineTo(-hw, -hh);
        c.lineTo(hw - r, -hh);
        c.arcTo(hw, -hh, hw, -hh * 0.5, r * 0.85);
        c.arcTo(hw, hh * 0.06, hw - r, hh * 0.06, r * 0.85);
        c.lineTo(-hw, hh * 0.06);
        c.moveTo(hw * 0.15, hh * 0.06); c.lineTo(hw, hh);
        break;
      case 'S':
        c.moveTo(hw, -hh * 0.58);
        c.arcTo(hw, -hh, 0, -hh, r * 0.9);
        c.arcTo(-hw, -hh, -hw, -hh * 0.5, r * 0.9);
        c.bezierCurveTo(-hw, -hh * 0.02, hw, -hh * 0.02, hw, hh * 0.48);
        c.arcTo(hw, hh, 0, hh, r * 0.9);
        c.arcTo(-hw, hh, -hw, hh * 0.56, r * 0.9);
        break;
      case 'T':
        c.moveTo(-hw, -hh); c.lineTo(hw, -hh);
        c.moveTo(0, -hh); c.lineTo(0, hh);
        break;
      case 'U':
        c.moveTo(-hw, -hh); c.lineTo(-hw, hh - r);
        c.arcTo(-hw, hh, 0, hh, r);
        c.arcTo(hw, hh, hw, hh - r, r);
        c.lineTo(hw, -hh);
        break;
      case 'V':
        c.moveTo(-hw, -hh); c.lineTo(0, hh); c.lineTo(hw, -hh);
        break;
      case 'W':
        c.moveTo(-hw, -hh); c.lineTo(-hw * 0.5, hh); c.lineTo(0, -hh * 0.25); c.lineTo(hw * 0.5, hh); c.lineTo(hw, -hh);
        break;
      case 'X':
        c.moveTo(-hw, -hh); c.lineTo(hw, hh);
        c.moveTo(hw, -hh); c.lineTo(-hw, hh);
        break;
      case 'Y':
        c.moveTo(-hw, -hh); c.lineTo(0, hh * 0.04); c.lineTo(hw, -hh);
        c.moveTo(0, hh * 0.04); c.lineTo(0, hh);
        break;
      case 'Z':
        c.moveTo(-hw, -hh); c.lineTo(hw, -hh); c.lineTo(-hw, hh); c.lineTo(hw, hh);
        break;
      default:
        return false;
    }
    return true;
  };

  c.save();
  c.translate(cx, cy);
  c.lineWidth = sw;
  c.lineCap = 'butt';
  c.lineJoin = 'round';
  {
    c.save(); c.translate(-1.2, -1.2);
    if (trace()) { c.strokeStyle = 'rgba(255,255,255,0.35)'; c.stroke(); }
    c.restore();
    c.save(); c.translate(1.8, 2.0);
    if (trace()) { c.strokeStyle = 'rgba(0,0,0,0.28)'; c.stroke(); }
    c.restore();
  }
  if (trace()) {
    c.strokeStyle = color;
    c.stroke();
  }
  c.restore();
}

function drawFitCNChar(c, ch, cx, cy, targetW, targetH, fontFamily, color, embossDark, isKanji = false) {
  if (!ch || !ch.trim()) return;
  c.save();
  const basePx = 120;
  c.font = `${isKanji ? 700 : 400} ${basePx}px ${fontFamily}`;
  c.textAlign = 'center';
  c.textBaseline = 'alphabetic';
  const m = c.measureText(ch);
  const asc = m.actualBoundingBoxAscent || basePx * 0.78;
  const desc = m.actualBoundingBoxDescent || 0;
  const glyphH = Math.max(asc + desc, basePx * 0.5);
  const glyphW = Math.max((m.actualBoundingBoxLeft + m.actualBoundingBoxRight) || m.width, basePx * 0.25);
  const sy = targetH / glyphH;
  let finalSx;
  if (isKanji) {
    // Condense square kanji smoothly to ~46mm width without crushing vertical strokes
    finalSx = Math.min(sy * 0.68, targetW / glyphW);
  } else {
    // Keep authentic CN-platechar.ttf stroke proportions (no horizontal bloat!)
    finalSx = Math.min(sy * 0.96, targetW / glyphW);
  }
  const midYOffset = (asc - desc) / 2;

  c.translate(cx, cy);
  c.scale(finalSx, sy);
  {
    c.fillStyle = embossDark ? 'rgba(255,255,255,0.28)' : 'rgba(255,255,255,0.45)';
    c.fillText(ch, -1.2 / finalSx, midYOffset - 1.4 / sy);
    c.fillStyle = 'rgba(0,0,0,0.30)';
    c.fillText(ch, 1.8 / finalSx, midYOffset + 2.0 / sy);
  }
  c.fillStyle = color;
  c.fillText(ch, 0, midYOffset);
  if (isKanji) {
    // Light stroke compensation so kanji weight matches GA 36-2018 (~7.8mm) without looking bloated
    c.lineWidth = 1.4;
    c.lineJoin = 'round';
    c.strokeStyle = color;
    c.strokeText(ch, 0, midYOffset);
  }
  c.restore();
}

function drawCNGreenEmblem(c, cx, cy, r, soft) {
  c.save();
  // Outer ring
  c.beginPath();
  c.arc(cx, cy, r, 0, Math.PI * 2);
  c.fillStyle = '#ffffff';
  c.fill();
  c.clip();
  // Left colored semicircle (softened or vivid EV gradient)
  const g = c.createLinearGradient(cx - r, cy - r, cx, cy + r);
  if (soft) {
    g.addColorStop(0, '#d98a6c');
    g.addColorStop(0.5, '#7abf95');
    g.addColorStop(1, '#6aa6c8');
  } else {
    g.addColorStop(0, '#e85d3f');
    g.addColorStop(0.5, '#2bb85c');
    g.addColorStop(1, '#2585d8');
  }
  c.fillStyle = g;
  c.fillRect(cx - r, cy - r, r * 1.05, r * 2);
  // Stylized E-plug icon inside
  c.strokeStyle = soft ? '#263830' : '#14241c';
  c.lineWidth = r * 0.22;
  c.lineCap = 'round';
  c.beginPath();
  c.arc(cx + r * 0.08, cy, r * 0.45, Math.PI * 0.32, Math.PI * 1.68);
  c.stroke();
  c.beginPath();
  c.moveTo(cx - r * 0.25, cy);
  c.lineTo(cx + r * 0.32, cy);
  c.stroke();
  c.restore();
  c.beginPath();
  c.arc(cx, cy, r, 0, Math.PI * 2);
  c.strokeStyle = 'rgba(30,45,38,0.32)';
  c.lineWidth = 1.6;
  c.stroke();
}


  return function(ctx,x,y,w,h,text) {
    const s=String(text||'').replace(/[\s·•.\-]/g,'').toUpperCase();
    if(!/^[\u3400-\u9fff][A-HJ-NP-Z][A-HJ-NP-Z0-9]{6}$/.test(s)) return false;
    const v={prov:s[0], city:s[1], num:s.slice(2)};
    const W=1440,H=420,radius=H*.085;
    ctx.save();
    try {
      ctx.translate(x,y);
      ctx.scale(w/W,h/H);
      cnRoundRect(ctx,0,0,W,H,radius);
      ctx.clip();
      const mm = W / 480;
      const g = ctx.createLinearGradient(0, 0, 0, H);
        g.addColorStop(0, '#F8FBF9');
        g.addColorStop(0.28, '#ECF7F0');
        g.addColorStop(1, '#7EC69B');
      ctx.fillStyle = g;
      ctx.fillRect(0, 0, W, H);

      // EV E-plug emblem (center x=140mm, radius 9.5mm)
      const cy = H * 0.505;
      drawCNGreenEmblem(ctx, 140 * mm, cy, 9.5 * mm, true);

      cnRoundRect(ctx, 8, 8, W - 16, H - 16, radius * 0.72);
      ctx.strokeStyle = 'rgba(28,42,34,0.48)';
      ctx.lineWidth = 3.5;
      ctx.stroke();

      const txtCol = '#161E1A';
      // GA 36-2018 新能源绿牌（附录B 精确几何矢量字形：细匀等粗、D 左右出头、1 带底横、8/0/3/6/9 直边圆角）
      drawFitCNChar(ctx, v.prov, 37 * mm, cy, 44 * mm, 86 * mm, '"Noto Sans SC", "CN-Plate-Ch", sans-serif', txtCol, true, true);
      drawGA36EVChar(ctx, v.city, 93 * mm, cy, 43 * mm, 88 * mm, txtCol);

      const chars = (v.num || '').padEnd(6, ' ').slice(0, 6).split('');
      chars.forEach((ch, idx) => {
        drawGA36EVChar(ctx, ch, (186 + idx * 51.8) * mm, cy, 41.5 * mm, 88 * mm, txtCol);
      });
      const c = ctx;
      const slotW = 16 * mm, slotH = 5.5 * mm;
      const xs = [W * 0.255, W * 0.745];
      const ys = [13 * mm, H - 13 * mm];
      xs.forEach(x => ys.forEach(y => {
        c.save();
        cnRoundRect(c, x - slotW/2, y - slotH/2, slotW, slotH, slotH/2);
        c.fillStyle = 'rgba(20,25,30,0.42)';
        c.fill();
        c.strokeStyle = 'rgba(255,255,255,0.55)';
        c.lineWidth = 1.4;
        c.stroke();
        c.restore();
      }));
    } finally {
      ctx.restore();
    }
    return true;
  };
})();

 function cnFont(px,heavy){return (heavy?'700 ':'400 ')+px+'px "PingFang SC","Noto Sans CJK SC","Noto Sans SC","Microsoft YaHei","Heiti SC",sans-serif';}
 function cnRoundRect(c,x,y,w,h,r){c.beginPath();c.moveTo(x+r,y);c.arcTo(x+w,y,x+w,y+h,r);c.arcTo(x+w,y+h,x,y+h,r);c.arcTo(x,y+h,x,y,r);c.arcTo(x,y,x+w,y,r);c.closePath();}
 // one glyph fitted into target box (system font, horizontally condensed to the GA 36-2018 cell)
 function cnChar(c,ch,cx,cy,tw,th,color,heavy){
  if(!ch||!ch.trim())return;
  c.save();
  const B=140;c.font=cnFont(B,heavy);c.textAlign='center';c.textBaseline='alphabetic';
  const m=c.measureText(ch);
  const asc=m.actualBoundingBoxAscent||B*.8,desc=m.actualBoundingBoxDescent||0;
  const gh=Math.max(asc+desc,B*.5),gw=Math.max((m.actualBoundingBoxLeft+m.actualBoundingBoxRight)||m.width,B*.25);
  const sy=th/gh,sx=Math.min(sy,tw/gw),mid=(asc-desc)/2;
  c.translate(cx,cy);c.scale(sx,sy);
  c.fillStyle=color;c.fillText(ch,0,mid);
  {c.lineWidth=B*(heavy ? .045 : .020);c.lineJoin='round';c.lineCap='round';c.strokeStyle=color;c.strokeText(ch,0,mid);}
  c.restore();
 }
 function cnGreenEmblem(c,cx,cy,r){
  c.save();c.beginPath();c.arc(cx,cy,r,0,Math.PI*2);c.fillStyle='#ffffff';c.fill();c.clip();
  const g=c.createLinearGradient(cx-r,cy-r,cx,cy+r);
  g.addColorStop(0,'#d98a6c');g.addColorStop(.5,'#7abf95');g.addColorStop(1,'#6aa6c8');
  c.fillStyle=g;c.fillRect(cx-r,cy-r,r*1.05,r*2);
  c.strokeStyle='#263830';c.lineWidth=r*.22;c.lineCap='round';
  c.beginPath();c.arc(cx+r*.08,cy,r*.45,Math.PI*.32,Math.PI*1.68);c.stroke();
  c.beginPath();c.moveTo(cx-r*.25,cy);c.lineTo(cx+r*.32,cy);c.stroke();
  c.restore();
  c.beginPath();c.arc(cx,cy,r,0,Math.PI*2);c.strokeStyle='rgba(30,45,38,0.32)';c.lineWidth=r*.17;c.stroke();
 }
 // Chinese plates only (GA 36-2018 layout: blue 440x140, green 480x140); blue = vivid retro-reflective blue, green = soft sage
 // 12-19: rounded metal-plate outline (corner clip, transparent corners via opacityMap alpha), fuller stamped glyphs, 4 seal screws
 function drawCNPlate(g,W,H,text,green){
  if(green && paintVectorGreen(g,0,0,W,H,text))return;
  const mm=W/(green?480:440),cy=H*.505;
  const outerRad=Math.min(W,H)*.095;
  g.save();
  cnRoundRect(g,0,0,W,H,outerRad);g.clip();
  const bg=g.createLinearGradient(0,0,0,H);
  if(green){bg.addColorStop(0,'#EFF7F1');bg.addColorStop(.5,'#D9ECE0');bg.addColorStop(1,'#80C49E');}
  else{bg.addColorStop(0,'#1360C4');bg.addColorStop(1,'#0B4CA6');}
  g.fillStyle=bg;g.fillRect(0,0,W,H);
  const rad=Math.min(W,H)*.085,inset=(green?4.5:5.6)*mm;
  g.save();cnRoundRect(g,inset,inset,W-inset*2,H-inset*2,rad*.72);
  g.strokeStyle=green?'rgba(28,42,34,0.48)':'rgba(255,255,255,0.92)';g.lineWidth=(green?1.95:2.3)*mm;g.stroke();g.restore();
  const col=green?'#1A241E':'#FFFFFF';
  const s=String(text||'').replace(/[\s·•.\-]/g,'').toUpperCase();
  if(s){
   let prov='',city='',num=s;
   if(s.length>=7){prov=s.charAt(0);city=s.charAt(1);num=s.slice(2);}
   if(!prov){cnChar(g,num,W/2,cy,W*.88,H*.72,col,green);}
   else{
    if(num.length>(green?6:5))num=num.slice(0,green?6:5);
    if(green){
     cnGreenEmblem(g,140*mm,cy,9.5*mm);
     cnChar(g,prov,37*mm,cy,44*mm,80*mm,col,true);
     cnChar(g,city,93*mm,cy,43*mm,82*mm,col,true);
     for(let i=0;i<num.length;i++)cnChar(g,num.charAt(i),(186+i*51.8)*mm,cy,41.5*mm,82*mm,col,true);
    }else{
     cnChar(g,prov,37*mm,cy,46*mm,80*mm,col,false);
     cnChar(g,city,96*mm,cy,45*mm,82*mm,col,false);
     g.beginPath();g.arc(136*mm,cy,5.8*mm,0,Math.PI*2);g.fillStyle=col;g.fill();
     for(let i=0;i<num.length;i++)cnChar(g,num.charAt(i),(176+i*56.5)*mm,cy,45*mm,82*mm,col,false);
    }
   }
  }
  // 4 minimal seal screw caps
  const xs=[110*mm,(green?370:330)*mm],ys=[16*mm,H-16*mm];
  for(const sx of xs)for(const sy of ys){
   g.beginPath();g.arc(sx,sy,4.2*mm,0,Math.PI*2);
   g.fillStyle=green?'rgba(40,56,48,0.32)':'rgba(230,238,248,0.55)';g.fill();
   g.strokeStyle='rgba(0,0,0,0.28)';g.lineWidth=0.6*mm;g.stroke();
  }
  g.restore();
  // thin dark edge = plate thickness
  g.save();cnRoundRect(g,.7*mm,.7*mm,W-1.4*mm,H-1.4*mm,outerRad);
  g.strokeStyle='rgba(10,18,28,0.45)';g.lineWidth=1.4*mm;g.stroke();g.restore();
 }
 function plateArtHeight(green){return Math.round(1024*(green?140/480:140/440));}
 function drawNewPlate(text,green){
  const key=green?'g':'b';
  // POT 1024x512 canvas (WebGL1 needs power-of-two textures for mipmaps); plate drawn in the top band
  if(!newPlateCanvas){newPlateCanvas=document.createElement('canvas');newPlateCanvas.width=1024;newPlateCanvas.height=512;}
  if(newPlateLook!==key||!newPlateTex){
   if(newPlateTex&&newPlateTex.destroy)newPlateTex.destroy();
   newPlateTex=new pc.Texture(app.graphicsDevice,{name:'CocoKey plate',mipmaps:true,flipY:true,minFilter:pc.FILTER_LINEAR_MIPMAP_LINEAR,magFilter:pc.FILTER_LINEAR,anisotropy:Math.max(1,Math.min(8,app.graphicsDevice.maxAnisotropy||1)),addressU:pc.ADDRESS_CLAMP_TO_EDGE,addressV:pc.ADDRESS_CLAMP_TO_EDGE});
   newPlateLook=key;
  }
  newPlateArtH=plateArtHeight(green);
  const g=newPlateCanvas.getContext('2d');
  g.setTransform(1,0,0,1,0,0);g.clearRect(0,0,1024,512);
  g.save();drawCNPlate(g,1024,newPlateArtH,text,green);g.restore();
  newPlateTex.setSource(newPlateCanvas);
 }
 function buildNewPlates(A){
  anchorInfo=A||null;
  if(!A)return;
  hideOrigPlateMeshes(A);
  const list={};
  for(const side of['front','rear']){
   const a=A[side];if(!a||!a.center||!a.normal)continue;
   const part=findPartEntity(a.part);if(!part)continue;
   if(!newPlateMat){
    newPlateMat=new pc.StandardMaterial();newPlateMat.name='CocoKey plate';
    newPlateMat.useLighting=true;newPlateMat.useTonemap=true;newPlateMat.useGammaTonemap=true;newPlateMat.useSkybox=true;newPlateMat.useFog=false;
    newPlateMat.diffuse=new pc.Color(1,1,1);newPlateMat.emissive=new pc.Color(1,1,1);newPlateMat.emissiveIntensity=0.58;   // 受控自发光：模拟反光膜，阴影里不压黑、也不像纯 unlit 过曝
    newPlateMat.useMetalness=true;newPlateMat.metalness=0.05;newPlateMat.gloss=0.35;
    newPlateMat.opacityMapChannel='a';newPlateMat.blendType=pc.BLEND_NORMAL;newPlateMat.depthWrite=false;
    newPlateMat.cull=pc.CULLFACE_NONE;newPlateMat.update();
   }
   const ent=new pc.Entity('CocoKeyPlate_'+side);
   ent.addComponent('render',{type:'plane',material:newPlateMat,castShadows:false,receiveShadows:false});
   ent.enabled=false;part.addChild(ent);
   const n=new pc.Vec3(a.normal[0],a.normal[1],a.normal[2]);if(n.length()<1e-4)n.set(0,0,side==='front'?1:-1);n.normalize();
   const up=new pc.Vec3(0,1,0),d=up.dot(n);up.set(-n.x*d,1-n.y*d,-n.z*d);if(up.length()<1e-4)up.set(0,0,1);up.normalize();
   const r=vcross(up,n);   // right as seen from outside
   const y=vcross(up,r);   // = -n: plane geometry's +Y (double-sided, unlit material)
   ent.setLocalRotation(quatFromBasis(r,y,up));  // local +Z (canvas top) -> plate "up"; local +X -> right
   list[side]={ent:ent,anchor:a,up:up,n:n};
  }
  newPlates=list;
 }
 function layoutNewPlates(green,artH){
  if(!newPlates)return;
  for(const side of['front','rear']){
   const P=newPlates[side];if(!P)continue;
   const a=P.anchor,ratio=green?480/140:440/140;
   let ph=a.height,pw=ph*ratio;
   const maxW=(a.width||pw)*1.15;
   if(pw>maxW){pw=maxW;ph=pw/ratio;}
   const sz=pw*512/1024;                     // quad covers the whole 1024x512 texture (art = top band, full width)
   P.ent.setLocalScale(pw,1,sz);
   const cz=sz*(0.5-artH/1024),c=a.center,oo=(a.out||0)+0.0015;   // art centre at local z=+cz; 1.5 mm off the visible face
   P.ent.setLocalPosition(c[0]+P.n.x*oo-P.up.x*cz,c[1]+P.n.y*oo-P.up.y*cz,c[2]+P.n.z*oo-P.up.z*cz);
  }
 }
 function paintNewPlate(text){
  const green=pendingPlateColor==='green';
  if(!text){for(const k in newPlates){try{newPlates[k].ent.enabled=false;}catch(_){}}wake();return;}
  drawNewPlate(text,green);
  newPlateMat.diffuseMap=newPlateTex;newPlateMat.emissiveMap=newPlateTex;newPlateMat.opacityMap=newPlateTex;newPlateMat.update();
  layoutNewPlates(green,newPlateArtH);
  for(const k in newPlates){try{newPlates[k].ent.enabled=true;}catch(_){}}
  wake();
 }
 function applyPlate(text){
  if(!ready||!car)return;
  text=(text==null?'':String(text)).trim();
  const key=text+'|'+(pendingPlateColor||'');
  if(key===plateShown)return;
  if(!anchorTried){
   anchorTried=true;anchorsPending=true;plateShown=key;
   anchorsLoad().then(()=>{
    anchorsPending=false;
    try{
     let A=null;
     if(anchorsDoc){
      // real devices pass the installed model folder id with a content-hash suffix (<id>_<hex>, see CarLook.activeModel)
      A=anchorsDoc[PLATE_MODEL]||null;
      const baseId=PLATE_MODEL.replace(/_[0-9a-f]{8,}$/i,'');
      if(!A&&baseId&&baseId!==PLATE_MODEL)A=anchorsDoc[baseId]||null;
      if(!A&&baseId==='relive')A=anchorsDoc.relive06||null;
     }
     if(!A)A=runtimeAnchors();
     if(A)buildNewPlates(A);else anchorInfo=null;
    }catch(err){anchorInfo=null;try{console.warn('CocoKey plate init failed',err);}catch(_){}}
    plateShown=null;applyPlate(pendingPlate);
   });
   return;
  }
  plateShown=key;
  if(anchorsPending)return;                 // anchors still loading: re-applied on load
  if(anchorInfo){paintNewPlate(text);return;}
  plateShown=null;applyPlateUv(text);       // last resort: old UV repaint path
 }

 // ---- public API ----
 function applyParts(){
  if(!ready)return;
  const wp=perWin();
  for(let i=0;i<4;i++){
   const target=wp?wp[i]:WIN_POS[st.win];
   track('win'+i,target,.75);
  }
  const dp=st.open&&Array.isArray(st.open.d)&&st.open.d.length===4?st.open.d:null;
  for(let i=0;i<4;i++){
   if(tracks['door'+i])track('door'+i,dp&&dp[i]?1:0,1.4);
  }
  track('mirror',st.locked&&!drive?1:0,1.1);
  S.setRoof(wp?(st.open.r?1:0):st.win===2?1:0); if(S.states.trunk!==!!st.trunk)S.control('trunk',!!st.trunk);
  if(applyParts.dark!==st.dark){applyParts.dark=st.dark;S.setTheme(st.dark?'dark':'light');}
  wake();
 }
 // Lamps are on while the car is unlocked or the engine runs (remote start keeps the doors locked).
 const lit=()=>(!st.locked||st.engine)?1:0;
 async function blink(n,my){for(let i=0;i<n;i++){if(my!==seq)return false;light.blinkTo=1;wake();await sleep(330);light.blinkTo=0;wake();await sleep(330);}return my===seq;}
 window.Car={
  get ready(){return ready;}, get state(){return Object.assign({},st);},
  paintModel(on){if(S&&S.setPaintModel)S.setPaintModel(on);},
  wheel(g){if(S&&S.setWheel){S.setWheel(g);wake();}},
  // Sets states without any light show (initial sync, windows, sunroof, tailgate, theme).
  set(o,instant){const was=lit();Object.assign(st,o);if(lit()!==was)light.headTo=lit();applyParts();if(instant&&ready)jump();},
  // Unlock: indicators flash once, mirrors unfold, then the headlights come up slowly.
  async unlock(){const my=++seq;st.locked=false;applyParts();light.headTo=0;if(await blink(1,my)){light.headTo=1;wake();}},
  // Lock: indicators flash twice, lights go out, mirrors fold.
  async lock(){const my=++seq;st.locked=true;applyParts();light.headTo=0;if(await blink(2,my)&&lit()){light.headTo=1;wake();}},
  // Find: random 2-3 s wait, hazards twice, 1 s pause, twice again.
  async find(){const my=++seq;await sleep(2000+Math.random()*1000);if(!await blink(2,my))return;await sleep(670);await blink(2,my);},
  paints:[], paint(name){const b=[...document.querySelectorAll('.paint')].find(x=>x.getAttribute('aria-label')===name);if(b){b.click();wake();}else pendingPaint=name;},
  plate(text,color){pendingPlate=text==null?'':String(text);pendingPlateColor=color==null?'':String(color);if(ready)applyPlate(pendingPlate);},
  view(a,e,instant){view.ta=a;view.te=e;if(instant){view.a=a;view.e=e;}wake();},
  driveIn(){driveIn();},
  // opening move chosen in the app: 'drive' = drives in and brakes, 'orbit' = the camera settles from higher and wider
  intro(mode){if(!ready)return;if(mode==='orbit'){view.a=view.ta+26;view.e=Math.min(84,view.te+17);intro=true;wake();}else if(st.dark)cinema();else driveIn();},   // one 'drive' intro: 光影入场 on the dark theme, plain drive-in on the light one
  debug:{light,tracks,jump:()=>jump()}
 };

 addEventListener('car-ready',()=>{try{
  S=window.CarScene; pc=window.pc; app=S.app; cam=S.camera; car=S.car;
  // model specific names and numbers: assets/<model>/rig.json (see its _doc)
  const R=S.rig,L=R.lamps,re=s=>s?new RegExp(s):/(?!)/,partOf=code=>code?car.children.find(p=>p.name.includes('_'+code+'.')):null;
  cam.camera.fov=FOV;
  // The demo's own orbit handlers are replaced: full 360 degrees, never below the floor.
  host.onpointerdown=host.onpointermove=host.onpointerup=host.onpointercancel=host.onlostpointercapture=null;
  let drag=null;
  host.addEventListener('pointerdown',e=>{if(drag)return;intro=false;try{host.setPointerCapture(e.pointerId);}catch(_){}drag={id:e.pointerId,x:e.clientX,y:e.clientY,a:view.ta,e:view.te};});
  host.addEventListener('pointermove',e=>{if(!drag||drag.id!==e.pointerId)return;view.ta=drag.a-(e.clientX-drag.x)*.45;view.te=Math.max(2,Math.min(84,drag.e+(e.clientY-drag.y)*.32));wake();});
  const up=e=>{if(drag&&drag.id===e.pointerId)drag=null;};
  host.addEventListener('pointerup',up);host.addEventListener('pointercancel',up);
  host.addEventListener('wheel',e=>e.stopImmediatePropagation(),{capture:true,passive:true});   // no zoom

  // Ground shadow: a soft footprint under the car so it reads as parked.
  const old=app.root.findByName('Contact shadow'); if(old)old.enabled=false;
  const cv=document.createElement('canvas');cv.width=cv.height=256;const g=cv.getContext('2d');
  g.filter='blur(16px)';g.fillStyle='rgba(0,0,0,.95)';g.beginPath();g.roundRect(64,34,128,188,34);g.fill();
  g.filter='blur(30px)';g.fillStyle='rgba(0,0,0,.5)';g.beginPath();g.roundRect(50,22,156,212,40);g.fill();
  const tex=new pc.Texture(app.graphicsDevice,{mipmaps:false});tex.setSource(cv);
  const sm=new pc.StandardMaterial();sm.useLighting=false;sm.diffuse=new pc.Color(0,0,0);sm.opacityMap=tex;sm.opacityMapChannel='a';sm.blendType=pc.BLEND_NORMAL;sm.depthWrite=false;sm.update();
  const sh=new pc.Entity('Parked shadow');sh.addComponent('render',{type:'plane',material:sm,castShadows:false,receiveShadows:false});
  sh.setLocalScale(S.size.x*1.85,1,S.size.z*1.33);sh.setPosition(0,.004,0);app.root.addChild(sh);
  // Charging: a soft green pool of light on the ground around the car, breathing slowly. Drawn before the
  // parked shadow, so the shadow keeps the middle dark and the green shows around the body.
  const cgCv=document.createElement('canvas');cgCv.width=cgCv.height=256;const cgX=cgCv.getContext('2d');
  const cgRg=cgX.createRadialGradient(128,128,8,128,128,127);cgRg.addColorStop(0,'rgba(0,0,0,1)');cgRg.addColorStop(.55,'rgba(0,0,0,.72)');cgRg.addColorStop(1,'rgba(0,0,0,0)');
  cgX.fillStyle=cgRg;cgX.fillRect(0,0,256,256);
  const cgTex=new pc.Texture(app.graphicsDevice,{mipmaps:false});cgTex.setSource(cgCv);
  const cgM=new pc.StandardMaterial();cgM.useLighting=false;cgM.useSkybox=false;cgM.useFog=false;cgM.useTonemap=false;cgM.diffuse=new pc.Color(0,0,0);cgM.emissive=new pc.Color(.3,1,.5);
  cgM.opacityMap=cgTex;cgM.opacityMapChannel='a';cgM.opacity=0;cgM.blendType=pc.BLEND_NORMAL;cgM.depthWrite=false;cgM.update();
  const cgGlow=new pc.Entity('Charge glow');cgGlow.addComponent('render',{type:'plane',material:cgM,castShadows:false,receiveShadows:false});
  for(const mi of cgGlow.render.meshInstances)mi.calculateSortDistance=()=>1e4;
  cgGlow.setLocalScale(S.size.x*2.7,1,S.size.z*1.6);cgGlow.setPosition(0,.002,0);cgGlow.enabled=false;app.root.addChild(cgGlow);
  let chg=0,chgT=0,cgRed=false;const BREATH=5.2;   // seconds per breath: slow on purpose

  base=car.getLocalPosition().clone();baseR=car.getLocalEulerAngles().clone();
  // Lamps. Front: the two slanted bars (FLight01) are DRL and indicator; the lower block holds the projector
  // headlamps (FLight02); the long thin tail along the fender is black trim and stays dark. Rear: BLight01 = tail (red), BLight03 = indicator.
  const LATE=()=>-2e4,dk=()=>st.dark?1:cine?cine.n:0;   // LATE: drawn after the intro veil, so lamps stay bright on a darkened body
  const groups={head:[],pick:[],tail:[],ind:[],mirror:[],tglass:[],stop:[]},glows={head:[],pick:[],tail:[],ind:[],mirror:[],tglass:[],stop:[]};
  const byNode={};for(const m of meshesOf(car))byNode[m.node.name]=m;
  for(const m of meshesOf(car)){const n=m.material.name;
   const k=n===L.head?'head':n===L.pick?'pick':n===L.tail||(L.tailTrim&&n===L.tailTrim.material&&re(L.tailTrim.nodeRe).test(m.node.name))?'tail':n===L.indicator?'ind':n===L.mirror?'mirror':null;
   if(!k)continue;m.material=m.material.clone();groups[k].push(m.material);}
  // Lens covers. The model ships them as a 62 % grey (front) / 50 % dark red (rear) film, which greys out whatever is lit behind them.
  // Front: clear dark-tinted glass. Rear: the red lens itself glows with the tail lamps.
  // Both become glossy glass that mirrors the surroundings like the windows do, over a black housing, so an unlit lamp reads as dark glass instead of grey.
  const win=meshesOf(car).find(m=>m.material.name===R.finishes.reflectionGlass),G=k=>+(Q.get(k)||{fg:.22,bg:.22,bd:.06,hs:.05,rh:.26,lr:.14}[k]);
  function glassy(mat,r,g,b,op){mat.diffuse=new pc.Color(r,g,b);mat.opacity=op;mat.blendType=pc.BLEND_NORMAL;mat.depthWrite=false;mat.opacityFadesSpecular=false;
   mat.useMetalness=false;mat.specular=new pc.Color(.9,.9,.9);mat.gloss=96;mat.shininess=96;
   if(win){const w=win.material;mat.cubeMap=w.cubeMap;mat.sphereMap=w.sphereMap;mat.reflectivity=(w.reflectivity||1)*G('lr');}mat.update();}
  const housing=new Set(),rearHousing=[];   // front lamps sit in a black housing, the tail lamp's inside is silver-grey
  for(const m of meshesOf(car)){const n=m.material.name;
   if((L.housing||[]).includes(n)){if(m.aabb.center.z<0){m.material=m.material.clone();rearHousing.push(m.material);}else housing.add(m.material);continue;}
   if(n!==L.frontLens&&n!==L.rearLens)continue;m.material=m.material.clone();
   if(n===L.frontLens)glassy(m.material,.02,.02,.025,G('fg'));
   else{glassy(m.material,G('bd'),.02,.02,G('bg'));(m.node.name!==L.stopNode?groups.tglass:groups.stop).push(m.material);}}   // stopNode = high-mount stop lamp, dark unless braking
  for(const mat of housing){mat.diffuse=new pc.Color(G('hs'),G('hs'),G('hs'));mat.update();}
  for(const mat of rearHousing){mat.diffuse=new pc.Color(G('rh'),G('rh'),G('rh')*1.03);mat.update();}
  // Unlit, as on the real car: clear glass over silver light guides and chrome letters, with only the top strip red.
  for(const mat of groups.ind)mat.diffuse=new pc.Color(.72,.72,.75);
  for(const mat of groups.tail)mat.diffuse=Math.abs(mat.diffuse.r-mat.diffuse.g)<.05?new pc.Color(.8,.8,.82):new pc.Color(.62,.05,.07);
  // world-space vertices of a mesh
  function verts(m){const P=[];m.mesh.getPositions(P);const w=m.node.getWorldTransform(),v=new pc.Vec3(),o=new pc.Vec3(),W=new Float32Array(P.length);
   for(let i=0;i<P.length;i+=3){v.set(P[i],P[i+1],P[i+2]);w.transformPoint(v,o);W[i]=o.x;W[i+1]=o.y;W[i+2]=o.z;}return {P,W};}
  // bounds of one side (sx=1 left, -1 right) of a mesh that spans both sides
  function sideBox(m,sx){const {W}=verts(m),mn=[9,9,9],mx=[-9,-9,-9];for(let i=0;i<W.length;i+=3){if(W[i]*sx<=0)continue;for(let j=0;j<3;j++){mn[j]=Math.min(mn[j],W[i+j]);mx[j]=Math.max(mx[j],W[i+j]);}}return {mn,mx,c:mn.map((v,j)=>(v+mx[j])/2)};}
  // Emissive copy of the part of a mesh whose triangles pass keep(cx,cy,cz): lights exactly that surface.
  function overlay(k,m,keep,gain){const {P,W}=verts(m),I=[],O=[];m.mesh.getIndices(I);
   for(let i=0;i<I.length;i+=3){const a=I[i]*3,b=I[i+1]*3,c=I[i+2]*3;if(keep((W[a]+W[b]+W[c])/3,(W[a+1]+W[b+1]+W[c+1])/3,(W[a+2]+W[b+2]+W[c+2])/3))O.push(I[i],I[i+1],I[i+2]);}
   if(!O.length)return;const mesh=new pc.Mesh(app.graphicsDevice);mesh.setPositions(P);mesh.setIndices(O);mesh.update();
   const mat=new pc.StandardMaterial();mat.useLighting=false;mat.useFog=false;mat.diffuse=new pc.Color(0,0,0);mat.cull=pc.CULLFACE_NONE;mat.depthBias=-2;mat.slopeDepthBias=-2;mat.blendType=pc.BLEND_ADDITIVE;mat.depthWrite=false;mat.update();
   const omi=new pc.MeshInstance(mesh,mat);omi.calculateSortDistance=LATE;const e=new pc.Entity('lamp overlay '+k);m.node.addChild(e);e.addComponent('render',{meshInstances:[omi],castShadows:false,receiveShadows:false});e.enabled=false;
   glows[k].push({e,m:mat,gain,flat:true});}
  if(byNode[L.pickNode])overlay('pick',byNode[L.pickNode],()=>true,+(Q.get('pg')||1.5));   // the two slanted bars light up as a whole
  const last={};
  function lamp(k,c,i){const key=c.map(v=>v.toFixed(2))+'|'+i.toFixed(2)+'|'+dk().toFixed(2);if(last[k]===key)return;last[k]=key;
   for(const mat of groups[k]){mat.emissive=new pc.Color(c[0],c[1],c[2]);mat.emissiveIntensity=Math.max(.01,i);mat.update();}
   for(const gl of glows[k]){gl.e.enabled=i>.03;gl.m.emissive=new pc.Color(c[0],c[1],c[2]);const env=gl.flat?1:.35+.65*dk();gl.m.emissiveIntensity=i*gl.gain*env;gl.m.update();
    if(!gl.flat){const sz=gl.size*(1+(gl.night-1)*dk())*(.6+.4*Math.min(1,i/2));gl.e.setLocalScale(sz,1,sz);}}}
  const mix=(a,b,t)=>a.map((v,i)=>v+(b[i]-v)*t);
  function lamps(){const h=light.head,b=light.blink;
   lamp('head',WHITE,h*2.4);
   lamp('pick',b>.5?AMBER:WHITE,b>.5?b*3:h*2.2*(1-b*2));      // never a white/amber blend: DRL goes out, amber comes on
   {const v=G('rh')*(1-.8*Math.min(1,h));if(lamps.rh!==v){lamps.rh=v;for(const mat of rearHousing){mat.diffuse=new pc.Color(v,v,v*1.03);mat.update();}}}   // lit, the inside of the tail lamp falls dark behind the glow
   const br=light.brake;   // braking: tail lamps brighter, the red lens itself glows and the high-mount stop lamp comes on
   lamp('tail',RED,Math.max(h*+(Q.get('tl')||5),br*8));lamp('tglass',RED,Math.max(h*+(Q.get('tg')||.15),br*.9));lamp('stop',RED,br*2.5);
   lamp('ind',b>.5?AMBER:HOT,b>.5?b*3.5:h*+(Q.get('il')||5)*(1-b*2));   // the segment blocks are the hottest part of the tail lamp and read orange
   lamp('mirror',AMBER,b*3.5);}
  const beam=car.findByName('Headlight ground beams');
  // Glow sprites: small additive camera-facing discs placed from the lamp meshes' own bounds.
  const gcv=document.createElement('canvas');gcv.width=gcv.height=128;const gx=gcv.getContext('2d'),rg=gx.createRadialGradient(64,64,0,64,64,64);
  gx.fillStyle='#000';gx.fillRect(0,0,128,128);rg.addColorStop(0,'rgb(150,150,150)');rg.addColorStop(.2,'rgb(70,70,70)');rg.addColorStop(.5,'rgb(18,18,18)');rg.addColorStop(1,'rgb(0,0,0)');gx.fillStyle=rg;gx.fillRect(0,0,128,128);
  const gtex=new pc.Texture(app.graphicsDevice,{mipmaps:false});gtex.setSource(gcv);
  function glow(k,x,y,z,size,gain,night,tex,list){const m=new pc.StandardMaterial();m.useLighting=false;m.useFog=false;m.useTonemap=false;m.diffuse=new pc.Color(0,0,0);m.emissiveMap=tex||gtex;if(tex)m.depthTest=false;m.blendType=pc.BLEND_ADDITIVE;m.depthWrite=false;m.alphaWrite=false;m.cull=pc.CULLFACE_NONE;m.update();
   const e=new pc.Entity('glow '+k);e.addComponent('render',{type:'plane',material:m,castShadows:false,receiveShadows:false});e.setLocalScale(size,1,size);for(const mi of e.render.meshInstances)mi.calculateSortDistance=LATE;car.addChild(e);e.setPosition(x,y,z);e.enabled=false;const r={e,m,gain,size,night:night||1,p:new pc.Vec3(x,y,z)};(list||glows[k]).push(r);return r;}
  const GS=+(Q.get('gs')||1);
  // Lens flare for looking into a headlamp: a wide horizontal streak plus a few thin rays.
  const fcv=document.createElement('canvas');fcv.width=fcv.height=256;const fx=fcv.getContext('2d');fx.fillStyle='#000';fx.fillRect(0,0,256,256);fx.globalCompositeOperation='lighter';
  function ray(deg,len,thick,a){fx.save();fx.translate(128,128);fx.rotate(deg*Math.PI/180);fx.scale(len,thick);const g=fx.createRadialGradient(0,0,0,0,0,1);
   g.addColorStop(0,`rgba(255,255,255,${a})`);g.addColorStop(.25,`rgba(255,255,255,${a*.35})`);g.addColorStop(1,'rgba(255,255,255,0)');fx.fillStyle=g;fx.beginPath();fx.arc(0,0,1,0,7);fx.fill();fx.restore();}
  ray(0,126,5,.9);ray(0,70,12,.35);ray(90,56,3,.5);ray(34,62,2.2,.4);ray(-34,62,2.2,.4);ray(63,40,1.8,.3);ray(-63,40,1.8,.3);ray(0,34,34,.3);
  const ftex=new pc.Texture(app.graphicsDevice,{mipmaps:false});ftex.setSource(fcv);const flares=[];
  const beamMat=beam&&meshesOf(beam)[0]&&meshesOf(beam)[0].material,camDir=new pc.Vec3();if(beam)for(const mi of meshesOf(beam))mi.calculateSortDistance=LATE;
  // Headlamp light that depends on where you look from: halo and flare grow as the camera comes round to face the lamp; beams fade in on the ground.
  function flare(){const h=light.head,D=dk(),env=.35+.65*D,cp=cam.getPosition();
   for(const gl of glows.head){if(!gl.f)continue;camDir.sub2(cp,gl.e.getPosition()).normalize();const face=camDir.dot(gl.f),t=Math.min(1,Math.max(0,(face-.55)/.4)),f=t*t*(3-2*t);
    const sz=gl.size*(1+(gl.night-1)*D)*(.6+.4*h)*(1+1.6*f);gl.e.setLocalScale(sz,1,sz);gl.m.emissiveIntensity=h*2.4*gl.gain*env*(1+.8*f);gl.m.update();
    const on=h>.03&&f>.01;gl.fl.e.enabled=on;if(on){const fs=gl.fl.size*(.45+.55*f)*(.7+.3*D);gl.fl.e.setLocalScale(fs,1,fs);gl.fl.m.emissive=new pc.Color(WHITE[0],WHITE[1],WHITE[2]);gl.fl.m.emissiveIntensity=h*f*(.6+.9*D);gl.fl.m.update();}}
   if(beam){beam.enabled=h>.02;if(beamMat&&beam.enabled){beamMat.opacity=h*(.45+.55*D);beamMat.update();}}}
  for(const sx of [1,-1]){
   if(byNode[L.headNode]){const b=sideBox(byNode[L.headNode],sx);const g=glow('head',b.c[0],b.c[1],b.mx[2]+.02,.2*GS,.9,3);g.f=new pc.Vec3(sx*.1,.02,1).normalize();g.fl=glow('flare',b.c[0],b.c[1],b.mx[2]+.02,1.5*GS,1,1,ftex,flares);}
   if(R.mirrors&&R.mirrors.glow){const mg=R.mirrors.glow;glow('mirror',sx*mg[0],mg[1],mg[2],.1*GS,.6);}}

  // Window glass: squashed down onto the belt line (independent track per window so closing one never moves others).
  const glass=[];
  const glassRe=re(R.windows.glassRe);
  for(const code of R.doors||[]){const part=partOf(code);if(!part)continue;
   for(const m of meshesOf(part)){if(!glassRe.test(m.material.name))continue;
    const inv=m.node.parent.getWorldTransform().clone().invert(),down=inv.transformVector(new pc.Vec3(0,-1,0));
    const ax=['x','y','z'].reduce((a,b)=>Math.abs(down[a])>=Math.abs(down[b])?a:b);
    glass.push({i:R.doors.indexOf(code),m,node:m.node,anc:m.aabb.center.clone(),o:m.node.getLocalPosition().clone(),sc:m.node.getLocalScale().clone(),down,ax,drop:m.node.getPosition().y-(m.aabb.center.y-m.aabb.halfExtents.y)});}}
  for(let i=0;i<4;i++){
   const gw=glass.filter(w=>w.i===i);
   tracks['win'+i]={pos:0,to:0,speed:.75,apply(pos){for(const w of gw){const k=w.drop*pos,sc=w.sc.clone();sc[w.ax]*=Math.max(.001,1-pos);
    w.node.setLocalScale(sc);w.node.setLocalPosition(w.o.x+w.down.x*k,w.o.y+w.down.y*k,w.o.z+w.down.z*k);w.m.visible=pos<1;}}};
  }
  // ---- open doors / windows / trunk / hood / sunroof: a dot, a leader line and a label ----
  const doorMeta=[];
  {
   const W2L=car.getWorldTransform().clone().invert(),toL=v=>W2L.transformPoint(v,new pc.Vec3());
   const box=ms=>{let b=null;for(const m of ms){if(!b)b=m.aabb.clone();else b.add(m.aabb);}return b;};
   const all=box(car.children.filter(p=>/\.glb$/.test(p.name)).flatMap(meshesOf).filter(m=>m.visible)),cb=all.center,he=all.halfExtents;   // body only: not the ground beams
   const P={};   // key -> {a: anchor in entity space, n: outward normal in entity space, ent: optional Entity}

   (R.doors||[]).forEach((code,i)=>{const part=partOf(code);if(!part)return;
    const pm=meshesOf(part).filter(m=>new RegExp(R.paint.doorPanelRe,'i').test(m.material.name)),b=box(pm.length?pm:meshesOf(part));if(!b)return;
    const sx=Math.sign(b.center.x-cb.x)||1;
    const pInv=part.getWorldTransform().clone().invert();
    const toP=v=>pInv.transformPoint(v,new pc.Vec3()),toPN=v=>pInv.transformVector(v,new pc.Vec3()).normalize();
    P['d'+i]={ent:part,a:toP(new pc.Vec3(b.center.x+sx*b.halfExtents.x,b.center.y,b.center.z)),n:toPN(new pc.Vec3(sx,0,0))};
    const pms=meshesOf(part),g=glass.find(x=>pms.includes(x.m));
    if(g)P['w'+i]={ent:part,a:toP(new pc.Vec3(g.anc.x+sx*.05,g.anc.y,g.anc.z)),n:toPN(new pc.Vec3(sx,.3,0))};
    doorMeta.push({i,code,part,b,sx});});
   const tg=car.findByName('Tailgate actual hinge'),tb=tg&&box(meshesOf(tg));
   P.t={a:toL(tb?new pc.Vec3(tb.center.x,tb.center.y,tb.center.z-tb.halfExtents.z):new pc.Vec3(cb.x,cb.y+he.y*.2,cb.z-he.z)),n:new pc.Vec3(0,0,-1)};
   P.h={a:toL(new pc.Vec3(cb.x,cb.y+he.y*.12,cb.z+he.z*.62)),n:new pc.Vec3(0,1,.6)};
   const sr=R.roof&&car.children.find(p=>p.name.includes(R.roof.part)),sb=sr&&box(meshesOf(sr));
   P.r={a:toL(sb?new pc.Vec3(sb.center.x,sb.center.y+sb.halfExtents.y,sb.center.z):new pc.Vec3(cb.x,cb.y+he.y,cb.z)),n:new pc.Vec3(0,1,0)};
   const NAME={d0:'主驾门',d1:'副驾门',d2:'左后门',d3:'右后门',w0:'主驾车窗',w1:'副驾车窗',w2:'左后车窗',w3:'右后车窗',t:'尾门',h:'机盖',r:'天窗'};
   const cv=document.createElement('canvas');cv.style.cssText='position:absolute;inset:0;width:100%;height:100%;pointer-events:none;z-index:2';host.appendChild(cv);
   const cx=cv.getContext('2d');let shown=false;
   const items=()=>{const o=st.open,out=[];if(!o)return out;
    (o.d||[]).forEach((v,i)=>{if(v&&P['d'+i])out.push(['d'+i,NAME['d'+i]+'未关']);});
    (o.w||[]).forEach((v,i)=>{if(v>0&&P['w'+i])out.push(['w'+i,NAME['w'+i]+'未关']);});
    if(o.t)out.push(['t','尾门未关']);if(o.h)out.push(['h','机盖未关']);if(o.r)out.push(['r','天窗未关']);return out;};
   openFx=dt=>{
    const list=intro||drive||cine?[]:items();
    const dpr=window.devicePixelRatio||1,W=host.clientWidth,H=host.clientHeight;
    if(!list.length){if(shown){cx.clearRect(0,0,cv.width,cv.height);shown=false;}return false;}
    if(cv.width!==Math.round(W*dpr)||cv.height!==Math.round(H*dpr)){cv.width=Math.round(W*dpr);cv.height=Math.round(H*dpr);}
    cx.setTransform(dpr,0,0,dpr,0,0);cx.clearRect(0,0,W,H);shown=true;
    const M=car.getWorldTransform(),cpos=cam.getPosition();
    const midX=cam.camera.worldToScreen(car.getPosition(),new pc.Vec3()).x;
    const pts=[];
    for(const [k,text] of list){const p=P[k];const E=p.ent?p.ent.getWorldTransform():M;
     const wa=E.transformPoint(p.a,new pc.Vec3()),wn=E.transformVector(p.n,new pc.Vec3());
     const face=wn.dot(cpos.clone().sub(wa))>0,s=cam.camera.worldToScreen(wa,new pc.Vec3());
     pts.push({x:s.x,y:s.y,text,face,left:s.x<midX});}
    cx.font='600 11px system-ui,"PingFang SC","Microsoft YaHei",sans-serif';cx.textBaseline='middle';
    for(const side of [true,false]){const g=pts.filter(p=>p.left===side).sort((a,b)=>a.y-b.y);let last=-1e9;
     for(const p of g){p.ly=Math.max(p.y-22,last+22,14);p.ly=Math.min(p.ly,H-14);last=p.ly;}
     for(const p of g){const tw=cx.measureText(p.text).width+14,lx=p.face?(side?Math.max(6,p.x-46-tw):Math.min(W-6-tw,p.x+46)):(side?8:W-8-tw),ex=side?lx+tw:lx;
      cx.globalAlpha=p.face?1:.6;
      if(p.face){cx.strokeStyle='#ff4d4f';cx.lineWidth=1.2;cx.beginPath();cx.moveTo(p.x,p.y);cx.lineTo(side?ex+6:ex-6,p.ly);cx.lineTo(ex,p.ly);cx.stroke();
       cx.fillStyle='#ff4d4f';cx.beginPath();cx.arc(p.x,p.y,3.2,0,7);cx.fill();cx.globalAlpha=.35;cx.beginPath();cx.arc(p.x,p.y,6.5,0,7);cx.fill();cx.globalAlpha=1;}
      cx.fillStyle=st.dark?'rgba(22,24,28,.86)':'rgba(255,255,255,.94)';cx.beginPath();if(cx.roundRect)cx.roundRect(lx,p.ly-10,tw,20,10);else cx.rect(lx,p.ly-10,tw,20);cx.fill();
      cx.strokeStyle='rgba(255,77,79,.75)';cx.lineWidth=1;cx.stroke();cx.fillStyle=st.dark?'#fff':'#1f2329';cx.fillText(p.text,lx+7,p.ly+.5);}}
    cx.globalAlpha=1;return false;};
  }

  // Door mirrors: the small meshes sticking out of each front door, folded around a vertical hinge at their inner edge.
  // Plastic01_BK_EXT (LFDoor_EXT_9 / RFDoor_EXT_10) merges the lower door cladding, fixed mirror base and moving mirror bezel/housing,
  // so split out its moving mirror-head triangle components rather than filtering only by whole-mesh aabb.
  const MR=R.mirrors||{doors:[]},MH=MR.head||{},MF=MR.foot||{},MX=MR.reach||{};
  const isMirrorBox=b=>Math.abs(b.center.x)>MH.minX&&b.halfExtents.y<MH.maxHalfY&&b.center.y>MH.minY;
  function splitMirror(m){
   const I=[],P=[];if(!m.mesh.vertexBuffer||!m.mesh.getIndices(I)||!I.length||!m.mesh.getPositions(P))return null;
   const elems=m.mesh.vertexBuffer.getFormat().elements.map(el=>{const arr=[];m.mesh.getVertexStream(el.name,arr);return {el,arr};});
   const {W}=verts(m),nt=I.length/3,par=new Int32Array(nt),vtri=new Map();
   for(let t=0;t<nt;t++)par[t]=t;
   const find=x=>{while(par[x]!==x)x=par[x]=par[par[x]];return x;};
   const unite=(a,b)=>{a=find(a);b=find(b);if(a!==b)par[b]=a;};
   for(let t=0;t<nt;t++)for(let k=0;k<3;k++){const v=I[t*3+k]*3;
    const key=Math.round(P[v]*1e3)+','+Math.round(P[v+1]*1e3)+','+Math.round(P[v+2]*1e3);
    const prev=vtri.get(key);if(prev!==undefined)unite(prev,t);else vtri.set(key,t);}
   const boxes=new Map();
   for(let t=0;t<nt;t++){const r=find(t);let b=boxes.get(r);if(!b){b={mn:[9,9,9],mx:[-9,-9,-9]};boxes.set(r,b);}
    for(let k=0;k<3;k++){const v=I[t*3+k]*3;for(let j=0;j<3;j++){b.mn[j]=Math.min(b.mn[j],W[v+j]);b.mx[j]=Math.max(b.mx[j],W[v+j]);}}}
   const moveComp=new Set();
   for(const [r,b] of boxes){const cx=(b.mn[0]+b.mx[0])/2,cy=(b.mn[1]+b.mx[1])/2,hy=(b.mx[1]-b.mn[1])/2;
    // head pieces, plus the small foot cup next to it (open on top, the head hides it only while unfolded)
    if(isMirrorBox({center:{x:cx,y:cy},halfExtents:{y:hy}})||(Math.abs(cx)>MF.minX&&cy>MF.minY&&hy<MF.maxHalfY))moveComp.add(r);}
   if(!moveComp.size)return null;
   const stayIdx=[],moveIdx=[];
   for(let t=0;t<nt;t++)(moveComp.has(find(t))?moveIdx:stayIdx).push(I[t*3],I[t*3+1],I[t*3+2]);
   if(!stayIdx.length)return null;
   const compact=idx=>{const map=new Map(),oI=[],outs=elems.map(()=>[]);
    for(const vi of idx){let ni=map.get(vi);if(ni===undefined){ni=map.size;map.set(vi,ni);
     for(let s=0;s<elems.length;s++){const k=elems[s].el.numComponents,a=elems[s].arr,o=outs[s];for(let j=0;j<k;j++)o.push(a[vi*k+j]);}}
     oI.push(ni);}
    const mesh=new pc.Mesh(app.graphicsDevice);
    for(let s=0;s<elems.length;s++){const {name,numComponents,dataType,normalize,asInt}=elems[s].el;
     mesh.setVertexStream(name,outs[s],numComponents,undefined,dataType,normalize,asInt);}
    mesh.setIndices(oI);mesh.update();return mesh;};
   m.mesh=compact(stayIdx);
   // the fixed mirror foot is an open cup the head normally covers; once folded you look into it, so draw both faces
   {const mat=m.material.clone();mat.cull=pc.CULLFACE_NONE;mat.update();m.material=mat;}
   const e=new pc.Entity(m.node.name+' mirror');m.node.parent.addChild(e);
   e.setLocalPosition(m.node.getLocalPosition());e.setLocalRotation(m.node.getLocalRotation());e.setLocalScale(m.node.getLocalScale());
   const mi=new pc.MeshInstance(compact(moveIdx),m.material);
   e.addComponent('render',{meshInstances:[mi],castShadows:false,receiveShadows:false});
   return e.render.meshInstances[0];
  }
  const hinges=[];
  for(const code of MR.doors||[]){const part=partOf(code);if(!part)continue;
   const ms=[];
   for(const m of meshesOf(part)){
    if(isMirrorBox(m.aabb)){ms.push(m);continue;}
    if(Math.abs(m.aabb.center.x)+m.aabb.halfExtents.x>MX.x&&m.aabb.center.y+m.aabb.halfExtents.y>MX.y){const sm=splitMirror(m);if(sm)ms.push(sm);}
   }
   if(!ms.length)continue;
   let box=ms[0].aabb.clone();ms.forEach(m=>box.add(m.aabb));const side=box.center.x>0?1:-1;
   const parent=ms[0].node.parent,inv=parent.getWorldTransform().clone().invert();
   const lp=inv.transformPoint(new pc.Vec3(box.center.x-side*box.halfExtents.x,box.center.y,box.center.z));
   const axis=inv.transformVector(new pc.Vec3(0,1,0)).normalize();
   const h=new pc.Entity('mirror hinge '+code);parent.addChild(h);h.setLocalPosition(lp);
   for(const node of new Set(ms.map(m=>m.node))){if(node.parent!==parent)continue;const p=node.getLocalPosition().clone();node.reparent(h);node.setLocalPosition(p.x-lp.x,p.y-lp.y,p.z-lp.z);}
   const gl=glows.mirror.find(g=>g.p.x*side>0);let gp=null;
   if(gl){gp=new pc.Entity('mirror glow '+code);h.addChild(gp);gp.setPosition(gl.p);}
   hinges.push({h,axis,side,gl,gp});}
  const FOLD=+(Q.get('fold')||MR.fold||0);
  tracks.mirror={pos:1,to:1,speed:1.1,apply(pos){for(const m of hinges){m.h.setLocalRotation(new pc.Quat().setFromAxisAngle(m.axis,m.side*FOLD*pos));if(m.gl&&m.gp)m.gl.e.setPosition(m.gp.getPosition());}}};

  // ---- 4-door hinge animation (42 deg outward; glass, mirror & openFx label follow the door) ----
  if(Q.get('doorAnim')!=='0'){
   const W2C=car.getWorldTransform().clone().invert(),DOOR_ANG=+(Q.get('doorAng')||42);
   for(const dm of doorMeta){
    const b=dm.b,sx=dm.sx,part=dm.part;
    const hpW=new pc.Vec3(b.center.x+sx*b.halfExtents.x*0.86,b.center.y,b.center.z+b.halfExtents.z*0.92);
    const hpL=W2C.transformPoint(hpW,new pc.Vec3());
    const dh=new pc.Entity('door hinge '+dm.code);car.addChild(dh);dh.setLocalPosition(hpL);
    const op=part.getLocalPosition().clone();part.reparent(dh);part.setLocalPosition(op.x-hpL.x,op.y-hpL.y,op.z-hpL.z);
    const syncMirrorGlow=()=>{for(const m of hinges){if(m.gl&&m.gp)m.gl.e.setPosition(m.gp.getPosition());}};
    tracks['door'+dm.i]={pos:0,to:0,speed:1.4,apply(pos){dh.setLocalEulerAngles(0,-sx*DOOR_ANG*pos,0);syncMirrorGlow();}};
   }
  }

  // ---- Opening move: the car drives into the frame and brakes to a stop ----
  // Each axle carries both wheels on one line, so the rims, tyres and discs of a part turn around that axle (calipers stay put).
  const spin=[];
  const fixedRe=re(R.wheels&&R.wheels.fixedRe);
  for(const code of (R.wheels&&R.wheels.parts)||[]){const part=partOf(code);if(!part)continue;
   const ms=meshesOf(part).filter(m=>m.visible);if(!ms.length)continue;
   let box=ms[0].aabb.clone();ms.forEach(m=>box.add(m.aabb));const R0=box.halfExtents.y;
   const byParent=new Map();for(const m of ms){if(fixedRe.test(m.material.name))continue;const p=m.node.parent;if(!byParent.has(p))byParent.set(p,new Set());byParent.get(p).add(m.node);}
   const pivots=[];
   for(const [parent,nodes] of byParent){const inv=parent.getWorldTransform().clone().invert(),lp=inv.transformPoint(box.center),axis=inv.transformVector(new pc.Vec3(1,0,0)).normalize();
    const pv=new pc.GraphNode(code+' axle');parent.addChild(pv);pv.setLocalPosition(lp);
    for(const node of nodes){const p=node.getLocalPosition().clone();node.reparent(pv);node.setLocalPosition(p.x-lp.x,p.y-lp.y,p.z-lp.z);}
    pivots.push({pv,axis});}
   spin.push({part,o:part.getLocalPosition().clone(),r:R0,pivots,ang:0});}
  const shadowAt=()=>{const p=car.getLocalPosition();sh.setPosition(p.x-base.x,.004,p.z-base.z);cgGlow.setPosition(p.x-base.x,.002,p.z-base.z);};
  const DIVE=+(Q.get('dive')||.28);   // degrees of nose dive per m/s^2 of braking
  driveIn=(o={})=>{
   const D=o.D||+(Q.get('dd')||12),t1=o.t1||+(Q.get('dc')||.45),T2=o.T2||+(Q.get('db')||1.55),v0=D/(t1+T2/2);
   drive={t:0,D,t1,T2,v0,dec:v0/T2,pitch:0,pv:0,x:0,v:v0,stopT:0};
   intro=false;tracks.mirror.pos=tracks.mirror.to=0;tracks.mirror.apply(0);light.head=light.headTo=1;wake();};
  function driveStep(dt){const d=drive;d.t+=dt;let a=0;
   if(d.t<d.t1){d.v=d.v0;d.x=d.v0*d.t;}
   else if(d.t<d.t1+d.T2){const u=d.t-d.t1;d.v=d.v0-d.dec*u;d.x=d.v0*d.t1+d.v0*u-.5*d.dec*u*u;a=d.dec;}
   else{d.v=0;d.x=d.D;d.stopT+=dt;}
   light.brake=a>0?1:Math.max(0,1-d.stopT/.9);light.head=light.headTo=1;
   // body pitch: a damped spring pulled forward while braking, released (rebound) once stopped
   const target=a*DIVE;d.pv+=(70*(target-d.pitch)-8.5*d.pv)*dt;d.pitch+=d.pv*dt;
   car.setLocalPosition(base.x,base.y,base.z-(d.D-d.x));car.setLocalEulerAngles(baseR.x+d.pitch,baseR.y,baseR.z);
   // keep the wheels on the ground: undo the body pitch for the two tyre parts
   const qi=new pc.Quat().setFromEulerAngles(-d.pitch,0,0);
   for(const w of spin){w.part.setLocalRotation(qi);w.part.setLocalPosition(qi.transformVector(w.o,new pc.Vec3()));
    w.ang+=d.v*dt/w.r*180/Math.PI;for(const p of w.pivots)p.pv.setLocalRotation(new pc.Quat().setFromAxisAngle(p.axis,w.ang));}
   shadowAt();
   if(d.stopT>.5&&Math.abs(d.pitch)<.01&&Math.abs(d.pv)<.05){   // settled: park and show the car's real state
    car.setLocalPosition(base);car.setLocalEulerAngles(baseR);for(const w of spin){w.part.setLocalRotation(pc.Quat.IDENTITY);w.part.setLocalPosition(w.o);}
    shadowAt();drive=null;light.brake=0;light.headTo=lit();applyParts();}}

  // 光影入场 (cinema): the car comes out of the dark from further away, headlamps first, and the body lights up as it arrives.
  // A black veil behind the far plane is drawn only where the car already wrote depth (FUNC_GREATER), so it darkens the body
  // and leaves the transparent background alone; lamp glows, flares and ground beams sort after it and stay bright.
  // #curtain in car.html is a soft dark backdrop behind the canvas. Only played on the dark theme (Car.intro), where it blends into the page.
  const veilM=new pc.StandardMaterial();veilM.useLighting=false;veilM.useSkybox=false;veilM.useFog=false;veilM.useTonemap=false;veilM.diffuse=new pc.Color(0,0,0);veilM.emissive=new pc.Color(0,0,0);
  veilM.opacity=0;veilM.blendType=pc.BLEND_NORMAL;veilM.depthWrite=false;veilM.depthFunc=pc.FUNC_GREATER;veilM.alphaWrite=false;veilM.cull=pc.CULLFACE_NONE;veilM.update();
  const veil=new pc.Entity('intro veil');veil.addComponent('render',{type:'plane',material:veilM,castShadows:false,receiveShadows:false});
  for(const mi of veil.render.meshInstances)mi.calculateSortDistance=()=>-1e4;
  cam.addChild(veil);veil.setLocalPosition(0,0,-90);veil.setLocalEulerAngles(90,0,0);veil.setLocalScale(600,1,600);veil.enabled=false;
  const curtain=document.getElementById('curtain');
  const ss=(a,b,x)=>{const t=Math.min(1,Math.max(0,(x-a)/(b-a)));return t*t*(3-2*t);};
  cinema=()=>{const t1=+(Q.get('ct1')||.9),T2=+(Q.get('ct2')||1.8);driveIn({D:+(Q.get('cd')||11),t1,T2});cine={t:0,T:t1+T2,n:1};veil.enabled=true;cineStep(0);};
  function cineStep(dt){const c=cine;c.t+=dt;const t=c.t,T=c.T;
   // stays a silhouette while it rolls in, lights up as it brakes
   const reveal=.03+.97*Math.pow(ss(.5*T,T+.4,t),1.4);veilM.opacity=1-reveal;veilM.update();
   c.n=1-ss(T+.1,T+.8,t);if(curtain)curtain.style.opacity=c.n.toFixed(3);
   if(drive)light.head=light.headTo=ss(.08,.55,t);   // lamps come on first, out of the dark
   if(t>T+.85){cine=null;veil.enabled=false;if(curtain)curtain.style.opacity='0';}}

  Car.paints=[...document.querySelectorAll('.paint')].map(b=>({name:b.getAttribute('aria-label'),color:b.style.background}));
  if(pendingPaint)Car.paint(pendingPaint);

  // Registered after the demo's own handlers, so this camera pose always wins.
  app.on('update',dt=>{
   dt=Math.min(dt,.05);let busy=false;
   if(drive&&!drive.frozen){driveStep(dt);busy=true;}
   if(cine&&!cine.frozen){cineStep(dt);busy=true;}
   const k=1-Math.exp(-(intro?3.2:14)*dt);
   // Engine running: a barely visible idle tremble of the whole car.
   if(!drive&&(st.engine||idle>0)){idle=Math.min(1,Math.max(0,idle+(st.engine?dt/.6:-dt/.4)));clock+=dt;
    const y=(Math.sin(clock*81)*.6+Math.sin(clock*53+1)*.4)*.0012*idle,r=Math.sin(clock*67+.5)*.02*idle;
    car.setLocalPosition(base.x,base.y+y,base.z);car.setLocalEulerAngles(baseR.x,baseR.y,baseR.z+r);busy=true;}
   for(const [c,t] of [['a','ta'],['e','te'],['z','tz']]){const d=view[t]-view[c];if(Math.abs(d)>.002){view[c]+=d*k;busy=true;}else view[c]=view[t];}
   if(intro&&view.a===view.ta&&view.e===view.te)intro=false;
   const cvs=app.graphicsDevice.canvas,asp=cvs.width/Math.max(1,cvs.height),vf=FOV*Math.PI/360,hf=Math.atan(Math.tan(vf)*asp);
   const R=Math.hypot(S.size.x,S.size.z)/2,dist=Math.max(R/Math.sin(hf),S.size.y*.95/Math.sin(vf))*(ZOOM+.13*Math.sin(view.e*Math.PI/180)**2)*view.z;
   const a=view.a*Math.PI/180,p=view.e*Math.PI/180,ly=S.size.y*.42,hz=dist*Math.cos(p);
   // while it drives in, the camera turns part of the way toward the car: far off-axis, perspective stretches it
   let fx=0,fz=0;if(drive){const cp=car.getLocalPosition(),w=+(Q.get('fw')||.55);fx=(cp.x-base.x)*w;fz=(cp.z-base.z)*w;}
   cam.setPosition(TG[0]+Math.sin(a)*hz,TG[1]+ly+dist*Math.sin(p),TG[2]+Math.cos(a)*hz);cam.lookAt(TG[0]+fx,TG[1]+ly,TG[2]+fz);
   for(const t of Object.values(tracks)){if(t.pos===t.to)continue;const step=t.speed*dt;t.pos=Math.abs(t.to-t.pos)<=step?t.to:t.pos+Math.sign(t.to-t.pos)*step;t.apply(t.pos);busy=true;}
   if(light.head!==light.headTo){const step=dt/(light.headTo>light.head?1.9:.45);light.head=Math.abs(light.headTo-light.head)<=step?light.headTo:light.head+Math.sign(light.headTo-light.head)*step;busy=true;}
   if(light.blink!==light.blinkTo){const step=dt/.07;light.blink=Math.abs(light.blinkTo-light.blink)<=step?light.blinkTo:light.blink+Math.sign(light.blinkTo-light.blink)*step;busy=true;}
   lamps(); flare();
   // charging glow: fades in over ~1.2 s, then breathes between 40% and 100%. Low fuel / low battery: same breath in red
   // (charging wins: plugged in already deals with a low battery). The colour only switches while lit, so a fade-out keeps its own.
   const want=st.charge||st.warn?1:0;
   if(want&&cgRed!==!st.charge){cgRed=!st.charge;cgM.emissive=cgRed?new pc.Color(1,.16,.12):new pc.Color(.3,1,.5);}
   if(want||chg>0){chg=Math.min(1,Math.max(0,chg+(want?dt:-dt)/1.2));chgT+=dt;
    const b=.4+.6*(.5-.5*Math.cos(chgT*2*Math.PI/BREATH));
    cgM.opacity=chg*b*(st.dark?1:.85);cgM.update();cgGlow.enabled=chg>0;if(!chg)chgT=0;busy=true;}
   const cpos=cam.getPosition();for(const k in glows)for(const gl of glows[k])if(gl.e.enabled&&!gl.flat){gl.e.lookAt(cpos);gl.e.rotateLocal(-90,0,0);}
   for(const gl of flares)if(gl.e.enabled){gl.e.lookAt(cpos);gl.e.rotateLocal(-90,0,0);}
   if(openFx(dt))busy=true;
   if(busy)app.renderNextFrame=true;
  });

  if(Q.get('z'))view.z=view.tz=+Q.get('z');
  if(Q.get('hide'))for(const m of meshesOf(car))if(Q.get('hide').split(',').includes(m.node.name))m.visible=false;
  if(Q.get('hl')){const rows=[];for(const pair of Q.get('hl').split(',')){const [nm,hex]=pair.split(':');for(const m of meshesOf(car)){if(m.node.name!==nm)continue;
     const mat=new pc.StandardMaterial();mat.useLighting=false;mat.emissive=new pc.Color(parseInt(hex.slice(0,2),16)/255,parseInt(hex.slice(2,4),16)/255,parseInt(hex.slice(4,6),16)/255);mat.cull=pc.CULLFACE_NONE;mat.update();m.material=mat;
     const P=[];m.mesh.getPositions(P);const w=m.node.getWorldTransform(),v=new pc.Vec3(),o=new pc.Vec3();const bb={L:null,R:null};
     for(let i=0;i<P.length;i+=3){v.set(P[i],P[i+1],P[i+2]);w.transformPoint(v,o);const k=o.x>0?'L':'R';const b=bb[k]||(bb[k]={mn:[9,9,9],mx:[-9,-9,-9],n:0});b.n++;['x','y','z'].forEach((c,j)=>{b.mn[j]=Math.min(b.mn[j],o[c]);b.mx[j]=Math.max(b.mx[j],o[c]);});}
     rows.push(nm+' '+JSON.stringify(bb,(k,x)=>typeof x==='number'?+x.toFixed(3):x));}}
   fetch('/log',{method:'POST',body:rows.join('\n')});}
  // Opening move: the camera settles from a slightly higher, wider angle onto the default view.
  const doDrive=Q.get('drive')!=null?Q.get('drive')!=='0':!Q.get('shot')&&!Q.get('nointro');
  if(!doDrive&&!Q.get('shot')&&!Q.get('nointro')){view.a=view.ta+26;view.e=Math.min(84,view.te+17);intro=true;}
  ready=true;
  applyPlate(pendingPlate);
  if(Q.get('set'))Object.assign(st,JSON.parse(Q.get('set')));
  light.headTo=lit(); applyParts(); jump(); if(Q.get('blink'))light.blink=light.blinkTo=1;
  if(doDrive){if(Q.get('drive')==='c')cinema();else driveIn();if(Q.get('drivet')){const T=+Q.get('drivet');while(drive&&drive.t<T){driveStep(1/60);if(cine)cineStep(1/60);}if(drive)drive.frozen=true;if(cine)cine.frozen=true;}}
  app.once('postrender',()=>{document.body.classList.add('has3d');dispatchEvent(new Event('car3d-ready'));});
  if(Q.get('shot')){const post=(p,b)=>fetch(p,{method:'POST',body:b});setTimeout(()=>{app.once('postrender',()=>{post('/save?name='+Q.get('shot'),app.graphicsDevice.canvas.toDataURL('image/png')).then(()=>post('/done',''));});app.renderNextFrame=true;},+(Q.get('wait')||2500));}
 }catch(e){console.error(e);const s=document.querySelector('#status');if(s)s.textContent='加载失败：'+e.message;fetch('/log',{method:'POST',body:'ERR '+(e&&e.stack)}).catch(()=>{});}});
})();
