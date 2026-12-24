// Vehicle only: no vendor showroom, telemetry or application scripts.
const host=document.querySelector('#viewport'),status=document.querySelector('#status');
document.querySelector('.note').textContent='官方展厅 06 Relive 车模与原始材质 · 独立背景，本地研究预览；未作真车性能验证。';
async function boot(){
 await new Promise((resolve,reject)=>{const s=document.createElement('script');s.src='./vendor/playcanvas-stable.min.js';s.onload=resolve;s.onerror=()=>reject(Error('渲染引擎加载失败'));document.head.append(s);});
 const pc=window.pc;
 // everything model specific (part names, hinge numbers, lamp materials) comes from the model's rig.json
 const MODEL=(new URLSearchParams(location.search).get('model')||'relive').replace(/[^\w-]/g,'');
 const rig=await fetch('./assets/'+MODEL+'/rig.json').then(r=>{if(!r.ok)throw Error('车模部件说明缺失');return r.json();});
 const wheel=new URLSearchParams(location.search).get('wheel');
 const re=s=>s?new RegExp(s):/(?!)/;
 const PAINTS=rig.files.paints?await fetch('./'+rig.files.paints).then(r=>r.json()):{order:[]};
 const OFFICIAL=!!(rig.files.paintShader&&rig.files.paintPresets);   // the 06's own multilayer paint; other models use the app's paint
 const DEF_PAINT=PAINTS.default||(PAINTS.order[0]||[])[0];
 // Colours with their own accent parts (the first 06's Halo: orange strips and rims): paints.json accent {materialRe, paints:{name:colour}, wheel}.
 const ACCENT=PAINTS.accent||null,accentOf=name=>ACCENT&&ACCENT.paints[name]||null;
 const ROOF=PAINTS.roof||null,roofOf=name=>ROOF&&ROOF.paints[name]||null;
 const firstPaint=new URLSearchParams(location.search).get('paint')||DEF_PAINT;
 const wheelGroup=rig.trim?.wheels?.includes(wheel)?wheel:accentOf(firstPaint)&&ACCENT.wheel||rig.trim?.keep;
 const manifest=await fetch('./'+rig.files.manifest).then(r=>{if(!r.ok)throw Error('官方资源正在下载，请稍后刷新');return r.json();});
 const canvas=document.createElement('canvas');host.append(canvas);
 const androidRenderer=/Android/i.test(navigator.userAgent)||document.body.dataset.native==='true';
 const graphicsDeviceOptions={alpha:true,antialias:true,powerPreference:'low-power'};
 if(androidRenderer){graphicsDeviceOptions.preferWebGl2=false;graphicsDeviceOptions.deviceTypes=[pc.DEVICETYPE_WEBGL1];}
 const app=new pc.Application(canvas,{graphicsDeviceOptions});
 app.graphicsDevice.maxPixelRatio=Math.min(devicePixelRatio,3);app.setCanvasResolution(pc.RESOLUTION_AUTO);app.setCanvasFillMode(pc.FILLMODE_NONE);app.autoRender=false;
 app.scene.gammaCorrection=pc.GAMMA_SRGB;app.scene.toneMapping=pc.TONEMAP_FILMIC;app.scene.exposure=1;
 app.scene.ambientLight=new pc.Color(.35,.36,.38);
 const camera=new pc.Entity('View');camera.addComponent('camera',{fov:32,nearClip:.1,farClip:100,clearColor:new pc.Color(0,0,0,0)});app.root.addChild(camera);
 const light=new pc.Entity('KEYLight');light.addComponent('light',{type:'directional',color:new pc.Color(1,.98,.95),intensity:.85,castShadows:false});light.setLocalEulerAngles(45,-35,0);app.root.addChild(light);
 const fill=new pc.Entity('fillLight');fill.addComponent('light',{type:'directional',color:new pc.Color(.92,.96,1),intensity:.3,castShadows:false});fill.setLocalEulerAngles(35,145,0);app.root.addChild(fill);
 const registry=new Map();for(const raw of Object.values(manifest.assets)){const asset=new pc.Asset(raw.name,raw.type,raw.file,raw.data);asset.id=Number(raw.id);app.assets.add(asset);registry.set(asset.id,asset);}
 function load(asset){return new Promise((resolve,reject)=>{if(asset.loaded)return resolve(asset);asset.once('load',()=>resolve(asset));asset.once('error',e=>reject(Error(asset.name+': '+e)));app.assets.load(asset);});}
 status.textContent='加载原始贴图与反射…';
 const neonImgP=Promise.all(['day_sharp','day_broad','day_diff','dark_sharp','dark_broad','dark_diff'].map(n=>new Promise((res,rej)=>{const img=new Image();img.onload=()=>res([n,img]);img.onerror=()=>rej(new Error('neon env '+n));img.src='./assets/env/'+n+'.jpg';})));
 const referencedCubes=new Set(Object.values(manifest.assets).filter(a=>a.type==='material').map(a=>Number(a.data?.cubeMap)).filter(Boolean));
 await Promise.all([...registry.values()].filter(a=>a.type==='texture'||(a.type==='cubemap'&&referencedCubes.has(a.id))).map(load));
 await Promise.all([...registry.values()].filter(a=>a.type==='material').map(load));
 const trims=rig.files.trims?await fetch('./'+rig.files.trims).then(r=>r.json()):[];const hideRe=re(rig.trim&&rig.trim.hideRe),paintRe=re(rig.paint.materialRe);
 const materialNames=new Map([...registry.values()].filter(a=>a.type==='material').map(a=>[a.name,a.resource]));
 const car=new pc.Entity(rig.rootName||MODEL);if(rig.scale)car.setLocalScale(rig.scale,rig.scale,rig.scale);if(rig.yaw)car.setLocalEulerAngles(0,rig.yaw,0);app.root.addChild(car);const paints=new Set(),paintMeshes=[],tireMeshes=[];let bounds=null,done=0;
 await Promise.all(manifest.models.map(async spec=>{const asset=[...registry.values()].find(a=>a.type==='model'&&a.name===spec.name);if(!asset)throw Error('缺少车身部件 '+spec.name);await load(asset);const part=new pc.Entity(spec.name);part.addComponent('model',{asset:asset.id,castShadows:false,receiveShadows:false});car.addChild(part);
  const isTire=/_[FB]?Tires\.glb$/i.test(spec.name),keep=isTire?wheelGroup:rig.trim?.keep;
  for(const mesh of part.model.meshInstances){if(isTire){const ns=[];for(let n=mesh.node;n&&n!==part;n=n.parent)ns.push(n.name);tireMeshes.push([mesh,ns]);}for(let node=mesh.node;node&&node!==part;node=node.parent){if(hideRe.test(node.name)&&!node.name.includes(keep))mesh.visible=false;}const trim=trims.find(t=>t.ModelName===spec.name.replace(/\.glb$/,'')&&t.MeshName===mesh.node.name);if(trim&&materialNames.has(trim.Configs[rig.trim.config]))mesh.material=materialNames.get(trim.Configs[rig.trim.config]);if(paintRe.test(mesh.material.name)){paints.add(mesh.material);paintMeshes.push(mesh);}if(mesh.visible){if(!bounds)bounds=mesh.aabb.clone();else bounds.add(mesh.aabb);}}
  status.textContent=`车身部件 ${++done} / ${manifest.models.length}`;
 }));
 if(!bounds)throw Error('车身范围为空');const size=bounds.halfExtents.clone().mulScalar(2),center=bounds.center.clone();car.setPosition(-center.x,-center.y+size.y/2,-center.z);
 const shadowCanvas=document.createElement('canvas');shadowCanvas.width=shadowCanvas.height=256;const ctx=shadowCanvas.getContext('2d'),gradient=ctx.createRadialGradient(128,128,5,128,128,124);gradient.addColorStop(0,'rgba(0,0,0,.55)');gradient.addColorStop(1,'rgba(0,0,0,0)');ctx.fillStyle=gradient;ctx.fillRect(0,0,256,256);
 const texture=new pc.Texture(app.graphicsDevice,{mipmaps:false});texture.setSource(shadowCanvas);const shadowMat=new pc.StandardMaterial();shadowMat.useLighting=false;shadowMat.diffuse=new pc.Color(0,0,0);shadowMat.opacityMap=texture;shadowMat.opacityMapChannel='a';shadowMat.blendType=pc.BLEND_NORMAL;shadowMat.depthWrite=false;shadowMat.update();const shadow=new pc.Entity('Contact shadow');shadow.addComponent('render',{type:'plane',material:shadowMat,castShadows:false,receiveShadows:false});shadow.setLocalScale(size.x*1.5,1,size.z*1.3);shadow.setPosition(0,.005,0);app.root.addChild(shadow);
 const defaultElevation=Math.atan(.25)*180/Math.PI;
 let angle=36,target=36,elevation=defaultElevation,targetElevation=defaultElevation,radius=5.6,zoom=1,targetZoom=1,drag=null,pinch=null,count=0;const pointers=new Map(),lookY=size.y*.45,slider=document.querySelector('#angle');
 // Zoom along the current orbit ray, never pan toward the cursor or change orientation.
 const safeDistance=Math.hypot(size.x/2,size.z/2,Math.max(lookY,size.y-lookY))+.35;
 const minZoom=()=>Math.max(.65,safeDistance/(radius/Math.cos(defaultElevation*Math.PI/180)));
 function setZoom(value){targetZoom=Math.max(minZoom(),Math.min(1.4,value));}
 function cameraPose(){const a=angle*Math.PI/180,p=elevation*Math.PI/180,distance=radius*zoom/Math.cos(defaultElevation*Math.PI/180),horizontal=distance*Math.cos(p);camera.setPosition(Math.sin(a)*horizontal,lookY+distance*Math.sin(p),Math.cos(a)*horizontal);camera.lookAt(0,lookY,0);host.dataset.angle=angle.toFixed(2);host.dataset.elevation=elevation.toFixed(2);host.dataset.zoom=zoom.toFixed(3);app.renderNextFrame=true;}
 function setAngle(value){target=Math.max(-135,Math.min(135,value));slider.value=target;document.querySelector('#anglevalue').textContent=Math.round(target)+'°';}
 function resize(){const r=host.getBoundingClientRect();app.resizeCanvas(r.width,r.height);const layout=document.body.dataset.layout;radius=r.width/r.height<1.1?7.1:layout==='space'?4.95:layout==='journey'?5.6:5.3;setZoom(targetZoom);zoom=Math.max(minZoom(),zoom);cameraPose();}
 new ResizeObserver(resize).observe(host);slider.oninput=()=>setAngle(Number(slider.value));const home=document.querySelector('#home');home.onclick=()=>{setAngle(36);targetElevation=defaultElevation;setZoom(1);};
 for(const [label,factor] of [['放大',.88],['缩小',1/.88]]){const button=document.createElement('button');button.className='view';button.textContent=label;button.onclick=()=>setZoom(targetZoom*factor);home.before(button);}
 function pinchDistance(){const [a,b]=[...pointers.values()];return Math.hypot(a.x-b.x,a.y-b.y);}
 function beginDrag(id,point){drag={id,x:point.x,y:point.y,angle:target,elevation:targetElevation};}
 host.onpointerdown=e=>{if(e.button!==0||pointers.size>=2)return;const point={x:e.clientX,y:e.clientY};pointers.set(e.pointerId,point);host.setPointerCapture(e.pointerId);if(pointers.size===2){drag=null;pinch={distance:Math.max(1,pinchDistance()),zoom:targetZoom};}else beginDrag(e.pointerId,point);};
 host.onpointermove=e=>{if(!pointers.has(e.pointerId))return;pointers.set(e.pointerId,{x:e.clientX,y:e.clientY});if(pinch&&pointers.size===2)setZoom(pinch.zoom*pinch.distance/Math.max(1,pinchDistance()));else if(drag&&drag.id===e.pointerId){setAngle(drag.angle-(e.clientX-drag.x)*.35);targetElevation=Math.max(6,Math.min(65,drag.elevation+(e.clientY-drag.y)*.25));}};
 host.onpointerup=host.onpointercancel=host.onlostpointercapture=e=>{if(!pointers.delete(e.pointerId))return;pinch=null;drag=null;if(pointers.size===1){const [id,point]=[...pointers.entries()][0];beginDrag(id,point);}};
 host.addEventListener('wheel',e=>{e.preventDefault();const pixels=e.deltaY*(e.deltaMode===1?16:e.deltaMode===2?host.clientHeight:1);setZoom(targetZoom*Math.exp(Math.max(-100,Math.min(100,pixels))*.002));},{passive:false});
 window.addEventListener('blur',()=>{pointers.clear();drag=pinch=null;});
 host.setAttribute('aria-label',(rig.label||'')+'三维车身，可左右环绕270度、上下拖动查看车顶');
 document.querySelector('.title p').textContent='左右环绕 · 上下看车顶 · 滚轮 / 双指缩放';
 status.textContent='接入原厂多层车漆…';
 const shaderData=OFFICIAL?await fetch('./'+rig.files.paintShader).then(r=>r.json()):null;
 const presets=OFFICIAL?await fetch('./'+rig.files.paintPresets).then(r=>r.json()):[];
 if(OFFICIAL)await new Promise((resolve,reject)=>{const s=document.createElement('script');s.src='./'+rig.files.paintUniforms;s.onload=resolve;s.onerror=reject;document.head.append(s);});
 const paintShader=OFFICIAL?new pc.Shader(app.graphicsDevice,{attributes:{aPosition:pc.SEMANTIC_POSITION,aUv0:pc.SEMANTIC_TEXCOORD0,aUv1:pc.SEMANTIC_TEXCOORD1,aNormal:pc.SEMANTIC_NORMAL},vshader:shaderData.vertex,fshader:'precision '+app.graphicsDevice.precision+' float;\n#define CUBE_MAP\n#define SPECULAR_MASK\nuniform float sceneExposure; uniform float sceneFog; uniform vec3 sceneFogColor; uniform float flakeAmt; uniform float flakeScale; uniform float flop; uniform float gradePow; uniform float paintGain; uniform float sheenPow; uniform float underDark; uniform float coatAmt; uniform float coatBlur; uniform float coatLine; uniform float coatBox; uniform float coatEnv; uniform float coatEnvPow; uniform float coatEdge;\n'+shaderData.fragment.replace('gl_FragColor = color;', 'color.rgb=pow(max(color.rgb,vec3(0.0)),vec3(gradePow)); vec3 fV=-eyeVec; float fND=max(dot(worldNormal,fV),0.0); color.rgb*=paintGain*mix(1.0,1.0-flop,pow(1.0-fND,1.6)); color.rgb*=mix(underDark,1.0,smoothstep(-0.85,0.3,worldNormal.y)); vec3 fR=reflect(eyeVec,worldNormal); float fS=pow(max(dot(fR,normalize(vec3(0.35,0.8,0.5))),0.0),sheenPow)+0.7*pow(max(dot(fR,normalize(vec3(-0.5,0.7,-0.45))),0.0),sheenPow); color.rgb+=flakeAmt*fS*mix(vec3(1.0),c_base,0.45); float cE=mix(0.03,mix(0.3,1.0,smoothstep(0.3,0.9+2.0*coatBlur,fR.y)),smoothstep(-coatBlur,coatBlur+0.04,fR.y)); cE+=coatLine*smoothstep(-coatBlur,0.03+coatBlur,fR.y)*(1.0-smoothstep(0.13,0.17+2.0*coatBlur,fR.y)); float cF=pow(1.0-fND,5.0)*smoothstep(0.0,coatEdge,fND); vec2 cP=fR.xz/max(fR.y,0.05); float cW=0.02+coatBlur*3.0; float cX=abs(cP.x); float cB=smoothstep(0.32-cW,0.32+cW,cX)*(1.0-smoothstep(0.6-cW,0.6+cW,cX))*(1.0-smoothstep(2.4-4.0*cW,2.4+4.0*cW,abs(cP.y)))*smoothstep(0.04,0.1,fR.y); color.rgb+=coatAmt*(cE*(0.05+0.95*cF)+coatBox*cB*(0.1+0.9*cF)); vec3 cM=pow(textureCube(envMap0,vec3(-fR.x,fR.y,fR.z)).rgb,vec3(coatEnvPow)); color.rgb+=coatEnv*cM*(0.08+0.92*cF); float fogMix = 1.0-exp(-sceneFog*length(posWorld.xyz-view_position)); color.rgb=mix(color.rgb,sceneFogColor,fogMix); color.rgb=gammaCorrectOutput(toneMap(max(color.rgb,vec3(0.0))*sceneExposure)); color.a=1.0; gl_FragColor = color;')}):null;
 const paintMat=new pc.Material();paintMat.name='Official multilayer paint';if(paintShader)paintMat.shader=paintShader;paintMat.blendType=pc.BLEND_NONE;
 paintMeshes.forEach(mesh=>mesh.material=paintMat);paintMat.setParameter('sceneExposure',1.0);{const q=new URLSearchParams(location.search),u=(k,d)=>paintMat.setParameter(k[0],+(q.get(k[1])||d));u(['flakeAmt','fk'],.1);u(['flop','fl'],.12);u(['paintGain','pg2'],1);u(['sheenPow','sp'],60);u(['underDark','ud'],.55);u(['coatAmt','ca'],.8);u(['coatBlur','cb'],.02);}paintMat.setParameter('sceneFog',0);paintMat.setParameter('sceneFogColor',[.45,.52,.58]);
 const PQ=new URLSearchParams(location.search);const pbrMat=new pc.StandardMaterial();pbrMat.name='PBR paint';if(!OFFICIAL)paintMeshes.forEach(m=>m.material=pbrMat);pbrMat.useMetalness=true;pbrMat.clearCoat=1;pbrMat.useSkybox=false;{const ao=app.assets.get(rig.aoAsset);if(ao&&ao.resource){pbrMat.aoMap=ao.resource;pbrMat.aoMapUv=1;}}
 let pbrOn=PQ.get('np')==='1';const extEntries=[];function setPaintModel(on){pbrOn=!!on;const useNeon=pbrOn&&neonReady;paintMeshes.forEach(m=>m.material=OFFICIAL?(useNeon?neonMat:(pbrOn&&PQ.get('pbr')==='1'?pbrMat:paintMat)):neonReady?neonMat:pbrMat);extEntries.forEach(e=>e.mi.material=useNeon||(!OFFICIAL&&neonReady)?e.up:e.orig);app.renderNextFrame=true;}
 if(PQ.get('pbr')==='1'){const a=new pc.Asset('studio-env','texture',{url:'./assets/env/'+(PQ.get('env')||'studio')+'.hdr'},{mipmaps:false});a.ready(()=>{try{const t=a.resource;t.projection=pc.TEXTUREPROJECTION_EQUIRECT;const src=pc.EnvLighting.generateLightingSource(t);pbrMat.envAtlas=pc.EnvLighting.generateAtlas(src);src.destroy();pbrMat.update();setPaintModel(pbrOn);console.log('PBR env ready');}catch(e){console.error('PBR env '+e);}});a.on('error',e=>console.error('PBR env load '+e));app.assets.add(a);app.assets.load(a);}
 function pbrPaint(name,col){const metal=METAL.includes(name),matte=MATTE.includes(name),n=(k,d)=>+(PQ.get(k)||d);{const hx=(PQ.get('ph')&&PQ.get('ph').startsWith(name+':'))?'#'+PQ.get('ph').split(':')[1]:SWATCH[name]||(col?null:'#cccccc');const k=n('pk',1);pbrMat.diffuse=hx?new pc.Color(...[1,3,5].map(i=>Math.min(1,k*parseInt(hx.slice(i,i+2),16)/255))):new pc.Color(...(col&&col.r!==undefined?[col.r,col.g,col.b]:Array.from(col).slice(0,3)).map(v=>Math.pow(Math.max(0,v),1/2.2)));}pbrMat.metalness=n('pm',matte?.2:metal?.55:0);pbrMat.gloss=n('pg',matte?.35:metal?.6:.75);pbrMat.clearCoatGloss=n('pcg',matte?.45:.93);pbrMat.clearCoat=n('pcc',matte?.4:1);pbrMat.ambientTint=true;{const k=n('pa',1);pbrMat.ambient=new pc.Color(k,k,k);}pbrMat.update();app.renderNextFrame=true;}

 // ---- Neon photoreal dual-layer paint & exterior shaders (2026-12-10) ----
 // Dual-theme compact Reinhard+Gamma2.2 JPEG env maps (<150 KB total):
 // light = AWB-neutral outdoor overcast (day_*.jpg), dark = cool-neutral garage (dark_*.jpg).
  const RECIPES = PAINTS.neon||{};
  const EXT_RECIPES = PAINTS.finishes||{};
  const GLASS_TINT = rig.finishes.glassTint;

  const VSHADER = `
    attribute vec3 aPosition;
    attribute vec2 aUv0;
    attribute vec3 aNormal;
    attribute vec2 aUv1;

    uniform mat4 matrix_model;
    uniform mat3 matrix_normal;
    uniform mat4 matrix_viewProjection;

    varying vec2 vUv0;
    varying vec2 vUv1;
    varying vec3 vWorldPos;
    varying vec3 vWorldNormal;

    void main(void) {
      vUv0 = aUv0;
      vUv1 = aUv1;
      vec4 wp = matrix_model * vec4(aPosition, 1.0);
      vWorldPos = wp.xyz;
      vWorldNormal = normalize(matrix_normal * aNormal);
      gl_Position = matrix_viewProjection * wp;
    }
  `;

  const FSHADER_BODY = `
    varying vec2 vUv0;
    varying vec2 vUv1;
    varying vec3 vWorldPos;
    varying vec3 vWorldNormal;

    uniform vec3 view_position;
    uniform sampler2D uEnvSharp;
    uniform sampler2D uEnvBroad;
    uniform sampler2D uEnvDiff;
    uniform sampler2D uAoMap;
    uniform float uUseAo;
    uniform sampler2D uBaseMap;
    uniform float uUseBaseMap;
    uniform float uEnvRot;

    uniform vec3 uFaceColor;
    uniform vec3 uFlopColor;
    uniform vec3 uSpecTint;
    uniform float uMetalness;
    uniform float uBroadAmt;
    uniform float uClearCoat;
    uniform float uCoatGain;
    uniform float uFlopPow;
    uniform float uMatte;
    uniform float uFlakeAmt;
    uniform float uDiffGain;
    uniform float uExposure;
    uniform float uGroundMin;
    uniform float uCoatMaxF;

    const float PI = 3.14159265359;
    const float INV_2PI = 0.15915494309;
    const float INV_PI = 0.31830988618;

    vec2 dirToEquirect(vec3 d) {
      float u = atan(d.z, d.x) * INV_2PI + 0.5 + uEnvRot;
      float v = clamp(asin(clamp(d.y, -1.0, 1.0)) * INV_PI + 0.5, 0.002, 0.998);
      return vec2(u, v);
    }

    vec3 sampleEnv(sampler2D tex, vec3 d) {
      vec3 y = pow(texture2D(tex, dirToEquirect(d)).rgb, vec3(2.2));
      return y / max(vec3(1.0) - y, vec3(0.058));
    }

    float ggxD(float NoH, float a) {
      float a2 = a * a;
      float d = (NoH * a2 - NoH) * NoH + 1.0;
      return a2 / (PI * d * d + 1e-5);
    }

    float hash31(vec3 p) {
      p = fract(p * 0.1031);
      p += dot(p, p.yzx + 33.33);
      return fract((p.x + p.y) * p.z);
    }

    vec3 acesFilm(vec3 x) {
      return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
    }

    void main(void) {
      vec3 N = normalize(vWorldNormal);
      vec3 V = normalize(view_position - vWorldPos);
      float NoV = clamp(dot(N, V), 0.001, 1.0);
      vec3 R = reflect(-V, N);

      float aoRaw = uUseAo > 0.5 ? texture2D(uAoMap, vUv1).r : 1.0;
      float ao = uUseAo > 0.5 ? mix(0.84, 1.0, smoothstep(0.35, 0.96, aoRaw)) : 1.0;
      float specAO = clamp(pow(NoV + ao, 1.85) - 1.0 + ao, 0.0, 1.0);
      float coatAO = mix(0.28, 1.0, specAO);
      float groundAtten = mix(uGroundMin, 1.0, smoothstep(-0.65, 0.15, N.y));

      // Layer 1: Basecoat with Metallic/Pearlescent Flop
      float flopT = pow(1.0 - NoV, uFlopPow);
      vec3 mapCol = uUseBaseMap > 0.5 ? pow(texture2D(uBaseMap, vUv0).rgb, vec3(2.2)) : vec3(1.0);
      vec3 baseAlbedo = mix(uFaceColor, uFlopColor, flopT) * mapCol;
      vec3 specTint = uSpecTint * mix(vec3(1.0), mapCol, uUseBaseMap * 0.65);

      vec3 envDiff = sampleEnv(uEnvDiff, N);
      vec3 L1 = normalize(vec3(0.45, 0.72, 0.52));
      float NoL1 = max(dot(N, L1), 0.0);
      vec3 diffuse = baseAlbedo * (1.0 - uMetalness * 0.75) * (envDiff * 1.45 + vec3(1.01, 1.0, 0.98) * NoL1 * 0.28) * ao * groundAtten * uDiffGain;

      // Layer 1B: Broad Metallic Flake / Satin Basecoat Specular Lobe
      vec3 envBroad = sampleEnv(uEnvBroad, R);
      vec3 F0_base = mix(vec3(0.03), specTint, uMetalness);
      vec3 F_base = mix(F0_base, mix(specTint, vec3(1.0), 0.35), pow(1.0 - NoV, 4.5));
      vec3 H1 = normalize(L1 + V);
      float NoH1 = max(dot(N, H1), 0.0);
      float directBroad = ggxD(NoH1, mix(0.38, 0.30, uMatte)) * NoL1 * 0.12;
      float spark = 0.0;
      if (uFlakeAmt > 0.001) {
        vec3 flakeCell = floor(vWorldPos * 320.0);
        spark = pow(hash31(flakeCell), 14.0) * smoothstep(0.45, 0.95, NoH1) * NoL1 * uFlakeAmt;
      }
      vec3 baseSpec = (envBroad * F_base * uBroadAmt + specTint * (directBroad * (0.25 + 0.75 * uMetalness) + spark)) * specAO * groundAtten;

      // Layer 2: Dielectric ClearCoat (IOR = 1.5)
      float fresnelCoat = min(uCoatMaxF, 0.055 + 0.945 * pow(1.0 - NoV, 4.5));
      float coatMask = uClearCoat * fresnelCoat;

      vec3 underCoat = (diffuse + baseSpec) * (1.0 - coatMask * mix(0.82, 0.25, uMatte));

      vec3 coatSpec;
      if (uMatte > 0.5) {
        float satinF = 0.03 + 0.42 * pow(1.0 - NoV, 3.0);
        coatSpec = envBroad * (uClearCoat * satinF * uCoatGain) * coatAO;
      } else {
        vec3 envSharp = sampleEnv(uEnvSharp, R);
        vec3 coatEnv = mix(envSharp, envBroad, 0.03);
        float coatPin = ggxD(NoH1, 0.036) * NoL1 * 0.025;
        coatSpec = (coatEnv + vec3(1.02, 1.01, 0.99) * coatPin) * (coatMask * uCoatGain) * coatAO;
      }

      vec3 linearColor = underCoat + coatSpec;
      vec3 mapped = acesFilm(linearColor * uExposure);
      gl_FragColor = vec4(pow(mapped, vec3(1.0 / 2.2)), 1.0);
    }
  `;

  const GLASS_FSHADER_BODY = `
    varying vec3 vWorldPos;
    varying vec3 vWorldNormal;

    uniform vec3 view_position;
    uniform sampler2D uEnvSharp;
    uniform float uEnvRot;
    uniform float uTintAlpha;
    uniform float uExposure;

    const float INV_2PI = 0.15915494309;
    const float INV_PI = 0.31830988618;

    vec2 dirToEquirect(vec3 d) {
      float u = atan(d.z, d.x) * INV_2PI + 0.5 + uEnvRot;
      float v = clamp(asin(clamp(d.y, -1.0, 1.0)) * INV_PI + 0.5, 0.002, 0.998);
      return vec2(u, v);
    }

    vec3 sampleEnv(sampler2D tex, vec3 d) {
      vec3 y = pow(texture2D(tex, dirToEquirect(d)).rgb, vec3(2.2));
      return y / max(vec3(1.0) - y, vec3(0.058));
    }

    vec3 acesFilm(vec3 x) {
      return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
    }

    void main(void) {
      vec3 N = normalize(vWorldNormal);
      vec3 V = normalize(view_position - vWorldPos);
      if (dot(N, V) < 0.0) N = -N;
      float NoV = clamp(dot(N, V), 0.001, 1.0);
      vec3 R = reflect(-V, N);

      float F = 0.07 + 0.93 * pow(1.0 - NoV, 4.2);
      vec3 refl = sampleEnv(uEnvSharp, R) * 1.05;
      vec3 darkTint = vec3(0.010, 0.014, 0.016);

      float alpha = clamp(uTintAlpha + F * (1.0 - uTintAlpha) * 0.92, 0.0, 0.96);
      vec3 col = mix(darkTint, refl, clamp(F / max(alpha, 0.05), 0.0, 1.0));
      vec3 mapped = acesFilm(col * uExposure);
      gl_FragColor = vec4(pow(mapped, vec3(1.0 / 2.2)), alpha);
    }
  `;

  const neonMat=new pc.Material();neonMat.name='Neon paint';neonMat.blendType=pc.BLEND_NONE;
  const bodyBaseMap=[...paints].map(m=>m.diffuseMap).find(Boolean)||null;
  let neonReady=false,neonDay=false,neonName=null;const neonTex={},neonPbrMats=[neonMat],neonGlassMats=[];
  const neonHighp=app.graphicsDevice.precision==='highp';
  const srgbToLin=hex=>[1,3,5].map(i=>Math.pow(parseInt(hex.slice(i,i+2),16)/255,2.2));
  function setNeonRecipe(m,r,allowMap){m.setParameter('uFaceColor',srgbToLin(r.face));m.setParameter('uFlopColor',srgbToLin(r.flop));m.setParameter('uSpecTint',srgbToLin(r.spec));m.setParameter('uMetalness',r.metal);m.setParameter('uBroadAmt',r.broad);m.setParameter('uClearCoat',r.coat);m.setParameter('uCoatGain',r.coatGain);m.setParameter('uFlopPow',r.flopPow);m.setParameter('uMatte',r.matte);m.setParameter('uFlakeAmt',neonHighp?r.flake:0);m.setParameter('uDiffGain',r.diffGain);m.setParameter('uUseBaseMap',allowMap&&bodyBaseMap&&r.useMap?1:0);m.update();}
  function neonEnv(day){neonDay=!!day;if(!neonReady)return;const p=day?'day':'dark',rot=+(PQ.get('rot')||(day?.10:.05)),exp=+(PQ.get('nexp')||(day?1.18:.92)),gexp=day?1.08:.90,gmin=day?.76:.58;for(const m of neonPbrMats){m.setParameter('uEnvSharp',neonTex[p+'_sharp']);m.setParameter('uEnvBroad',neonTex[p+'_broad']);m.setParameter('uEnvDiff',neonTex[p+'_diff']);m.setParameter('uEnvRot',rot);m.setParameter('uGroundMin',gmin);m.setParameter('uExposure',exp);m.update();}for(const m of neonGlassMats){m.setParameter('uEnvSharp',neonTex[p+'_sharp']);m.setParameter('uEnvRot',rot);m.setParameter('uExposure',gexp);m.update();}app.renderNextFrame=true;}
  function neonPaint(name){neonName=name;if(!neonReady)return;const r=RECIPES[name]||RECIPES[DEF_PAINT];if(r)setNeonRecipe(neonMat,r,true);accentPaint(name);roofPaint(name);app.renderNextFrame=true;}
  const accentMats=[],roofMats=[];
  const dimHex=h=>'#'+[1,3,5].map(i=>Math.round(parseInt(h.slice(i,i+2),16)*.45).toString(16).padStart(2,'0')).join('');
  function accentPaint(name){const hex=accentOf(name);for(const m of accentMats)setNeonRecipe(m,hex?{...EXT_RECIPES.piano,face:hex,flop:dimHex(hex),spec:hex,broad:.16,diffGain:1.3}:EXT_RECIPES.piano);}
  function roofPaint(name){const rn=roofOf(name),r=rn&&RECIPES[rn];for(const m of roofMats)setNeonRecipe(m,r||EXT_RECIPES.piano);}
  async function neonInit(){try{const imgs=await neonImgP;const gd=app.graphicsDevice,prec='precision '+gd.precision+' float;\n';
    for(const [n,img] of imgs){const t=new pc.Texture(gd,{width:img.width,height:img.height,format:pc.PIXELFORMAT_R8_G8_B8_A8,mipmaps:false,minFilter:pc.FILTER_LINEAR,magFilter:pc.FILTER_LINEAR,addressU:pc.ADDRESS_REPEAT,addressV:pc.ADDRESS_CLAMP_TO_EDGE,flipY:true,premultiplyAlpha:false});t.setSource(img);neonTex[n]=t;}
    const attrs={aPosition:pc.SEMANTIC_POSITION,aUv0:pc.SEMANTIC_TEXCOORD0,aNormal:pc.SEMANTIC_NORMAL,aUv1:pc.SEMANTIC_TEXCOORD1};
    const pShader=new pc.Shader(gd,{attributes:attrs,vshader:VSHADER,fshader:prec+FSHADER_BODY});
    const gShader=new pc.Shader(gd,{attributes:attrs,vshader:VSHADER,fshader:prec+GLASS_FSHADER_BODY});
    const ao=app.assets.get(rig.aoAsset)?.resource;
    neonMat.shader=pShader;const aoTex=ao||neonTex.day_diff;neonMat.setParameter('uAoMap',aoTex);/* a sampler must be bound even when unused, or the engine skips the mesh */neonMat.setParameter('uUseAo',ao?1:0);neonMat.setParameter('uBaseMap',bodyBaseMap||neonTex.day_diff);neonMat.setParameter('uUseBaseMap',0);neonMat.setParameter('uCoatMaxF',1);
    const cache=new Map();
    const getExtMat=(orig,kind)=>{const key=orig.name+'|'+orig.cull;if(cache.has(key))return cache.get(key);let m;
      if(kind==='glass'){m=new pc.Material();m.name=orig.name;m.shader=gShader;m.blendType=pc.BLEND_NORMAL;m.depthWrite=false;m.cull=orig.cull;m.setParameter('uTintAlpha',GLASS_TINT[orig.name]||0.70);neonGlassMats.push(m);}
      else{m=new pc.Material();m.name=orig.name;m.shader=pShader;m.blendType=pc.BLEND_NONE;m.cull=orig.cull;m.setParameter('uAoMap',aoTex);m.setParameter('uUseAo',kind==='roof'&&ao?1:0);m.setParameter('uBaseMap',neonTex.day_diff);m.setParameter('uUseBaseMap',0);m.setParameter('uCoatMaxF',kind==='piano'||kind==='accent'?0.34:1.0);setNeonRecipe(m,EXT_RECIPES[kind==='accent'||kind==='roof'?'piano':kind]);neonPbrMats.push(m);if(kind==='accent')accentMats.push(m);if(kind==='roof')roofMats.push(m);}
      cache.set(key,m);return m;};
    const allMeshes=[...car.findComponents('model'),...car.findComponents('render')].flatMap(c=>c.meshInstances);
    for(const mi of allMeshes){const n=mi.material?mi.material.name:'';let kind=null;
      if(ACCENT&&re(ACCENT.materialRe).test(n))kind='accent';
      else if(ROOF&&re(ROOF.materialRe).test(n))kind='roof';
      else if(re(rig.finishes.pianoRe).test(n))kind='piano';
      else if(n in GLASS_TINT)kind='glass';
      else if(re(rig.finishes.rimSilverRe).test(n))kind='rimSilver';
      else if(re(rig.finishes.rimDarkRe).test(n))kind='rimDark';
      if(kind)extEntries.push({mi,orig:mi.material,up:getExtMat(mi.material,kind)});}
    neonReady=true;neonEnv(neonDay);neonPaint(neonName||DEF_PAINT);setPaintModel(pbrOn);console.log('Neon paint ready');
  }catch(e){console.error('Neon paint '+e);}}
 let controller=null;if(OFFICIAL){const paintEntity=new pc.Entity('Paint parameters');paintEntity.targetMaterial=paintMat;paintEntity.addComponent('script');app.root.addChild(paintEntity);
 controller=paintEntity.script.create('customShader',{attributes:{...presets.find(p=>p.eid===(PAINTS.order.find(o=>o[0]===DEF_PAINT)||PAINTS.order[0])[1]).attributes,_AOMap:rig.aoAsset,_AOUVSelect:3,_AOWeight:1}});
 // These parameters are static: update them on color changes, not every idle frame.
 controller.initialize();controller.update(0);controller.enabled=false;}
 const colorOrder=PAINTS.order;
 // Base colours tuned until the rendered body matches photos of the real cars (the stock presets render far too pale).
 const REFL=+(new URLSearchParams(location.search).get('rw')||1);   // the studio reflection is near white and washes every colour out at full weight
 // Contrast curve per paint: darker paints need their mid-tones pulled down further below the highlights.
 const GRADE=PAINTS.grade||{};
 const MATTE=PAINTS.matte||[];const METAL=PAINTS.metal||[];   // sold as a satin (雾面) finish: blurred, weak reflections and almost no sheen
 const TUNE=PAINTS.tune||{};;{const q=new URLSearchParams(location.search).get('pc');if(q){const [n,hex]=q.split(':');TUNE[n]=[1,3,5].map(i=>parseInt(hex.slice(i-1,i+1),16)/255);}}
 // picker swatches: the body colour as it looks on the real cars
 const SWATCH=PAINTS.swatch||{};
 const colors=colorOrder.map(([name,eid])=>{const preset=presets.find(p=>p.eid===eid);if(!preset)return [name,SWATCH[name]||'#cccccc',null];const color=SWATCH[name]||'#'+preset.attributes._Color.slice(0,3).map(v=>Math.round(v*255).toString(16).padStart(2,'0')).join('');return [name,color,preset];});
 document.querySelectorAll('.paint').forEach(e=>e.remove());
 function paint(name,preset){if(!controller||!preset){pbrPaint(name,null);neonPaint(name);document.querySelector('#paintname').textContent=name;app.renderNextFrame=true;return;}for(const [key,value] of Object.entries(preset.attributes)){if(!['_AOMap','_AOWeight','_AOUVSelect'].includes(key))controller[key]=value;}controller._ReflectionWeight=preset.attributes._ReflectionWeight*REFL;paintMat.setParameter('gradePow',+(new URLSearchParams(location.search).get('gp')||GRADE[name]||1));const matte=MATTE.includes(name);if(matte){controller._Glossiness=.3;controller._ReflectionGlossiness=.45;controller._ReflectionWeight*=.5;controller._SpecWeight=preset.attributes._SpecWeight*.6;}{const q=new URLSearchParams(location.search);if(q.get('rg'))controller._ReflectionGlossiness=+q.get('rg');if(q.get('hl'))controller._HightlightScale=+q.get('hl');if(q.get('cs'))controller._CandyScale*=+q.get('cs');const metal=METAL.includes(name);paintMat.setParameter('flakeAmt',+(q.get('fk')||(matte?.1:metal?.26:.2)));paintMat.setParameter('sheenPow',+(q.get('sp')||(matte?9:metal?45:120)));paintMat.setParameter('coatLine',+(q.get('cl')||(matte?.5:metal?3:5)));paintMat.setParameter('coatBlur',+(q.get('cb')||(matte?.3:.02)));paintMat.setParameter('coatEnv',+(q.get('cm')||(matte?0:metal?1.5:2)));paintMat.setParameter('coatEnvPow',+(q.get('cmp')||3));paintMat.setParameter('coatEdge',+(q.get('ce')||.15));paintMat.setParameter('coatBox',+(q.get('cx')||0));paintMat.setParameter('coatAmt',+(q.get('ca')||(matte?.5:.3)));}const tune=TUNE[name];if(tune){const base=preset.attributes._Color;for(const key of ['_Color','_EdgeColor','_CandyColor']){const from=preset.attributes[key];controller[key]=[0,1,2].map(i=>Math.min(1,tune[i]*from[i]/Math.max(.05,base[i]))).concat(1);}}pbrPaint(name,controller._Color);neonPaint(name);controller.update(0);paintMat.update();document.querySelector('#paintname').textContent=name;app.renderNextFrame=true;}
 for(const [name,color,preset] of colors){const button=document.createElement('button');button.className='paint';button.style.background=color;button.setAttribute('aria-label',name);button.setAttribute('aria-pressed',String(name===DEF_PAINT));button.onclick=()=>{paint(name,preset);document.querySelectorAll('.paint').forEach(b=>b.setAttribute('aria-pressed',String(b===button)));};document.querySelector('.paints').append(button);}
 {const d=colors.find(c=>c[0]===DEF_PAINT)||colors[0];if(d)paint(d[0],d[2]);}
 app.on('update',dt=>{if(document.hidden)return;if(Math.abs(angle-target)>.025||Math.abs(elevation-targetElevation)>.025||Math.abs(zoom-targetZoom)>.0005){const blend=matchMedia('(prefers-reduced-motion: reduce)').matches?1:1-Math.exp(-14*Math.min(dt,.05));angle+=(target-angle)*blend;elevation+=(targetElevation-elevation)*blend;zoom+=(targetZoom-zoom)*blend;if(Math.abs(angle-target)<.025)angle=target;if(Math.abs(elevation-targetElevation)<.025)elevation=targetElevation;if(Math.abs(zoom-targetZoom)<.0005)zoom=targetZoom;cameraPose();}});
 app.on('postrender',()=>{host.dataset.drawCount=++count;host.dataset.calls=app.stats.drawCalls.total;host.dataset.triangles=app.stats.frame.triangles;});
 document.addEventListener('visibilitychange',()=>{if(!document.hidden)app.renderNextFrame=true;});


 const partStates={lights:false,windows:{lf:0,rf:0,lb:0,rb:0},roof:0,trunk:false};
 const animated=new Map();let weather='clear',speed=0;
 function animate(key,to,apply,duration=900){const previous=animated.get(key);animated.set(key,{from:previous?.value??0,to,value:previous?.value??0,start:performance.now(),duration,apply});app.renderNextFrame=true;}
 function unionPart(part){let box=null;for(const mesh of part?.model?.meshInstances||[]){if(!mesh.visible)continue;if(!box)box=mesh.aabb.clone();else box.add(mesh.aabb);}return box;}
 const RT=rig.trunk||null,RR=rig.roof||null,RW=rig.windows;
 const trunk=RT&&car.children.find(p=>p.name.includes(RT.part)),roof=RR&&car.children.find(p=>p.name.includes(RR.part));
 let hinge=null;
 if(trunk){const box=unionPart(trunk),max=box.getMax();const worldPivot=new pc.Vec3(box.center.x,max.y-RT.hingeDown,max.z-RT.hingeIn);
 const localPivot=car.getWorldTransform().clone().invert().transformPoint(worldPivot);
 hinge=new pc.Entity('Tailgate actual hinge');car.addChild(hinge);hinge.setLocalPosition(localPivot);trunk.reparent(hinge);trunk.setLocalPosition(-localPivot.x,-localPivot.y,-localPivot.z);}
 const glassByWindow={lf:[],rf:[],lb:[],rb:[]},doorCodes=Object.fromEntries((rig.doors||[]).map((d,i)=>[d,['lf','rf','lb','rb'][i]])),lampMaterials=new Set(),sceneGlassRe=re(RW.sceneGlassRe),sceneLampRe=re(rig.lamps.sceneLampRe);
 for(const part of car.children){if(!part.model)continue;const code=Object.entries(doorCodes).find(([name])=>part.name.includes('_'+name+'.'))?.[1];
 for(const mesh of part.model.meshInstances){
 if(code&&sceneGlassRe.test(mesh.material.name)&&!glassByWindow[code].some(v=>v.node===mesh.node)){const parent=mesh.node.parent;const scale=parent.getWorldTransform().getScale();glassByWindow[code].push({node:mesh.node,origin:mesh.node.getLocalPosition().clone(),units:Math.abs(scale.y)||RW.sceneUnits});}
 if(sceneLampRe.test(mesh.material.name)){mesh.material=mesh.material.clone();lampMaterials.add(mesh.material);mesh.material.emissiveIntensity=.01;mesh.material.update();}
 }}
 // A single low-poly textured ground card gives the headlights a readable, soft double beam.
 // It lives in car-local space, so it stays aligned with the front while the camera orbits.
 const beamCanvas=document.createElement('canvas');beamCanvas.width=beamCanvas.height=512;
 const beamContext=beamCanvas.getContext('2d');
 for(const x of [164,348]){
  beamContext.save();beamContext.shadowColor='rgba(212,235,255,.36)';beamContext.shadowBlur=22;beamContext.fillStyle=beamContext.createLinearGradient(0,0,512,0);beamContext.fillStyle.addColorStop(0,'rgba(205,229,255,0)');beamContext.fillStyle.addColorStop(.5,'rgba(225,241,255,.42)');beamContext.fillStyle.addColorStop(1,'rgba(205,229,255,0)');
  beamContext.globalAlpha=.42;beamContext.beginPath();beamContext.moveTo(x-7,0);beamContext.bezierCurveTo(x-22,130,x-76,350,x-82,512);beamContext.lineTo(x+82,512);beamContext.bezierCurveTo(x+76,350,x+22,130,x+7,0);beamContext.closePath();beamContext.fill();beamContext.restore();
  beamContext.save();const reflection=beamContext.createRadialGradient(x,405,3,x,405,54);reflection.addColorStop(0,'rgba(244,249,255,.4)');reflection.addColorStop(.28,'rgba(220,239,255,.24)');reflection.addColorStop(1,'rgba(205,229,255,0)');beamContext.fillStyle=reflection;beamContext.beginPath();beamContext.ellipse(x,405,54,34,0,0,Math.PI*2);beamContext.fill();beamContext.restore();
 }
 const beamTexture=new pc.Texture(app.graphicsDevice,{mipmaps:false});beamTexture.setSource(beamCanvas);beamTexture.minFilter=pc.FILTER_LINEAR;beamTexture.magFilter=pc.FILTER_LINEAR;
 const beamMaterial=new pc.StandardMaterial();beamMaterial.name='Soft headlight ground beams';beamMaterial.useLighting=false;beamMaterial.useTonemap=false;beamMaterial.diffuse=new pc.Color(1,1,1);beamMaterial.diffuseMap=beamTexture;beamMaterial.opacityMap=beamTexture;beamMaterial.opacityMapChannel='a';beamMaterial.opacity=.72;beamMaterial.blendType=pc.BLEND_NORMAL;beamMaterial.depthWrite=false;beamMaterial.cull=pc.CULLFACE_NONE;beamMaterial.update();
 const beamLength=size.z*.96,beam=new pc.Entity('Headlight ground beams');beam.addComponent('render',{type:'plane',material:beamMaterial,castShadows:false,receiveShadows:false});beam.setLocalScale(size.x*1.55,1,beamLength);beam.setLocalPosition(0,-car.getPosition().y+.012,size.z/2+.08+beamLength/2);car.addChild(beam);beam.enabled=false;
 const anchors={lights:new pc.Vec3(0,size.y*.45,size.z*.43),windows:new pc.Vec3(-size.x*.45,size.y*.72,size.z*.12),roof:new pc.Vec3(0,size.y*.98,0),trunk:new pc.Vec3(0,size.y*.65,-size.z*.45)};
 function project(){const positions={};for(const [id,p] of Object.entries(anchors)){const q=camera.camera.worldToScreen(p);positions[id]={x:q.x/host.clientWidth,y:q.y/host.clientHeight,visible:q.z>0};const el=document.querySelector('[data-hotspot="'+id+'"]');if(el){el.style.left=q.x+'px';el.style.top=q.y+'px';el.style.visibility=q.z>0?'visible':'hidden';}}
 if(window.VehicleHost&&document.body.dataset.native==='true')window.VehicleHost.hotspots(JSON.stringify(positions));}
 app.on('postrender',project);
 // A bounded world-space ground layer makes snow and tyre traces follow camera orbit.
 const groundCanvas=document.createElement('canvas');groundCanvas.width=groundCanvas.height=512;
 const gc=groundCanvas.getContext('2d'),groundTexture=new pc.Texture(app.graphicsDevice,{mipmaps:false});
 const groundMat=new pc.StandardMaterial();groundMat.useLighting=false;groundMat.diffuse=new pc.Color(1,1,1);groundMat.diffuseMap=groundTexture;groundMat.opacityMap=groundTexture;groundMat.opacityMapChannel='a';groundMat.blendType=pc.BLEND_NORMAL;groundMat.depthWrite=false;groundMat.cull=pc.CULLFACE_NONE;groundMat.update();
 const ground=new pc.Entity('Weather ground');ground.addComponent('render',{type:'plane',material:groundMat,castShadows:false,receiveShadows:false});ground.setLocalScale(9,1,12);ground.setPosition(0,.002,0);app.root.addChild(ground);ground.enabled=false;
 let travel=0,lastGround=0;
 function drawGround(){gc.clearRect(0,0,512,512);if(weather==='snow'){const g=gc.createRadialGradient(256,256,30,256,256,255);g.addColorStop(0,'rgba(236,242,242,.93)');g.addColorStop(.65,'rgba(236,242,242,.86)');g.addColorStop(1,'rgba(236,242,242,0)');gc.fillStyle=g;gc.fillRect(0,0,512,512);}
 if(speed>0&&(weather==='snow'||weather==='rain')){gc.strokeStyle=weather==='snow'?'rgba(80,99,111,.45)':'rgba(168,200,221,.15)';gc.lineWidth=weather==='snow'?8:5;gc.setLineDash([6,3]);gc.lineDashOffset=-travel*8;gc.beginPath();for(const x of [219,293]){gc.moveTo(x,310);gc.lineTo(x,Math.min(490,330+travel*7));}gc.stroke();}
 groundTexture.setSource(groundCanvas);ground.enabled=weather==='snow'||(weather==='rain'&&speed>0);}
 function setWindow(id,open){if(!(id in glassByWindow))return;const value=Math.max(0,Math.min(1,open));partStates.windows[id]=value;animate('window-'+id,value,t=>{for(const entry of glassByWindow[id])entry.node.setLocalPosition(entry.origin.x,entry.origin.y-RW.sceneDrop*t/entry.units,entry.origin.z);},RW.sceneMs);}
 function setRoof(open){partStates.roof=Math.max(0,Math.min(1,open));if(!roof)return;animate('roof',partStates.roof,t=>{const k=RR.liftShare,lift=Math.min(t/k,1)*RR.lift,slide=Math.max(0,(t-k)/(1-k))*RR.slide;roof.setLocalPosition(0,lift,-slide);roof.setLocalEulerAngles(0,0,0);},RR.ms);}
 function setLights(value){partStates.lights=!!value;beam.enabled=partStates.lights;for(const mat of lampMaterials){mat.emissive=new pc.Color(.91,.96,1);mat.emissiveIntensity=partStates.lights?2.1:.01;mat.update();}app.renderNextFrame=true;}
 function setTheme(theme){const day=theme==='light';neonEnv(day);app.scene.exposure=day?1.05:1;app.scene.ambientLight=new pc.Color(day?.53:.22,day?.55:.23,day?.56:.25);
 light.light.color=new pc.Color(day?1:.74,day?.98:.83,day?.94:1);light.light.intensity=day?.9:.72;fill.light.intensity=day?.45:.52;controller?.update(0);paintMat.setParameter('sceneExposure',day?1:.92);app.renderNextFrame=true;}
 function environment(kind,kmh=0){weather=['clear','cloud','rain','fog','snow'].includes(kind)?kind:'clear';speed=Math.max(0,Math.min(120,Number(kmh)||0));if(speed===0)travel=0;
 app.scene.fog=weather==='fog'?pc.FOG_LINEAR:pc.FOG_NONE;app.scene.fogStart=1;app.scene.fogEnd=18;app.scene.fogColor=new pc.Color(.63,.69,.73);paintMat.setParameter('sceneFog',weather==='fog'?.09:0);paintMat.setParameter('sceneFogColor',[.49,.57,.64]);drawGround();app.renderNextFrame=true;}
 app.on('update',dt=>{if(document.hidden)return;const now=performance.now();let changed=false;for(const slot of animated.values()){if(slot.value===slot.to)continue;const p=Math.min(1,(now-slot.start)/slot.duration),ease=p*p*(3-2*p);slot.value=p===1?slot.to:slot.from+(slot.to-slot.from)*ease;slot.apply(slot.value);changed=true;}
 if(speed>0&&(weather==='snow'||weather==='rain')&&now-lastGround>66){lastGround=now;travel=Math.min(24,travel+speed/3.6*Math.min(dt,.1));drawGround();changed=true;}if(changed)app.renderNextFrame=true;});
 window.CarScene={app,camera,car,size,rig,ready:true,setPaintModel,pbrMat,setAngle,home:home.onclick,setWindow,setRoof,setLights,setTheme,environment,
 rotate(delta){setAngle(target+delta);},
 // another wheel style without reloading: the same rule as at load time, only for the tyre parts
 setWheel(g){if(!g||!(rig.trim?.wheels||[]).includes(g))return;for(const [m,ns] of tireMeshes)m.visible=!ns.some(n=>hideRe.test(n)&&!n.includes(g));app.renderNextFrame=true;},
 control(id,value){if(id==='lights')setLights(value);if(id==='roof')setRoof(value?1:0);if(id==='trunk'){partStates.trunk=!!value;if(hinge)animate('trunk',value?1:0,t=>hinge.setLocalEulerAngles(RT.angle*t,0,0),RT.ms);}if(id==='windows')return;},
 get states(){return JSON.parse(JSON.stringify(partStates));}
 };
 window.dispatchEvent(new Event('car-ready'));
 await neonInit();

 app.start();resize();if(window.VehicleHost)window.VehicleHost.ready();status.textContent='原厂多层车漆 · 拖动查看，静止时停止连续绘制';
}
boot().catch(e=>{status.textContent='加载失败：'+e.message;if(window.VehicleHost)window.VehicleHost.failed(String(e.message));console.error(e);});


