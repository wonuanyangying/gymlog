// 电脑上的预览：把若干画面画成一张网格图，用的是和 app 同一套数据和着色器。
import fs from 'node:fs'
import { body, pack, dual } from './body.mjs'
import { partMatrix, COLORS } from './gear.mjs'
const src = f => JSON.stringify(fs.readFileSync(new URL(f, import.meta.url), 'utf8')); let packed
/** cells: [{ S 求解结果, gear 零件, move 动作, work 用力程度, cam [水平角, 俯角, x, y, z, 画面高], label }] */
export function page(cells, { cols = 4, w = 400, h = 400, bg = [.957,.96,.969,1], gearDark, labels = true } = {}) {
  const B = body(); packed ??= pack().toString('base64')
  const data = cells.map(c => ({ D: dual(c.S.bones, B.head).map(x => [x.q, x.d]), on: ['L', 'R'].flatMap(side => Array.from({ length: 20 }, (_, i) => { const g = B.groups[i], has = l => l.includes(g) || l.includes(g + ':' + side); return !g ? 0 : has(c.move.on) ? 1 : has(c.move.aid) ? .5 : 0 })), work: c.work ?? .6, cam: c.cam, label: c.label, floor: c.floor ?? 0, parts: c.gear.filter(g => g.c !== 5 || !c.hideWall).map(g => ({ k: g.k === 'c' ? 1 : 0, ...partMatrix(g), c: g.c, wall: g.c === 5 })) }))
  const rows = Math.ceil(cells.length / cols), colors = COLORS.map(x => [...x]); if (gearDark) { colors[0] = [...gearDark, colors[0][3]]; colors[2] = [...gearDark.map(x => x + .07), colors[2][3]]; colors[6] = [...gearDark.map(x => x + .11), 0]; colors[5] = [.25, .28, .34, -1] }
  return `<!doctype html><meta charset=utf-8><style>body{margin:0;background:${bg[3] ? `rgb(${bg.slice(0,3).map(x => Math.round(x*255))})` : 'transparent'};font:13px/1.3 -apple-system,sans-serif;color:#334}div{position:absolute;padding:3px 6px}</style><body><canvas id=c width=${cols * w} height=${rows * h} style="display:block"></canvas>${labels ? data.map((d, i) => d.label ? `<div style="left:${i % cols * w}px;top:${Math.floor(i / cols) * h}px">${d.label}</div>` : '').join('') : ''}<script>
const D=Uint8Array.from(atob("${packed}"),c=>c.charCodeAt(0)).buffer,CELLS=${JSON.stringify(data)},COL=${JSON.stringify(colors)}
const V=new DataView(D),nv=V.getUint32(0,true),ni=V.getUint32(4,true),g=c.getContext('webgl2',{antialias:true,alpha:true,stencil:true,premultipliedAlpha:false,preserveDrawingBuffer:true})
const prog=(v,f)=>{const P=g.createProgram();[[35633,v],[35632,f]].forEach(([t,s])=>{const o=g.createShader(t);g.shaderSource(o,s);g.compileShader(o);if(!g.getShaderParameter(o,35713))document.body.textContent=g.getShaderInfoLog(o);g.attachShader(P,o)});g.linkProgram(P);const u={};return{P,u:n=>u[n]??=g.getUniformLocation(P,n)}}
const B=prog(${src('./body.vert')},${src('./body.frag')}),Q=prog(${src('./gear.vert')},${src('./gear.frag')})
const buf=(t,d)=>{const b=g.createBuffer();g.bindBuffer(t,b);g.bufferData(t,d,35044);return b}
const va=g.createVertexArray();g.bindVertexArray(va);buf(34962,new Uint8Array(D,8,nv*28));[[0,3,5122,true,0],[1,4,5120,true,8],[2,4,5121,false,12],[3,4,5121,true,16],[4,4,5120,true,20],[5,4,5121,false,24],[6,2,5121,true,6]].forEach(([l,s,t,n,o])=>{g.enableVertexAttribArray(l);g.vertexAttribPointer(l,s,t,n,28,o)});buf(34963,new Uint8Array(D,8+nv*28,ni*2))
const shape=({v,i})=>{const a=g.createVertexArray();g.bindVertexArray(a);buf(34962,new Float32Array(v));[0,1].forEach(l=>{g.enableVertexAttribArray(l);g.vertexAttribPointer(l,3,5126,false,24,l*12)});buf(34963,new Uint16Array(i));return{a,n:i.length}}
${shapes.toString()}
const SH=shapes().map(shape)
const sub=(a,b)=>a.map((x,i)=>x-b[i]),dot=(a,b)=>a.reduce((s,x,i)=>s+x*b[i],0),cr=(a,b)=>[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]],nm=a=>{const l=Math.hypot(...a)||1;return a.map(x=>x/l)}
const mul=(a,b)=>a.map(r=>[0,1,2,3].map(k=>r.reduce((t,q,j)=>t+q*b[j][k],0))),flat=m=>new Float32Array([0,1,2,3].flatMap(k=>m.map(q=>q[k])))
g.enable(2929);g.clearColor(${bg.join()});g.clearStencil(0);g.clear(17664)
CELLS.forEach((C,i)=>{const W=${w},H=${h},x=i%${cols}*W,y=c.height-(Math.floor(i/${cols})+1)*H;g.viewport(x,y,W,H);g.enable(3089);g.scissor(x,y,W,H)
 const[yaw,pitch,tx,ty,tz,size]=C.cam,a=yaw*Math.PI/180,b=pitch*Math.PI/180,back=[Math.sin(a)*Math.cos(b),Math.sin(b),Math.cos(a)*Math.cos(b)],right=nm(cr([0,1,0],back)),up=cr(back,right),dist=size*3.2,eye=[tx,ty,tz].map((v,k)=>v+back[k]*dist),n=dist*.3,f=dist*2.2,s=dist/(size/2),A=W/H,z=Math.min(1,A)
 const vw=[right,up,back],r=vw.map(q=>-dot(q,eye)),pj=[[s*z/A,0,0,0],[0,s*z,0,0],[0,0,-(f+n)/(f-n),-2*f*n/(f-n)],[0,0,-1,0]],VP=mul(pj,[[...right,r[0]],[...up,r[1]],[...back,r[2]],[0,0,0,1]]),v3=new Float32Array([0,1,2].flatMap(k=>vw.map(q=>q[k])))
 // only 1 只画地垫，2 画别的，影子先不画地垫
 const scene=(vp,sh,only)=>{const m=flat(vp)
  if(only!==1){g.useProgram(B.P);g.uniformMatrix4fv(B.u('uViewProj'),false,m);g.uniformMatrix3fv(B.u('uView'),false,v3);const pad=k=>{const o=new Float32Array(240);C.D.forEach((q,j)=>o.set(q[k],j*4));return o}
  g.uniform4fv(B.u('uQuat'),pad(0));g.uniform4fv(B.u('uDual'),pad(1));g.uniform1fv(B.u('uActive'),new Float32Array(C.on));g.uniform1f(B.u('uWork'),C.work);g.uniform4fv(B.u('uShadow'),sh);g.bindVertexArray(va);g.drawElements(4,ni,5123,0)}
  g.useProgram(Q.P);g.uniformMatrix4fv(Q.u('uViewProj'),false,m);g.uniformMatrix3fv(Q.u('uView'),false,v3);g.uniform4fv(Q.u('uShadow'),sh)
  C.parts.forEach(p=>{if((p.c===4)!==(only===1))return;if(p.wall){const j=p.s.slice(0,3).indexOf(Math.min(...p.s.slice(0,3)))*4,nw=p.m.slice(j,j+3),o=p.m.slice(12,15);if(sh[3]>0||dot(nw,sub(eye,o))*dot(nw,sub([tx,ty,tz],o))<0)return}g.uniformMatrix4fv(Q.u('uModel'),false,new Float32Array(p.m));g.uniform4fv(Q.u('uSize'),new Float32Array(p.s));g.uniform3fv(Q.u('uColor'),new Float32Array(COL[p.c].slice(0,3)));g.uniform1f(Q.u('uShine'),COL[p.c][3]);const o=SH[p.k];g.bindVertexArray(o.a);g.drawElements(4,o.n,5123,0)})}
 scene(VP,[0,0,0,0],1)
 // 影子：把整个场景压扁在地上画几遍，光的方向略微错开，边缘就是软的
 if(pitch>1){g.enable(2960);g.enable(3042);g.blendFuncSeparate(770,771,1,771);g.depthMask(false);const N=4;for(let k=0;k<N;k++){g.stencilFunc(517,k+1,255);g.stencilOp(7680,7680,7681);const o=(k/(N-1)-.5)*.16,lx=-.34+o,lz=.30-o*.8,Y=C.floor+.03
  scene(mul(VP,[[1,-lx,0,lx*Y],[0,0,0,Y],[0,-lz,1,lz*Y],[0,0,0,1]]),[.10,.12,.18,.055],2)}g.disable(2960);g.disable(3042);g.depthMask(true)}
 scene(VP,[0,0,0,0],2)})
document.title='ok'
</script>`
}
/** 两种基本形状：圆角方块、圆角圆柱。每个顶点是角点（±1）加圆角方向。app 里 Body3D.kt 用同样的办法生成。 */
export function shapes() {
  const Q = 4, make = (lon, lat) => { const v = [], i = []; lat.forEach(([cy, a]) => lon.forEach(([cx, cz, b]) => { const c = Math.cos(a), n = [c * Math.cos(b), Math.sin(a), c * Math.sin(b)]; v.push(cx, cy, cz, ...n) })); const m = lon.length
    for (let r = 0; r + 1 < lat.length; r++) for (let k = 0; k < m; k++) { const a = r * m + k, b = r * m + (k + 1) % m; i.push(a, b + m, b, a, a + m, b + m) }
    for (const [r, flip] of [[0, 0], [lat.length - 1, 1]]) { const o = v.length / 6; v.push(0, lat[r][0], 0, 0, lat[r][0], 0); for (let k = 0; k < m; k++) { const a = r * m + k, b = r * m + (k + 1) % m; flip ? i.push(o, b, a) : i.push(o, a, b) } } return { v, i } }
  const lat = []; for (const s of [-1, 1]) for (let k = 0; k <= Q; k++) lat.push([s, (s < 0 ? k / Q - 1 : k / Q) * Math.PI / 2])
  const box = []; for (const [k, [cx, cz]] of [[1,1],[-1,1],[-1,-1],[1,-1]].entries()) for (let j = 0; j <= Q; j++) box.push([cx, cz, (k + j / Q) * Math.PI / 2])
  const N = 32, round = Array.from({ length: N }, (_, k) => { const a = k / N * 2 * Math.PI; return [Math.cos(a), Math.sin(a), a] })
  return [make(box, lat), make(round, lat)]
}
