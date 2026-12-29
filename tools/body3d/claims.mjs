// node claims.mjs [动作id,...]：把说明文字里和姿势有关的话，和画面里量到的角度排在一起，人来核对两边是不是一回事
//   躯干倾 0 竖直、90 水平（按髋到胸口的连线算，站直时本来就有 6 度）；前后开立时，脚距只算左右；大臂、小臂、大腿、小腿 0 竖直往下、90 水平、180 竖直往上；左右不一样写成 左|右；起始 → 到位，周期动作写范围
// 写了 ! 的：文字说“手臂伸直”，画面里最直的时候手肘还弯 15 度以上；站距、握距和文字说的（与肩同宽、比肩略宽……）对不上；
// 说“膝盖微弯”而起始不在 8~45 度；说膝盖“弯度不变”而变了 14 度以上；说两腿“并拢”而中间空着 4.5 厘米以上；
// 说膝盖跪着、撑着，脚背贴着，画面里却悬空 1.2 厘米以上；说手肘“停在、固定、不动”，画面里挪了 4 厘米以上
import fs from 'node:fs'
import { MOVES } from './all.mjs'
import { play } from './move.mjs'
import { body } from './body.mjs'
import { sub, norm, len, dot, cross, deg, clamp } from './math.mjs'
const DIR = new URL('../../app/src/main/java/app/gymlog/data/', import.meta.url), text = {}
for (const f of fs.readdirSync(DIR).filter(x => /^Guides/.test(x))) for (const m of fs.readFileSync(new URL(f, DIR), 'utf8').matchAll(/id = "([a-z0-9-]+)", name = "([^"]+)"([\s\S]*?)\n    \),/g)) text[m[1]] = [m[2], m[3]]
const tilt = (a, b) => Math.round(deg(Math.acos(clamp(-norm(sub(b, a))[1], -1, 1)))), cm = (a, b) => Math.round(len(sub(a, b)) * 10)
const measure = ({ P, a, grip: g }) => ({ 躯干倾: Math.round(deg(Math.atan2(P.chest[2] - P.hips[2], P.chest[1] - P.hips[1]))), 肘: ['L', 'R'].map(s => Math.round(a['arm' + s].elbow)), 大臂: ['L', 'R'].map(s => tilt(P['upArm' + s], P['foreArm' + s])), 小臂: ['L', 'R'].map(s => tilt(P['foreArm' + s], P['hand' + s])), 膝: ['L', 'R'].map(s => Math.round(a['leg' + s].knee)), 大腿: ['L', 'R'].map(s => tilt(P['thigh' + s], P['shin' + s])), 小腿: ['L', 'R'].map(s => tilt(P['shin' + s], P['foot' + s])), 手距: cm(g.L.o, g.R.o), 脚距: Math.abs(P.footL[2] - P.footR[2]) > 3 ? Math.round(Math.abs(P.footL[0] - P.footR[0]) * 10) : cm(P.footL, P.footR) })
// 说法 → 合理范围（厘米，两踝或两个握点的距离）。参考：两肩关节相距 36，两髋关节相距 21
const FEET = [[/比肩(膀)?(略|稍)宽|比肩宽一点|比肩宽一些/, 36, 54], [/比肩宽/, 39, 90], [/与肩同宽或略宽/, 32, 46], [/与肩同宽|和肩膀?(差不多|大约)?.{0,3}宽/, 31, 41], [/与(胯|髋)同宽|和(胯|髋)差不多宽/, 17, 33]]
const HANDS = [[/比肩(膀)?略宽|比肩宽一点|比肩宽一些/, 42, 72], [/比肩宽/, 46, 90], [/比肩略窄|比肩窄/, 12, 36], [/(与|和)肩同宽或略宽/, 34, 54], [/与肩同宽|和肩膀?(差不多|一样).{0,2}宽/, 31, 42]]
const show = v => Array.isArray(v) ? (Math.abs(v[0] - v[1]) < 4 ? v[0] : v.join('|')) : v
const POSE = /度|平行|竖直|垂直|水平|直线|伸直|直的|同宽|比肩|肩宽|一样高|高度|差不多高|贴|锁死|微弯|弯一|弯着|正上方|正下方|前面|后面|离地|直角|过膝|膝盖不|脚尖/
for (const id of process.argv[2] ? process.argv[2].split(',') : Object.keys(MOVES)) {
  const m = MOVES[id], F = play(m), [name, s] = text[id] ?? ['没有说明', ''], part = k => [...(s.match(new RegExp(k + ' = listOf\\(([\\s\\S]*?)\\),\\n'))?.[1] ?? '').matchAll(/"([^"]*)"/g)].map(x => x[1])
  const all = [...part('setup'), ...part('steps'), ...part('standard')], end = F.reduce((q, f) => f.t > q.t + 1e-3 ? f : q), A = F.map(f => measure(f.S)), b = measure(end.S)
  const wide = [[FEET, A[0].脚距, '两脚', x => /脚|腿/.test(x) && !/手|握|掌|落到|隔开|更窄/.test(x)], [HANDS, A[0].手距, '两手', x => /手|握|掌/.test(x) && !/脚/.test(x)]].flatMap(([L, v, who, ok]) => all.flatMap(x => x.split(/[，。；]/)).filter(ok).flatMap(x => { const r = L.find(r => r[0].test(x)); return r && (v < r[1] || v > r[2]) ? [`文字说“${x}”，${who}实际相距 ${v} 厘米`] : [] }))
  // 膝盖、并腿
  const say = [...all, ...part('force')].flatMap(x => x.split(/[。；]/)), knee = f => ['L', 'R'].map(k => f.S.a['leg' + k].knee), bend = say.find(x => /膝盖[^，]{0,4}(微弯|(微微|稍微)[^，]{0,3}弯|弯一点)/.test(x) && !/落地|跟着|可以|落下|多弯/.test(x)), stay = say.find(x => /膝盖/.test(x) && /弯(度|的角度)[^，]{0,8}不变|保持这个弯度|角度几乎不再变/.test(x)), shut = say.find(x => /[腿脚][^，]{0,6}(并拢|并住|并在一起|靠拢)/.test(x) && !/没有|不要/.test(x))
  if (bend && !knee(F[0]).some(k => k >= 8 && k <= 45)) wide.push(`文字说“${bend}”，起始膝盖弯 ${knee(F[0]).map(Math.round).join('、')} 度`)
  if (stay) { const d = Math.min(...[0, 1].map(i => Math.max(...F.map(f => knee(f)[i])) - Math.min(...F.map(f => knee(f)[i])))); if (d > 14) wide.push(`文字说“${stay}”，膝盖却变了 ${Math.round(d)} 度`) }
  if (shut) { const B = body(), P = k => B.flesh.points(F[0].S, B.flesh.part('feet', k, 3)), R = P('R'), d = Math.min(...P('L').map(p => Math.min(...R.map(q => len(sub(p, q)))))); if (d > .45) wide.push(`文字说“${shut}”，两脚之间空着 ${(d * 10).toFixed(1)} 厘米`) }
  // 跪着、撑着的膝盖和脚背有没有真的碰到地、垫子、凳子；手肘说不动有没有真的不动
  const rest = k => { const f = F[0], S = f.S, P = S.P, B = body(), kn = P['shin' + k], tops = [{ y: 0, on: () => true }, ...f.gear.filter(g => g.k === 'b' && Math.abs(g.y[1]) > .95 && [0, 4, 7].includes(g.c)).map(g => ({ y: g.o[1] + g.h[1], on: p => Math.abs(dot(sub(p, g.o), g.x)) < g.h[0] && Math.abs(dot(sub(p, g.o), cross(g.x, g.y))) < g.h[2] }))].filter(t => t.on(kn) && kn[1] - t.y > -.2).sort((a, b) => b.y - a.y)[0]
    if (Math.abs(norm(sub(P['foot' + k], kn))[1]) > .5) return null; const low = (part, near) => B.flesh.points(S, B.flesh.part(part, k, 2)).filter(p => tops.on(p) && (!near || len(sub(p, kn)) < 1.1)).reduce((y, p) => Math.min(y, p[1] - tops.y), 9); return { knee: low('legs', true), toe: low('feet') } }
  const kneel = say.find(x => /膝[^，]{0,8}(跪|撑|压|放)在|跪地|跪在/.test(x) && !/没有|不要|放下|有辅助/.test(x)), instep = say.find(x => /脚背[^，]{0,8}(贴|放松)/.test(x)), R = ['L', 'R'].map(rest).filter(Boolean)
  if (kneel && R.length) { const d = Math.min(...R.map(r => r.knee)); if (d > .12) wide.push(`文字说“${kneel}”，膝盖悬空 ${(d * 10).toFixed(1)} 厘米`) }
  if (instep && R.length) { const d = Math.max(...R.map(r => r.toe).filter(d => d < 3)); if (d > .12) wide.push(`文字说“${instep}”，脚尖还翘着 ${(d * 10).toFixed(1)} 厘米`) }
  const pin = say.find(x => /手肘[^，]{0,12}(停在|固定|不动|不移动|稳在|钉在)|大臂[^，]{0,8}(不动|固定|钉在)/.test(x) && !/先不动/.test(x)), from = (f, k) => sub(f.S.P['foreArm' + k], f.S.P['upArm' + k]), run = Math.max(...['L', 'R'].map(k => Math.max(...F.map(f => len(sub(from(f, k), from(F[0], k)))))))
  if (pin && run > .4) wide.push(`文字说“${pin}”，手肘挪了 ${(run * 10).toFixed(1)} 厘米`)
  const line = Object.keys(b).map(k => { if (m.loop) { const v = A.flatMap(r => r[k]); return `${k} ${Math.min(...v)}~${Math.max(...v)}` } const x = show(A[0][k]), y = show(b[k]); return `${k} ${m.hold || String(x) === String(y) ? y : x + '→' + y}` })
  const bent = Math.min(...F.map(f => Math.min(f.S.a.armL.elbow, f.S.a.armR.elbow))), claim = all.find(x => /手臂[^，。快接]*(伸直|是直的)/.test(x) && !/快伸直|接近伸直/.test(x))
  console.log(`# ${id} ${name}${m.loop ? '（周期）' : m.hold ? '（静止）' : ''}\n  ${line.join('  ')}\n  ${all.flatMap(x => x.split(/[，。；]/)).filter(x => POSE.test(x) && x.length > 3).join('；')}${claim && bent > 15 ? `\n  ! 文字说“${claim}”，手臂最直时还弯 ${Math.round(bent)} 度` : ''}${wide.map(x => '\n  ! ' + x).join('')}`)
}
