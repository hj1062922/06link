// Live 3D hero for LynkKey. Same camera and framing as the pre-rendered sprites (h5/render),
// so the WebView can take over from the sprite car without a jump.
(function(){
 const FRAME_W=998/0.6, FRAME_H=552/0.6, FX0=278, FY0=287, VW=2400, VH=1400;   // sprite frame inside the 2400x1400 render
 const CAM={a:40,e:6,d:6.6,ly:.42,fov:24}, OPEN=42;
 const host=document.querySelector('#viewport'), litImg=document.querySelector('#lit'), tail=document.querySelector('#tail');
 const Q=new URLSearchParams(location.search);
 const native=()=>window.HeroHost;
 let pending={d:0,w:0,t:0,r:0,lit:0,dark:1}, S=null, doors={}, tw=0, glass={}, tailMats=[], camE=CAM.e, roofOpen=0;
 const HX=+(Q.get('hx')||.12), HZ=+(Q.get('hz')||.03), ROOF_E=+(Q.get('re')||19);
 const meshesOf=e=>[...e.findComponents('render'),...e.findComponents('model')].flatMap(c=>c.meshInstances);
 function layout(){
  const W=innerWidth,H=innerHeight; if(!W||!H)return;
  let w=W*0.94,h=w*FRAME_H/FRAME_W; const maxH=H*0.80; if(h>maxH){h=maxH;w=h*FRAME_W/FRAME_H;}
  const left=(W-w)/2, top=(H-h)*0.56, s=w/FRAME_W; tw=w;
  host.style.cssText=`left:${left-FX0*s}px;top:${top-FY0*s}px;width:${VW*s}px;height:${VH*s}px`;
  litImg.style.left=left+'px';litImg.style.top=top+'px';litImg.style.width=w+'px';litImg.style.height=h+'px';
 }
 layout(); addEventListener('resize',layout);
 const tracks={};  // door code -> {pos,from,to,start}
 function apply(){
  if(!S)return; const p=pending;
  [['LFDoor',1,'lf'],['RFDoor',2,'rf'],['LBDoor',4,'lb'],['RBDoor',8,'rb']].forEach(([code,bit,win])=>{
   const open=(p.d&bit)?1:0, t=tracks[code]; if(t&&t.to!==open){t.from=t.pos;t.to=open;t.start=performance.now();S.app.renderNextFrame=true;}
   const wo=(p.w&bit)?1:0, g=tracks['w'+code]; if(g&&g.to!==wo){g.from=g.pos;g.to=wo;g.start=performance.now();S.app.renderNextFrame=true;}
  });
  if(S.states.trunk!==!!p.t)S.control('trunk',!!p.t);
  if(S.states.lights!==!!p.lit){S.setLights(!!p.lit);}
  if(roofOpen!==(p.r?1:0)){roofOpen=p.r?1:0;S.setRoof(roofOpen);}
  tail.style.opacity=p.lit?1:0;
  litImg.style.opacity=p.lit?1:0;
  if(apply.dark!==p.dark){apply.dark=p.dark;S.setTheme(p.dark?'dark':'light');}
 }
 window.Hero={set(o){Object.assign(pending,o);apply();},
  flash(n){let i=0;const f=()=>{litImg.style.transition='opacity .2s';litImg.style.opacity=1;tail.style.opacity=1;S&&S.setLights(true);setTimeout(()=>{litImg.style.opacity=pending.lit?1:0;tail.style.opacity=pending.lit?1:0;S&&S.setLights(!!pending.lit);if(++i<n)setTimeout(f,210);else litImg.style.transition='';},210);};f();}};
 addEventListener('car-ready',()=>{try{
  S=window.CarScene; const pc=window.pc,app=S.app,cam=S.camera,car=S.car;
  const shadow=app.root.findByName('Contact shadow'); if(shadow)shadow.enabled=false;
  const paint=[...document.querySelectorAll('.paint')].find(x=>x.getAttribute('aria-label')===(Q.get('paint')||'沙丘米')); if(paint)paint.click();
  cam.camera.fov=CAM.fov;
  for(const code of ['LFDoor','RFDoor','LBDoor','RBDoor']){const part=car.children.find(p=>p.name.includes('_'+code+'.'));if(!part)continue;
   let box=null;for(const m of part.model.meshInstances){if(!m.visible)continue;if(!box)box=m.aabb.clone();else box.add(m.aabb);}
   const mn=box.getMin(),mx=box.getMax(),side=box.center.x>0?1:-1;
   const wp=new pc.Vec3(side>0?mx.x-HX:mn.x+HX,box.center.y,mx.z-HZ),lp=car.getWorldTransform().clone().invert().transformPoint(wp);
   const h=new pc.Entity('hinge '+code);car.addChild(h);h.setLocalPosition(lp);part.reparent(h);part.setLocalPosition(-lp.x,-lp.y,-lp.z);
   doors[code]={h,side};tracks[code]={pos:0,from:0,to:0,start:0};
   // Window glass: squashed down onto its bottom edge (the belt line), so nothing ever passes below
   // the belt and pokes through the door skin; hidden when fully down.
   glass[code]=meshesOf(part).filter(m=>/^(Glass_WW|Glass_FL)$/.test(m.material.name)).map(m=>{
    const inv=m.node.parent.getWorldTransform().clone().invert();
    const down=inv.transformVector(new pc.Vec3(0,-1,0)),ax=['x','y','z'].reduce((a,b)=>Math.abs(down[a])>=Math.abs(down[b])?a:b);
    return {m,node:m.node,o:m.node.getLocalPosition().clone(),sc:m.node.getLocalScale().clone(),down,ax,drop:m.node.getPosition().y-(m.aabb.center.y-m.aabb.halfExtents.y)};});
   tracks['w'+code]={pos:0,from:0,to:0,start:0};}
  function setGlass(code,pos){for(const g of glass[code]||[]){const k=g.drop*pos,sc=g.sc.clone();sc[g.ax]*=Math.max(.001,1-pos);
    g.node.setLocalScale(sc);g.node.setLocalPosition(g.o.x+g.down.x*k,g.o.y+g.down.y*k,g.o.z+g.down.z*k);g.m.visible=pos<1;}}
  window.Hero.debugWin=(code,pos)=>{setGlass(code,pos);app.renderNextFrame=true;};
  // Tail lamps glow red with the lights (the scene only drives the headlamps).
  for(const m of meshesOf(car)){if(/^BLight0[13]$/.test(m.material.name)){if(!m.material._lk){m.material=m.material.clone();m.material._lk=1;tailMats.push(m.material);}}}
  const tailOf=meshesOf(car).filter(m=>/^BLight0[13]$/.test(m.material.name)&&!/Trunk/.test(m.node.name));
  let tb=null;for(const m of tailOf){if(!tb)tb=m.aabb.clone();else tb.add(m.aabb);}
  const tailPt=tb?new pc.Vec3(tb.center.x+tb.halfExtents.x*.96,tb.center.y,tb.center.z+tb.halfExtents.z*.5):null;
  // Registered after the scene's own handlers, so this fixed pose always wins over its orbit camera.
  app.on('update',()=>{
   const eT=roofOpen?ROOF_E:CAM.e; if(Math.abs(eT-camE)>.02){camE+=(eT-camE)*0.09;app.renderNextFrame=true;}else camE=eT;
   const a=CAM.a*Math.PI/180,p=camE*Math.PI/180,hz=CAM.d*Math.cos(p),ly=S.size.y*CAM.ly;
   cam.setPosition(Math.sin(a)*hz,ly+CAM.d*Math.sin(p),Math.cos(a)*hz);cam.lookAt(0,ly,0);
   const now=performance.now();
   for(const code in tracks){const t=tracks[code];if(t.pos===t.to)continue;
    const x=Math.min(1,(now-t.start)/(760*Math.abs(t.to-t.from)||1));t.pos=x>=1?t.to:t.from+(t.to-t.from)*(x*x*(3-2*x));
    if(code[0]==='w')setGlass(code.slice(1),t.pos);
    else{const d=doors[code];d.h.setLocalEulerAngles(0,-d.side*OPEN*t.pos,0);}
    app.renderNextFrame=true;}
   if(tailPt){const sp=cam.camera.worldToScreen(tailPt),cv=app.graphicsDevice.canvas,k=host.clientWidth/cv.clientWidth;tail.style.left=sp.x*k+'px';tail.style.top=sp.y*k+'px';const r=host.clientWidth*.03;tail.style.width=tail.style.height=r*2+'px';tail.style.margin=-r+'px';}
  });
  const beam=car.findByName('Headlight ground beams');
  const setLights=S.setLights;S.setLights=v=>{setLights(v);if(beam)beam.enabled=false;for(const m of tailMats){m.emissive=new pc.Color(1,.05,.03);m.emissiveIntensity=v?2.4:.01;m.update();}app.renderNextFrame=true;};
  if(Q.get('set'))Object.assign(pending,JSON.parse(Q.get('set')));
  if(Q.get('bg'))document.body.style.background='#'+Q.get('bg');
  apply(); app.renderNextFrame=true;
  app.once('postrender',()=>{document.body.dataset.ready='1';if(native())native().ready();});
  if(Q.get('shot')){const post=(p,b)=>fetch(p,{method:'POST',body:b});setTimeout(()=>{app.once('postrender',()=>{post('/save?name='+Q.get('shot'),app.graphicsDevice.canvas.toDataURL('image/png')).then(()=>post('/done',''));});app.renderNextFrame=true;},+(Q.get('wait')||2500));}
 }catch(e){if(native())native().failed(String(e&&e.message));console.error(e);}});
 window.addEventListener('error',e=>{if(!S&&native())native().failed(String(e.message));});
 const st=document.querySelector('#status');
 new MutationObserver(()=>{if(/加载失败/.test(st.textContent)&&native())native().failed(st.textContent);}).observe(st,{childList:true,characterData:true,subtree:true});
})();
