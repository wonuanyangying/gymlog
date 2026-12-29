// node drift.mjs [id,...]：打包再还原后，和直接求解差几毫米（骨头、握点、踩地的脚），在关键帧之间加密抽样
import { MOVES } from './all.mjs'
import { play } from './move.mjs'
import { bake } from './bake.mjs'
import { open, sample } from './decode.mjs'
import { BONES } from './body.mjs'
import { sub, len, norm, mul, dot, clamp } from './math.mjs'
const ids = process.argv[2] ? process.argv[2].split(',') : Object.keys(MOVES), rows = []
for (const id of ids) {
  const F = open(bake(id)), N = F.n * 5, D = play(MOVES[id], N), G = D.map((_, i) => sample(F, i / N * F.T)); let bone = [0], fix = [0], hold = [0]
  const still = n => Math.max(...D.map(d => len(sub(d.S.P[n], D[0].S.P[n])))) < .02
  for (const n of BONES) { const s = /^(hand|foot|toe)[LR]$/.test(n) && still(n); D.forEach((d, i) => { const e = len(sub(d.S.P[n], G[i].S.P[n])); if (e > bone[0]) bone = [e, n, d.t]; if (s && e > fix[0]) fix = [e, n, d.t] }) }
  // 手和手里把手的相对位置
  for (const s of ['L','R']) D.forEach((d, i) => { const g = d.S.grip[s], k = d.gear.findIndex(p => p.k === 'c' && p.r < .3 && (() => { const u = norm(sub(p.b, p.a)), q = sub(g.o, p.a); return len(sub(q, mul(u, clamp(dot(q, u), 0, len(sub(p.b, p.a)))))) < .1 })()); if (k < 0) return; const seg = (p, o) => { const u = norm(sub(p.b, p.a)), q = sub(o, p.a); return len(sub(q, mul(u, dot(q, u)))) }, a = seg(d.gear[k], d.S.P['hand' + s]), b = seg(G[i].gear[k], G[i].S.P['hand' + s]), e = Math.abs(a - b); if (e > hold[0]) hold = [e, s, d.t] })
  rows.push([id, bone, fix, hold]); console.log(id.padEnd(26), `最大 ${(bone[0] * 100).toFixed(1)}mm ${bone[1]} t=${bone[2]?.toFixed(2)}  固定手脚 ${(fix[0] * 100).toFixed(1)}mm ${fix[1] ?? ''}  手离把手 ${(hold[0] * 100).toFixed(1)}mm`)
}
console.log('最差：骨头', (Math.max(...rows.map(r => r[1][0])) * 100).toFixed(1), 'mm，固定手脚', (Math.max(...rows.map(r => r[2][0])) * 100).toFixed(1), 'mm，手离把手', (Math.max(...rows.map(r => r[3][0])) * 100).toFixed(1), 'mm')
